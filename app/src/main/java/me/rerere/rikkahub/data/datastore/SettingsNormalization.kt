package me.rerere.rikkahub.data.datastore

import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.data.gemini.DENIED_MODEL_IDS

/** 读盘后和每次修改后都要过一遍，保证内存里的设置始终是规整的。 */
internal fun Settings.normalized(): Settings =
    withBuiltInDefaults().preferUserChatModel().withoutInvalidReferences().withValuesInRange()

/**
 * 内置 Auto 只是免费兜底。用户自己启用提供商并加了模型之后，默认聊天模型从 Auto（或一个
 * 已经失效的旧 id）挪到第一个自有聊天模型——加完模型直接在聊天里就是它，不用再回设置页
 * 手动挑一遍。什么都没配时原样保留 Auto。
 */
private fun Settings.preferUserChatModel(): Settings {
    //玩家 сам выбрал бесплатный Auto — не трогаем
    if (preferAutoChatModel) return this
    val current = findModelById(chatModelId)
    if (current != null && current.id != DEFAULT_AUTO_MODEL_ID) return this
    val model = firstEnabledUserChatModel() ?: return this
    return copy(chatModelId = model.id)
}

/**
 * `models` transform for the [ProviderSetting.GeminiOAuth] branch below: de-duplicate by id, then
 * drop any entry whose modelId is in [DENIED_MODEL_IDS].
 *
 * The fetch-side filter in the Gemini provider only stops `gemini-3.1-pro-high` being re-added; a
 * copy already persisted before that filter existed survives the model merge untouched. This runs
 * on every settings load, so it evicts the stale entry read-side, without a migration or
 * rewriting the persisted JSON.
 */
private fun dropDeniedGeminiOAuthModels(models: List<Model>): List<Model> =
    models.distinctBy { model -> model.id }.filterNot { model -> model.modelId in DENIED_MODEL_IDS }

