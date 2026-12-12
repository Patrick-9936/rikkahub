package me.rerere.rikkahub.data.datastore.migration

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.utils.jsonPrimitiveOrNull

/**
 * V4 同时做两件事：
 *
 * - 移除助手的 `allowConversationPromptInjection` 开关（上游 3.0.0 的语义变化）；
 * - 为自动压缩和流式重试这些后来才加上的设置写入默认值（本仓库的 fork 特性）。
 *
 * 两边的 key 互不重叠，所以并进同一个版本，版本号链条保持 V1..V5 连续。
 * 压缩摘要的目标 token 数故意不写：没填过就是要留空，让运行时按当前模型上下文的百分比取默认值，
 * 而不是把和模型相关的值固定进 DataStore。
 */
class PreferenceStoreV4Migration : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean {
        val version = currentData[SettingsStore.VERSION]
        // 已经从 V4 及以后走过一遍的不再处理；只有盘上还留着旧开关时补跑一次，
        // 否则装了 fork 版 V5（VERSION 已经是 5）的安装会漏掉上面那条清理
        if (version != null && version >= 4) {
            return currentData[SettingsStore.ASSISTANTS]?.contains(FLAG) == true
        }
        return true
    }

    override suspend fun migrate(currentData: Preferences): Preferences {
        val prefs = currentData.toMutablePreferences()

        prefs[SettingsStore.ASSISTANTS]?.let { json ->
            prefs[SettingsStore.ASSISTANTS] = migrateAssistantsConversationInjections(json)
        }

        if (prefs[SettingsStore.ENABLE_AUTO_COMPACTION] == null) {
            prefs[SettingsStore.ENABLE_AUTO_COMPACTION] = false
        }
        if (prefs[SettingsStore.AUTO_COMPACTION_THRESHOLD_MODE] == null) {
            prefs[SettingsStore.AUTO_COMPACTION_THRESHOLD_MODE] = "PERCENT"
        }
        if (prefs[SettingsStore.AUTO_COMPACTION_THRESHOLD_PERCENT] == null) {
            prefs[SettingsStore.AUTO_COMPACTION_THRESHOLD_PERCENT] = 80
        }
        if (prefs[SettingsStore.AUTO_COMPACTION_THRESHOLD_TOKENS_K] == null) {
            prefs[SettingsStore.AUTO_COMPACTION_THRESHOLD_TOKENS_K] = 8
        }
        if (prefs[SettingsStore.AUTO_COMPACTION_KEEP_RECENT_TOOL_CALLS] == null) {
            prefs[SettingsStore.AUTO_COMPACTION_KEEP_RECENT_TOOL_CALLS] = 5
        }
        if (prefs[SettingsStore.RESPONSE_STREAM_MAX_RETRIES] == null) {
            prefs[SettingsStore.RESPONSE_STREAM_MAX_RETRIES] = 5
        }

        // 补跑时版本号只升不降，免得把 VERSION 从 5 写回 4 再让 V5 重跑一遍
        prefs[SettingsStore.VERSION] = maxOf(prefs[SettingsStore.VERSION] ?: 0, 4)
        return prefs.toPreferences()
    }

    override suspend fun cleanUp() {}
}

/**
 * 移除助手的 allowConversationPromptInjection 开关。
 *
 * 开关开启时助手自身的注入绑定不生效，新会话从空集合开始；现在新会话一律继承助手的绑定，
 * 所以把这类助手的绑定清空，避免原本不生效的注入突然出现在新会话里。
 */
internal fun migrateAssistantsConversationInjections(assistantsJson: String): String {
    return runCatching {
        val root = JsonInstant.parseToJsonElement(assistantsJson) as? JsonArray
            ?: return@runCatching assistantsJson

        val migratedAssistants = JsonArray(
            root.map { assistant ->
                val assistantObj = assistant as? JsonObject
                    ?: return@map assistant
                if (FLAG !in assistantObj) return@map assistant

                val allowed = assistantObj[FLAG]?.jsonPrimitiveOrNull?.booleanOrNull == true
                JsonObject(
                    assistantObj.toMutableMap().apply {
                        remove(FLAG)
                        if (allowed) {
                            put("modeInjectionIds", JsonArray(emptyList()))
                            put("lorebookIds", JsonArray(emptyList()))
                        }
                    }
                )
            }
        )

        JsonInstant.encodeToString(migratedAssistants)
    }.getOrDefault(assistantsJson)
}

private const val FLAG = "allowConversationPromptInjection"
