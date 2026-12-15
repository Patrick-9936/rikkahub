package me.rerere.rikkahub.ui.pages.setting

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.ui.components.RikkaConfirmDialog
import me.rerere.ui.toast.ToastType
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Alert01
import me.rerere.hugeicons.stroke.Delete02
import me.rerere.hugeicons.stroke.FileImport
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.AppearanceSetting
import me.rerere.rikkahub.data.datastore.AvatarShapeOption
import me.rerere.rikkahub.data.datastore.CORNER_SCALE_RANGE
import me.rerere.rikkahub.data.datastore.ChatFontFamily
import me.rerere.rikkahub.data.datastore.DesignLanguage
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.GLASS_LEVEL_RANGE
import me.rerere.rikkahub.data.datastore.GlassScope
import me.rerere.rikkahub.data.datastore.glassLevelFromSlider
import me.rerere.rikkahub.data.datastore.HapticsLevel
import me.rerere.rikkahub.data.datastore.InterfaceFont
import me.rerere.rikkahub.data.datastore.ListItemStyle
import me.rerere.rikkahub.data.datastore.UiDensity
import me.rerere.rikkahub.data.datastore.withProfileOf
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.data.files.FileUtils
import me.rerere.rikkahub.ui.components.glass.LocalPageGlassLayerBudget
import me.rerere.rikkahub.ui.components.glass.LocalSceneBackdrop
import me.rerere.rikkahub.ui.components.glass.glassPageSource
import me.rerere.rikkahub.ui.components.glass.rememberGlassPolicy
import me.rerere.rikkahub.ui.components.glass.rememberPageGlassLayerBudget
import me.rerere.rikkahub.ui.components.glass.rememberSceneBackdrop
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CardGroupValue
import me.rerere.rikkahub.ui.components.ui.ConnectedChoiceButtons
import me.rerere.rikkahub.ui.components.ui.ConnectedChoiceLabel
import me.rerere.rikkahub.ui.components.ui.GlassFilledTonalButton
import me.rerere.rikkahub.ui.components.ui.switchItem
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.design.DesignBackground
import me.rerere.rikkahub.ui.design.DesignSurface
import me.rerere.rikkahub.ui.design.DesignTokens
import me.rerere.rikkahub.ui.design.LocalDesign
import me.rerere.rikkahub.ui.design.SurfaceKind
import me.rerere.rikkahub.ui.design.SurfaceSpec
import me.rerere.rikkahub.ui.design.SurfaceTone
import me.rerere.rikkahub.ui.modifier.HapticsProbeReport
import me.rerere.rikkahub.ui.modifier.HapticCue
import me.rerere.rikkahub.ui.modifier.HapticsEngineTestReport
import me.rerere.rikkahub.ui.modifier.HapticsOutcome
import me.rerere.rikkahub.ui.modifier.rememberAppearanceHaptics
import me.rerere.rikkahub.ui.pages.onboarding.OnboardingEntry
import me.rerere.rikkahub.ui.modifier.rememberHapticsPreview
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.rememberChatFontFamily
import me.rerere.rikkahub.ui.theme.scaledCorner
import me.rerere.rikkahub.ui.theme.scaledCornerShape
import me.rerere.rikkahub.utils.plus
import org.koin.androidx.compose.koinViewModel

