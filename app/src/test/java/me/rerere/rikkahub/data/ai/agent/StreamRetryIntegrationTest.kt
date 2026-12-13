package me.rerere.rikkahub.data.ai.agent

import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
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
import me.rerere.ai.core.TokenUsage
import me.rerere.ai.provider.ImageGenerationParams
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.TextGenerationResult
import me.rerere.ai.provider.providers.openai.ResponseStreamErrorException
import me.rerere.ai.ui.ImageGenerationItem
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.util.HttpException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R1: ретраи стрима через `runAgent`.
 *
 * `StreamGuardsTest` проверяет предикат и сам прокси по отдельности. Здесь — шов, который
 * держит перенос: `RetryingProvider` + `withRetry` внутри `AgentLoop`. Единственный гейт
 * «осмысленный вывод уже был» живёт в прокси, и если он не сработает, `withRetry` перемотает
 * уже показанный пользователю текст или сожжёт квоту на детерминированной ошибке.
 *
 * Задержки виртуальные: `runTest` пропускает `delay` из `withRetry`.
 */
class StreamRetryIntegrationTest {
    private val model = Model(modelId = "test-model")

    private val hooks = object : AgentHooks {
        override suspend fun prepareStep(messages: List<UIMessage>) =
            StepRequest(messages, TextGenerationParams(model = model))
    }

    /** Копия `forkRetryPolicy(settings)` с включёнными автоповторами: 750 мс, форковый предикат. */
    private fun forkPolicy(maxRetries: Int = 3) = RetryPolicy(
        maxRetries = maxRetries,
        initialDelay = 750.milliseconds,
        retryOn = ::forkRetryOn,
    )

    private fun request(provider: Provider<ProviderSetting>, retry: RetryPolicy) = AgentRequest(
        provider = RetryingProvider(provider),
        providerSetting = ProviderSetting.OpenAI(),
        messages = listOf(UIMessage.user("hi")),
        maxSteps = 4,
        retry = retry,
    )

    private suspend fun run(
        provider: Provider<ProviderSetting>,
        retry: RetryPolicy = forkPolicy(),
    ): Pair<List<AgentEvent>, Throwable?> {
        val events = mutableListOf<AgentEvent>()
        val error = runCatching {
            runAgent(request(provider, retry), hooks).toList(events)
        }.exceptionOrNull()
        return events to error
    }

    @Test
    fun `an abort before any meaningful chunk is retried and the step completes`() = runTest {
        val provider = ScriptedProvider(
            {
                // Usage и Finish — служебные чанки: содержательного вывода ещё нет.
                emit(StreamChunk.Usage(TokenUsage(promptTokens = 12, completionTokens = 0)))
                emit(StreamChunk.Finish("stop"))
                throw IOException("Software caused connection abort")
            },
            {
                text("hello")
                finish()
            },
        )

        val (events, error) = run(provider)

        assertNull(error)
        val finished = events.last() as AgentEvent.Finished
        assertEquals(AgentFinishReason.Completed, finished.reason)
        assertEquals(listOf("hello"), finished.message.texts())
        val retrying = events.filterIsInstance<AgentEvent.Retrying>().single()
        assertEquals(1, retrying.attempt.retry)
        assertEquals(3, retrying.attempt.maxRetries)
        assertTrue(retrying.attempt.cause is IOException)
        // Прокси не превратил обрыв в PartialOutputFailure: повтор разрешён.
        assertFalse(retrying.attempt.cause is PartialOutputFailure)
        assertEquals(2, provider.calls)
    }

    @Test
    fun `a stream that closed without any chunk is retried as a transport failure`() = runTest {
        val provider = ScriptedProvider(
            { /* поток закрылся молча */ },
            {
                text("hello")
                finish()
            },
        )

        val (events, error) = run(provider)

        assertNull(error)
        val finished = events.last() as AgentEvent.Finished
        assertEquals(AgentFinishReason.Completed, finished.reason)
        assertEquals(listOf("hello"), finished.message.texts())
        assertEquals(1, events.filterIsInstance<AgentEvent.Retrying>().size)
        assertEquals(2, provider.calls)
    }

