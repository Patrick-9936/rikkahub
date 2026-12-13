package me.rerere.rikkahub.data.ai.agent

import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import me.rerere.ai.core.TokenUsage
import me.rerere.ai.provider.ImageGenerationParams
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.TextGenerationResult
import me.rerere.ai.ui.ImageGenerationItem
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.util.HttpException
import me.rerere.rikkahub.data.datastore.NetworkSetting
import me.rerere.rikkahub.data.datastore.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ретраи стрима: форковый предикат (какие сбои повторяем) и прокси провайдера, который
 * превращает пустое закрытие и обрыв после осмысленного вывода в исключения нужного класса.
 */
class StreamGuardsTest {

    private fun settings(maxRetries: Int = 5, autoRetry: Boolean = true) = Settings(
        networkSetting = NetworkSetting(enableAutoRetry = autoRetry),
        responseStreamMaxRetries = maxRetries,
    )

    @Test
    fun `retry policy follows the network setting`() {
        assertEquals(0, forkRetryPolicy(settings(autoRetry = false)).maxRetries)

        val policy = forkRetryPolicy(settings(maxRetries = 3))
        assertEquals(3, policy.maxRetries)
        assertEquals(750.milliseconds, policy.initialDelay)
    }

    @Test
    fun `an abort before any output is retried`() {
        assertTrue(forkRetryOn(IOException("Software caused connection abort")))
    }

    @Test
    fun `a failure after meaningful output is never retried`() {
        assertFalse(forkRetryOn(PartialOutputFailure(IOException("connection reset"))))
    }

    @Test
    fun `deterministic client errors and quota exhaustion are not retried`() {
        assertFalse(forkRetryOn(HttpException("bad request", statusCode = 400)))
        assertFalse(forkRetryOn(HttpException("RESOURCE_EXHAUSTED: quota", statusCode = 429)))
        assertFalse(forkRetryOn(HttpException("maximum context length exceeded", statusCode = 400)))
    }

    @Test
    fun `a plain rate limit and a 5xx are retried`() {
        assertTrue(forkRetryOn(HttpException("Rate limit exceeded", statusCode = 429)))
        assertTrue(forkRetryOn(HttpException("bad gateway", statusCode = 503)))
    }

    @Test
    fun `temporary 4xx states are retried`() {
        assertTrue(forkRetryOn(HttpException("request timeout", statusCode = 408)))
        assertTrue(forkRetryOn(HttpException("conflict", statusCode = 409)))
        assertTrue(forkRetryOn(HttpException("too early", statusCode = 425)))
    }

    @Test
    fun `a clean stream close without any chunk is a transport failure`() = runTest {
        val provider = RetryingProvider(FakeProvider(stream = { }))

        val error = runCatching {
            provider.streamText(ProviderSetting.OpenAI(), listOf(UIMessage.user("hi")), params()).toList()
        }.exceptionOrNull()

        assertTrue(error is IOException)
        assertEquals("Model stream closed without meaningful output", error?.message)
    }

    @Test
    fun `a stream that produced text and then broke is not retried`() = runTest {
        val provider = RetryingProvider(
            FakeProvider(
                stream = {
                    emit(StreamChunk.TextDelta("text", "half"))
                    throw IOException("connection reset")
                }
            )
        )

        val error = runCatching {
            provider.streamText(ProviderSetting.OpenAI(), listOf(UIMessage.user("hi")), params()).toList()
        }.exceptionOrNull()

        assertTrue(error is PartialOutputFailure)
        assertFalse(forkRetryOn(error!!))
    }

    @Test
    fun `a stream that broke before any output stays retryable`() = runTest {
        val provider = RetryingProvider(FakeProvider(stream = { throw IOException("connection reset") }))

        val error = runCatching {
            provider.streamText(ProviderSetting.OpenAI(), listOf(UIMessage.user("hi")), params()).toList()
        }.exceptionOrNull()

        assertTrue(error is IOException)
        assertFalse(error is PartialOutputFailure)
        assertTrue(forkRetryOn(error!!))
    }

    @Test
    fun `usage-only chunks are not meaningful output`() = runTest {
        val provider = RetryingProvider(
            FakeProvider(
                stream = {
                    emit(StreamChunk.Usage(TokenUsage(promptTokens = 10, completionTokens = 0)))
                    throw IOException("connection reset")
                }
            )
        )

        val error = runCatching {
            provider.streamText(ProviderSetting.OpenAI(), listOf(UIMessage.user("hi")), params()).toList()
        }.exceptionOrNull()

        assertFalse(error is PartialOutputFailure)
        assertTrue(forkRetryOn(error!!))
    }

    @Test
    fun `a stream that only sent Finish and then broke stays retryable`() = runTest {
        val provider = RetryingProvider(
            FakeProvider(
                stream = {
                    // Finish закрывает шаг, но содержательного вывода не несёт: обрыв после него
                    // не должен превратиться в PartialOutputFailure.
                    emit(StreamChunk.Finish(finishReason = "stop"))
                    throw IOException("connection reset")
                }
            )
        )

        val error = runCatching {
            provider.streamText(ProviderSetting.OpenAI(), listOf(UIMessage.user("hi")), params()).toList()
        }.exceptionOrNull()

        assertFalse(error is PartialOutputFailure)
        assertTrue(forkRetryOn(error!!))
    }

    @Test
    fun `only content chunks count as meaningful output`() {
        assertTrue(isMeaningfulStreamChunk(StreamChunk.TextDelta("text", "hi")))
        assertTrue(isMeaningfulStreamChunk(StreamChunk.ReasoningDelta("reasoning", "hm")))
        assertTrue(isMeaningfulStreamChunk(StreamChunk.ToolCallDelta("call-1", inputDelta = "{}")))
        // Служебные чанки: открытие/закрытие блоков, usage и finish.
        assertFalse(isMeaningfulStreamChunk(StreamChunk.TextStart("text")))
        assertFalse(isMeaningfulStreamChunk(StreamChunk.TextEnd("text")))
        assertFalse(isMeaningfulStreamChunk(StreamChunk.Usage(TokenUsage(promptTokens = 1, completionTokens = 0))))
        assertFalse(isMeaningfulStreamChunk(StreamChunk.Finish(finishReason = "stop")))
    }

    private fun params() = TextGenerationParams(model = Model(modelId = "test-model"))
}

/** Провайдер с одним управляемым стримом: остальные методы для этих тестов не нужны. */
private class FakeProvider(
    private val stream: suspend kotlinx.coroutines.flow.FlowCollector<StreamChunk>.() -> Unit,
) : Provider<ProviderSetting> {
    override suspend fun listModels(providerSetting: ProviderSetting): List<Model> = emptyList()

    override suspend fun generateText(
        providerSetting: ProviderSetting,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): TextGenerationResult = error("not used")

    override suspend fun streamText(
        providerSetting: ProviderSetting,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> = flow { stream() }

    override suspend fun generateImage(
        providerSetting: ProviderSetting,
        params: ImageGenerationParams,
    ): Flow<ImageGenerationItem> = flow { }
}
