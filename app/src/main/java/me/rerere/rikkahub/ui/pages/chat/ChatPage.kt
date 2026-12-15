package me.rerere.rikkahub.ui.pages.chat

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowDpSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.ui.toast.ToastType
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.LeftToRightListBullet
import me.rerere.hugeicons.stroke.Menu03
import me.rerere.hugeicons.stroke.MessageAdd01
import me.rerere.hugeicons.stroke.MoreVertical
import me.rerere.hugeicons.stroke.Share04
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.ChatScrollMode
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getSelectedASRProvider
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.service.BackgroundShellStatus
import me.rerere.rikkahub.service.ChatError
import me.rerere.rikkahub.service.SessionActivity
import me.rerere.rikkahub.ui.components.ai.BackgroundTasksSheet
import me.rerere.rikkahub.ui.components.ai.ChatAttachmentPickerActions
import me.rerere.rikkahub.ui.components.ai.ChatInput
import me.rerere.rikkahub.ui.components.ai.ChatTopBarCapsule
import me.rerere.rikkahub.ui.components.ai.FilesPicker
import me.rerere.rikkahub.ui.components.ai.SearchMode
import me.rerere.rikkahub.ui.components.ai.completion.WorkspaceCompletionProvider
import me.rerere.rikkahub.ui.components.ai.rememberChatAttachmentPickerActions
import me.rerere.rikkahub.ui.components.glass.GlassLayerBudget
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassChromeSource
import me.rerere.rikkahub.ui.components.glass.glassPageSource
import me.rerere.rikkahub.ui.components.glass.glassSamplingLayerBudget
import me.rerere.rikkahub.ui.components.glass.rememberGlassPolicy
import me.rerere.rikkahub.ui.components.glass.rememberPageGlassLayerBudget
import me.rerere.rikkahub.ui.components.glass.rememberSceneBackdrop
import me.rerere.rikkahub.ui.components.glass.LocalGlassLayerBudget
import me.rerere.rikkahub.ui.components.glass.LocalPageGlassLayerBudget
import me.rerere.rikkahub.ui.components.glass.LocalSceneBackdrop
import me.rerere.rikkahub.ui.components.ui.GlassConfirmDialog
import me.rerere.rikkahub.ui.components.ui.GlassModalBottomSheet
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.ui.theme.LocalAppearance
import me.rerere.rikkahub.ui.theme.LocalLiquidGlassBackdrop
import me.rerere.rikkahub.utils.base64Decode
import me.rerere.rikkahub.utils.navigateToChatPage
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

