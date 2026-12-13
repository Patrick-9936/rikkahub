package me.rerere.rikkahub.data.ai.agent

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.limits.ToolRuntimeLimits
import me.rerere.rikkahub.data.files.FileFolders
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Instant as KotlinInstant

/**
 * Стражи тулов: аппрув-политика, hardline, loop-guard, wall-clock на один тул и обрезка вывода.
 *
 * Всё проверяется без Android: каталог для `/tool_outputs` приходит как `filesDir`, часы —
 * лямбдой, поэтому `withTimeoutOrNull` работает на виртуальном времени `runTest`.
 */
class AgentToolGuardsTest {

    private val json = Json { ignoreUnknownKeys = true }
    private var previousBudget: Long = 0L

    @Before
    fun saveBudget() {
        previousBudget = ToolRuntimeLimits.turnBudgetMs
        ToolRuntimeLimits.turnBudgetMs = 1_000L
    }

    @After
    fun restoreBudget() {
        ToolRuntimeLimits.turnBudgetMs = previousBudget
    }

    private fun state(
        elapsed: Long = 0L,
        nowWallClock: Long = 1_000_000L,
    ) = ToolGuardState(
        json = json,
        turnStartMs = 0L,
        turnClock = { elapsed },
        wallClock = { nowWallClock },
    )

    private fun context(
        state: ToolGuardState = state(),
        hasShellAccess: Boolean = false,
        filesDir: File? = null,
        autoApproved: Set<String> = emptySet(),
    ) = ToolGuardContext(
        state = state,
        hasShellAccess = hasShellAccess,
        filesDir = filesDir,
        isAutoApproved = { it in autoApproved },
    )

    private fun tool(
        name: String = "termux_run_command",
        needsApproval: Boolean = true,
        execute: suspend (JsonElement) -> List<UIMessagePart> = { ok() },
    ) = Tool(name = name, description = name, needsApproval = { needsApproval }, execute = execute)

    private fun args(vararg pairs: Pair<String, String>): JsonElement =
        buildJsonObject { pairs.forEach { (key, value) -> put(key, value) } }

    // ---- аппрув-политика ----

    @Test
    fun `hardline command never asks for approval`() {
        val guarded = guardedTools(listOf(tool("termux_run_command")), context()).single()
        assertFalse(guarded.needsApproval(args("command" to "rm -rf /")))
    }

    @Test
    fun `a destructive tool asks for approval once the hardline floor is clear`() {
        val guarded = guardedTools(listOf(tool("termux_run_command")), context()).single()
        assertTrue(guarded.needsApproval(args("command" to "ls -la")))
    }

    @Test
    fun `an allow-listed tool runs without a prompt`() {
        val guarded = guardedTools(
            listOf(tool("termux_run_command")),
            context(autoApproved = setOf("termux_run_command")),
        ).single()
        assertFalse(guarded.needsApproval(args("command" to "ls -la")))
    }

    @Test
    fun `a read-only tool keeps its own approval policy`() {
        val guarded = guardedTools(listOf(tool("get_battery_status", needsApproval = false)), context()).single()
        assertFalse(guarded.needsApproval(buildJsonObject { }))
    }

    // ---- hardline ----

    @Test
    fun `hardline flips the tool to denied before it executes`() {
        val prepared = prepareToolForExecution(
            part("termux_run_command", args("command" to "rm -rf /"))
        )
        assertTrue(prepared.approvalState is ToolApprovalState.Denied)
        assertNull(prepared.executionStartedAt)
    }

    @Test
    fun `an approved tool gets the execution breadcrumb`() {
        val prepared = prepareToolForExecution(
            part("termux_run_command", args("command" to "ls"), ToolApprovalState.Approved)
        )
        assertNotNull(prepared.executionStartedAt)
    }

    @Test
    fun `an auto-approved tool gets the same execution breadcrumb`() {
        val prepared = prepareToolForExecution(
            part("termux_run_command", args("command" to "ls"), ToolApprovalState.Auto)
        )
        assertNotNull(prepared.executionStartedAt)
        // Replay-safety: Auto + отметка + пустой output — это оборванная попытка, а не свежий
        // вызов. Без отметки процесс, убитый посреди исполнения, молча повторил бы побочный эффект.
        assertTrue(prepared.isInterruptedAttempt)
    }

