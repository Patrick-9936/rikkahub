package me.rerere.rikkahub.ui.pages.setting

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassSurfaceFor
import me.rerere.rikkahub.ui.components.glass.rememberPanelPolicy
import me.rerere.rikkahub.ui.components.ui.GlassModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.ui.toast.ToastType
import me.rerere.ui.toast.ToasterState
import kotlin.uuid.Uuid
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.QuotaQuery
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.Camera01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.FileImport
import me.rerere.hugeicons.stroke.Image02
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Sparkles
import me.rerere.hugeicons.stroke.Tick02
import me.rerere.hugeicons.stroke.Wrench01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.ui.QRCodeScannerDialog
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.RECOMMENDED_PROVIDERS
import me.rerere.rikkahub.data.datastore.getCurrentChatModel
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.AutoAIIcon
import me.rerere.rikkahub.ui.components.ui.ItemAction
import me.rerere.rikkahub.ui.components.ui.ItemActionMenu
import me.rerere.rikkahub.ui.components.ui.Tag
import me.rerere.rikkahub.ui.components.ui.TagType
import me.rerere.rikkahub.ui.components.ui.cardGroupItemShape
import me.rerere.rikkahub.ui.theme.LocalListItemStyle
import me.rerere.rikkahub.ui.components.ui.decodeProviderSetting
import me.rerere.rikkahub.ui.components.ui.longPressReorder
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.hooks.useEditState
import me.rerere.rikkahub.ui.pages.setting.components.ProviderConfigure
import me.rerere.rikkahub.ui.pages.setting.components.ProviderEditSheet
import me.rerere.rikkahub.ui.pages.setting.components.ProviderMascotHint
import me.rerere.rikkahub.ui.pages.setting.components.ProviderRequirement
import me.rerere.rikkahub.ui.pages.setting.components.trimmedForSave
import me.rerere.rikkahub.ui.pages.setting.components.isReadyToEnable
import me.rerere.rikkahub.ui.pages.onboarding.MascotGlow
import me.rerere.rikkahub.ui.pages.onboarding.MascotState
import me.rerere.rikkahub.ui.pages.onboarding.RikkaMascot
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.ImageUtils
import me.rerere.rikkahub.utils.plus
import me.rerere.ui.components.RikkaConfirmDialog
import org.koin.androidx.compose.koinViewModel
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import androidx.compose.material3.FilledTonalIconButton
import me.rerere.hugeicons.stroke.ArrowRight01

