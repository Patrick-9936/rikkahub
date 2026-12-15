package me.rerere.rikkahub.data.ai

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.rerere.ai.agent.AgentEvent
import me.rerere.ai.agent.AgentFinishReason
import me.rerere.ai.agent.AgentHooks
import me.rerere.ai.agent.AgentRequest
import me.rerere.ai.agent.StepRequest
import me.rerere.ai.agent.runAgent
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.util.redactSecrets
import me.rerere.rikkahub.BuildConfig
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.agent.MAX_LOOP_GUARD_TRIPS_PER_TURN
import me.rerere.rikkahub.data.ai.agent.RetryingProvider
import me.rerere.rikkahub.data.ai.agent.ToolGuardContext
import me.rerere.rikkahub.data.ai.agent.ToolGuardState
import me.rerere.rikkahub.data.ai.agent.forkRetryPolicy
import me.rerere.rikkahub.data.ai.agent.guardedTools
import me.rerere.rikkahub.data.ai.agent.prepareToolForExecution
import me.rerere.rikkahub.data.ai.limits.ToolRuntimeLimits
import me.rerere.rikkahub.data.ai.tools.buildMemoryTools
import me.rerere.rikkahub.data.ai.transformers.InputMessageTransformer
import me.rerere.rikkahub.data.ai.transformers.OutputMessageTransformer
import me.rerere.rikkahub.data.ai.transformers.onGenerationFinish
import me.rerere.rikkahub.data.ai.transformers.transforms
import me.rerere.rikkahub.data.ai.transformers.visualTransforms
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.MemoryFile
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.repository.memoryId
import me.rerere.rikkahub.service.AgentOverlay
import me.rerere.rikkahub.data.ai.AgentTurnTracker
import me.rerere.rikkahub.service.RikkaAccessibilityService
import kotlin.time.Clock
import kotlin.uuid.Uuid

private const val TAG = "GenerationLoop"

/**
 * Один ход генерации: адаптер над upstream-овским `runAgent`.
 *
 * Сам цикл «модель → тулы → модель», пауза на аппрув (`AwaitingApproval`), resume после
 * рестарта, лимит шагов и запись результатов тулов в ту же ассистентскую мессагу делает
 * `AgentLoop`. Здесь остаётся только то, чего у upstream нет:
 *
 * - `guardedTools` — аппрув-политика (`needsApproval`), loop-guard, wall-clock на тул, обрезка
 *   вывода; hardline и `executionStartedAt` — в `prepareToolForExecution`;
 * - `prepareStep` — системный промпт, контекст, компакция, `AILogging`, возврат
 *   foreground-сервиса перед каждым запросом;
 * - `shouldContinue` — мягкое завершение хода по времени и по числу срабатываний loop-guard;
 * - `RetryingProvider` + `RetryPolicy` — ретраи стрима и детект пустого стрима.
 *
 * Наружу отдаётся прежний `GenerationChunk.Messages`: список мессаг, где последняя —
 * ассистентская. Цикл отдаёт по одной мессаге на событие, поэтому её приходится собирать
 * обратно из префикса хода и текущей мессаги — `ChatService` про смену движка не знает.
 */