@Composable
fun ChatPage(id: Uuid, text: String?, files: List<Uri>, nodeId: Uuid? = null) {
    val vm: ChatVM = koinViewModel(
        parameters = {
            parametersOf(id.toString())
        }
    )
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()

    val setting by vm.settings.collectAsStateWithLifecycle()
    val conversation by vm.conversation.collectAsStateWithLifecycle()
    val loadingJob by vm.conversationJob.collectAsStateWithLifecycle()
    val processingStatus by vm.processingStatus.collectAsStateWithLifecycle()
    val currentChatModel by vm.currentChatModel.collectAsStateWithLifecycle()
    val assistant by vm.assistant.collectAsStateWithLifecycle()
    val errors by vm.errors.collectAsStateWithLifecycle()

    // 新会话发出第一条消息前，跟随抽屉当前选中的文件夹（#2133）
    val drawerVm: ChatDrawerVM = koinViewModel(viewModelStoreOwner = LocalContext.current as ComponentActivity)
    val selectedFolderId by drawerVm.selectedFolderId.collectAsStateWithLifecycle()
    LaunchedEffect(selectedFolderId) {
        vm.updateDraftFolder(selectedFolderId)
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // Handle back press when drawer is open
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch {
            drawerState.close()
        }
    }

    // Clear input focus so popup transitions cannot reopen the keyboard.
    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            focusManager.clearFocus(force = true)
            softwareKeyboardController?.hide()
        }
    }

    @Suppress("DEPRECATION")  // LocalWindowInfo replaces this in a future Compose bump
    val windowAdaptiveInfo = currentWindowDpSize()
    val isBigScreen =
        windowAdaptiveInfo.width > windowAdaptiveInfo.height && windowAdaptiveInfo.width >= 1100.dp

    // 进入大屏（永久抽屉）模式时重置抽屉状态为关闭，
    // 避免从横屏旋转回竖屏后，模态抽屉残留为打开状态且无法关闭（#1304）
    LaunchedEffect(isBigScreen) {
        if (isBigScreen && drawerState.isOpen) {
            drawerState.close()
        }
    }

    val startVoiceMode = rememberVoiceModeStarter(vm, setting)

    val inputState = vm.inputState

    // 处理传入的 files 和 text 参数，和草稿的先后由 VM 决定
    LaunchedEffect(files, text) {
        vm.applyIncomingContent(files, text?.base64Decode())
    }

    val chatListState = rememberLazyListState()
    LaunchedEffect(nodeId, conversation.messageNodes.size) {
        if (!vm.chatListInitialized && conversation.messageNodes.isNotEmpty()) {
            if (nodeId != null) {
                val index = conversation.messageNodes.indexOfFirst { it.id == nodeId }
                if (index >= 0) {
                    chatListState.scrollToItem(index)
                }
            } else {
                chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
            }
            vm.chatListInitialized = true
        }
    }

    when {
        isBigScreen -> {
            PermanentNavigationDrawer(
                drawerContent = {
                    ChatDrawerContent(
                        navController = navController,
                        current = conversation,
                        vm = vm,
                        settings = setting
                    )
                }
            ) {
                ChatPageContent(
                    onStartVoiceMode = startVoiceMode,
                    inputState = inputState,
                    loadingJob = loadingJob,
                    processingStatus = processingStatus,
                    setting = setting,
                    conversation = conversation,
                    drawerState = drawerState,
                    navController = navController,
                    vm = vm,
                    chatListState = chatListState,
                    assistant = assistant,
                    currentChatModel = currentChatModel,
                    bigScreen = true,
                    errors = errors,
                    onDismissError = { vm.dismissError(it) },
                    onClearAllErrors = { vm.clearAllErrors() },
                )
            }
        }

        else -> {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ChatDrawerContent(
                        navController = navController,
                        current = conversation,
                        vm = vm,
                        settings = setting
                    )
                }
            ) {
                ChatPageContent(
                    onStartVoiceMode = startVoiceMode,
                    inputState = inputState,
                    loadingJob = loadingJob,
                    processingStatus = processingStatus,
                    setting = setting,
                    conversation = conversation,
                    drawerState = drawerState,
                    navController = navController,
                    vm = vm,
                    chatListState = chatListState,
                    assistant = assistant,
                    currentChatModel = currentChatModel,
                    bigScreen = false,
                    errors = errors,
                    onDismissError = { vm.dismissError(it) },
                    onClearAllErrors = { vm.clearAllErrors() },
                )
            }
            BackHandler(drawerState.isOpen) {
                scope.launch { drawerState.close() }
            }
        }
    }
}