@Composable
fun SettingProviderPage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val navController = LocalNavController.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val toaster = LocalToaster.current
    val enabledToast = stringResource(R.string.setting_provider_page_enabled_toast)
    var searchQuery by remember { mutableStateOf("") }
    var showAddSheet by remember { mutableStateOf(false) }
    // «Начнём с OpenAI» из пустого состояния: шит со списком не нужен, открываем форму сразу
    var startWith by remember { mutableStateOf<ProviderSetting?>(null) }
    val presets = rememberQuickAddProviders()
    val lazyListState = rememberLazyListState()
    var providerToDelete by remember { mutableStateOf<ProviderSetting?>(null) }
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        val newProviders = settings.providers.toMutableList().apply {
            add(to.index, removeAt(from.index))
        }
        vm.updateSettings(settings.copy(providers = newProviders))
    }

    val filteredProviders = remember(settings.providers, searchQuery) {
        if (searchQuery.isBlank()) {
            settings.providers
        } else {
            settings.providers.filter { provider ->
                provider.name.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    // 设置是异步写入的，等新提供商真正出现在列表里再滚过去；新建时会跳详情页，所以要能跨页面保存
    var pendingScrollId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(pendingScrollId, filteredProviders) {
        val id = pendingScrollId ?: return@LaunchedEffect
        val index = filteredProviders.indexOfFirst { it.id.toString() == id }
        if (index >= 0) {
            lazyListState.animateScrollToItem(index)
            pendingScrollId = null
        }
    }

    fun addProvider(provider: ProviderSetting) {
        // 搜索词可能把新提供商过滤掉
        searchQuery = ""
        pendingScrollId = provider.id.toString()
        vm.updateSettings { latest ->
            // 连点时第二次写入已经能看到第一次的结果，避免出现重复 id
            if (latest.providers.any { it.id == provider.id }) return@updateSettings latest
            latest.copy(providers = listOf(provider) + latest.providers)
        }
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(text = stringResource(R.string.setting_provider_page_title))
                },
                navigationIcon = {
                    BackButton()
                },
                actions = {
                    // 推荐提供商保留固定 id，读盘后才能按 id 补回不落盘的描述
                    RecommendProviderButton(
                        addedIds = settings.providers.map { it.id }.toSet(),
                    ) { provider ->
                        addProvider(provider.copyProvider())
                    }
                    ImportProviderButton {
                        addProvider(it.copyProvider(Uuid.random()))
                    }
                    AddProviderButton { showAddSheet = true }
                },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.topBarColors.containerColor,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text(stringResource(R.string.setting_provider_page_search_providers)) },
                leadingIcon = {
                    Icon(HugeIcons.Search01, contentDescription = null)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(HugeIcons.Cancel01, contentDescription = stringResource(R.string.accessibility_clear_text))
                        }
                    }
                },
                singleLine = true,
                shape = CircleShape,
            )

            // Провайдер и модель — разные вещи, и без второй чат не ответит. «Включён» здесь
            // значит «включён и заполнен»: у встроенных провайдеров тумблер может стоять, а
            // ключа не быть, и подсказка нужна именно в этом случае.
            val hasUsableProvider = settings.providers.any { it.enabled && it.isReadyToEnable() }
            val hasChatModel = settings.getCurrentChatModel() != null
            if (searchQuery.isBlank()) {
                if (!hasUsableProvider) {
                    ProviderEmptyState(
                        onStartWithOpenAI = { startWith = presets.first().build() },
                        onAddProvider = { showAddSheet = true },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                } else if (!hasChatModel) {
                    ProviderMascotHint(
                        state = MascotState.Pointing,
                        text = stringResource(R.string.setting_provider_page_rikka_no_model),
                        actionLabel = stringResource(R.string.setting_provider_page_rikka_show_models),
                        onAction = { navController.navigate(Screen.SettingModels) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .imePadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp) +
                    PaddingValues(bottom = innerPadding.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                state = lazyListState,
            ) {
                items(filteredProviders, key = { it.id }) { provider ->
                    ReorderableItem(
                        state = reorderableState,
                        key = provider.id
                    ) { isDragging ->
                        ProviderItem(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(longPressReorder(isDragging, enabled = searchQuery.isBlank())),
                            provider = provider,
                            onClick = {
                                navController.navigate(Screen.SettingProviderDetail(providerId = provider.id.toString()))
                            },
                            onDelete = {
                                providerToDelete = provider
                            }
                        )
                    }
                }
            }
        }

        RikkaConfirmDialog(
            show = providerToDelete != null,
            title = stringResource(R.string.confirm_delete),
            confirmText = stringResource(R.string.delete),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                providerToDelete?.let { target ->
                    vm.updateSettings { latest ->
                        latest.copy(
                            providers = latest.providers.filter { it.id != target.id },
                            // удалённый встроенный провайдер запоминаем, иначе засев вернёт его при следующей загрузке настроек
                            deletedBuiltInProviderIds =
                                if (target.builtIn) latest.deletedBuiltInProviderIds + target.id
                                else latest.deletedBuiltInProviderIds,
                        )
                    }
                }
                providerToDelete = null
            },
            onDismiss = { providerToDelete = null },
        ) {
            Text(
                providerToDelete?.let { stringResource(R.string.setting_provider_delete_body, it.name) }
                    ?: stringResource(R.string.setting_provider_page_delete_dialog_text)
            )
        }

        AddProviderFlow(
            visible = showAddSheet,
            presets = presets,
            startWith = startWith,
            onStartWithHandled = { startWith = null },
            onDismissRequest = { showAddSheet = false },
            onAdd = { provider ->
                showAddSheet = false
                // Ключ уже ввели в диалоге — включаем сразу, иначе человек уходит со списком
                // из «Отключено» и не понимает, что провайдер готов к работе
                val enabledNow = !provider.enabled && provider.isReadyToEnable()
                addProvider(if (enabledNow) provider.copyProvider(enabled = true) else provider)
                if (enabledNow) {
                    toaster.show(enabledToast, type = ToastType.Success)
                }
                navController.navigate(Screen.SettingProviderDetail(providerId = provider.id.toString()))
            },
        )
    }
}