    @Test
    fun `an abort after meaningful text is surfaced without a second request`() = runTest {
        val provider = ScriptedProvider(
            {
                emit(StreamChunk.TextStart("text"))
                emit(StreamChunk.TextDelta("text", "half a thought"))
                throw IOException("connection reset")
            },
        )

        val (events, error) = run(provider)

        assertTrue(error is PartialOutputFailure)
        assertTrue((error as PartialOutputFailure).cause is IOException)
        // Повтор перемотал бы уже показанный текст — заявки №2 быть не должно.
        assertTrue(events.none { it is AgentEvent.Retrying })
        assertEquals(1, provider.calls)
    }

    @Test
    fun `a provider stream error after text keeps its own type and is not retried`() = runTest {
        val provider = ScriptedProvider(
            {
                emit(StreamChunk.TextDelta("text", "partial"))
                throw ResponseStreamErrorException("server_error", "the server had a problem")
            },
        )

        val (events, error) = run(provider)

        // `partialOr` не оборачивает ResponseStreamErrorException, а предикат его не пускает.
        assertTrue(error is ResponseStreamErrorException)
        assertFalse(error is PartialOutputFailure)
        assertFalse(forkRetryOn(error!!))
        assertTrue(events.none { it is AgentEvent.Retrying })
        assertEquals(1, provider.calls)
    }

    @Test
    fun `a deterministic client error is not retried`() = runTest {
        val provider = ScriptedProvider({ throw HttpException("invalid api key", statusCode = 401) })

        val (events, error) = run(provider)

        assertTrue(error is HttpException)
        assertEquals(401, (error as HttpException).statusCode!!)
        assertEquals(1, provider.calls)
        assertTrue(events.none { it is AgentEvent.Retrying })
    }

    @Test
    fun `a quota-exhausted 429 is not retried`() = runTest {
        val provider = ScriptedProvider({
            throw HttpException("429 RESOURCE_EXHAUSTED: quota exceeded", statusCode = 429)
        })

        val (events, error) = run(provider)

        assertTrue(error is HttpException)
        assertEquals(429, (error as HttpException).statusCode!!)
        assertEquals(1, provider.calls)
        assertTrue(events.none { it is AgentEvent.Retrying })
    }

    @Test
    fun `a plain rate limit is retried`() = runTest {
        val provider = ScriptedProvider(
            { throw HttpException("Rate limit exceeded, retry in 2s", statusCode = 429) },
            {
                text("ok")
                finish()
            },
        )

        val (events, error) = run(provider)

        assertNull(error)
        assertEquals(1, events.filterIsInstance<AgentEvent.Retrying>().size)
        assertEquals(2, provider.calls)
        assertEquals(listOf("ok"), (events.last() as AgentEvent.Finished).message.texts())
    }

    @Test
    fun `retries stop at the configured maximum`() = runTest {
        // Третьей заявки быть не должно: ScriptedProvider на лишний запрос падает.
        val provider = ScriptedProvider(
            { throw IOException("connection reset") },
            { throw IOException("connection reset") },
        )

        val (events, error) = run(provider, forkPolicy(maxRetries = 1))

        assertTrue(error is IOException)
        assertEquals(1, events.filterIsInstance<AgentEvent.Retrying>().size)
        assertEquals(2, provider.calls)
    }
}

/** Провайдер с заранее записанными стримами: заявка N берёт тело N, лишняя — падает. */
private class ScriptedProvider(
    vararg scripts: suspend FlowCollector<StreamChunk>.() -> Unit,
) : Provider<ProviderSetting> {
    private val bodies = scripts.toList()

    var calls: Int = 0
        private set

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

private suspend fun FlowCollector<StreamChunk>.text(value: String) {
    emit(StreamChunk.TextStart("text"))
    emit(StreamChunk.TextDelta("text", value))
    emit(StreamChunk.TextEnd("text"))
}

private suspend fun FlowCollector<StreamChunk>.finish() {
    emit(StreamChunk.Finish("stop"))
}

private fun UIMessage.texts() = parts.filterIsInstance<UIMessagePart.Text>().map { it.text }