@Composable
fun SettingPreferencesUIPage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val appearance = settings.appearance
    var displaySetting by remember(settings) { mutableStateOf(settings.displaySetting) }
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    val chatFontFamily = rememberChatFontFamily(displaySetting)
    // 选震动档位时当场震一下：OFF 没反应、LIGHT/FULL 有反应，这条设置才算看得见
    val previewHaptics = rememberHapticsPreview()
    // 「检查震动」按钮用当前已保存的档位走完整分发链，报告写着到底走到了哪一层。
    // key 是档位：换了档，上一档的结论就过期了，不该留在屏幕上。
    val hapticsProbe = rememberAppearanceHaptics()
    var hapticsReport by remember(appearance.hapticsLevel) {
        mutableStateOf<HapticsProbeReport?>(null)
    }
    // Результат кнопок 8/25/100 мс: таблица «движок → результат → причина»
    var engineReport by remember(appearance.hapticsLevel) {
        mutableStateOf<HapticsEngineTestReport?>(null)
    }
    // Диагностика должна быть живой: режим звонка и системный выключатель меняются
    // в шторке, пока экран открыт. Без тика блок показывал бы значение на момент входа.
    var diagTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(DIAG_REFRESH_MS)
            diagTick++
        }
    }

    fun updateDisplaySetting(setting: DisplaySetting) {
        displaySetting = setting
        vm.updateSettings { it.copy(displaySetting = setting) }
    }

    // 外观设置不需要本地副本：这些控件都直接读 flow，写回去走 latest-settings 的 transform
    fun updateAppearance(transform: (AppearanceSetting) -> AppearanceSetting) {
        vm.updateSettings { it.copy(appearance = transform(it.appearance)) }
    }

    val importSuccessMsg = stringResource(R.string.setting_display_page_custom_font_import_success)
    val importFailedMsg = stringResource(R.string.setting_display_page_custom_font_import_failed)
    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    importCustomChatFontInternal(context, uri)
                }
            }.onSuccess { importedFont ->
                updateDisplaySetting(
                    displaySetting.copy(
                        chatFontFamily = ChatFontFamily.CUSTOM,
                        chatCustomFontPath = importedFont.relativePath,
                        chatCustomFontName = importedFont.displayName,
                    )
                )
                toaster.show(importSuccessMsg, type = ToastType.Success)
            }.onFailure { error ->
                toaster.show(importFailedMsg.format(error.message.orEmpty()), type = ToastType.Error)
            }
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    // 底色和快照。Liquid Glass 的底色画在页面里（DesignBackground），不是 Scaffold 的实色，
    // 否则再好的效果也被一块 #000 盖死。
    //
    // Снапшот здесь — `page`, а не `chrome`: карточки лежат В списке, и снимок с контентом
    // они сэмплировали бы сами себя (прошлый кадр). `page` пишет только фон, и список стоит
    // рядом с записываемым узлом, а не внутри него.
    val liquid = appearance.designLanguage == DesignLanguage.LIQUID_GLASS
    val glassPolicy = rememberGlassPolicy()
    val scene = rememberSceneBackdrop(page = glassPolicy.recordingPageSnapshot)
    // Квота для карточек: запись карточки стоит её площадь, а не экран, поэтому лимит свой
    val pageGlassBudget = rememberPageGlassLayerBudget(glassPolicy)
    // Сброс оформления — с подтверждением: это единственная кнопка на экране, которая
    // переписывает разом восемь полей, и отменить её нечем.
    var showAppearanceResetConfirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(stringResource(R.string.setting_page_preferences_ui))
                },
                navigationIcon = {
                    BackButton()
                },
                scrollBehavior = scrollBehavior,
                // LG 的顶栏不能用实色：背景画在下面，实色会在屏幕上切出一条黑边
                colors = if (liquid) {
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    )
                } else {
                    CustomColors.topBarColors
                },
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = if (liquid) Color.Transparent else CustomColors.topBarColors.containerColor,
    ) { contentPadding ->
        CompositionLocalProvider(
            LocalSceneBackdrop provides scene,
            LocalPageGlassLayerBudget provides pageGlassBudget,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // В записываемый узел кладём ТОЛЬКО фон. Список с карточками стоит рядом:
                // попади карточка в снимок страницы, она сэмплировала бы собственный прошлый кадр.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .glassPageSource(scene),
                ) {
                    // MATERIAL3 / MINIMAL 下这就是一条 colorScheme.background，和改动前逐像素一致
                    DesignBackground(Modifier.matchParentSize())
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding + PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Помощник: мастер первого запуска можно открыть заново в любой момент
                    item(key = "onboarding") { OnboardingEntry() }
                    // 外观：密度/圆角/对比度/列表/头像/动画/震动/玻璃/字体
                    // 每一项都有默认值且默认等于改动前的样子，所以这一组默认是「不需要动」的状态
                    item {
                        CardGroup(
                            title = { Text(stringResource(R.string.setting_page_appearance_section)) },
                        ) {
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_appearance_density_title)) },
                                supportingContent = { Text(stringResource(R.string.setting_appearance_density_desc)) },
                            ) {
                                ConnectedChoiceButtons(
                                    options = UiDensity.entries,
                                    selected = appearance.uiDensity,
                                    onSelect = { density -> updateAppearance { it.copy(uiDensity = density) } },
                                ) { option, selected ->
                                    ConnectedChoiceLabel(text = option.labelUI(), selected = selected)
                                }
                            }
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_appearance_corner_title)) },
                                supportingContent = { Text(stringResource(R.string.setting_appearance_corner_desc)) },
                                trailingContent = { CardGroupValue("${(appearance.cornerScale * 100).roundToInt()}%") },
                            ) {
                                AppearanceSlider(
                                    value = appearance.cornerScale,
                                    onValueChange = { value -> updateAppearance { it.copy(cornerScale = value) } },
                                    valueRange = CORNER_SCALE_RANGE,
                                    steps = 19,
                                )
                                CornerSample()
                            }
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_appearance_contrast_title)) },
                                supportingContent = { Text(stringResource(R.string.setting_appearance_contrast_desc)) },
                                trailingContent = { CardGroupValue("${(appearance.contrastLevel * 100).roundToInt()}%") },
                            ) {
                                AppearanceSlider(
                                    value = appearance.contrastLevel,
                                    onValueChange = { value -> updateAppearance { it.copy(contrastLevel = value) } },
                                    valueRange = 0f..1f,
                                    // 0/10/…/100 十档，20% 的差别在描边上看得出来
                                    steps = 9,
                                )
                                // 滑块下面就地放一份样品：不用离开这一屏，「拖动 → 颜色变」是同一眼的事
                                ContrastSample()
                            }
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_appearance_list_style_title)) },
                                supportingContent = { Text(stringResource(R.string.setting_appearance_list_style_desc)) },
                            ) {
                                ConnectedChoiceButtons(
                                    options = ListItemStyle.entries,
                                    selected = appearance.listStyle,
                                    onSelect = { style -> updateAppearance { it.copy(listStyle = style) } },
                                ) { option, selected ->
                                    ConnectedChoiceLabel(text = option.labelUI(), selected = selected)
                                }
                            }
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_appearance_avatar_shape_title)) },
                                supportingContent = { Text(stringResource(R.string.setting_appearance_avatar_shape_desc)) },
                            ) {
                                ConnectedChoiceButtons(
                                    options = AvatarShapeOption.entries,
                                    selected = appearance.avatarShape,
                                    onSelect = { shape -> updateAppearance { it.copy(avatarShape = shape) } },
                                ) { option, selected ->
                                    ConnectedChoiceLabel(text = option.labelUI(), selected = selected)
                                }
                            }
                        }
                    }

                    item {
                        CardGroup(
                            title = { Text(stringResource(R.string.setting_appearance_motion_section)) },
                        ) {
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_appearance_motion_title)) },
                                supportingContent = { Text(stringResource(R.string.setting_appearance_motion_desc)) },
                                trailingContent = { CardGroupValue("${(appearance.motionScale * 100).roundToInt()}%") },
                            ) {
                                AppearanceSlider(
                                    value = appearance.motionScale,
                                    onValueChange = { value -> updateAppearance { it.copy(motionScale = value) } },
                                    valueRange = 0f..1f,
                                    steps = 3,
                                )
                            }
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_appearance_haptics_title)) },
                                supportingContent = { Text(stringResource(R.string.setting_appearance_haptics_desc)) },
                            ) {
                                ConnectedChoiceButtons(
                                    options = HapticsLevel.entries,
                                    selected = appearance.hapticsLevel,
                                    onSelect = { level ->
                                        previewHaptics(level)
                                        updateAppearance { it.copy(hapticsLevel = level) }
                                    },
                                ) { option, selected ->
                                    ConnectedChoiceLabel(text = option.labelUI(), selected = selected)
                                }
                            }
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_appearance_haptics_test_title)) },
                                supportingContent = { Text(stringResource(appearance.hapticsLevel.testDesc())) },
                            ) {
                                // 走的是和普通点击一样的 AppearanceHaptics.probe()：同一条
                                // 档位判断、同一个 Vibrator — плюс таблица по всем движкам,
                                // чтобы после нажатия был адрес, а не «не работает».
                                GlassFilledTonalButton(
                                    onClick = {
                                        scope.launch {
                                            engineReport = hapticsProbe.testEngines(PROBE_TEST_MS)
                                            hapticsReport = hapticsProbe.probe()
                                        }
                                    },
                                ) {
                                    Text(stringResource(R.string.setting_appearance_haptics_test_action))
                                }
                                val report = hapticsReport
                                if (report != null) {
                                    Text(
                                        text = report.localizedLine(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }

                                // Шесть строк диагностики — всегда на экране, а не только
                                // после нажатия. Пока их нет, «вибрация не работает» — догадка.
                                Text(
                                    text = remember(diagTick, hapticsProbe, appearance.hapticsLevel) {
                                        hapticsProbe.diagnosticLines.joinToString("\n")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                // Три длительности рядом: 8 / 25 / 100 мс. Если 8 не чувствуется,
                                // а 100 работает — дело не в вибрации, а в длине импульса.
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    HAPTICS_TEST_DURATIONS.forEach { durationMs ->
                                        GlassFilledTonalButton(
                                            onClick = {
                                                scope.launch {
                                                    engineReport = hapticsProbe.testEngines(durationMs)
                                                }
                                            },
                                        ) {
                                            Text(stringResource(R.string.haptics_test_duration, durationMs.toInt()))
                                        }
                                    }
                                }
                                val testReport = engineReport
                                if (testReport != null) {
                                    Text(
                                        text = "Тест ${testReport.durationMs.toInt()} мс",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    // Таблица: «VibratorManager: Rejected(...)», «Vibrator: Sent(120 мс)»
                                    testReport.lines.forEach { line ->
                                        Text(
                                            text = line,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            switchItem(
                                checked = appearance.tabularNumbers,
                                onCheckedChange = { enabled -> updateAppearance { it.copy(tabularNumbers = enabled) } },
                                supportingContent = { Text(stringResource(R.string.setting_appearance_tabular_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_appearance_tabular_title)) },
                            )
                        }
                    }

                    // Визуальный язык: единственная настройка, которая говорит, почему всё
                    // остальное на этой странице выглядит именно так. Стоит прямо над стеклом,
                    // потому что стекло — часть одного из языков, а не отдельная подсистема.
                    item {
                        CardGroup(
                            title = { Text(stringResource(R.string.setting_appearance_language_section)) },
                        ) {
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_appearance_language_title)) },
                                supportingContent = { Text(stringResource(R.string.setting_appearance_language_desc)) },
                            ) {
                                ConnectedChoiceButtons(
                                    options = DesignLanguage.entries,
                                    selected = appearance.designLanguage,
                                    onSelect = { language ->
                                        // Единственное место, где применяется профиль: язык
                                        // дописывает только те поля, что ещё равны дефолту,
                                        // а всё, что пользователь менял руками, остаётся.
                                        updateAppearance { it.withProfileOf(language) }
                                    },
                                    minHeight = 96.dp,
                                ) { language, _ ->
                                    LanguageOption(
                                        appearance = appearance,
                                        language = language,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        CardGroup(
                            title = { Text(stringResource(R.string.setting_appearance_glass_section)) },
                        ) {
                            if (appearance.designLanguage.supportsGlass) {
                                // Честная плашка, а не мелкий шрифт: владелец просил предупредить,
                                // что язык ещё в разработке, и показать выход. Текст пока литералом —
                                // ключ `setting_appearance_glass_wip_warning` вписывается в strings.xml
                                // по таблице из отчёта (строки в этой зоне не правятся).
                                item(
                                    leadingContent = {
                                        Icon(
                                            imageVector = HugeIcons.Alert01,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                    headlineContent = {
                                        Text(
                                            text = stringResource(R.string.setting_appearance_glass_wip_warning),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    },
                                )
                                formItem(
                                    headlineContent = { Text(stringResource(R.string.setting_appearance_glass_scope_title)) },
                                    supportingContent = { Text(stringResource(R.string.setting_appearance_glass_scope_desc)) },
                                    trailingContent = { CardGroupValue(appearance.glassScope.labelUI()) },
                                ) {
                                    ConnectedChoiceButtons(
                                        options = GlassScope.entries,
                                        selected = appearance.glassScope,
                                        onSelect = { scope -> updateAppearance { it.copy(glassScope = scope) } },
                                        minHeight = 56.dp,
                                    ) { option, selected ->
                                        // Короткие подписи: в узком контейнере четыре кнопки
                                        // не вмещают «Поверхности» ни на 14sp, ни на 11sp
                                        ConnectedChoiceLabel(text = option.shortLabelUI(), selected = selected)
                                    }
                                }
                                formItem(
                                    headlineContent = { Text(stringResource(R.string.setting_appearance_glass_title)) },
                                    supportingContent = { Text(stringResource(R.string.setting_appearance_glass_desc)) },
                                    trailingContent = {
                                        CardGroupValue(
                                            if (appearance.glassLevel <= 0) {
                                                stringResource(R.string.setting_appearance_glass_off)
                                            } else {
                                                "${appearance.glassLevel} / ${GLASS_LEVEL_RANGE.last}"
                                            }
                                        )
                                    },
                                ) {
                                    AppearanceSlider(
                                        value = appearance.glassLevel.toFloat(),
                                        onValueChange = { value ->
                                            // 和 normalized() 同一套取整规则，滑块停在哪档就存哪档
                                            val level = glassLevelFromSlider(value)
                                            if (level != appearance.glassLevel) {
                                                updateAppearance { it.copy(glassLevel = level) }
                                            }
                                        },
                                        valueRange = GLASS_LEVEL_RANGE.first.toFloat()..GLASS_LEVEL_RANGE.last.toFloat(),
                                        steps = 2,
                                    )
                                }
                            } else {
                                // Одна строка вместо мёртвых контролов: у языка без стекла
                                // эти два ползунка всё равно ничего не нарисуют.
                                item(
                                    headlineContent = { Text(stringResource(R.string.setting_appearance_glass_unsupported_title)) },
                                    supportingContent = { Text(stringResource(R.string.setting_appearance_glass_unsupported_desc)) },
                                )
                            }
                        }
                    }

                    item {
                        CardGroup(
                            title = { Text(stringResource(R.string.setting_appearance_font_section)) },
                        ) {
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_appearance_font_title)) },
                                supportingContent = { Text(stringResource(R.string.setting_appearance_font_desc)) },
                            ) {
                                ConnectedChoiceButtons(
                                    options = InterfaceFont.entries,
                                    selected = appearance.interfaceFont,
                                    onSelect = { font -> updateAppearance { it.copy(interfaceFont = font) } },
                                    minHeight = 56.dp,
                                ) { option, selected ->
                                    ConnectedChoiceLabel(text = option.labelUI(), selected = selected)
                                }
                            }
                        }
                    }

                    // Конец секции оформления. Пишет ровно [AppearanceSetting.DEFAULT]:
                    // MATERIAL3 + стекло 0/OFF + cornerScale 1 + NORMAL + motion 1 + contrast 0 +
                    // CARDS + CIRCLE (+ tabularNumbers/haptics/interfaceFont = SYSTEM), профиль языка
                    // сбрасывается в null. Провайдеры, модели и остальные настройки не трогает —
                    // это отдельный ключ `appearance`, а не `Settings`.
                    item {
                        CardGroup {
                            item(
                                onClick = { showAppearanceResetConfirm = true },
                                headlineContent = { Text(stringResource(R.string.setting_appearance_reset_title)) },
                                supportingContent = { Text(stringResource(R.string.setting_appearance_reset_desc)) },
                            )
                        }
                    }

                    item {
                        CardGroup(
                            title = { Text(stringResource(R.string.setting_page_message_display_settings)) },
                        ) {
                            switchItem(
                                checked = displaySetting.showUserAvatar,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(showUserAvatar = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_show_user_avatar_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_show_user_avatar_title)) },
                            )
                            switchItem(
                                checked = displaySetting.showAssistantBubble,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(showAssistantBubble = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_show_assistant_bubble_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_show_assistant_bubble_title)) },
                            )
                            if (displaySetting.showAssistantBubble) {
                                switchItem(
                                    checked = displaySetting.splitAssistantBubbleByParagraph,
                                    onCheckedChange = {
                                        updateDisplaySetting(displaySetting.copy(splitAssistantBubbleByParagraph = it))
                                    },
                                    supportingContent = { Text(stringResource(R.string.setting_display_page_split_assistant_bubble_desc)) },
                                    headlineContent = { Text(stringResource(R.string.setting_display_page_split_assistant_bubble_title)) },
                                )
                            }
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_display_page_bubble_opacity_title)) },
                                trailingContent = { CardGroupValue("${(displaySetting.bubbleOpacity * 100).roundToInt()}%") },
                            ) {
                                AppearanceSlider(
                                    value = displaySetting.bubbleOpacity,
                                    onValueChange = {
                                        updateDisplaySetting(displaySetting.copy(bubbleOpacity = it))
                                    },
                                    valueRange = 0.1f..1.0f,
                                    steps = 8,
                                )
                            }
                        }
                    }

                    item {
                        CardGroup {
                            switchItem(
                                checked = displaySetting.showModelIcon,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(showModelIcon = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_chat_list_model_icon_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_chat_list_model_icon_title)) },
                            )
                            switchItem(
                                checked = displaySetting.showModelName,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(showModelName = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_show_model_name_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_show_model_name_title)) },
                            )
                            switchItem(
                                checked = displaySetting.showDateTimeInMessage,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(showDateTimeInMessage = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_show_datetime_in_message_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_show_datetime_in_message_title)) },
                            )
                            switchItem(
                                checked = displaySetting.showTokenUsage,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(showTokenUsage = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_show_token_usage_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_show_token_usage_title)) },
                            )
                        }
                    }

                    item {
                        CardGroup {
                            switchItem(
                                checked = displaySetting.showThinkingContent,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(showThinkingContent = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_show_thinking_content_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_show_thinking_content_title)) },
                            )
                            switchItem(
                                checked = displaySetting.autoCloseThinking,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(autoCloseThinking = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_auto_collapse_thinking_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_auto_collapse_thinking_title)) },
                            )
                            switchItem(
                                checked = displaySetting.enableLatexRendering,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(enableLatexRendering = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_enable_latex_rendering_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_enable_latex_rendering_title)) },
                            )
                            switchItem(
                                checked = displaySetting.enableQuoteHighlight,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(enableQuoteHighlight = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_enable_quote_highlight_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_enable_quote_highlight_title)) },
                            )
                        }
                    }

                    item {
                        CardGroup {
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_display_page_chat_font_family_title)) },
                            ) {
                                ConnectedChoiceButtons(
                                    options = ChatFontFamily.entries,
                                    selected = displaySetting.chatFontFamily,
                                    onSelect = { family ->
                                        if (family == ChatFontFamily.CUSTOM && displaySetting.chatCustomFontPath.isBlank()) {
                                            fontPickerLauncher.launch(CustomFontMimeTypesUI)
                                        } else {
                                            updateDisplaySetting(displaySetting.copy(chatFontFamily = family))
                                        }
                                    },
                                    minHeight = 64.dp,
                                ) { family, _ ->
                                    // 每个按钮用对应的字体写一个样字
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "Aa",
                                            fontFamily = family.toFontFamilyUI(chatFontFamily),
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                        Text(
                                            text = family.labelUI(),
                                            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 11.sp),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                }
                            }
                            item(
                                onClick = { fontPickerLauncher.launch(CustomFontMimeTypesUI) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_custom_font_title)) },
                                supportingContent = {
                                    Text(
                                        if (displaySetting.chatCustomFontName.isNotBlank()) {
                                            displaySetting.chatCustomFontName
                                        } else {
                                            stringResource(R.string.setting_display_page_custom_font_not_imported)
                                        }
                                    )
                                },
                                trailingContent = {
                                    Row {
                                        IconButton(
                                            onClick = { fontPickerLauncher.launch(CustomFontMimeTypesUI) }
                                        ) {
                                            Icon(
                                                HugeIcons.FileImport,
                                                contentDescription = stringResource(
                                                    R.string.setting_display_page_custom_font_import
                                                )
                                            )
                                        }
                                        if (displaySetting.chatCustomFontPath.isNotBlank()) {
                                            IconButton(
                                                onClick = {
                                                    deleteCustomChatFontInternal(context, displaySetting.chatCustomFontPath)
                                                    updateDisplaySetting(
                                                        displaySetting.copy(
                                                            chatFontFamily = ChatFontFamily.DEFAULT,
                                                            chatCustomFontPath = "",
                                                            chatCustomFontName = "",
                                                        )
                                                    )
                                                }
                                            ) {
                                                Icon(
                                                    HugeIcons.Delete02,
                                                    contentDescription = stringResource(
                                                        R.string.setting_display_page_custom_font_remove
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            )
                            formItem(
                                headlineContent = { Text(stringResource(R.string.setting_display_page_font_size_title)) },
                                trailingContent = { CardGroupValue("${(displaySetting.fontSizeRatio * 100).toInt()}%") },
                            ) {
                                AppearanceSlider(
                                    value = displaySetting.fontSizeRatio,
                                    onValueChange = {
                                        updateDisplaySetting(displaySetting.copy(fontSizeRatio = it))
                                    },
                                    valueRange = 0.5f..2f,
                                    steps = 11,
                                )
                                // 预览放在凹下去的底色里，和设置项本身区分开
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    MarkdownBlock(
                                        content = stringResource(R.string.setting_display_page_font_size_preview),
                                        modifier = Modifier.padding(12.dp),
                                        style = LocalTextStyle.current.copy(
                                            fontSize = LocalTextStyle.current.fontSize * displaySetting.fontSizeRatio,
                                            lineHeight = LocalTextStyle.current.lineHeight * displaySetting.fontSizeRatio,
                                            fontFamily = chatFontFamily
                                        )
                                    )
                                }
                            }
                        }
                    }

                    item {
                        CardGroup(
                            title = { Text(stringResource(R.string.setting_page_code_display_settings)) },
                        ) {
                            switchItem(
                                checked = displaySetting.codeBlockAutoWrap,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(codeBlockAutoWrap = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_code_block_auto_wrap_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_code_block_auto_wrap_title)) },
                            )
                            switchItem(
                                checked = displaySetting.codeBlockAutoCollapse,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(codeBlockAutoCollapse = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_code_block_auto_collapse_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_code_block_auto_collapse_title)) },
                            )
                            switchItem(
                                checked = displaySetting.showLineNumbers,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(showLineNumbers = it)) },
                                supportingContent = { Text(stringResource(R.string.setting_display_page_show_line_numbers_desc)) },
                                headlineContent = { Text(stringResource(R.string.setting_display_page_show_line_numbers_title)) },
                            )
                        }
                    }
                }

                RikkaConfirmDialog(
                    show = showAppearanceResetConfirm,
                    title = stringResource(R.string.setting_appearance_reset_title),
                    confirmText = stringResource(R.string.confirm),
                    dismissText = stringResource(R.string.cancel),
                    onConfirm = {
                        updateAppearance { AppearanceSetting.DEFAULT }
                        showAppearanceResetConfirm = false
                    },
                    onDismiss = { showAppearanceResetConfirm = false },
                ) {
                    Text(stringResource(R.string.setting_appearance_reset_desc))
                }
            }
        }
    }
}

