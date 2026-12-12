package me.rerere.rikkahub.data.ai.agent

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.limits.ToolRuntimeLimits
import me.rerere.rikkahub.data.ai.tools.HardlineCommandGuard
import me.rerere.rikkahub.data.ai.tools.TOOLS_WITHOUT_OUTPUT_TRUNCATION
import me.rerere.rikkahub.data.files.FileFolders
import java.io.File
import kotlin.uuid.Uuid

/**
 * Форковые стражи тулов, вынесенные из прежнего `GenerationLoop` в чистые декораторы над
 * upstream-овским `runAgent`: аппрув-политика, hardline, loop-guard, wall-clock на тул и
 * обрезка вывода.
 *
 * Всё, что здесь живёт, вызывается из адаптера (`GenerationLoop`) и не зависит от
 * `ChatService`. Контекст Android нужен только для каталога `/tool_outputs` — он приходит
 * как [ToolGuardContext.filesDir], поэтому стражи тестируются на JVM.
 */

/**
 * Если модель зовёт один и тот же тул с одинаковыми аргументами столько раз за ход,
 * следующий вызов не исполняется и получает `loop_detected`. Порог включает прежние
 * вызовы: при 3 первый, второй и третий проходят, четвёртый блокируется.
 */
internal const val LOOP_GUARD_REPEAT_THRESHOLD = 3

/**
 * Сколько раз loop-guard может сработать за ход, прежде чем ход принудительно закончится.
 * Одна блокировка — модель запуталась, шесть — она уже не вернётся, каждый шаг стоит токенов.
 */
internal const val MAX_LOOP_GUARD_TRIPS_PER_TURN = 6

private const val MAX_TOOL_OUTPUT_CHARS = 32 * 1024
private const val TOOL_OUTPUT_PREVIEW_CHARS = 4 * 1024

/**
 * Тул-читалки реального времени: повторный вызов с теми же аргументами после TTL — это
 * обновление показаний, а не цикл.
 */
internal val FRESHNESS_TTL_MS_BY_TOOL: Map<String, Long> = mapOf(
    "get_battery_status" to 30_000L,
    "get_audio_info" to 30_000L,
    "get_telephony_info" to 30_000L,
    "get_wifi_info" to 30_000L,
    "get_storage_info" to 60_000L,
    "get_brightness" to 10_000L,
    "get_volume" to 10_000L,
    "get_location" to 30_000L,
    "get_time_info" to 5_000L,
    "read_sensor" to 5_000L,
    "take_screenshot" to 5_000L,
    "read_window_tree" to 5_000L,
    "list_active_notifications" to 5_000L,
    "list_jobs" to 60_000L,
)

/**
 * Наблюдатели, которые не меняют состояние: повторный одинаковый вызов после реального
 * действия — прогресс в цикле act-observe, а не цикл. Действие сбрасывает их счётчик.
 */
internal val READ_ONLY_OBSERVATION_TOOLS: Set<String> = FRESHNESS_TTL_MS_BY_TOOL.keys + "find_node"

/** Один уже исполненный вызов тула в текущем ходе, в хронологическом порядке. */
internal data class PriorToolCall(
    val toolName: String,
    val signature: String,
    val epochMs: Long,
)

internal data class LoopGuardDecision(
    val block: Boolean,
    val priorOccurrences: Int,
)

/** Чистое решение loop-guard: правила TTL и act-observe, без Android и без состояния. */
internal object LoopGuard {
    fun evaluate(
        priorCalls: List<PriorToolCall>,
        toolName: String,
        signature: String,
        nowMs: Long,
        threshold: Int = LOOP_GUARD_REPEAT_THRESHOLD,
        readOnlyTools: Set<String> = READ_ONLY_OBSERVATION_TOOLS,
        freshnessTtlMs: Map<String, Long> = FRESHNESS_TTL_MS_BY_TOOL,
    ): LoopGuardDecision {
        // Для наблюдателей считаются только повторы после последнего ДЕЙСТВИЯ: действие над
        // миром — прогресс, поэтому одинаковые наблюдения до него устарели. Действующие тулы
        // считают все одинаковые вызовы за ход (третья отправка того же сообщения — цикл).
        val relevant = if (toolName in readOnlyTools) {
            val lastActionIdx = priorCalls.indexOfLast { it.toolName !in readOnlyTools }
            if (lastActionIdx >= 0) priorCalls.subList(lastActionIdx + 1, priorCalls.size)
            else priorCalls
        } else {
            priorCalls
        }
        val matching = relevant.filter { it.signature == signature }
        val priorOccurrences = matching.size
        if (priorOccurrences < threshold) return LoopGuardDecision(false, priorOccurrences)
        // Обновление по TTL — не цикл: модель просит свежие показания, а не повторяет мёртвый вызов.
        val ttl = freshnessTtlMs[toolName]
        if (ttl != null && nowMs - matching.maxOf { it.epochMs } >= ttl) {
            return LoopGuardDecision(false, priorOccurrences)
        }
        return LoopGuardDecision(true, priorOccurrences)
    }
}

