package me.rerere.rikkahub.data.ai.agent

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import me.rerere.ai.agent.AgentEvent
import me.rerere.ai.agent.AgentFinishReason
import me.rerere.ai.agent.AgentHooks
import me.rerere.ai.agent.AgentRequest
import me.rerere.ai.agent.RetryPolicy
import me.rerere.ai.agent.StepRequest
import me.rerere.ai.agent.runAgent
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.ImageGenerationParams
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.TextGenerationResult
import me.rerere.ai.ui.ImageGenerationItem
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R2, replay-safety: `GenerationLoop` передаёт `prepareToolForExecution` в `beforeToolExecute`,
 * и отметка `executionStartedAt` должна попасть в сообщение до побочного эффекта — для
 * `Auto` ровно так же, как для `Approved` (YOLO / allow-list / headless-ход в аппрув не заходят).
 *
 * По тройке (Auto|Approved + отметка + пустой output) `ChatService` немедленно пишет состояние
 * на диск, а следующий ход видит оборванный вызов как `interrupted_unknown_outcome` вместо
 * повторного исполнения. Проверяется то, что видит вызывающая сторона: отдельный
 * `MessageUpdated` с отметкой и ещё пустым выводом, пришедший ДО запуска тула.
 */
class AutoApprovalBreadcrumbTest {
    private val model = Model(modelId = "test-model")

    @Test
    fun `an auto-approved tool is marked as started before its side effect`() = runTest {
        val sideEffects = mutableListOf<String>()
        val tool = Tool(
            name = "write_file",
            description = "write a file",
            needsApproval = { false },
            execute = {
                sideEffects += "write"
                listOf(UIMessagePart.Text("written"))
            },
        )
        val provider = AutoApprovalProvider(
            {
                emit(StreamChunk.ToolCallStart("call-1", "write_file"))
                emit(StreamChunk.ToolCallDelta("call-1", inputDelta = "{}"))
                emit(StreamChunk.ToolCallEnd("call-1"))
                emit(StreamChunk.Finish("tool_calls"))
            },
            {
                emit(StreamChunk.TextStart("text"))
                emit(StreamChunk.TextDelta("text", "done"))
                emit(StreamChunk.TextEnd("text"))
                emit(StreamChunk.Finish("stop"))
            },
        )
        val hooks = object : AgentHooks {
            override suspend fun prepareStep(messages: List<UIMessage>) =
                StepRequest(messages, TextGenerationParams(model = model))

            override suspend fun beforeToolExecute(tool: UIMessagePart.Tool) =
                prepareToolForExecution(tool)
        }

        val events = runAgent(
            AgentRequest(
                provider = provider,
                providerSetting = ProviderSetting.OpenAI(),
                messages = listOf(UIMessage.user("go")),
                tools = listOf(tool),
                maxSteps = 4,
                retry = RetryPolicy.NONE,
            ),
            hooks,
        ).toList()

        val finished = events.last() as AgentEvent.Finished
        assertEquals(AgentFinishReason.Completed, finished.reason)
        assertEquals(listOf("write"), sideEffects)

        // Условие, по которому ChatService вызывает persistStreamingStateNow: отметка есть,
        // вывода ещё нет.
        val breadcrumb = events.filterIsInstance<AgentEvent.MessageUpdated>()
            .asSequence()
            .mapNotNull { event ->
                event.message.getTools().firstOrNull { it.executionStartedAt != null && it.output.isEmpty() }
            }
            .firstOrNull()
        assertNotNull("executionStartedAt must reach the caller before the tool body runs", breadcrumb)
        assertEquals(ToolApprovalState.Auto, breadcrumb!!.approvalState)
        // По этой же тройке replay распознаёт оборванную попытку и не перезапускает вызов.
        assertTrue(breadcrumb.isInterruptedAttempt)

        // Доведённый до конца вызов уже не считается оборванным.
        val completed = finished.message.getTools().single()
        assertNotNull(completed.executionStartedAt)
        assertFalse(completed.isInterruptedAttempt)
    }
}

/** Провайдер с заранее записанными стримами: заявка N берёт тело N, лишняя — падает. */
private class AutoApprovalProvider(
    vararg scripts: suspend FlowCollector<StreamChunk>.() -> Unit,
) : Provider<ProviderSetting> {
    private val bodies = scripts.toList()
    private var calls = 0

    override suspend fun listModels(providerSetting: ProviderSetting): List<Model> = emptyList()

    override suspend fun generateText(
        providerSetting: ProviderSetting,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): TextGenerationResult = error("streaming only")

    override suspend fun streamText(
        providerSetting: ProviderSetting,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> {
        val body = bodies.getOrNull(calls) ?: error("unexpected model request #${calls + 1}")
        calls++
        return flow { body() }
    }

    override suspend fun generateImage(
        providerSetting: ProviderSetting,
        params: ImageGenerationParams,
    ): Flow<ImageGenerationItem> = flow { }
}
