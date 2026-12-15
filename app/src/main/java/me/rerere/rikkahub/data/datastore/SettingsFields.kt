package me.rerere.rikkahub.data.datastore

import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.utils.JsonInstant
import kotlin.reflect.KProperty1
import kotlin.uuid.Uuid

private const val TAG = "SettingsFields"

/**
 * [Settings] 的一个字段和它在 DataStore 里的 key 的对应关系。
 *
 * 读、写、判断有没有变化都从这里走，新增字段只要在 [SETTINGS_FIELDS] 里加一行。
 */
internal class SettingsField<T, P : Any>(
    val key: Preferences.Key<P>,
    val property: KProperty1<Settings, T>,
    private val set: Settings.(T) -> Settings,
    private val encode: (T) -> P?,
    private val decode: (P) -> T,
) {
    fun changed(old: Settings, new: Settings): Boolean = property.get(old) != property.get(new)

    /** key 不存在时保留 [settings] 里原有的值。 */
    fun read(preferences: Preferences, settings: Settings): Settings {
        val stored = preferences[key] ?: return settings
        return settings.set(decode(stored))
    }

    /** 把这个字段恢复成 key 不存在时的取值。 */
    fun reset(settings: Settings): Settings = settings.set(property.get(MISSING_KEY_DEFAULTS))

    /** 编码结果为 null 时删除 key。 */
    fun write(preferences: MutablePreferences, settings: Settings) {
        val encoded = encode(property.get(settings))
        if (encoded != null) preferences[key] = encoded else preferences.remove(key)
    }
}

/** 原样存取的基本类型。 */
private fun <T : Any> plain(
    key: Preferences.Key<T>,
    property: KProperty1<Settings, T>,
    set: Settings.(T) -> Settings,
) = SettingsField(key, property, set, encode = { it }, decode = { it })

/** 存成 JSON 字符串。 */
private inline fun <reified T> json(
    key: Preferences.Key<String>,
    property: KProperty1<Settings, T>,
    noinline set: Settings.(T) -> Settings,
) = SettingsField(
    key,
    property,
    set,
    encode = { JsonInstant.encodeToString(it) },
    decode = { JsonInstant.decodeFromString<T>(it) },
)

/**
 * 存成 JSON 字符串，解不出来时退回 [AppearanceSetting.DEFAULT]。
 *
 * 外观是手改概率最高的一段 JSON（旧版本写的枚举名、被截断的备份、同步来的半截文件），
 * 而 [toSettings] 是整份 fold：一个字段抛异常，读盘就退回全默认设置。这里只丢外观。
 *
 * 编码和读取都走 [AppearanceJson]：它有 `coerceInputValues`，认不出的枚举值只落到那个字段
 * 自己的默认值，不再连累邻居字段；两边用同一个实例，写出来的和读回来的才是同一套规则。
 */
private fun tolerantAppearance(
    key: Preferences.Key<String>,
    property: KProperty1<Settings, AppearanceSetting>,
    set: Settings.(AppearanceSetting) -> Settings,
) = SettingsField(
    key,
    property,
    set,
    encode = { AppearanceJson.encodeToString(it) },
    decode = { raw ->
        runCatching { AppearanceJson.decodeFromString<AppearanceSetting>(raw) }
            .getOrElse { error ->
                Log.w(TAG, "Failed to decode appearance, using defaults", error)
                AppearanceSetting.DEFAULT
            }
    },
)

private fun uuid(
    key: Preferences.Key<String>,
    property: KProperty1<Settings, Uuid>,
    set: Settings.(Uuid) -> Settings,
) = SettingsField(key, property, set, encode = { it.toString() }, decode = { Uuid.parse(it) })

/**
 * Per-entry tolerant decode for the persisted `providers` list.
 *
 * Why this exists: the providers list is stored in DataStore as a single JSON array of
 * polymorphic [ProviderSetting] entries. A single-shot `decodeFromString<List<ProviderSetting>>`
 * throws on the entire list as soon as one element has an unknown polymorphic discriminator.
 *
 * Concrete trigger that motivated this: the never-shipped Phase-22A scaffolding seeded a
 * `"type":"local_llamacpp"` entry into DEFAULT_PROVIDERS for early test installs. Deleting
 * the `LlamaCppLocal` subclass would otherwise make decode-of-list throw on those entries
 * → the user loses ALL their saved providers (API keys, custom models, the lot).
 *
 * Per-entry decode lets surviving entries land while the unknown one is logged and skipped.
 * Keep this even though `local_llamacpp` now ships: it's good hygiene for any future
 * polymorphic schema change (renamed types, removed types, etc).
 */