@Composable
private fun RecommendProviderButton(
    addedIds: Set<Uuid>,
    onAdd: (ProviderSetting) -> Unit
) {
    val toaster = LocalToaster.current
    var showSheet by remember { mutableStateOf(false) }
    val importSuccessMessage = stringResource(R.string.setting_provider_page_import_success)

    IconButton(
        onClick = { showSheet = true }
    ) {
        Icon(HugeIcons.Sparkles, contentDescription = stringResource(R.string.setting_provider_page_recommend))
    }

    if (showSheet) {
        GlassModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
            ),
            // В дереве есть LocalOverlayHost: без флага шит уходит в отдельное окно без scrim
            useOverlayHost = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.setting_provider_page_recommend),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    RECOMMENDED_PROVIDERS.fastForEachIndexed { index, provider ->
                        RecommendProviderItem(
                            provider = provider,
                            added = provider.id in addedIds,
                            shape = cardGroupItemShape(index, RECOMMENDED_PROVIDERS.size, LocalListItemStyle.current),
                            onAdd = {
                                onAdd(provider)
                                toaster.show(
                                    importSuccessMessage,
                                    type = ToastType.Success
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendProviderItem(
    provider: ProviderSetting,
    added: Boolean,
    shape: Shape,
    onAdd: () -> Unit
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AutoAIIcon(
                        name = provider.name,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = provider.name,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ProvideTextStyle(MaterialTheme.typography.labelSmall) {
                    CompositionLocalProvider(LocalContentColor provides LocalContentColor.current.copy(alpha = 0.7f)) {
                        provider.shortDescription()
                    }
                }
            }
            FilledTonalIconButton(onClick = onAdd, enabled = !added) {
                if (added) {
                    Icon(
                        HugeIcons.Tick02,
                        contentDescription = stringResource(R.string.setting_provider_page_added),
                    )
                } else {
                    Icon(HugeIcons.Add01, contentDescription = stringResource(R.string.setting_provider_page_add))
                }
            }
        }
    }
}

@Composable
private fun ImportProviderButton(
    onAdd: (ProviderSetting) -> Unit
) {
    val toaster = LocalToaster.current
    val context = LocalContext.current
    var showImportDialog by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }

    if (showScanner) {
        QRCodeScannerDialog(
            onResult = { content ->
                showScanner = false
                handleScannedQRCode(content, onAdd, toaster, context)
            },
            onPermissionDenied = {
                showScanner = false
                toaster.show(context.getString(R.string.setting_provider_page_no_permission), type = ToastType.Error)
            },
            onDismissRequest = { showScanner = false },
        )
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let {
            handleImageQRCode(it, onAdd, toaster, context)
        }
    }

    IconButton(
        onClick = {
            showImportDialog = true
        }
    ) {
        Icon(HugeIcons.FileImport, null)
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.setting_provider_page_import_dialog_title),
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    Text(
                        text = stringResource(R.string.setting_provider_page_import_dialog_message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // 主要操作：扫描二维码
                        Button(
                            onClick = {
                                showImportDialog = false
                                showScanner = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = HugeIcons.Camera01,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.setting_provider_page_scan_qr_code),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        // 次要操作：从相册选择
                        OutlinedButton(
                            onClick = {
                                showImportDialog = false
                                pickImageLauncher.launch(
                                    androidx.activity.result.PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly
                                    )
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = HugeIcons.Image02,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.setting_provider_page_select_from_gallery),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { showImportDialog = false },
                    shape = MaterialTheme.shapes.large
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        )
    }
}

private fun handleScannedQRCode(
    content: String,
    onAdd: (ProviderSetting) -> Unit,
    toaster: ToasterState,
    context: android.content.Context
) {
    runCatching {
        val setting = decodeProviderSetting(content)
        onAdd(setting)
        toaster.show(
            context.getString(R.string.setting_provider_page_import_success),
            type = ToastType.Success
        )
    }.onFailure { error ->
        toaster.show(
            context.getString(R.string.setting_provider_page_qr_decode_failed, error.message ?: ""),
            type = ToastType.Error
        )
    }
}

private fun handleImageQRCode(
    uri: Uri,
    onAdd: (ProviderSetting) -> Unit,
    toaster: ToasterState,
    context: android.content.Context
) {
    runCatching {
        // 使用ImageUtils解析二维码
        val qrContent = ImageUtils.decodeQRCodeFromUri(context, uri)

        if (qrContent.isNullOrEmpty()) {
            toaster.show(
                context.getString(R.string.setting_provider_page_no_qr_found),
                type = ToastType.Error
            )
            return
        }

        val setting = decodeProviderSetting(qrContent)
        onAdd(setting)
        toaster.show(
            context.getString(R.string.setting_provider_page_import_success),
            type = ToastType.Success
        )
    }.onFailure { error ->
        toaster.show(
            context.getString(R.string.setting_provider_page_image_qr_decode_failed, error.message ?: ""),
            type = ToastType.Error
        )
    }
}


@Composable
private fun AddProviderButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(HugeIcons.Add01, stringResource(R.string.accessibility_add_provider))
    }
}

// Готовый провайдер в шите добавления: тап по строке подставляет тип, адрес и стартовую модель —
// человеку остаётся вставить ключ. Подпись — хост, куда уйдёт ключ (адрес не переводится).
private class QuickAddProvider(
    val title: String,
    val subtitle: String?,
    val build: () -> ProviderSetting,
)

// Стартовые модели — одна на провайдера, чтобы после сохранения ключа он сразу отвечал.
// Точность здесь не нужна: модель меняется в разделе «Модели» одной строкой.
private const val QUICK_ADD_OPENAI_MODEL = "gpt-5.4"
private const val QUICK_ADD_OPENAI_MODEL_NAME = "GPT-5.4"
private const val QUICK_ADD_GEMINI_MODEL = "gemini-3.5-flash"
private const val QUICK_ADD_GEMINI_MODEL_NAME = "Gemini 3.5 Flash"
private const val QUICK_ADD_CLAUDE_MODEL = "claude-sonnet-5"
private const val QUICK_ADD_CLAUDE_MODEL_NAME = "Claude Sonnet 5"
private const val QUICK_ADD_GROK_MODEL = "grok-4.5"
private const val QUICK_ADD_DEEPSEEK_MODEL = "deepseek-v4-flash"
private const val QUICK_ADD_OPENROUTER_MODEL = "openrouter/auto"

private fun quickAddModel(modelId: String, displayName: String): Model =
    Model(modelId = modelId, displayName = displayName)

@Composable
private fun rememberQuickAddProviders(): List<QuickAddProvider> {
    val subscription = stringResource(R.string.setting_provider_page_type_subscription, "ChatGPT")
    return remember(subscription) {
        listOf(
            QuickAddProvider(
                title = "OpenAI",
                subtitle = "api.openai.com",
                build = {
                    ProviderSetting.OpenAI(
                        // Ключа ещё нет — включится сам после сохранения ключа
                        enabled = false,
                        models = listOf(quickAddModel(QUICK_ADD_OPENAI_MODEL, QUICK_ADD_OPENAI_MODEL_NAME)),
                    )
                },
            ),
            QuickAddProvider(
                title = "Gemini",
                subtitle = "generativelanguage.googleapis.com",
                build = {
                    ProviderSetting.Google(
                        enabled = false,
                        name = "Gemini",
                        models = listOf(quickAddModel(QUICK_ADD_GEMINI_MODEL, QUICK_ADD_GEMINI_MODEL_NAME)),
                    )
                },
            ),
            QuickAddProvider(
                title = "Claude",
                subtitle = "api.anthropic.com",
                build = {
                    ProviderSetting.Claude(
                        enabled = false,
                        models = listOf(quickAddModel(QUICK_ADD_CLAUDE_MODEL, QUICK_ADD_CLAUDE_MODEL_NAME)),
                    )
                },
            ),
            QuickAddProvider(
                title = "Grok",
                subtitle = "api.x.ai",
                build = {
                    ProviderSetting.OpenAI(
                        enabled = false,
                        name = "Grok",
                        baseUrl = "https://api.x.ai/v1",
                        models = listOf(quickAddModel(QUICK_ADD_GROK_MODEL, "Grok 4.5")),
                    )
                },
            ),
            QuickAddProvider(
                title = "DeepSeek",
                subtitle = "api.deepseek.com",
                build = {
                    ProviderSetting.OpenAI(
                        enabled = false,
                        name = "DeepSeek",
                        baseUrl = "https://api.deepseek.com/v1",
                        // Баланс DeepSeek читается тем же ключом — покажем его прямо на странице провайдера
                        quotaQuery = QuotaQuery(
                            enabled = true,
                            url = "{{baseUrl}}/user/balance",
                            resultPath = "balance_infos[0].total_balance",
                        ),
                        models = listOf(quickAddModel(QUICK_ADD_DEEPSEEK_MODEL, "DeepSeek V4 Flash")),
                    )
                },
            ),
            QuickAddProvider(
                title = "OpenRouter",
                subtitle = "openrouter.ai",
                build = {
                    ProviderSetting.OpenAI(
                        enabled = false,
                        name = "OpenRouter",
                        baseUrl = "https://openrouter.ai/api/v1",
                        quotaQuery = QuotaQuery(
                            enabled = true,
                            url = "{{baseUrl}}/credits",
                            resultPath = "data.total_credits - data.total_usage",
                        ),
                        models = listOf(quickAddModel(QUICK_ADD_OPENROUTER_MODEL, "OpenRouter Auto")),
                    )
                },
            ),
            // Подписка вместо ключа: тап открывает тот же шит, но с кнопкой входа в аккаунт
            QuickAddProvider(
                title = "ChatGPT",
                subtitle = subscription,
                build = { ProviderSetting.ChatGPT(name = "ChatGPT") },
            ),
        )
    }
}

// Шит с готовыми провайдерами и диалог конфигурации держим отдельно от кнопки в тулбаре: тот же
// поток открывается из пустого состояния на странице, иначе пришлось бы держать две копии.
@Composable
private fun AddProviderFlow(
    visible: Boolean,
    presets: List<QuickAddProvider>,
    startWith: ProviderSetting?,
    onStartWithHandled: () -> Unit,
    onDismissRequest: () -> Unit,
    onAdd: (ProviderSetting) -> Unit,
) {
    val dialogState = useEditState<ProviderSetting> {
        onAdd(it.trimmedForSave())
    }
    // Курсор сразу в поле ключа: после выбора готового провайдера это единственное, что осталось
    var focusKey by remember { mutableStateOf(false) }
    val keyFocusRequester = remember { FocusRequester() }

    fun openConfig(provider: ProviderSetting) {
        // У аккаунтных провайдеров поля ключа нет — там кнопка входа
        focusKey = provider is ProviderSetting.ApiKey
        dialogState.open(provider)
    }

    // Кнопка «Начнём с OpenAI» снаружи: список провайдеров пропускаем, сразу форма
    LaunchedEffect(startWith) {
        val preset = startWith ?: return@LaunchedEffect
        openConfig(preset)
        onStartWithHandled()
    }

    if (visible) {
        GlassModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
            ),
            useOverlayHost = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.setting_provider_page_add_provider),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                Text(
                    text = stringResource(R.string.setting_provider_page_quick_add_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    presets.fastForEachIndexed { index, preset ->
                        QuickAddProviderRow(
                            title = preset.title,
                            subtitle = preset.subtitle,
                            icon = null,
                            shape = cardGroupItemShape(index, presets.size, LocalListItemStyle.current),
                            onClick = {
                                onDismissRequest()
                                openConfig(preset.build())
                            },
                        )
                    }
                }
                // Ручная настройка всегда внизу отдельной строкой: свой адрес, локальная модель,
                // Vertex, Service Account — всё, чего нет в готовом списке
                Spacer(Modifier.height(8.dp))
                QuickAddProviderRow(
                    title = stringResource(R.string.setting_provider_page_add_other),
                    subtitle = null,
                    icon = HugeIcons.Wrench01,
                    shape = cardGroupItemShape(0, 1, LocalListItemStyle.current),
                    onClick = {
                        onDismissRequest()
                        openConfig(ProviderSetting.OpenAI())
                    },
                )
            }
        }
    }

    if (dialogState.isEditing) {
        dialogState.currentState?.let { provider ->
            // Тот же шит, что у TTS/Media: панель в окне приложения, кнопки внизу,
            // форма скроллится. AlertDialog не давал прокрутки — последняя карточка
            // сжималась до пустого прямоугольника и низ контента обрезался.
            ProviderEditSheet(
                title = stringResource(R.string.setting_provider_page_add_provider),
                initial = provider,
                confirmText = stringResource(R.string.setting_provider_page_add),
                onConfirm = { updated ->
                    dialogState.currentState = updated
                    dialogState.confirm()
                },
                onDismiss = { dialogState.dismiss() },
            ) { value, onValueChange, modifier ->
                // Новый провайдер ещё не сохранён, поэтому тип можно поменять прямо здесь
                ProviderConfigure(
                    provider = value,
                    allowTypeSwitch = true,
                    keyFocusRequester = if (focusKey) keyFocusRequester else null,
                    onEdit = onValueChange,
                    modifier = modifier.verticalScroll(rememberScrollState()),
                )
            }
        }
    }
}