@Composable
private fun ChatPageContent(
    onStartVoiceMode: () -> Unit,
    inputState: ChatInputState,
    loadingJob: Job?,
    processingStatus: String? = null,
    setting: Settings,
    bigScreen: Boolean,
    conversation: Conversation,
    drawerState: DrawerState,
    navController: Navigator,
    vm: ChatVM,
    chatListState: LazyListState,
    assistant: Assistant,
    currentChatModel: Model?,
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val context = LocalContext.current
    val workspaceRepository: WorkspaceRepository = koinInject()
    val sessionActivity by vm.sessionActivity.collectAsStateWithLifecycle()

    var previewMode by rememberSaveable { mutableStateOf(false) }
    val selectionState = rememberChatSelectionState()
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val hazeState = rememberHazeState()
    val appearance = LocalAppearance.current
    val glassPolicy = rememberGlassPolicy()
    // Два снапшота сцены (спека §4.7):
    //   page   — только фон страницы: под карточками и кнопками, которые лежат в контенте;
    //   chrome — фон + прокручиваемый контент: под капсулами и панелью ввода.
    // Гейт по API/шейдеру живёт внутри rememberSceneBackdrop: при glassLevel = 0, выключенном
    // scope или API < 33 оба поля null, и в дереве нет ни одного layerBackdrop.
    val scene = rememberSceneBackdrop(
        page = glassPolicy.recordingPageSnapshot,
        chrome = glassPolicy.recordingSnapshot,
    )
    // Хром действительно записывается: тогда haze — вторая полная запись кадра, он не нужен.
    // isLiquidGlassSupported здесь больше не проверяется руками: снапшот уже учитывает и версию,
    // и то, скомпилировался ли шейдер.
    val chromeRecorded = scene.chrome != null
    // 玻璃的采样配额：顶栏两个胶囊 + 输入面板就是三层，再多也不可能有（只有 BAR 会采样）。
    // Ключ здесь — ёмкость, а не scope: у BARS/SURFACES/FULL она одинаковая, а по enum
    // бюджет пересоздавался на каждое переключение области и все слоты страницы
    // перезахватывались заново (LocalGlassLayerBudget менял значение → все стеклянные узлы).
    val glassCapacity = glassSamplingLayerBudget(appearance.glassScope)
    val glassLayerBudget = remember(glassCapacity) { GlassLayerBudget(glassCapacity) }
    // Вторая квота — карточки/кнопки: проход размером с карточку, а не с экран (см. GlassPolicy.kt)
    val pageLayerBudget = rememberPageGlassLayerBudget(glassPolicy)
    var showFilesSheet by remember { mutableStateOf(false) }
    val attachmentPickerActions = rememberChatAttachmentPickerActions(
        inputState = inputState,
        setting = setting,
        onAttachmentAdded = { showFilesSheet = false },
    )
    val allowAudioVideoAttachments =
        currentChatModel?.findProvider(setting.providers) is ProviderSetting.Google

    val completionProviders = remember(assistant.workspaceId, conversation.workspaceCwd, workspaceRepository) {
        assistant.workspaceId?.let { workspaceId ->
            listOf(
                WorkspaceCompletionProvider(
                    workspaceId = workspaceId.toString(),
                    repository = workspaceRepository,
                    currentCwd = conversation.workspaceCwd,
                )
            )
        }.orEmpty()
    }

    // 列表滚到标题栏下面时才显示胶囊背景，空页面或在顶部时按钮直接浮在背景上
    // 概览页有自己的列表，切过去后跟着它判断
    val previewListState = rememberLazyListState()
    val chatScrollAnchor = remember(setting.displaySetting.chatScrollMode) {
        ChatScrollAnchorState(followReply = setting.displaySetting.chatScrollMode == ChatScrollMode.FOLLOW_REPLY)
    }
    val listScrolledUnderTopBar by remember(chatListState, previewListState) {
        derivedStateOf {
            if (previewMode) previewListState.canScrollBackward else chatListState.canScrollBackward
        }
    }

    TTSAutoPlay(vm = vm, setting = setting, conversation = conversation)

    BackHandler(previewMode) {
        previewMode = false
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        CompositionLocalProvider(
            LocalLiquidGlassBackdrop provides scene.chrome,
            LocalSceneBackdrop provides scene,
            LocalGlassLayerBudget provides glassLayerBudget,
            LocalPageGlassLayerBudget provides pageLayerBudget,
        ) {
            Scaffold(
                topBar = {
                    TopBar(
                        settings = setting,
                        assistant = assistant,
                        chatModel = currentChatModel,
                        conversation = conversation,
                        bigScreen = bigScreen,
                        drawerState = drawerState,
                        hazeState = hazeState,
                        showCapsuleBackground = listScrolledUnderTopBar,
                        onNewChat = {
                            navigateToChatPage(navController)
                        },
                        onShowOverview = {
                            selectionState.selecting = false
                            previewMode = true
                        },
                        onExport = {
                            // 跟消息上的分享一样进入多选，默认全选，用户可以再挑
                            previewMode = false
                            selectionState.start(conversation.messageNodes.map { it.id })
                        },
                        onDelete = {
                            showDeleteConfirm = true
                        },
                    )
                },
                bottomBar = {
                    val messageQueue by vm.messageQueue.collectAsStateWithLifecycle()
                    val voiceState by vm.voiceSession.state.collectAsStateWithLifecycle()
                    val backgroundTasks by vm.backgroundTasks.collectAsStateWithLifecycle()
                    var showBackgroundTasks by remember { mutableStateOf(false) }
                    if (showBackgroundTasks) {
                        BackgroundTasksSheet(
                            tasks = backgroundTasks,
                            onStop = vm::stopBackgroundTask,
                            onDismiss = { showBackgroundTasks = false },
                        )
                    }
                    ChatInput(
                        onStartVoiceMode = onStartVoiceMode,
                        voiceState = voiceState,
                        onStopVoiceMode = vm.voiceSession::stop,
                        state = inputState,
                        messageQueue = messageQueue,
                        onRemoveQueuedMessage = vm::removeQueuedMessage,
                        onBeginEditQueuedMessage = vm::beginEditQueuedMessage,
                        onFinishEditQueuedMessage = vm::finishEditQueuedMessage,
                        onResumeMessageQueue = vm::resumeMessageQueue,
                        runningBackgroundTasks = backgroundTasks.count { it.status == BackgroundShellStatus.RUNNING },
                        onShowBackgroundTasks = { showBackgroundTasks = true },
                        loading = loadingJob != null,
                        settings = setting,
                        assistant = assistant,
                        chatModel = currentChatModel,
                        hazeState = hazeState,
                        completionProviders = completionProviders,
                        onCancelClick = {
                            vm.stopGeneration()
                        },
                        onSendClick = {
                            if (currentChatModel == null) {
                                toaster.show(
                                    context.getString(R.string.chat_select_model_first),
                                    type = ToastType.Error,
                                )
                                return@ChatInput
                            }
                            if (inputState.isEditing()) {
                                vm.handleMessageEdit(
                                    parts = inputState.getContents(),
                                    messageId = inputState.editingMessage!!,
                                )
                            } else {
                                chatScrollAnchor.anchorNextUserMessage(conversation.messageNodes)
                                vm.handleMessageSend(inputState.getContents())
                            }
                            inputState.clearInput()
                        },
                        onLongSendClick = {
                            if (inputState.isEditing()) {
                                vm.handleMessageEdit(
                                    parts = inputState.getContents(),
                                    messageId = inputState.editingMessage!!,
                                )
                            } else {
                                chatScrollAnchor.anchorNextUserMessage(conversation.messageNodes)
                                vm.handleMessageSend(content = inputState.getContents(), answer = false)
                            }
                            inputState.clearInput()
                        },
                        onUpdateChatModel = vm::setChatModel,
                        onUpdateAssistant = vm::updateAssistant,
                        onMoreClick = {
                            showFilesSheet = true
                        },
                    )
                },
                containerColor = Color.Transparent,
            ) { innerPadding ->
                // Два取样-слоя, вложенных друг в друга:
                //   chrome (внешний) — фон + список: под капсулами и панелью ввода;
                //   page  (внутренний) — ТОЛЬКО компонент фона: под карточками и кнопками,
                //                        которые лежат в списке и не должны видеть сами себя.
                // Scaffold 的 bottomBar / topBar 是更高 zIndex 的独立图层，画在这层之后，
                // 所以输入框和顶部胶囊采到的就是「真的从玻璃下面滚过去的内容」，而不是一块纯色。
                // 快照里绝不能包含玻璃层自己，否则就是自己采样自己——输入框因此留在 Scaffold 槽位里。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // 两种取样层互斥：玻璃走层快照，没开玻璃（或系统太老）才走 haze，
                        // 不要同时录两遍整页内容
                        .then(
                            if (chromeRecorded) {
                                Modifier.glassChromeSource(scene)
                            } else {
                                Modifier.hazeSource(hazeState)
                            }
                        ),
                ) {
                    // Внутренний слой: в него попадает только фон. AssistantBackground не знает
                    // ни про снапшоты, ни про стекло — запись включает вызывающий (это его дерево).
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .glassPageSource(scene),
                    ) {
                        AssistantBackground(setting = setting, modifier = Modifier.fillMaxSize())
                    }
                    ChatList(
                        hazeSourceEnabled = !chromeRecorded,
                        innerPadding = innerPadding,
                        conversation = conversation,
                        state = chatListState,
                        previewListState = previewListState,
                        selectionState = selectionState,
                        scrollAnchor = chatScrollAnchor,
                        loading = loadingJob != null,
                        compressing = sessionActivity == SessionActivity.Compressing,
                        processingStatus = processingStatus,
                        previewMode = previewMode,
                        onPreviewModeChange = { previewMode = it },
                        settings = setting,
                        hazeState = hazeState,
                        errors = errors,
                        onDismissError = onDismissError,
                        onClearAllErrors = onClearAllErrors,
                        onRegenerate = {
                            chatScrollAnchor.anchorTurnOf(conversation.messageNodes, it.id)
                            vm.regenerateAtMessage(it)
                        },
                        onEdit = {
                            inputState.editingMessage = it.id
                            inputState.setContents(it.parts)
                        },
                        onForkMessage = {
                            scope.launch {
                                val fork = vm.forkMessage(message = it)
                                navigateToChatPage(navController, chatId = fork.id)
                            }
                        },
                        onDelete = {
                            if (loadingJob != null) {
                                vm.showDeleteBlockedWhileGeneratingError()
                            } else {
                                vm.deleteMessage(it)
                            }
                        },
                        onUpdateMessage = { newNode ->
                            vm.selectMessageNode(newNode.id, newNode.selectIndex)
                        },
                        onClickSuggestion = { suggestion ->
                            inputState.exitEditing()
                            inputState.setMessageText(suggestion)
                        },
                        onTranslate = { message, locale ->
                            vm.translateMessage(message, locale)
                        },
                        onClearTranslation = { message ->
                            vm.clearTranslationField(message.id)
                        },
                        onJumpToMessage = { index ->
                            previewMode = false
                            scope.launch {
                                chatListState.requestScrollToItem(index)
                            }
                        },
                        onToolApproval = { toolCallId, approved, reason, scope, toolName ->
                            vm.handleToolApproval(toolCallId, approved, reason, scope, toolName)
                        },
                        onToolAnswer = { toolCallId, answer ->
                            vm.handleToolAnswer(toolCallId, answer)
                        },
                        onRerunTool = { toolCallId ->
                            vm.rerunTool(toolCallId)
                        },
                        onToggleFavorite = { node ->
                            vm.toggleMessageFavorite(node)
                        },
                        onConversationSystemPromptChange = { newPrompt ->
                            vm.updateConversationSystemPrompt(newPrompt)
                        },
                    )
                }
            }
        }

        GlassConfirmDialog(
            show = showDeleteConfirm,
            title = stringResource(R.string.confirm_delete),
            confirmText = stringResource(R.string.delete),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                showDeleteConfirm = false
                scope.launch {
                    vm.deleteConversation(conversation).join()
                    navigateToChatPage(navController)
                }
            },
            onDismiss = { showDeleteConfirm = false },
            text = { Text(stringResource(R.string.chat_page_delete_conversation_confirm)) },
        )

        if (showFilesSheet) {
            ChatFilesPickerSheet(
                inputState = inputState,
                setting = setting,
                conversation = conversation,
                assistant = assistant,
                chatModel = currentChatModel,
                vm = vm,
                attachmentPickerActions = attachmentPickerActions,
                onStartVoiceMode = onStartVoiceMode,
                onDismiss = { showFilesSheet = false },
            )
        }
    }
}