internal fun decodeProvidersTolerant(raw: String): List<ProviderSetting> {
    if (raw.isBlank()) return emptyList()
    val array = runCatching {
        JsonInstant.parseToJsonElement(raw) as? JsonArray
    }.getOrNull() ?: return emptyList()
    return array.mapNotNull { element ->
        try {
            JsonInstant.decodeFromJsonElement<ProviderSetting>(element)
        } catch (e: SerializationException) {
            Log.w(TAG, "Skipping unrecognised provider entry during decode: ${e.message}")
            null
        }
    }
}

/** 已删除的内置提供商 ID 集合：存成 UUID 字符串的 JSON 数组，认不出的条目丢掉。 */
private fun deletedProviderIds(
    key: Preferences.Key<String>,
    property: KProperty1<Settings, Set<Uuid>>,
    set: Settings.(Set<Uuid>) -> Settings,
) = SettingsField(
    key, property, set,
    encode = { ids -> JsonInstant.encodeToString(ids.map { it.toString() }.toSet()) },
    decode = { raw ->
        runCatching {
            JsonInstant.decodeFromString<Set<String>>(raw)
                .mapNotNull { runCatching { Uuid.parse(it) }.getOrNull() }
                .toSet()
        }.getOrElse {
            Log.w(TAG, "Failed to decode deletedBuiltInProviderIds, using default", it)
            emptySet()
        }
    },
)

/** 存枚举名，认不出的值按 AUTO 处理。 */
private fun reasoningLevel(
    key: Preferences.Key<String>,
    property: KProperty1<Settings, ReasoningLevel>,
    set: Settings.(ReasoningLevel) -> Settings,
) = SettingsField(
    key,
    property,
    set,
    encode = { it.name },
    decode = { name -> ReasoningLevel.entries.find { it.name == name } ?: ReasoningLevel.AUTO },
)