    @Test
    fun `a tool that waits for approval is not marked as started`() {
        val pending = part("termux_run_command", args("command" to "ls"), ToolApprovalState.Pending)
        assertNull(prepareToolForExecution(pending).executionStartedAt)
    }

    @Test
    fun `a denied tool is left untouched`() {
        val denied = part("termux_run_command", args("command" to "ls"), ToolApprovalState.Denied("no"))
        assertEquals(denied, prepareToolForExecution(denied))
    }

    // ---- loop-guard ----

    @Test
    fun `the fourth identical call in a turn is blocked`() = runTest {
        val guarded = guardedTools(listOf(tool(needsApproval = false)), context()).single()
        repeat(3) { guarded.execute(args("command" to "date")) }

        val blocked = guarded.execute(args("command" to "date"))

        assertEquals("loop_detected", blocked.errorCode())
    }

    @Test
    fun `an observation re-read after its TTL is not a loop`() = runTest {
        // Три одинаковых чтения батареи были минуту назад: это обновление показаний, а не цикл.
        val guardState = state(nowWallClock = 60_000L)
        guardState.seedFromHistory(
            listOf(
                user("go"),
                assistant("get_battery_status", "{}", executedAt = 1_000L),
                assistant("get_battery_status", "{}", executedAt = 2_000L),
                assistant("get_battery_status", "{}", executedAt = 3_000L),
            )
        )
        val guarded = guardedTools(
            listOf(tool("get_battery_status", needsApproval = false) { listOf(UIMessagePart.Text("battery")) }),
            context(guardState),
        ).single()

        assertEquals("battery", guarded.execute(buildJsonObject { }).singleText())
    }

    @Test
    fun `an observation repeated inside its TTL still trips`() = runTest {
        val guardState = state(nowWallClock = 4_000L)
        guardState.seedFromHistory(
            listOf(
                user("go"),
                assistant("get_battery_status", "{}", executedAt = 1_000L),
                assistant("get_battery_status", "{}", executedAt = 2_000L),
                assistant("get_battery_status", "{}", executedAt = 3_000L),
            )
        )
        val guarded = guardedTools(
            listOf(tool("get_battery_status", needsApproval = false) { listOf(UIMessagePart.Text("battery")) }),
            context(guardState),
        ).single()

        assertEquals("loop_detected", guarded.execute(buildJsonObject { }).errorCode())
    }

    @Test
    fun `trips are counted for the turn`() = runTest {
        val guardState = state()
        val guarded = guardedTools(listOf(tool(needsApproval = false)), context(guardState)).single()
        repeat(3) { guarded.execute(args("command" to "date")) }
        guarded.execute(args("command" to "date"))

        assertEquals(1, guardState.loopGuardTrips)
    }

    // ---- wall-clock ----

    @Test
    fun `a tool never starts once the turn budget is gone`() = runTest {
        var ran = false
        val guarded = guardedTools(
            listOf(tool(needsApproval = false) { ran = true; ok() }),
            context(state(elapsed = 2_000L)),
        ).single()

        val output = guarded.execute(args("command" to "date"))

        assertFalse(ran)
        assertEquals("tool_cancelled_wall_clock", output.errorCode())
    }

    @Test
    fun `a tool that outlives the remaining budget is cut off`() = runTest {
        val guarded = guardedTools(
            listOf(
                tool(needsApproval = false) {
                    delay(10_000)
                    ok()
                }
            ),
            context(state(elapsed = 500L)),
        ).single()

        assertEquals("tool_cancelled_wall_clock", guarded.execute(args("command" to "date")).errorCode())
    }

    // ---- обрезка вывода ----