@Composable
private fun ChatFilesPickerSheet(
    inputState: ChatInputState,
    setting: Settings,
    conversation: Conversation,
    assistant: Assistant,
    chatModel: Model?,
    vm: ChatVM,
    attachmentPickerActions: ChatAttachmentPickerActions,
    onStartVoiceMode: () -> Unit,
    onDismiss: () -> Unit,
) {
    val voiceState by vm.voiceSession.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var showCompressDialog by remember { mutableStateOf(false) }

    fun dismissAll() {
        showCompressDialog = false
        onDismiss()
    }

    val filesSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    // 底部弹窗在独立 window 里，采不到页面快照：走 PANEL 的「底色 + 亮边」玻璃，不假装有折射
    GlassModalBottomSheet(
        sheetState = filesSheetState,
        onDismissRequest = { dismissAll() },
    ) {
        FilesPicker(
            conversation = conversation,
            state = inputState,
            assistant = assistant,
            chatModel = chatModel,
            mcpManager = vm.mcpManager,
            onCompressContext = vm::handleCompressContext,
            onUpdateAssistant = vm::updateAssistant,
            onUpdateWorkspaceCwd = vm::updateWorkspaceCwd,
            onUpdateSearchMode = { mode ->
                vm.updateSearch(
                    enableWebSearch = mode == SearchMode.LOCAL,
                    builtInSearch = mode == SearchMode.BUILT_IN,
                )
            },
            onUpdateSearchService = { index ->
                vm.updateSettings { it.copy(searchServiceSelected = index) }
            },
            showCompressDialog = showCompressDialog,
            onShowCompressDialogChange = { showCompressDialog = it },
            onDismiss = { dismissAll() },
            onTakePic = attachmentPickerActions.onTakePicture,
            onPickImage = attachmentPickerActions.onPickImage,
            onPickVideo = attachmentPickerActions.onPickVideo,
            onPickAudio = attachmentPickerActions.onPickAudio,
            onPickFile = attachmentPickerActions.onPickFile,
            onSketch = attachmentPickerActions.onSketch,
            onStartVoiceMode = if (
                setting.getSelectedASRProvider()?.supportsServerVadVoiceMode == true &&
                voiceState.phase == VoicePhase.Off
            ) {
                {
                    dismissAll()
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    onStartVoiceMode()
                }
            } else null,
        )
    }
}