@Composable
private fun UiDensity.labelUI(): String = stringResource(
    when (this) {
        UiDensity.COMPACT -> R.string.setting_appearance_density_compact
        UiDensity.NORMAL -> R.string.setting_appearance_density_normal
        UiDensity.COMFORTABLE -> R.string.setting_appearance_density_comfortable
    }
)

@Composable
private fun ListItemStyle.labelUI(): String = stringResource(
    when (this) {
        ListItemStyle.CARDS -> R.string.setting_appearance_list_style_cards
        ListItemStyle.FLAT -> R.string.setting_appearance_list_style_flat
        ListItemStyle.SEPARATED -> R.string.setting_appearance_list_style_separated
    }
)

@Composable
private fun AvatarShapeOption.labelUI(): String = stringResource(
    when (this) {
        AvatarShapeOption.CIRCLE -> R.string.setting_appearance_avatar_circle
        AvatarShapeOption.SQUIRCLE -> R.string.setting_appearance_avatar_squircle
        AvatarShapeOption.ROUNDED_SQUARE -> R.string.setting_appearance_avatar_rounded_square
    }
)

@Composable
private fun GlassScope.labelUI(): String = stringResource(
    when (this) {
        GlassScope.OFF -> R.string.setting_appearance_glass_scope_off
        GlassScope.BARS -> R.string.setting_appearance_glass_scope_bars
        GlassScope.SURFACES -> R.string.setting_appearance_glass_scope_surfaces
        GlassScope.FULL -> R.string.setting_appearance_glass_scope_full
    }
)