/**
 * Состояние стражей на один ход: ledger уже исполненных вызовов (для loop-guard и его TTL),
 * счётчик срабатываний и начало хода для wall-clock.
 *
 * Ledger живёт в пределах одного `generateText`, но засевается историей текущего хода,
 * поэтому resume после аппрува не обнуляет счётчики: `AgentRequest` приходит с теми мессагами,
 * что уже лежат в беседе.
 */
class ToolGuardState(
    private val json: Json,
    val turnStartMs: Long,
    private val turnClock: () -> Long = { System.currentTimeMillis() },
    private val wallClock: () -> Long = { System.currentTimeMillis() },
    val trace: (String) -> Unit = {},
) {
    private val priorCalls = mutableListOf<PriorToolCall>()

    var loopGuardTrips: Int = 0
        private set

    fun elapsedMs(): Long = turnClock() - turnStartMs

    /** Остаток бюджета хода; читается на каждый тул, поэтому правка настройки видна сразу. */
    fun remainingBudgetMs(): Long = ToolRuntimeLimits.turnBudgetMs - elapsedMs()

    /** Считает всё, что уже исполнено в текущем ходе (после последнего сообщения пользователя). */
    fun seedFromHistory(messages: List<UIMessage>) {
        val turnStart = messages.indexOfLast { it.role == MessageRole.USER }
        val turnSlice = messages.subList((turnStart + 1).coerceAtLeast(0), messages.size)
        turnSlice.forEach { msg ->
            val epochMs = (msg.finishedAt ?: msg.createdAt)
                .toInstant(TimeZone.currentSystemDefault())
                .toEpochMilliseconds()
            msg.parts.filterIsInstance<UIMessagePart.Tool>()
                .filter { it.isExecuted }
                .forEach { tool ->
                    priorCalls += PriorToolCall(
                        toolName = tool.toolName,
                        // Тот же разбор, что делает AgentLoop перед вызовом: подпись в ledger
                        // должна совпасть с той, что посчитает декоратор.
                        signature = signatureOf(tool.toolName, parseArgs(tool.input)),
                        epochMs = epochMs,
                    )
                }
        }
    }

    private fun parseArgs(input: String): JsonElement =
        runCatching { json.parseToJsonElement(input.ifBlank { "{}" }) }
            .getOrElse { JsonObject(emptyMap()) }

    internal fun evaluate(toolName: String, args: JsonElement): LoopGuardDecision {
        val signature = signatureOf(toolName, args)
        val decision = LoopGuard.evaluate(priorCalls, toolName, signature, wallClock())
        // Заблокированный вызов тоже попадает в ledger: в форке он «исполнялся» (с конвертом
        // ошибки) и на следующем шаге считался таким же повтором.
        priorCalls += PriorToolCall(toolName, signature, wallClock())
        if (decision.block) {
            loopGuardTrips++
            trace(
                "loop-guard tripped on $signature " +
                    "(${decision.priorOccurrences + 1} repeat, trip #$loopGuardTrips this turn)"
            )
        }
        return decision
    }
}

/**
 * Всё, что нужно декоратору тулов: куда писать обрезанный вывод, есть ли shell у модели,
 * и как решается аппрув (политика аппрува передаётся из `ChatService`).
 */