// Строка готового провайдера: иконка бренда, название, хост — и стрелка «дальше»
@Composable
private fun QuickAddProviderRow(
    title: String,
    subtitle: String?,
    icon: ImageVector?,
    shape: Shape,
    onClick: () -> Unit,
) {
    val rowColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val policy = rememberPanelPolicy()
    Surface(
        onClick = onClick,
        shape = shape,
        modifier = Modifier.glassSurfaceFor(
            target = GlassTarget.CARD,
            shape = shape,
            policy = policy,
            containerColor = rowColor,
            // 行之间本来就有 2dp 缝，每行都画一整圈亮边会变成一叠横线
            edges = false,
        ),
        color = policy.containerColorFor(GlassTarget.CARD, rowColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                )
            } else {
                AutoAIIcon(name = title, modifier = Modifier.size(40.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    ProvideTextStyle(MaterialTheme.typography.labelSmall) {
                        CompositionLocalProvider(
                            LocalContentColor provides LocalContentColor.current.copy(alpha = 0.7f)
                        ) {
                            Text(text = subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Icon(HugeIcons.ArrowRight01, contentDescription = null)
        }
    }
}

// Ни одного включённого провайдера: раньше список просто начинался с карточек «Отключено»
// и было непонятно, что вообще нужно сделать. Теперь Рикка говорит, что делать, и предлагает
// самый короткий путь — OpenAI в один тап (остальные провайдеры рядом, второй кнопкой).
@Composable
private fun ProviderEmptyState(
    onStartWithOpenAI: () -> Unit,
    onAddProvider: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(modifier = Modifier.size(72.dp)) {
                    MascotGlow(modifier = Modifier.fillMaxSize())
                    RikkaMascot(state = MascotState.Thinking, modifier = Modifier.fillMaxSize())
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.setting_provider_page_empty_title),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                    )
                    Text(
                        // Реплика та же, что Рикка говорит на своём шаге мастера: одно состояние —
                        // одна фраза, где бы человек её ни увидел
                        text = stringResource(R.string.onboarding_bubble_providers_none),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = onStartWithOpenAI) {
                    Icon(
                        imageVector = HugeIcons.Add01,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    // Та же кнопка, что на шаге мастера: одинаковый текст для одинакового действия
                    Text(stringResource(R.string.onboarding_providers_start_openai))
                }
                TextButton(onClick = onAddProvider) {
                    Text(stringResource(R.string.setting_provider_page_add_provider))
                }
            }
        }
    }
}

@Composable
private fun ProviderItem(
    provider: ProviderSetting,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    // Отключённый провайдер — не ошибка: раньше он заливался errorContainer и весь список
    // читался как «пять поломок». Теперь выключенная строка просто чуть тише нейтральной,
    // а errorContainer остаётся за настоящими сбоями (проверка соединения, битый ключ).
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (provider.enabled) {
                CustomColors.listItemColors.containerColor
            } else MaterialTheme.colorScheme.surfaceContainer,
        ),
        onClick = {
            onClick()
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AutoAIIcon(
                name = provider.name,
                modifier = Modifier.size(40.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = provider.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                ProvideTextStyle(MaterialTheme.typography.labelSmall) {
                    CompositionLocalProvider(LocalContentColor provides LocalContentColor.current.copy(alpha = 0.7f)) {
                        provider.shortDescription()
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Tag(type = if (provider.enabled) TagType.SUCCESS else TagType.DEFAULT) {
                        Text(stringResource(if (provider.enabled) R.string.setting_provider_page_enabled else R.string.setting_provider_page_disabled))
                    }
                    Tag(type = TagType.INFO) {
                        Text(
                            pluralStringResource(
                                R.plurals.setting_provider_page_model_count_quantity,
                                provider.models.size,
                                provider.models.size
                            )
                        )
                    }
                    if (provider.name == "AiHubMix") {
                        Tag(type = TagType.INFO) {
                            Text(stringResource(R.string.setting_provider_page_discount_badge))
                        }
                    }
                    ProviderRequirement.from(provider).forEach { req ->
                        Tag(type = req.severity) {
                            Text(req.label)
                        }
                    }
                }
                // Тап по строке работал и раньше, но угадать это было нельзя: у выключенного
                // провайдера нужен явный вход в настройку прямо в строке.
                if (!provider.enabled || !provider.isReadyToEnable()) {
                    TextButton(
                        onClick = onClick,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp),
                    ) {
                        Icon(
                            imageVector = HugeIcons.Wrench01,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.setting_provider_page_setup),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
            ItemActionMenu(
                actions = listOf(
                    ItemAction(
                        text = stringResource(R.string.delete),
                        icon = HugeIcons.Delete01,
                        destructive = true,
                        enabled = !provider.builtIn,
                        onClick = onDelete,
                    ),
                )
            )
        }
    }
}