/**
 * Та же подпись, но для сегментированной кнопки.
 *
 * Четыре кнопки в одну строку дают ~63dp на невыбранную: «Поверхности» не влезает
 * ни на 14sp, ни на 11sp, и получается «Повер…». Полное слово остаётся в `trailingContent`
 * у заголовка — там места хватает.
 */
@Composable
private fun GlassScope.shortLabelUI(): String = stringResource(
    when (this) {
        GlassScope.OFF -> R.string.setting_appearance_glass_scope_off_short
        GlassScope.BARS -> R.string.setting_appearance_glass_scope_bars_short
        GlassScope.SURFACES -> R.string.setting_appearance_glass_scope_surfaces_short
        GlassScope.FULL -> R.string.setting_appearance_glass_scope_full_short
    }
)

/** Liquid Glass — имя собственное, не переводим */
@Composable
private fun DesignLanguage.labelUI(): String = stringResource(
    when (this) {
        DesignLanguage.MATERIAL3 -> R.string.setting_appearance_language_material3
        DesignLanguage.LIQUID_GLASS -> R.string.setting_appearance_language_liquid_glass
        DesignLanguage.MINIMAL -> R.string.setting_appearance_language_minimal
    }
)

@Composable
private fun HapticsLevel.labelUI(): String = stringResource(
    when (this) {
        HapticsLevel.OFF -> R.string.setting_appearance_haptics_off
        HapticsLevel.LIGHT -> R.string.setting_appearance_haptics_light
        HapticsLevel.FULL -> R.string.setting_appearance_haptics_full
    }
)

