package me.rerere.rikkahub.data.ai.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import me.rerere.ai.agent.RetryPolicy
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.providers.openai.ResponseStreamErrorException
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.util.HttpException
import me.rerere.rikkahub.data.datastore.Settings
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds

/**
 * Ретраи стрима и детект пустого стрима для `runAgent`.
 *
 * В форке ретраи жили в `retryWhen` вокруг провайдерского flow. В upstream их делает
 * `AgentLoop` через [RetryPolicy], поэтому форковая логика переехала в две части:
 * предикат [forkRetryOn] решает, стоит ли повторять запрос, а [RetryingProvider]
 * превращает «пустое закрытие» и «обрыв после осмысленного вывода» в те исключения,
 * на которые этот предикат отвечает правильно.
 */

private const val GENERATION_STREAM_RETRY_INITIAL_DELAY_MS = 750L

private val USER_CANCELLATION_MARKERS = listOf(
    "canceled by user",
    "cancelled by user",
    "user_canceled",
    "user_cancelled",
)

// 4xx, которые означают временное состояние (таймаут, конфликт, precondition, лимит),
// а не запрос, который навсегда невалиден.
private val RETRYABLE_4XX_STATUS_CODES = setOf(408, 409, 425, 429)

// 429 обычно ретраится, но с маркером RESOURCE_EXHAUSTED сервер уже заблокировал аккаунт:
// тот же запрос упадёт так же, повтор только жжёт время и квоту.
private val QUOTA_EXHAUSTED_MARKERS = listOf(
    "resource exhausted",
    "resource has been exhausted",
)

/**
 * Обрыв после того, как модель уже что-то выдала: повтор начнёт шаг заново и перемотает
 * видимый текст, поэтому такой сбой не ретраится.
 */
class PartialOutputFailure(
    override val cause: Throwable,
) : RuntimeException(cause.message, cause)

private fun Throwable.causeChain(): Sequence<Throwable> =
    generateSequence(this) { it.cause }.take(8)

private fun isCancellationFailure(failure: Throwable): Boolean =
    failure.causeChain().any { cause ->
        cause is CancellationException ||
            USER_CANCELLATION_MARKERS.any { marker ->
                cause.message?.contains(marker, ignoreCase = true) == true
            }
    }

private fun isNonRetryableClientError(failure: Throwable): Boolean {
    val statusCode = failure.causeChain()
        .filterIsInstance<HttpException>()
        .firstOrNull()
        ?.statusCode
        ?: return false
    return statusCode in 400..499 && statusCode !in RETRYABLE_4XX_STATUS_CODES
}

private fun isQuotaExhaustedFailure(failure: Throwable): Boolean {
    if (failure.causeChain().filterIsInstance<HttpException>().firstOrNull()?.statusCode != 429) {
        return false
    }
    return failure.causeChain().any { cause ->
        val text = (cause.message.orEmpty() + " " + cause.toString())
            .lowercase()
            .replace('_', ' ')
        QUOTA_EXHAUSTED_MARKERS.any { marker -> marker in text }
    }
}

private fun isContextLimitFailure(failure: Throwable): Boolean =
    failure.causeChain().any { cause ->
        val text = (cause.message.orEmpty() + " " + cause.toString())
            .lowercase()
            .replace('_', ' ')
        "context length exceeded" in text ||
            "maximum context length" in text ||
            "maximum context window" in text
    }

/**
 * Чистое закрытие стрима без единого чанка — транспортный сбой, который стоит повторить.
 * Если чанки были, но ни один не дал разобранных частей, это постоянное состояние
 * (незнакомые формы частей): повтор не поможет, генерация просто закончится пустым ответом.
 */
internal fun shouldReportEmptyGenerationStream(receivedAnyChunk: Boolean): Boolean =
    !receivedAnyChunk