@Composable
private fun TopBar(
    settings: Settings,
    assistant: Assistant,
    chatModel: Model?,
    conversation: Conversation,
    drawerState: DrawerState,
    bigScreen: Boolean,
    hazeState: HazeState,
    showCapsuleBackground: Boolean,
    onNewChat: () -> Unit,
    onShowOverview: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    // 与抽屉的 Rename 菜单项共享同一个重命名对话框状态，见 ChatDrawerVM.conversationToRename
    val activity = LocalContext.current as ComponentActivity
    val drawerVm: ChatDrawerVM = koinViewModel(viewModelStoreOwner = activity)

    // 顶栏透明只在「下面真的有玻璃」时成立（`BAR` 在 scope 内且 level > 0）。
    // 玻璃关着的时候透明顶栏就是 bug：消息列表直接滚到标题底下，正文从字缝里透出来，
    // 标题和按钮都读不清。这时给它页面自己的底色 `background`——和 Scaffold 下面
    // 那颗 `Surface(color = background)` 是同一个颜色，所以看不出一条分界线。
    val barGlassOn = rememberGlassPolicy().isActiveFor(GlassTarget.BAR)

    TopAppBar(
        colors = if (barGlassOn) {
            TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
            )
        } else {
            TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
        },
        navigationIcon = {
            if (!bigScreen) {
                ChatTopBarCapsule(
                    hazeState = hazeState,
                    displaySetting = settings.displaySetting,
                    showBackground = showCapsuleBackground,
                    modifier = Modifier.padding(start = 8.dp, end = 4.dp),
                ) {
                    IconButton(
                        onClick = {
                            scope.launch { drawerState.open() }
                        }
                    ) {
                        Icon(HugeIcons.Menu03, stringResource(R.string.menu))
                    }
                }
            }
        },
        title = {
            val editTitleWarning = stringResource(R.string.chat_page_edit_title_warning)
            Surface(
                onClick = {
                    if (conversation.messageNodes.isNotEmpty()) {
                        drawerVm.requestRenameConversation(conversation)
                    } else {
                        toaster.show(editTitleWarning, type = ToastType.Warning)
                    }
                },
                color = Color.Transparent,
            ) {
                // Заголовок ровно в две строки: имя и подпись модели. Обе строки меряются
                // шириной слота (`fillMaxWidth`) и не переносятся (`softWrap = false`), поэтому
                // длинный заголовок режется эллипсисом по краю, а не наезжает на подпись.
                // `lineHeight` задан явно у мелкой подписи: при 8.sp унаследованный межстрочный
                // интервал больше самой строки, и без него две строки визуально слипаются.
                Column(modifier = Modifier.fillMaxWidth()) {
                    val provider = chatModel?.findProvider(providers = settings.providers, checkOverwrite = false)
                    Text(
                        text = conversation.title.ifBlank { stringResource(R.string.chat_page_new_chat) },
                        maxLines = 1,
                        softWrap = false,
                        style = MaterialTheme.typography.bodyMedium,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (chatModel != null && provider != null) {
                        Text(
                            text = "${assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }} / ${chatModel.displayName} (${provider.name})",
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1,
                            softWrap = false,
                            color = LocalContentColor.current.copy(0.65f),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                                lineHeight = 12.sp,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        actions = {
            ChatTopBarCapsule(
                hazeState = hazeState,
                displaySetting = settings.displaySetting,
                showBackground = showCapsuleBackground,
                modifier = Modifier.padding(start = 4.dp, end = 8.dp),
            ) {
                IconButton(
                    onClick = {
                        onNewChat()
                    }
                ) {
                    Icon(HugeIcons.MessageAdd01, stringResource(R.string.chat_page_new_message))
                }
                ChatPageMenu(
                    enabled = conversation.messageNodes.isNotEmpty(),
                    onShowOverview = onShowOverview,
                    onExport = onExport,
                    onDelete = onDelete,
                )
            }
        },
    )
}

// 顶栏右侧的会话菜单；空对话没有内容可概览、导出或删除，菜单项全部置灰
@Composable
private fun ChatPageMenu(
    enabled: Boolean,
    onShowOverview: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    @Composable
    fun MenuItem(
        text: String,
        icon: ImageVector,
        index: Int,
        count: Int,
        destructive: Boolean = false,
        onClick: () -> Unit,
    ) {
        DropdownMenuItem(
            text = { Text(text) },
            onClick = {
                expanded = false
                onClick()
            },
            shape = MenuDefaults.itemShape(index = index, count = count).shape,
            leadingIcon = { Icon(icon, contentDescription = null) },
            enabled = enabled,
            colors = if (destructive) {
                val errorColor = MaterialTheme.colorScheme.error
                MenuDefaults.itemColors(textColor = errorColor, leadingIconColor = errorColor)
            } else {
                MenuDefaults.itemColors()
            },
        )
    }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(HugeIcons.MoreVertical, stringResource(R.string.more_options))
        }
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 2)) {
                MenuItem(
                    text = stringResource(R.string.chat_page_conversation_map),
                    icon = HugeIcons.LeftToRightListBullet,
                    index = 0,
                    count = 2,
                    onClick = onShowOverview,
                )
                MenuItem(
                    text = stringResource(R.string.export_title),
                    icon = HugeIcons.Share04,
                    index = 1,
                    count = 2,
                    onClick = onExport,
                )
            }
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 1, count = 2)) {
                MenuItem(
                    text = stringResource(R.string.delete),
                    icon = HugeIcons.Delete01,
                    index = 0,
                    count = 1,
                    destructive = true,
                    onClick = onDelete,
                )
            }
        }
    }
}