/**
 * 8 / 25 / 100 мс — короткий, средний, длинный.
 *
 * Один ответ «не работает» ничего не значит: 8 мс есть в каждом нажатии, и мотор,
 * который не успевает раскрутиться за 8 мс, отличим от мёртвого только длинным тестом.
 */
private val HAPTICS_TEST_DURATIONS = listOf(8L, 25L, 100L)

/** «Проверить вибрацию» гоняет таблицу движков на средней длительности — так слышно и мотор, и параметр */
private const val PROBE_TEST_MS = 25L

/** Как часто перечитывать режим звонка и системный выключатель, пока экран открыт */
private const val DIAG_REFRESH_MS = 5_000L

/** 「检查震动」按钮下面那行说明：先说清楚这一档应该听到几声，按下去再对一遍 */
private fun HapticsLevel.testDesc(): Int = when (this) {
    HapticsLevel.OFF -> R.string.setting_appearance_haptics_test_desc_off
    HapticsLevel.LIGHT -> R.string.setting_appearance_haptics_test_desc_light
    HapticsLevel.FULL -> R.string.setting_appearance_haptics_test_desc_full
}

/**
 * 对比度滑块正下方的样品。
 *
 * 三段文字分别用 `onSurface` / `onSurfaceVariant` / `outline` 画，中间一条 `outlineVariant`
 * 的细线：拖滑块时这四样一起变，用户在同一个屏幕里就能确认对比度是不是真的落到了配色上，
 * 不用退出去看聊天页再猜。
 */