    @Test
    fun `oversized output is spilled to a file with a preview`() = runTest {
        val dir = Files.createTempDirectory("tool-outputs").toFile()
        val big = "y".repeat(40_000)
        val guarded = guardedTools(
            listOf(tool(needsApproval = false) { listOf(UIMessagePart.Text(big)) }),
            context(state(), hasShellAccess = true, filesDir = dir),
        ).single()

        val output = guarded.execute(args("command" to "date")).singleText()

        assertTrue(output.contains("Tool output truncated: 40000 characters total"))
        val saved = File(dir, FileFolders.TOOL_OUTPUTS).listFiles()!!.single()
        assertEquals(big, saved.readText())
        // Превью ограничено: полный текст в контекст не уезжает
        assertTrue(output.length < 5_000)
    }

    @Test
    fun `without a shell the output is returned as is`() = runTest {
        val dir = Files.createTempDirectory("tool-outputs").toFile()
        val big = "y".repeat(40_000)
        val guarded = guardedTools(
            listOf(tool(needsApproval = false) { listOf(UIMessagePart.Text(big)) }),
            context(state(), hasShellAccess = false, filesDir = dir),
        ).single()

        assertEquals(big, guarded.execute(args("command" to "date")).singleText())
    }

    @Test
    fun `search results are never truncated`() = runTest {
        val dir = Files.createTempDirectory("tool-outputs").toFile()
        val big = "y".repeat(40_000)
        val guarded = guardedTools(
            listOf(tool("search_web", needsApproval = false) { listOf(UIMessagePart.Text(big)) }),
            context(state(), hasShellAccess = true, filesDir = dir),
        ).single()

        assertEquals(big, guarded.execute(buildJsonObject { }).singleText())
    }

    // ---- ledger ----

    @Test
    fun `the ledger is seeded from the executed tools of the current turn`() = runTest {
        val guardState = state(nowWallClock = 10_000L)
        guardState.seedFromHistory(
            listOf(
                user("go"),
                assistant("termux_run_command", "{\"command\":\"date\"}", executedAt = 1_000L),
                assistant("termux_run_command", "{\"command\":\"date\"}", executedAt = 2_000L),
                assistant("termux_run_command", "{\"command\":\"date\"}", executedAt = 3_000L),
            )
        )
        val guarded = guardedTools(listOf(tool(needsApproval = false)), context(guardState)).single()

        assertEquals("loop_detected", guarded.execute(args("command" to "date")).errorCode())
    }

    @Test
    fun `tool calls from earlier turns do not count`() = runTest {
        val guardState = state(nowWallClock = 10_000L)
        guardState.seedFromHistory(
            listOf(
                user("first"),
                assistant("termux_run_command", "{\"command\":\"date\"}", executedAt = 1_000L),
                user("again"),
            )
        )
        val guarded = guardedTools(listOf(tool(needsApproval = false)), context(guardState)).single()

        assertEquals("ok", guarded.execute(args("command" to "date")).singleText())
    }

    private fun part(
        name: String,
        args: JsonElement,
        approvalState: ToolApprovalState = ToolApprovalState.Auto,
        executionStartedAt: Long? = null,
    ) = UIMessagePart.Tool(
        toolCallId = "call-$name",
        toolName = name,
        input = args.toString(),
        approvalState = approvalState,
        executionStartedAt = executionStartedAt,
    )

    private fun user(text: String) = UIMessage.user(text)

    private fun assistant(
        toolName: String,
        input: String,
        executedAt: Long,
    ) = UIMessage(
        role = MessageRole.ASSISTANT,
        parts = listOf(
            UIMessagePart.Tool(
                toolCallId = "call-$executedAt",
                toolName = toolName,
                input = input,
                output = listOf(UIMessagePart.Text("done")),
            )
        ),
        createdAt = KotlinInstant.fromEpochMilliseconds(executedAt)
            .toLocalDateTime(TimeZone.currentSystemDefault()),
    )

    private fun ok() = listOf(UIMessagePart.Text("ok"))

    private fun List<UIMessagePart>.singleText() =
        filterIsInstance<UIMessagePart.Text>().single().text

    private fun List<UIMessagePart>.errorCode(): String? =
        runCatching { json.parseToJsonElement(singleText()).jsonObject["error"]?.jsonPrimitive?.content }
            .getOrNull()
}