// 补齐缺失的内置提供商/助手/TTS，内置提供商和推荐提供商的描述信息始终以代码里的为准
internal fun Settings.withBuiltInDefaults(): Settings {
    val deletedDefaultIds = deletedBuiltInProviderIds
    var providers = this.providers.ifEmpty {
        DEFAULT_PROVIDERS.filter { provider -> provider.id !in deletedDefaultIds }
    }.toMutableList()
    // For existing installs that pre-date the on-device AICore provider being promoted to
    // first-place, hoist it to the top so the user does not have to scroll past every legacy
    // aggregator to find it.
    val aicoreIndex = providers.indexOfFirst { it is ProviderSetting.AICore }
    if (aicoreIndex > 0) {
        val aicoreRow = providers.removeAt(aicoreIndex)
        providers.add(0, aicoreRow)
    }
    DEFAULT_PROVIDERS.forEach { defaultProvider ->
        // 用户长按删掉的内置提供商不再补回来，删除才算数
        if (defaultProvider.id in deletedDefaultIds) return@forEach
        if (providers.none { it.id == defaultProvider.id }) {
            // On-device built-in providers (AICore, LiteRT, llama.cpp) are pinned to the top of
            // the list in the order they appear in DEFAULT_PROVIDERS. Remote provider defaults
            // continue to append at the end so existing users see no reordering of their
            // configured remote providers.
            when (defaultProvider) {
                is ProviderSetting.AICore -> providers.add(0, defaultProvider.copyProvider())
                is ProviderSetting.LiteRtLocal -> {
                    // Insert right after AICore, or at 0 if AICore is absent.
                    // indexOfFirst returns -1 when absent; -1 + 1 = 0, so insert at 0.
                    val insertAt = providers.indexOfFirst { it is ProviderSetting.AICore } + 1
                    providers.add(insertAt, defaultProvider.copyProvider())
                }
                is ProviderSetting.LlamaCppLocal -> {
                    // Insert right after LiteRtLocal, so it groups with the other on-device
                    // provider instead of appending after every remote provider below. Falls
                    // back to right after AICore, or 0, if LiteRtLocal is absent.
                    val insertAt = providers.indexOfFirst { it is ProviderSetting.LiteRtLocal }
                        .let { if (it >= 0) it + 1 else providers.indexOfFirst { p -> p is ProviderSetting.AICore } + 1 }
                    providers.add(insertAt, defaultProvider.copyProvider())
                }
                else -> providers.add(defaultProvider.copyProvider())
            }
        }
    }
    providers = providers.map { provider ->
        val defaultProvider = DEFAULT_PROVIDERS.find { it.id == provider.id }
        val recommendedProvider = RECOMMENDED_PROVIDERS.find { it.id == provider.id }
        when {
            defaultProvider != null -> provider.copyProvider(
                builtIn = defaultProvider.builtIn,
                description = defaultProvider.description,
                shortDescription = defaultProvider.shortDescription,
            )

            // 描述不落盘，从推荐列表添加的提供商读盘后按 id 补回
            recommendedProvider != null -> provider.copyProvider(
                description = recommendedProvider.description,
                shortDescription = recommendedProvider.shortDescription,
            )

            else -> provider
        }
    }.toMutableList()
    // 内置助手可以删除，只在一个都不剩时补回，不按 id 逐个补齐（上游 3.3.4 起）
    var assistants = this.assistants.ifEmpty { DEFAULT_ASSISTANTS }
    // One-shot upgrade for existing installs that pre-date the agent-core auto-load:
    // if a default-IDed assistant has an empty enabledSkills, treat it as fresh and
    // pin agent-core. Users who deliberately added other skills are untouched.
    assistants = assistants.map { assistant ->
        val isDefault = DEFAULT_ASSISTANTS.any { it.id == assistant.id }
        if (isDefault && assistant.enabledSkills.isEmpty()) {
            assistant.copy(enabledSkills = setOf("agent-core"))
        } else assistant
    }.toMutableList()
    // One-shot additive enable for newly-bundled default-on skills. Each name is added
    // to every default assistant exactly once, tracked in autoEnabledDefaultSkills, so a
    // user who later disables one is not re-opted-in on the next launch. A brand-new
    // skill cannot have been deliberately disabled before it shipped, so the first add is
    // always safe.
    val skillsToSeed = DEFAULT_AUTO_ENABLED_SKILLS - autoEnabledDefaultSkills
    if (skillsToSeed.isNotEmpty()) {
        assistants = assistants.map { assistant ->
            if (DEFAULT_ASSISTANTS.any { default -> default.id == assistant.id }) {
                assistant.copy(enabledSkills = assistant.enabledSkills + skillsToSeed)
            } else assistant
        }.toMutableList()
    }
    val autoEnabledSkills = autoEnabledDefaultSkills + DEFAULT_AUTO_ENABLED_SKILLS
    val ttsProviders = this.ttsProviders.ifEmpty { DEFAULT_TTS_PROVIDERS }.toMutableList()
    DEFAULT_TTS_PROVIDERS.forEach { defaultTTSProvider ->
        if (ttsProviders.none { provider -> provider.id == defaultTTSProvider.id }) {
            ttsProviders.add(defaultTTSProvider.copyProvider())
        }
    }
    return copy(
        providers = providers,
        assistants = assistants,
        autoEnabledDefaultSkills = autoEnabledSkills,
        ttsProviders = ttsProviders,
    )
}