class GenerationLoop(
    private val context: Context,
    private val providerManager: ProviderManager,
    private val json: Json,
    private val memoryRepo: MemoryRepository,
    private val conversationRepo: ConversationRepository,
    private val aiLoggingManager: AILoggingManager,
    private val systemPromptBuilder: SystemPromptBuilder,
) {
    fun generateText(
        settings: Settings,
        model: Model,
        messages: List<UIMessage>,
        inputTransformers: List<InputMessageTransformer> = emptyList(),
        outputTransformers: List<OutputMessageTransformer> = emptyList(),
        assistant: Assistant,
        memories: List<MemoryFile>? = null,
        tools: List<Tool> = emptyList(),
        // Читается из рантайм-холдера на каждый вызов, поэтому смена настройки действует
        // со следующего хода.
        maxSteps: Int = ToolRuntimeLimits.maxToolSteps,
        processingStatus: MutableStateFlow<String?> = MutableStateFlow(null),
        // 轮次进行中到达的运行时事件（后台命令结束这类通知）。轮到模型回复前写进助手消息，
        // 取出后调用方不再返回同一批。
        takePendingParts: suspend () -> List<UIMessagePart> = { emptyList() },
        // Вызывается после записи результатов тулов и до сборки следующего запроса. Может вернуть
        // сжатую историю запроса; возвращённый список живёт только внутри хода и не заменяет
        // мессаги беседы.
        onAfterToolExecution: suspend (List<UIMessage>) -> List<UIMessage>? = { null },
        // Перед каждым запросом модели, включая запрос после результата тула.
        onBeforeModelRequest: suspend () -> Unit = {},
        // Пользователь предодобрил тул на этот ход ("Allow for this chat", "Always Allow").
        isToolAutoApproved: suspend (toolName: String) -> Boolean = { false },
        systemAddendum: String? = null,
        conversationSystemPrompt: String? = null,
        conversationId: Uuid? = null,
        conversationModeInjectionIds: Set<Uuid> = emptySet(),
        conversationLorebookIds: Set<Uuid> = emptySet(),
        workspaceCwd: String? = null,
    ): Flow<GenerationChunk> = flow {
        val providerSetting = model.findProvider(settings.providers) ?: error("Provider not found")
        val provider = providerManager.getProviderByType(providerSetting)
        val sessionId = conversationId ?: Uuid.random()

        // Upstream считает историей всё, кроме последней ассистентской мессаги: с неё ход
        // продолжается после аппрува, и она же эмитится обратно.
        val resumed = messages.lastOrNull()?.role == MessageRole.ASSISTANT
        val history = messages.map(::replaySafe)
        val turnHistory = if (resumed) history.dropLast(1) else history

        // Последняя мессага ждёт аппрува и ничего не может исполнить: не генерируем, иначе
        // Pending-тул осиротеет, а следующий ход увидит промежуточное состояние.
        val waiting = history.lastOrNull()
        if (waiting != null && waiting.getTools().any { it.isPending } &&
            waiting.getTools().none { it.canResumeExecution }
        ) {
            Log.i(TAG, "generateText: last message has Pending tools; waiting for approval")
            return@flow
        }

        val turnTools = buildTurnTools(assistant, tools)
        // Автоподтверждение обновляется на границе шага (перед каждой проверкой аппрува), чтобы
        // выданный на паузе «Always allow» сработал без второго промпта.
        val autoApproved = mutableMapOf<String, Boolean>()
        suspend fun refreshAutoApproved() {
            turnTools.forEach { tool -> autoApproved[tool.name] = isToolAutoApproved(tool.name) }
        }

        val guardState = ToolGuardState(
            json = json,
            turnStartMs = SystemClock.elapsedRealtime(),
            turnClock = SystemClock::elapsedRealtime,
            trace = { line -> Log.d(TAG, line) },
        )
        // Счётчики loop-guard продолжаются с того, что уже исполнено в этом ходе: после паузы
        // на аппрув и resume модель не получает чистый лист.
        guardState.seedFromHistory(history)

        val requestPrefix = arrayListOf<UIMessage>().apply { addAll(turnHistory) }
        var stepsGenerated = 0
        var lastAssistant: UIMessage? = if (resumed) history.last() else null

        // Префикс хода + текущая мессага — та же форма чанка, что ждёт `ChatService`.
        suspend fun publish(messages: List<UIMessage>) = emit(GenerationChunk.Messages(messages))

        val hooks = object : AgentHooks {
            override suspend fun pendingParts(): List<UIMessagePart> = takePendingParts()

            override suspend fun prepareStep(stepMessages: List<UIMessage>): StepRequest {
                // На первом шаге ассистентской мессаги ещё нет: upstream кладёт в конец историю,
                // а новую мессагу создаёт сам. На resume последняя мессага приходит как текущая.
                val current = stepMessages.getOrNull(turnHistory.size)
                onBeforeModelRequest()

                // Компакция — только после реально выполненного шага с тулами: до первого
                // запроса сжимать нечего, а на resume это стоило бы лишнего запроса.
                if (stepsGenerated > 0) {
                    val compactedHistory = onAfterToolExecution(requestPrefix + listOfNotNull(current))
                    if (compactedHistory != null) {
                        Log.i(TAG, "prepareStep: replacing request history after tool execution")
                        requestPrefix.clear()
                        requestPrefix.addAll(compactedHistory.filterNot { it.id == current?.id })
                    }
                }

                val step = buildAgentStep(
                    context = context,
                    settings = settings,
                    assistant = assistant,
                    model = model,
                    systemPromptBuilder = systemPromptBuilder,
                    conversationRepository = conversationRepo,
                    conversationId = sessionId,
                    conversationSystemPrompt = conversationSystemPrompt,
                    systemAddendum = systemAddendum,
                    memories = memories ?: emptyList(),
                    tools = turnTools,
                    messages = requestPrefix + listOfNotNull(current),
                    transformers = inputTransformers,
                    processingStatus = processingStatus,
                    conversationModeInjectionIds = conversationModeInjectionIds,
                    conversationLorebookIds = conversationLorebookIds,
                    workspaceCwd = workspaceCwd,
                )
                aiLoggingManager.addLog(
                    AILogging.Generation(
                        params = step.params,
                        messages = step.messages,
                        providerSetting = providerSetting,
                        stream = assistant.streamOutput,
                    )
                )
                return step
            }

            override suspend fun previewStep(message: UIMessage, newPartsFrom: Int): UIMessage =
                message.transformNewParts(newPartsFrom) {
                    it.visualTransforms(outputTransformers, context, model, assistant, settings)
                }

            override suspend fun finishStep(message: UIMessage, newPartsFrom: Int): UIMessage {
                stepsGenerated++
                // finishedAt ставит сам AgentLoop; здесь — только форковые выходные трансформации.
                return message.transformNewParts(newPartsFrom) {
                    it.transforms(outputTransformers, context, model, assistant, settings)
                        .visualTransforms(outputTransformers, context, model, assistant, settings)
                        .onGenerationFinish(outputTransformers, context, model, assistant, settings)
                }
            }

            override suspend fun shouldContinue(steps: Int): Boolean {
                refreshAutoApproved()
                if (steps == 0) return true
                // Второй рубеж после maxSteps: без него модель, находящая всё новые тулы
                // (каждый в рамках loop-guard), может работать часами.
                val elapsedMs = guardState.elapsedMs()
                if (elapsedMs > ToolRuntimeLimits.turnBudgetMs) {
                    Log.w(
                        TAG,
                        "generateText: wall-clock cap (${ToolRuntimeLimits.turnBudgetMs}ms) hit at " +
                            "step #$steps; force-ending turn",
                    )
                    return false
                }
                // Повторные срабатывания loop-guard означают, что модель бьётся в страж и
                // перебирает тулы: после N раз ход просто заканчивается.
                if (guardState.loopGuardTrips >= MAX_LOOP_GUARD_TRIPS_PER_TURN) {
                    Log.w(
                        TAG,
                        "generateText: loop-guard tripped ${guardState.loopGuardTrips} times this " +
                            "turn; force-ending",
                    )
                    return false
                }
                return true
            }

            override suspend fun beforeToolExecute(tool: UIMessagePart.Tool): UIMessagePart.Tool {
                if (BuildConfig.DEBUG) {
                    Log.i(
                        TAG,
                        "generateText: executing tool ${tool.toolName}: ${redactSecrets(tool.inputAsJson())}",
                    )
                }
                return prepareToolForExecution(tool)
            }
        }

        val request = AgentRequest(
            // Прокси ловит пустой стрим и обрыв после осмысленного вывода, превращая их в
            // исключения, на которые отвечает форковый предикат ретраев.
            provider = RetryingProvider(provider),
            providerSetting = providerSetting,
            messages = history,
            tools = guardedTools(
                tools = turnTools,
                ctx = ToolGuardContext(
                    state = guardState,
                    hasShellAccess = turnTools.any { it.name == "workspace_shell" },
                    filesDir = context.filesDir,
                    isAutoApproved = { toolName -> autoApproved[toolName] == true },
                ),
            ),
            stream = assistant.streamOutput,
            maxSteps = maxSteps,
            retry = forkRetryPolicy(settings),
        )

        try {
            runAgent(request, hooks).collect { event ->
                when (event) {
                    is AgentEvent.MessageUpdated -> {
                        processingStatus.value = null
                        lastAssistant = event.message
                        publish(requestPrefix + event.message)
                    }

                    is AgentEvent.Retrying -> {
                        processingStatus.value = retryStatusText(
                            retryNumber = event.attempt.retry.toLong(),
                            maxRetries = event.attempt.maxRetries,
                            failure = event.attempt.cause,
                        )
                    }

                    is AgentEvent.Finished -> {
                        lastAssistant = event.message
                        if (event.reason == AgentFinishReason.StepLimitReached) {
                            Log.i(TAG, "generateText: turn ended by the step limit")
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) {
                // Остановка посреди хода должна оставить ассистентскую мессагу в том же виде,
                // что и обычное завершение (например, закрытый think-блок), иначе
                // stopGeneration сохранит форму, которую приложение больше нигде не создаёт.
                withdrawOnCancellation(
                    publish = { publish(it) },
                    prefix = requestPrefix,
                    message = lastAssistant,
                    outputTransformers = outputTransformers,
                    assistant = assistant,
                    settings = settings,
                    model = model,
                )
                throw t
            }
            failInterruptedTools(
                publish = { publish(it) },
                prefix = requestPrefix,
                message = lastAssistant,
                failure = t,
            )
            throw t
        }
    }
        .onStart {
            // Сброс навигации за ход и оверлей: пользователь должен видеть, что автоматизация
            // идёт, даже когда агент запущен из Telegram.
            AgentTurnTracker.reset()
            AgentOverlay.show(context)
        }
        .onCompletion {
            AgentOverlay.hide(context)
            handleAutoReturnAfterTurn()
        }
        .flowOn(Dispatchers.IO)

    /**
     * Replay safety: тул, который был Approved и начал исполнение, но не оставил вывода
     * (процесс убили посреди вызова), на повторе исполнился бы второй раз — двойное списание,
     * повторная отправка, перезапись файла. Переводим его в `Denied`, чтобы модель увидела
     * детерминированный ответ и сама решила, повторять ли вызов.
     */
    private fun replaySafe(message: UIMessage): UIMessage {
        val parts = message.parts.map { part ->
            if (part is UIMessagePart.Tool && part.isInterruptedAttempt) {
                Log.w(
                    TAG,
                    "replay: ${part.toolName} (${part.toolCallId}) had executionStartedAt set with " +
                        "empty output → Denied(interrupted_unknown_outcome)",
                )
                part.copy(
                    approvalState = ToolApprovalState.Denied(
                        "interrupted_unknown_outcome: a previous attempt to execute this tool started " +
                            "but did not complete (process killed mid-execute). The side effect MAY OR " +
                            "MAY NOT have happened. Verify the target state before retrying — do not " +
                            "blindly re-run the same call."
                    )
                )
            } else {
                part
            }
        }
        return if (parts == message.parts) message else message.copy(parts = parts)
    }

    /** Memory-тулы собираются один раз за ход: сами тулы читают репозиторий живьём. */
    private fun buildTurnTools(assistant: Assistant, tools: List<Tool>): List<Tool> =
        buildList {
            if (assistant.enableMemory) {
                addAll(buildMemoryTools(repository = memoryRepo, assistantId = assistant.memoryId))
            }
            addAll(tools)
            // Фабрика тоже добавляет память, когда enableMemory включён: без дедупликации
            // модель получала два объявления memory_read/memory_write за один ход, и часть
            // провайдеров на этом спотыкалась. Первое объявление (из этого хода) выигрывает.
        }.distinctBy { it.name }

    /**
     * Падение шага оставляет тулы в промежуточном состоянии (`Auto`/`Pending`) — на повторе
     * разговор придёт с неисполненными вызовами и downstream-фильтры поведут себя странно.
     * Переводим их в `Denied` с конвертом `generation_failed`, чтобы форма была однозначной.
     */
    private suspend fun failInterruptedTools(
        publish: suspend (List<UIMessage>) -> Unit,
        prefix: List<UIMessage>,
        message: UIMessage?,
        failure: Throwable,
    ) {
        val last = message ?: return
        val parts = last.parts.map { part ->
            if (part is UIMessagePart.Tool &&
                (part.approvalState is ToolApprovalState.Auto || part.approvalState is ToolApprovalState.Pending)
            ) {
                part.copy(
                    approvalState = ToolApprovalState.Denied(
                        "generation_failed: ${failure.javaClass.simpleName}: ${failure.message.orEmpty()}"
                    )
                )
            } else {
                part
            }
        }
        if (parts == last.parts) return
        publish(prefix + last.copy(parts = parts))
    }

    /**
     * Остановка посреди хода. Корутина уже отменена, поэтому обычный suspend-вызов
     * (трансформер, emit до коллектора `ChatService` с его записями) сразу бросил бы —
     * работаем под `NonCancellable`, как и `onCompletion` в `ChatService` для этой же цели.
     *
     * Лучший вариант: emit может бросить и здесь (нижележащий канал уже закрыт), но это не
     * должно подменять исходную `CancellationException` — логируем и уходим.
     */
    private suspend fun withdrawOnCancellation(
        publish: suspend (List<UIMessage>) -> Unit,
        prefix: List<UIMessage>,
        message: UIMessage?,
        outputTransformers: List<OutputMessageTransformer>,
        assistant: Assistant,
        settings: Settings,
        model: Model,
    ) {
        val last = message ?: return
        try {
            withContext(NonCancellable) {
                val finalized = (prefix + last)
                    .visualTransforms(outputTransformers, context, model, assistant, settings)
                    .onGenerationFinish(outputTransformers, context, model, assistant, settings)
                publish(
                    finalized.dropLast(1) + finalized.last().copy(
                        finishedAt = Clock.System.now()
                            .toLocalDateTime(TimeZone.currentSystemDefault())
                    )
                )
            }
        } catch (finalizeError: Throwable) {
            // Отмена — не повод падать в финализации: вызывающий всё равно пробросит
            // исходную CancellationException, а эта запись остаётся последней на диске.
            Log.w(TAG, "generateText: cancellation finalize failed, stop proceeds without it", finalizeError)
        }
    }

    private fun retryStatusText(
        retryNumber: Long,
        maxRetries: Int,
        failure: Throwable,
    ): String = context.getString(
        R.string.chat_page_retrying,
        retryNumber,
        maxRetries,
        retryFailureReason(failure),
    )

    private fun retryFailureReason(failure: Throwable): String =
        generateSequence(failure) { it.cause }
            .mapNotNull { it.message?.trim()?.takeIf(String::isNotBlank) }
            .firstOrNull()
            ?.replace(Regex("\\s+"), " ")
            ?.take(240)
            ?: failure.javaClass.simpleName

    /**
     * Если агент ушёл из RikkaHub в этом ходе (launch_app / open_url) и пользователь всё ещё
     * в том приложении, возвращаем RikkaHub на передний план. Если пользователь сам переключился
     * — не трогаем и объясняем тостом.
     */
    private fun handleAutoReturnAfterTurn() {
        if (!AgentTurnTracker.didNavigateAway()) return
        // Возвращаем только когда агент реально управлял приложением через автоматизацию экрана.
        // Простое «открой Chrome и останься там» — это launch_app плюс текстовый ответ.
        if (!AgentTurnTracker.didAutomate()) return
        val destination = AgentTurnTracker.lastDestination()
        val currentForeground = RikkaAccessibilityService.instance
            ?.rootInActiveWindow?.packageName?.toString()

        val userSwitchedAway = destination != null
            && currentForeground != null
            && currentForeground != destination
            && currentForeground != context.packageName

        if (userSwitchedAway) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(
                    context.applicationContext,
                    "RikkaHub: skipped auto-return because you switched apps. (Safety feature)",
                    Toast.LENGTH_LONG
                ).show()
            }
            return
        }

        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            // startActivity бросает ActivityNotFoundException / SecurityException. Catching
            // Throwable здесь проглотил бы OOM и StackOverflowError.
            Log.w(TAG, "auto-return launch failed", e)
        }
    }
}

@Serializable
sealed interface GenerationChunk {
    data class Messages(
        val messages: List<UIMessage>
    ) : GenerationChunk
}