class ToolGuardContext(
    val state: ToolGuardState,
    val hasShellAccess: Boolean,
    val filesDir: File?,
    private val isAutoApproved: (toolName: String) -> Boolean,
) {
    /**
     * `needsApproval` для `AgentLoop`: hardline не спрашивает аппрув (он всё равно запрещён и
     * получит `Denied` перед исполнением), предодобренные тулы проходят без Pending.
     */
    fun needsApproval(toolName: String, input: JsonElement, requiresApproval: () -> Boolean): Boolean {
        if (hardlineReason(toolName, input) != null) return false
        if (isAutoApproved(toolName)) return false
        return requiresApproval()
    }

    /**
     * Тело `Tool.execute` после декора: loop-guard, wall-clock на один тул, обрезка вывода.
     * Исключения тула сюда не долетают — их ловит `AgentLoop.runTool` и сам верстает
     * компактный `tool_failed`.
     */
    suspend fun execute(
        toolName: String,
        args: JsonElement,
        run: suspend (JsonElement) -> List<UIMessagePart>,
    ): List<UIMessagePart> {
        val decision = state.evaluate(toolName, args)
        if (decision.block) {
            return listOf(
                text(
                    jsonObjectOf {
                        put("error", "loop_detected")
                        put(
                            "recovery",
                            "You have already called $toolName with identical arguments " +
                                "${decision.priorOccurrences} time(s) in this turn without making " +
                                "progress. Stop retrying. Either: (a) change the args meaningfully, " +
                                "(b) try a different tool that addresses the underlying request, " +
                                "or (c) hand back to the user with what you have so far. Examples: " +
                                "for 'search X in chrome' use open_url(\"https://www.google.com/" +
                                "search?q=X\") instead of fighting Chrome's URL bar via set_text; " +
                                "for terminal tasks use termux_run_command instead of typing into Termux.",
                        )
                    }
                )
            )
        }

        // Один тул со своим таймаутом (камера 5 мин, ssh 300 с) не должен тащить ход за
        // глобальный бюджет: лимит на тул = остаток бюджета хода.
        val remainingMs = state.remainingBudgetMs()
        if (remainingMs <= 0L) {
            state.trace("$toolName skipped — wall-clock budget already exceeded")
            return listOf(
                text(
                    jsonObjectOf {
                        put("error", "tool_cancelled_wall_clock")
                        put("detail", "turn budget exceeded before tool started")
                    }
                )
            )
        }
        val result = withTimeoutOrNull(remainingMs) { run(args) }
        if (result == null) {
            state.trace("$toolName cancelled — wall-clock budget exhausted mid-execution")
            return listOf(
                text(
                    jsonObjectOf {
                        put("error", "tool_cancelled_wall_clock")
                        put(
                            "detail",
                            "tool execution exceeded the ${ToolRuntimeLimits.turnBudgetMs / 1000}s turn budget",
                        )
                    }
                )
            )
        }
        return maybeTruncateOutput(toolName, result)
    }

    /**
     * Длинный текстовый вывод уезжает в `/tool_outputs` с превью и инструкцией дочитать через
     * shell. Без shell модель файл не прочитает, поэтому вывод отдаётся как есть.
     */
    private fun maybeTruncateOutput(
        toolName: String,
        output: List<UIMessagePart>,
    ): List<UIMessagePart> {
        val dir = filesDir ?: return output
        if (!hasShellAccess || toolName in TOOLS_WITHOUT_OUTPUT_TRUNCATION) return output
        val textParts = output.filterIsInstance<UIMessagePart.Text>()
        val totalChars = textParts.sumOf { it.text.length }
        if (totalChars <= MAX_TOOL_OUTPUT_CHARS) return output

        val fullText = textParts.joinToString("\n") { it.text }
        val fileName = "${Uuid.random()}.txt"
        File(dir, FileFolders.TOOL_OUTPUTS).apply { mkdirs() }.let { outputDir ->
            File(outputDir, fileName).writeText(fullText)
        }
        state.trace("$toolName output truncated ($totalChars chars) → $fileName")

        return listOf(
            text(
                buildString {
                    appendLine("[Tool output truncated: $totalChars characters total]")
                    appendLine("Full output saved to: /tool_outputs/$fileName")
                    appendLine("Use shell to read: `cat /tool_outputs/$fileName`")
                    appendLine("Use shell to search: `grep \"pattern\" /tool_outputs/$fileName`")
                    appendLine()
                    append(fullText.take(TOOL_OUTPUT_PREVIEW_CHARS))
                }
            )
        ) + output.filter { it !is UIMessagePart.Text }
    }
}

/**
 * Декорирует тулы перед передачей в `AgentRequest`: аппрув-политика в `needsApproval`,
 * стражи внутри `execute`. Объявления тулов (описание, схема, `systemPrompt`) не меняются.
 */
fun guardedTools(tools: List<Tool>, ctx: ToolGuardContext): List<Tool> = tools.map { tool ->
    tool.copy(
        needsApproval = { input ->
            ctx.needsApproval(tool.name, input) { tool.needsApproval(input) }
        },
        execute = { input -> ctx.execute(tool.name, input) { tool.execute(it) } },
    )
}

/**
 * `AgentHooks.beforeToolExecute`: неотменяемый hardline-блок и отметка `executionStartedAt`
 * перед самой записью побочного эффекта.
 *
 * Hardline проверяется здесь, а не в `needsApproval`, потому что на resume тул приходит в
 * состоянии `Approved` от старой записи в БД — аппрув-путь его уже не увидит.
 */
fun prepareToolForExecution(tool: UIMessagePart.Tool): UIMessagePart.Tool {
    hardlineReason(tool.toolName, tool.inputAsJson())?.let { reason ->
        return tool.copy(
            approvalState = ToolApprovalState.Denied(
                "blocked by safety floor (hardline): $reason. " +
                    "This command cannot run via the agent under any circumstances. " +
                    "If the user genuinely needs it, they should run it themselves in a " +
                    "terminal outside the agent."
            )
        )
    }
    return if (tool.approvalState is ToolApprovalState.Auto ||
        tool.approvalState is ToolApprovalState.Approved
    ) {
        tool.copy(executionStartedAt = System.currentTimeMillis())
    } else {
        tool
    }
}

/** Причина блокировки hardline или null. Аргументы уже разобраны `AgentLoop`. */
internal fun hardlineReason(toolName: String, input: JsonElement): String? =
    HardlineCommandGuard.checkToolParsed(toolName, input as? JsonObject ?: return null)

internal fun signatureOf(toolName: String, args: JsonElement): String = "$toolName::$args"

private fun text(value: String): UIMessagePart.Text = UIMessagePart.Text(value)

private fun jsonObjectOf(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): String =
    buildJsonObject(block).toString()