// 去重并清理无效引用
internal fun Settings.withoutInvalidReferences(): Settings {
    val settings = this
    val validMcpServerIds = settings.mcpServers.map { it.id }.toSet()
    val validModeInjectionIds = settings.modeInjections.map { it.id }.toSet()
    val validLorebookIds = settings.lorebooks.map { it.id }.toSet()
    val validQuickMessageIds = settings.quickMessages.map { it.id }.toSet()
    val validModelIds by lazy { settings.providers.flatMap { it.models }.mapTo(HashSet()) { it.id } }
    val asrProviders = settings.asrProviders.distinctBy { it.id }
    return settings.copy(
        // 选中的助手被删除后改选第一个，避免直接读 assistantId 的地方拿到失效的 ID
        assistantId = settings.assistantId
            .takeIf { id -> settings.assistants.any { it.id == id } }
            ?: settings.assistants.firstOrNull()?.id
            ?: settings.assistantId,
        providers = settings.providers.distinctBy { it.id }.map { provider ->
            // Апстрим 3.1.2 свернул ветку `when` из двенадцати провайдеров в полиморфный
            // copyProvider(); форковый фильтр GeminiOAuth остаётся сверху, потому что
            // DENIED_MODEL_IDS — форковое дело.
            provider.copyProvider(
                models = if (provider is ProviderSetting.GeminiOAuth) {
                    dropDeniedGeminiOAuthModels(provider.models)
                } else {
                    provider.models.distinctBy { model -> model.id }
                }
            )
        },
        assistants = settings.assistants.distinctBy { it.id }.map { assistant ->
            assistant.copy(
                // 过滤掉不存在的 MCP 服务器 ID
                mcpServers = assistant.mcpServers.filter { serverId ->
                    serverId in validMcpServerIds
                }.toSet(),
                // 过滤掉不存在的模式注入 ID
                modeInjectionIds = assistant.modeInjectionIds.filter { id ->
                    id in validModeInjectionIds
                }.toSet(),
                // 过滤掉不存在的 Lorebook ID
                lorebookIds = assistant.lorebookIds.filter { id ->
                    id in validLorebookIds
                }.toSet(),
                // 过滤掉不存在的快捷消息 ID
                quickMessageIds = assistant.quickMessageIds.filter { id ->
                    id in validQuickMessageIds
                }.toSet()
            )
        },
        ttsProviders = settings.ttsProviders.distinctBy { it.id },
        asrProviders = asrProviders,
        selectedASRProviderId = settings.selectedASRProviderId
            ?.takeIf { id -> asrProviders.any { provider -> provider.id == id } }
            ?: asrProviders.firstOrNull()?.id,
        favoriteModels = settings.favoriteModels.filter { it in validModelIds }.distinct(),
        modeInjections = settings.modeInjections.distinctBy { it.id },
        lorebooks = settings.lorebooks.distinctBy { it.id },
        quickMessages = settings.quickMessages.distinctBy { it.id },
    )
}

// 把取值收回合法范围，比如删掉搜索服务后选中的下标可能越界
private fun Settings.withValuesInRange(): Settings = copy(
    searchServiceSelected = searchServiceSelected.coerceIn(0, (searchServices.size - 1).coerceAtLeast(0)),
    defaultTTSPlaybackSpeed = defaultTTSPlaybackSpeed.coerceIn(0.5f, 2.0f),
    // 输入框设置里的长文本阈值：太小的值等于把所有输入都落成文件，上限防止一次粘贴就写盘几百 KB
    displaySetting = displaySetting.copy(
        pasteLongTextThreshold = displaySetting.pasteLongTextThreshold.coerceIn(100, 10_000),
    ),
    // 自动压缩的阈值和重试次数
    autoCompactionThresholdPercent = autoCompactionThresholdPercent.coerceIn(5, 95),
    autoCompactionThresholdTokensK = autoCompactionThresholdTokensK.coerceIn(1, Int.MAX_VALUE / 1_000),
    autoCompactionKeepRecentToolCalls = autoCompactionKeepRecentToolCalls.coerceIn(0, 1_000),
    contextCompactionTargetTokensK = contextCompactionTargetTokensK?.coerceIn(1, Int.MAX_VALUE / 1_000),
    responseStreamMaxRetries = responseStreamMaxRetries.coerceIn(0, 10),
    autoCompressThreshold = autoCompressThreshold.coerceIn(AUTO_COMPRESS_THRESHOLD_RANGE),
    // 外观的几个倍率/等级：滑块给的是连续值，盘上的值也要能兜住手改过的 JSON
    appearance = appearance.normalized(),
)

/** 自动压缩触发比例的可选范围，设置页的滑块也用它 */
val AUTO_COMPRESS_THRESHOLD_RANGE = 0.5f..0.95f