internal val SETTINGS_FIELDS: List<SettingsField<*, *>> = with(SettingsStore) {
    listOf(
        // UI设置
        plain(DYNAMIC_COLOR, Settings::dynamicColor) { copy(dynamicColor = it) },
        plain(THEME_ID, Settings::themeId) { copy(themeId = it) },
        json(CUSTOM_THEMES, Settings::customThemes) { copy(customThemes = it) },
        tolerantAppearance(APPEARANCE_SETTING, Settings::appearance) {
            copy(appearance = it)
        },
        json(DISPLAY_SETTING, Settings::displaySetting) { copy(displaySetting = it) },
        json(NETWORK_SETTING, Settings::networkSetting) { copy(networkSetting = it) },
        plain(DEVELOPER_MODE, Settings::developerMode) { copy(developerMode = it) },

        // 模型选择
        json(FAVORITE_MODELS, Settings::favoriteModels) { copy(favoriteModels = it) },
        uuid(SELECT_MODEL, Settings::chatModelId) { copy(chatModelId = it) },
        plain(PREFER_AUTO_CHAT_MODEL, Settings::preferAutoChatModel) { copy(preferAutoChatModel = it) },
        uuid(FAST_MODEL, Settings::fastModelId) { copy(fastModelId = it) },
        reasoningLevel(FAST_MODEL_REASONING_LEVEL, Settings::fastModelReasoningLevel) {
            copy(fastModelReasoningLevel = it)
        },
        SettingsField(
            MEMORY_MODEL,
            Settings::memoryModelId,
            { copy(memoryModelId = it) },
            // 没设置时不存这个 key
            encode = { it?.toString() },
            decode = { Uuid.parse(it) },
        ),
        reasoningLevel(MEMORY_MODEL_REASONING_LEVEL, Settings::memoryModelReasoningLevel) {
            copy(memoryModelReasoningLevel = it)
        },
        uuid(TRANSLATE_MODEL, Settings::translateModeId) { copy(translateModeId = it) },
        plain(ENABLE_SUGGESTION, Settings::enableSuggestion) { copy(enableSuggestion = it) },
        uuid(IMAGE_GENERATION_MODEL, Settings::imageGenerationModelId) { copy(imageGenerationModelId = it) },
        plain(ENABLE_AUTO_TITLE, Settings::enableAutoTitle) { copy(enableAutoTitle = it) },
        plain(TITLE_PROMPT, Settings::titlePrompt) { copy(titlePrompt = it) },
        plain(TRANSLATION_PROMPT, Settings::translatePrompt) { copy(translatePrompt = it) },
        plain(TRANSLATE_THINKING_BUDGET, Settings::translateThinkingBudget) { copy(translateThinkingBudget = it) },
        plain(TRANSLATE_TARGET_LANGUAGE, Settings::translateTargetLanguage) { copy(translateTargetLanguage = it) },
        plain(SUGGESTION_PROMPT, Settings::suggestionPrompt) { copy(suggestionPrompt = it) },
        uuid(OCR_MODEL, Settings::ocrModelId) { copy(ocrModelId = it) },
        plain(OCR_PROMPT, Settings::ocrPrompt) { copy(ocrPrompt = it) },

        // 自动压缩（3.3.4 起：按上下文窗口百分比，回复结束后触发）
        plain(ENABLE_AUTO_COMPRESS, Settings::enableAutoCompress) { copy(enableAutoCompress = it) },
        plain(AUTO_COMPRESS_THRESHOLD, Settings::autoCompressThreshold) { copy(autoCompressThreshold = it) },

        // 上下文压缩
        uuid(COMPRESS_MODEL, Settings::compressModelId) { copy(compressModelId = it) },
        plain(COMPRESS_PROMPT, Settings::compressPrompt) { copy(compressPrompt = it) },
        plain(ENABLE_AUTO_COMPACTION, Settings::enableAutoCompaction) { copy(enableAutoCompaction = it) },
        SettingsField(
            AUTO_COMPACTION_THRESHOLD_MODE, Settings::autoCompactionThresholdMode,
            { copy(autoCompactionThresholdMode = it) },
            encode = { it.name },
            // 认不出的值按百分比处理
            decode = { name ->
                AutoCompactionThresholdMode.entries.find { it.name == name }
                    ?: AutoCompactionThresholdMode.PERCENT
            },
        ),
        plain(AUTO_COMPACTION_THRESHOLD_PERCENT, Settings::autoCompactionThresholdPercent) {
            copy(autoCompactionThresholdPercent = it)
        },
        plain(AUTO_COMPACTION_THRESHOLD_TOKENS_K, Settings::autoCompactionThresholdTokensK) {
            copy(autoCompactionThresholdTokensK = it)
        },
        plain(AUTO_COMPACTION_KEEP_RECENT_TOOL_CALLS, Settings::autoCompactionKeepRecentToolCalls) {
            copy(autoCompactionKeepRecentToolCalls = it)
        },
        SettingsField(
            CONTEXT_COMPACTION_TARGET_TOKENS_K, Settings::contextCompactionTargetTokensK,
            { copy(contextCompactionTargetTokensK = it) },
            // 没填过时不存这个 key，运行时按上下文百分比取默认值
            encode = { it },
            decode = { it },
        ),
        plain(RESPONSE_STREAM_MAX_RETRIES, Settings::responseStreamMaxRetries) {
            copy(responseStreamMaxRetries = it)
        },

        // 提供商
        SettingsField(
            PROVIDERS, Settings::providers, { copy(providers = it) },
            encode = { JsonInstant.encodeToString(it) },
            // 单个条目认不出时只跳过它，不能连累整份提供商列表
            decode = { decodeProvidersTolerant(it) },
        ),
        deletedProviderIds(
            DELETED_BUILTIN_PROVIDER_IDS, Settings::deletedBuiltInProviderIds,
        ) { copy(deletedBuiltInProviderIds = it) },

        // 助手
        uuid(SELECT_ASSISTANT, Settings::assistantId) { copy(assistantId = it) },
        json(ASSISTANTS, Settings::assistants) { copy(assistants = it) },
        json(ASSISTANT_TAGS, Settings::assistantTags) { copy(assistantTags = it) },
        json(AUTO_ENABLED_DEFAULT_SKILLS, Settings::autoEnabledDefaultSkills) {
            copy(autoEnabledDefaultSkills = it)
        },
        json(DELETED_BUNDLED_SKILLS, Settings::deletedBundledSkills) { copy(deletedBundledSkills = it) },

        // 搜索
        json(SEARCH_SERVICES, Settings::searchServices) { copy(searchServices = it) },
        json(SEARCH_COMMON, Settings::searchCommonOptions) { copy(searchCommonOptions = it) },
        plain(SEARCH_SELECTED, Settings::searchServiceSelected) { copy(searchServiceSelected = it) },
        plain(ENABLE_WEB_FETCH_TOOLS, Settings::enableWebFetchTools) { copy(enableWebFetchTools = it) },

        // MCP
        json(MCP_SERVERS, Settings::mcpServers) { copy(mcpServers = it) },

        // 子代理
        json(SUB_AGENTS, Settings::subAgents) { copy(subAgents = it) },

        // WebDAV
        json(WEBDAV_CONFIG, Settings::webDavConfig) { copy(webDavConfig = it) },

        // S3
        json(S3_CONFIG, Settings::s3Config) { copy(s3Config = it) },
        json(UPLOAD_S3_CONFIG, Settings::uploadS3Config) { copy(uploadS3Config = it) },

        // 媒体生成
        json(MEDIA_GENERATION_PROVIDERS, Settings::mediaGenerationProviders) { copy(mediaGenerationProviders = it) },

        // TTS
        json(TTS_PROVIDERS, Settings::ttsProviders) { copy(ttsProviders = it) },
        uuid(SELECTED_TTS_PROVIDER, Settings::selectedTTSProviderId) { copy(selectedTTSProviderId = it) },
        plain(DEFAULT_TTS_PLAYBACK_SPEED, Settings::defaultTTSPlaybackSpeed) { copy(defaultTTSPlaybackSpeed = it) },

        // ASR
        json(ASR_PROVIDERS, Settings::asrProviders) { copy(asrProviders = it) },
        SettingsField(
            SELECTED_ASR_PROVIDER,
            Settings::selectedASRProviderId,
            { copy(selectedASRProviderId = it) },
            // 没选时不存这个 key
            encode = { it?.toString() },
            decode = { Uuid.parse(it) },
        ),

        // Web Server
        plain(WEB_SERVER_ENABLED, Settings::webServerEnabled) { copy(webServerEnabled = it) },
        plain(WEB_SERVER_PORT, Settings::webServerPort) { copy(webServerPort = it) },
        plain(WEB_SERVER_JWT_ENABLED, Settings::webServerJwtEnabled) { copy(webServerJwtEnabled = it) },
        plain(WEB_SERVER_ACCESS_PASSWORD, Settings::webServerAccessPassword) { copy(webServerAccessPassword = it) },
        plain(WEB_SERVER_LOCALHOST_ONLY, Settings::webServerLocalhostOnly) { copy(webServerLocalhostOnly = it) },

        // AI logging
        SettingsField(
            AI_LOG_LEVEL, Settings::aiLogLevel, { copy(aiLogLevel = it) },
            encode = { it.preferenceName },
            decode = { AiLogLevel.fromPreference(it) },
        ),

        // 提示词注入
        json(MODE_INJECTIONS, Settings::modeInjections) { copy(modeInjections = it) },
        json(LOREBOOKS, Settings::lorebooks) { copy(lorebooks = it) },
        json(QUICK_MESSAGES, Settings::quickMessages) { copy(quickMessages = it) },

        // 备份提醒
        json(BACKUP_REMINDER_CONFIG, Settings::backupReminderConfig) { copy(backupReminderConfig = it) },

        // 赞助提醒
        plain(SPONSOR_ALERT_DISMISSED_AT, Settings::sponsorAlertDismissedAt) { copy(sponsorAlertDismissedAt = it) },
    )
}

/**
 * key 不存在时各字段的取值。
 *
 * 和 [Settings] 构造函数的默认值只有一处不同，沿用的是一直以来的读取行为：没选过的模型指向内置的自动模型。
 */
private val MISSING_KEY_DEFAULTS = Settings(
    chatModelId = DEFAULT_AUTO_MODEL_ID,
    fastModelId = DEFAULT_AUTO_MODEL_ID,
    translateModeId = DEFAULT_AUTO_MODEL_ID,
)

/** 解码出的是盘上的原始值，还没有经过 [normalized]。 */
internal fun Preferences.toSettings(): Settings =
    SETTINGS_FIELDS.fold(MISSING_KEY_DEFAULTS) { settings, field -> field.read(this, settings) }

/**
 * 把 [settings] 写进 Preferences。
 *
 * 给了 [persisted]（盘上现有的那一份）时只写和它不同的字段：整份设置的 JSON 编码很重，没变的字段不用重新编码。
 */
internal fun MutablePreferences.putSettings(settings: Settings, persisted: Settings? = null) {
    SETTINGS_FIELDS.forEach { field ->
        if (persisted == null || field.changed(persisted, settings)) {
            field.write(this, settings)
        }
    }
}