internal fun shouldRetryGenerationStreamFailure(
    failure: Throwable,
    retryAttempt: Long,
    maxRetries: Int,
    receivedMeaningfulOutput: Boolean,
): Boolean {
    if (receivedMeaningfulOutput || retryAttempt >= maxRetries.coerceAtLeast(0).toLong()) {
        return false
    }
    if (failure is ResponseStreamErrorException || isContextLimitFailure(failure)) {
        return false
    }
    if (failure is PartialOutputFailure) {
        return false
    }
    if (isNonRetryableClientError(failure)) {
        return false
    }
    if (isQuotaExhaustedFailure(failure)) {
        return false
    }
    // Провайдерские, парсинг и локальные ошибки обработки ретраятся; отмена — нет, иначе
    // стоп-генерация и отмена родительского скоупа не пройдут наружу.
    return !isCancellationFailure(failure)
}

/** Предикат для [RetryPolicy.retryOn]: номер попытки и «вывод уже был» ведёт сам `withRetry`. */
internal fun forkRetryOn(failure: Throwable): Boolean =
    shouldRetryGenerationStreamFailure(
        failure = failure,
        retryAttempt = 0,
        maxRetries = Int.MAX_VALUE,
        receivedMeaningfulOutput = false,
    )

/**
 * Политика ретраев хода: форковые задержки (750 мс с шагом попытки), форковый предикат.
 * `withRetry` в ядре удваивает задержку, поэтому первая пауза та же, дальше интервал растёт
 * быстрее форкового линейного (750/1500/2250 против 750/1500/3000).
 */
fun forkRetryPolicy(settings: Settings): RetryPolicy =
    if (!settings.networkSetting.enableAutoRetry) {
        RetryPolicy.NONE
    } else {
        RetryPolicy(
            maxRetries = settings.responseStreamMaxRetries,
            initialDelay = GENERATION_STREAM_RETRY_INITIAL_DELAY_MS.milliseconds,
            retryOn = ::forkRetryOn,
        )
    }

/**
 * Обёртка провайдера для `AgentRequest.provider`.
 *
 * `streamText` следит за тем, что реально пришло: чистое закрытие без чанков превращается в
 * `IOException` (повторяемо), а обрыв после осмысленного вывода — в [PartialOutputFailure]
 * (не повторяемо, иначе пользователь увидит откат уже показанного текста).
 */
class RetryingProvider(
    private val delegate: Provider<ProviderSetting>,
) : Provider<ProviderSetting> by delegate {

    override suspend fun streamText(
        providerSetting: ProviderSetting,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> {
        var receivedAnyChunk = false
        var receivedMeaningfulOutput = false
        return delegate.streamText(providerSetting, messages, params)
            .onEach { chunk ->
                receivedAnyChunk = true
                if (isMeaningfulStreamChunk(chunk)) receivedMeaningfulOutput = true
            }
            .onCompletion { cause ->
                if (cause != null) throw partialOr(cause, receivedMeaningfulOutput)
                if (shouldReportEmptyGenerationStream(receivedAnyChunk)) {
                    throw IOException("Model stream closed without meaningful output")
                }
            }
    }

    private fun partialOr(cause: Throwable, receivedMeaningfulOutput: Boolean): Throwable =
        if (receivedMeaningfulOutput && !isCancellationFailure(cause) &&
            cause !is ResponseStreamErrorException
        ) {
            PartialOutputFailure(cause)
        } else {
            cause
        }
}

/**
 * Чанки, несущие реальный вывод модели. Служебные Start/End, Usage и Finish не считаются —
 * ровно как прежняя проверка по `choice.delta`/`message.parts.isNotEmpty()`.
 */
internal fun isMeaningfulStreamChunk(chunk: StreamChunk): Boolean = when (chunk) {
    is StreamChunk.TextDelta,
    is StreamChunk.ReasoningDelta,
    is StreamChunk.ToolCallDelta,
    is StreamChunk.ImageDelta,
    is StreamChunk.ImageSnapshot,
    is StreamChunk.ServerToolStart,
    is StreamChunk.ServerToolInputDelta,
    is StreamChunk.ServerToolEnd,
    is StreamChunk.Annotations -> true
    else -> false
}