@Composable
private fun ContrastSample() {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.setting_appearance_contrast_preview_primary),
                color = colors.onSurface,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.setting_appearance_contrast_preview_secondary),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            HorizontalDivider(color = colors.outlineVariant)
            Text(
                text = stringResource(R.string.setting_appearance_contrast_preview_outline),
                color = colors.outline,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Базовые радиусы образца: те же 20/24dp, что у карточки CardGroup и пузыря сообщения */
private val CornerSampleCard = 20.dp
private val CornerSampleBubble = 24.dp

/**
 * Живой образец скруглений прямо под ползунком.
 *
 * Формула одна (константа × `cornerScale`), но эффект легко «не увидеть»: на большой карточке
 * 20dp → 30dp читается как «ничего не произошло», а половина радиусов в интерфейсе задана
 * литералами и от множителя не зависит вовсе. Поэтому здесь рядом лежат три фигуры, которые тема
 * реально отдаёт компонентам, — и число в dp, чтобы шкала была измеримой, а не «на глаз».
 */
@Composable
private fun CornerSample() {
    val colors = MaterialTheme.colorScheme
    val card = scaledCorner(CornerSampleCard)
    val bubble = scaledCorner(CornerSampleBubble)
    // Пузырь: верхний угол со стороны аватара поджат — та же формула, что в ChatMessageBubble
    val bubbleShape = RoundedCornerShape(
        topStart = bubble,
        topEnd = scaledCorner(6.dp),
        bottomEnd = bubble,
        bottomStart = bubble,
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Карточка CardGroup / карточка настройки
            Surface(
                modifier = Modifier.size(52.dp),
                shape = scaledCornerShape(CornerSampleCard),
                color = colors.primaryContainer,
            ) {}
            // Пузырь сообщения
            Surface(
                modifier = Modifier.size(width = 84.dp, height = 52.dp),
                shape = bubbleShape,
                color = colors.secondaryContainer,
            ) {}
            // Корпус поля ввода: роль largeIncreased, которую легко потерять в теме
            Surface(
                modifier = Modifier.size(width = 64.dp, height = 52.dp),
                shape = MaterialTheme.shapes.largeIncreased,
                color = colors.surfaceContainerHighest,
            ) {}
            Spacer(Modifier.weight(1f))
            Text(
                text = "${card.value.roundToInt()}dp",
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
}

/**
 * Слайдер настройки в виде обычного M3-слайдера.
 *
 * Почему не просто `Slider(value = …)`: Material 3 1.5 рисует «экспрессивную» ручку
 * 4×44dp и оставляет между дорожкой и ручкой зазор `ThumbTrackGapSize` = 6dp
 * (`Slider.kt`, `TrackImpl` → `endGap = thumbWidth / 2 + gap`). На максимальном значении
 * это читается как отдельная вертикальная палочка, торчащая справа от дорожки, —
 * ползунок не лежит НА дорожке, а стоит рядом.
 *
 * Здесь возвращается привычный вид: дорожка 16dp, круглая ручка 20dp, зазор нулевой,
 * ручка по центру своего значения. Ручка — из `SliderDefaults.Thumb`, так что цвета
 * и состояния (нажатие/фокус/disabled) остаются темой, а не нашими константами.
 */
@Composable
private fun AppearanceSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    // Тот же state-based API, что использует сам M3 в перегрузке с `value`:
    // состояние переживает перетаскивание, а `state.value = value` держит его
    // синхронным с настройкой, когда значение меняется снаружи (профиль языка, сброс)
    val state = remember(steps, valueRange) {
        SliderState(value = value, steps = steps, trackRange = valueRange)
    }
    state.value = value
    val interactionSource = remember { MutableInteractionSource() }

    Slider(
        state = state,
        onValueChange = onValueChange,
        modifier = modifier,
        interactionSource = interactionSource,
        thumb = {
            SliderDefaults.Thumb(
                interactionSource = interactionSource,
                thumbSize = DpSize(20.dp, 20.dp),
            )
        },
        track = { sliderState ->
            SliderDefaults.Track(
                sliderState = sliderState,
                // именно этот зазор и рисовал «палочку вне дорожки»
                thumbTrackGapSize = 0.dp,
            )
        },
    )
}

/**
 * Пункт выбора языка: маленькая карточка, нарисованная настоящим рендерером этого языка,
 * и подпись под ней. Превью — не картинка: `DesignSurface` берёт поверхность из
 * `DesignTokens.of(appearance.withProfileOf(language))`, то есть ровно из того,
 * что получится после нажатия.
 */
@Composable
private fun LanguageOption(
    appearance: AppearanceSetting,
    language: DesignLanguage,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LanguagePreview(appearance = appearance, language = language)
        Text(
            text = language.labelUI(),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            // «Liquid Glass» в узкую кнопку одной строкой не влезает: пусть переносится
            // на вторую, но не мельче 11sp
            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 13.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LanguagePreview(appearance: AppearanceSetting, language: DesignLanguage) {
    // Профиль дописывает только те поля, что ещё равны дефолту, поэтому превью честное:
    // показывает и рекомендации языка, и то, что пользователь уже поправил руками
    val previewAppearance = remember(appearance, language) { appearance.withProfileOf(language) }
    val previewDesign = remember(previewAppearance) { DesignTokens.of(previewAppearance) }
    val shape = MaterialTheme.shapes.medium
    val spec = remember(shape) {
        SurfaceSpec(kind = SurfaceKind.CARD, shape = shape, tone = SurfaceTone.Low, edges = true)
    }

    CompositionLocalProvider(LocalDesign provides previewDesign) {
        DesignSurface(
            spec = spec,
            modifier = Modifier.size(width = 64.dp, height = 34.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // Две «строки текста»: на них видно и материал, и скругления языка
                Box(
                    Modifier
                        .fillMaxWidth(0.7f)
                        .height(3.dp)
                        .background(
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            CircleShape,
                        )
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f),
                            CircleShape,
                        )
                )
            }
        }
    }
}

@Composable
private fun InterfaceFont.labelUI(): String = stringResource(
    when (this) {
        InterfaceFont.SYSTEM -> R.string.setting_appearance_font_system
        InterfaceFont.GOOGLE_SANS -> R.string.setting_appearance_font_google_sans
        InterfaceFont.ONEST -> R.string.setting_appearance_font_onest
        InterfaceFont.GOLOS -> R.string.setting_appearance_font_golos
    }
)

private val CustomFontMimeTypesUI = arrayOf(
    "font/*",
    "application/x-font-ttf",
    "application/x-font-otf",
    "application/vnd.ms-opentype",
    "application/octet-stream",
    "*/*",
)

private val CustomFontExtensionsUI = setOf("ttf", "otf", "ttc")

private data class ImportedChatFontUI(
    val relativePath: String,
    val displayName: String,
)

@Composable
private fun ChatFontFamily.labelUI(): String = when (this) {
    ChatFontFamily.DEFAULT -> stringResource(R.string.setting_display_page_chat_font_family_default)
    ChatFontFamily.SERIF -> stringResource(R.string.setting_display_page_chat_font_family_serif)
    ChatFontFamily.MONOSPACE -> stringResource(R.string.setting_display_page_chat_font_family_monospace)
    ChatFontFamily.CUSTOM -> stringResource(R.string.setting_display_page_chat_font_family_custom)
}

private fun ChatFontFamily.toFontFamilyUI(customFontFamily: FontFamily): FontFamily = when (this) {
    ChatFontFamily.DEFAULT -> FontFamily.Default
    ChatFontFamily.SERIF -> FontFamily.Serif
    ChatFontFamily.MONOSPACE -> FontFamily.Monospace
    ChatFontFamily.CUSTOM -> customFontFamily
}

private fun importCustomChatFontInternal(context: Context, uri: Uri): ImportedChatFontUI {
    val displayName = FileUtils.getFileNameFromUri(context, uri)?.takeIf { it.isNotBlank() } ?: "custom_font"
    val extension = displayName.substringAfterLast('.', "")
        .lowercase()
        .takeIf { it in CustomFontExtensionsUI }
        ?: "ttf"
    val fontDir = File(context.filesDir, FileFolders.FONTS).apply { mkdirs() }
    val targetFile = File(fontDir, "chat_font.${System.currentTimeMillis()}.$extension")
    val tempFile = File(fontDir, "chat_font_import.tmp")

    try {
        tempFile.delete()
        context.contentResolver.openInputStream(uri)?.use { input ->
            tempFile.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: error("Unable to open selected font")

        runCatching {
            Typeface.createFromFile(tempFile)
        }.onFailure { error ->
            throw IllegalArgumentException(
                error.message ?: context.getString(R.string.error_invalid_font_file),
                error,
            )
        }

        replaceCustomChatFontInternal(fontDir, tempFile, targetFile)
    } catch (error: Throwable) {
        tempFile.delete()
        throw error
    }

    val relativePath = FileUtils.getRelativePathInFilesDir(context.filesDir, targetFile)
        ?: "${FileFolders.FONTS}/${targetFile.name}"
    return ImportedChatFontUI(relativePath = relativePath, displayName = displayName)
}

private fun replaceCustomChatFontInternal(fontDir: File, tempFile: File, targetFile: File) {
    val existingFiles = fontDir.listFiles { file ->
        file.isFile && file.name.startsWith("chat_font.") && file != tempFile
    }?.toList().orEmpty()
    val backups = existingFiles.map { file ->
        file to File(fontDir, "previous_${file.name}").also { it.delete() }
    }

    try {
        backups.forEach { (file, backup) ->
            check(file.renameTo(backup)) { "Unable to prepare existing font for replacement" }
        }
        check(tempFile.renameTo(targetFile)) { "Unable to save selected font" }
        backups.forEach { (_, backup) -> backup.delete() }
    } catch (error: Throwable) {
        tempFile.delete()
        backups.forEach { (file, backup) ->
            if (!file.exists() && backup.exists()) {
                backup.renameTo(file)
            }
        }
        throw error
    }
}

private fun deleteCustomChatFontInternal(context: Context, relativePath: String) {
    val filesDir = runCatching { context.filesDir.canonicalFile }.getOrNull() ?: return
    val fontFile = runCatching { File(filesDir, relativePath).canonicalFile }.getOrNull() ?: return
    if (fontFile.path.startsWith("${filesDir.path}${File.separator}")) {
        fontFile.delete()
    }
}

/** Строка результата проверки вибрации. Текст живёт в ресурсах, не в чистом слое. */
@Composable
private fun HapticsProbeReport.localizedLine(): String {
    if (fired == 0) return stringResource(R.string.haptics_probe_off)
    val tail = outcomes
        .filter { it !is HapticsOutcome.Skipped }
        // map — inline, поэтому composable-вызов внутри допустим; joinToString нет
        .map { it.localized() }
        .joinToString(" · ")
    return stringResource(R.string.haptics_probe_result, level.name, fired, outcomes.size, tail)
}

@Composable
private fun HapticsOutcome.localized(): String = when (this) {
    is HapticsOutcome.Sent -> stringResource(R.string.haptics_sent, cue.localized(), engine.label)
    is HapticsOutcome.FellBack -> stringResource(R.string.haptics_fell_back, cue.localized(), cause)
    is HapticsOutcome.Rejected -> stringResource(R.string.haptics_rejected, cause)
    is HapticsOutcome.Unavailable -> stringResource(R.string.haptics_unavailable, cause)
    HapticsOutcome.Skipped -> ""
}

@Composable
private fun HapticCue.localized(): String = if (isOneShot) {
    stringResource(R.string.haptics_cue_one_shot, vibrateMs.toInt(), peakAmplitude)
} else {
    stringResource(
        R.string.haptics_cue_waveform,
        amplitudes.count { it > 0 },
        vibrateMs.toInt(),
        peakAmplitude,
    )
}
