package me.rerere.rikkahub.ui.pages.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.PaintBoard
import me.rerere.hugeicons.stroke.Sparkles
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.tools.local.PermissionHelper
import me.rerere.rikkahub.data.datastore.GlassScope
import me.rerere.rikkahub.data.datastore.OnboardingStore
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.getCurrentChatModel
import org.koin.compose.koinInject

/** Шаги мастера. [Done] — не шаг с точкой, а финальный экран. */
internal enum class OnboardingStep(val index: Int) {
    Welcome(0),
    Language(1),
    Appearance(2),
    Providers(3),
    Check(4),
    Done(5),
    ;

    companion object {
        /** Сколько шагов показывают точки: финал в прогресс не входит */
        const val DOTTED_COUNT = 5

        fun fromIndex(index: Int): OnboardingStep =
            entries.firstOrNull { it.index == index } ?: Welcome
    }
}

/** Варианты «оформления» на шаге дизайна — пока только через glass-настройки. */
private enum class DesignChoice {
    Material,
    GlassBars,
    GlassSurfaces,
}

/** Сколько провайдеров показываем в шаге: остальные — по кнопке «Открыть настройки». */
private const val PROVIDER_ROWS = 8

/**
 * Значение `startStep` по умолчанию: начать с шага, сохранённого в [OnboardingStore].
 * Так мастер продолжается там, где остановился, — в том числе после похода в настройки
 * провайдеров и после пересоздания активности.
 */
internal const val RESUME_FROM_STORE = -1

/**
 * Мастер первого запуска «Помощник Рикка».
 *
 * Экран самодостаточен: настройки читает из [SettingsStore], флаг проходимости пишет в
 * [OnboardingStore]. Единственное, что снаружи — [onOpenProviders] (переход в существующие
 * настройки провайдеров) и [onFinished] (закрыть мастер).
 */
@Composable
fun OnboardingScreen(
    modifier: Modifier = Modifier,
    startStep: Int = RESUME_FROM_STORE,
    onStepChange: (Int) -> Unit = {},
    onOpenProviders: () -> Unit = {},
    onFinished: () -> Unit = {},
) {
    val context = LocalContext.current
    val settingsStore = koinInject<SettingsStore>()
    val onboardingStore = koinInject<OnboardingStore>()
    val settings by settingsStore.settingsFlow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // Явный шаг главнее сохранённого: мастер из настроек открывается с тем, что ему передали
    val initialStep = remember(startStep) {
        val stored = onboardingStore.state.value?.lastStep ?: 0
        OnboardingStep.fromIndex(if (startStep == RESUME_FROM_STORE) stored else startStep).index
    }
    var step by rememberSaveable { mutableIntStateOf(initialStep) }
    var languageTag by rememberSaveable {
        mutableStateOf(currentAppLanguageTag(context) ?: Locale.getDefault().language)
    }
    var checksRun by remember { mutableIntStateOf(0) }

    fun goTo(target: OnboardingStep) {
        step = target.index
        onboardingStore.updateStep(target.index)
        onStepChange(target.index)
    }

    fun finish() {
        onboardingStore.recordCompleted()
        onFinished()
    }

    // Системная «назад» — на предыдущий шаг, а не из мастера: первый экран назад не уводит
    BackHandler(enabled = step > 0) {
        goTo(OnboardingStep.fromIndex(step - 1))
    }

    // Шаг может прийти снаружи: «Готово, дальше» в настройках провайдеров пишет следующий шаг
    // в стор и уводит на чат. Здесь мастер появится заново и догонит записанный шаг — запись
    // из DataStore может прийти как до, так и после первого кадра, поэтому слушаем поток.
    // Только для автоматического мастера: мастер, открытый из настроек с явным шагом, не прыгает.
    val storeProgress by onboardingStore.state.collectAsStateWithLifecycle()
    LaunchedEffect(storeProgress?.lastStep, startStep) {
        if (startStep != RESUME_FROM_STORE) return@LaunchedEffect
        val target = storeProgress?.lastStep ?: return@LaunchedEffect
        if (target > step) goTo(OnboardingStep.fromIndex(target))
    }

    val checked = remember(settings, checksRun) { evaluateOnboardingChecks(context, settings) }
    val checkById = checked.associateBy { it.id }
    // Настроен ли хоть один провайдер: от этого зависит, что Рикка говорит на своём шаге
    val providersReady = remember(settings) { settings.providers.any { it.isConfigured() } }

    // Спеки читаем здесь: transitionSpec у AnimatedContent — не @Composable, MaterialTheme
    // внутри него недоступен.
    val stepEffects: FiniteAnimationSpec<Float> = MaterialTheme.motionScheme.defaultEffectsSpec()
    val stepSpatial: FiniteAnimationSpec<IntOffset> = MaterialTheme.motionScheme.defaultSpatialSpec()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { checksRun++ }

    Surface(
        modifier = modifier
            .fillMaxSize()
            // Слой висит поверх NavDisplay: гасим тапы, иначе они проходят в дерево под ним
            .pointerInput(Unit) { detectTapGestures { } },
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step < OnboardingStep.DOTTED_COUNT) {
                    StepDots(count = OnboardingStep.DOTTED_COUNT, current = step)
                } else {
                    Text(
                        text = stringResource(R.string.onboarding_done_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = { finish() }) {
                    Text(stringResource(R.string.onboarding_skip))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(modifier = Modifier.size(104.dp)) {
                    MascotGlow(modifier = Modifier.fillMaxSize())
                    RikkaMascot(
                        state = mascotStateFor(step, providersReady),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                OnboardingSpeechBubble(
                    text = stringResource(
                        when (OnboardingStep.fromIndex(step)) {
                            // Пустая настройка — Рикка называет первый шаг, а не читает общий текст
                            OnboardingStep.Providers -> if (providersReady) {
                                R.string.onboarding_bubble_providers
                            } else {
                                R.string.onboarding_bubble_providers_none
                            }

                            else -> bubbleResFor(step)
                        }
                    ),
                    modifier = Modifier.weight(1f),
                )
            }

            AnimatedContent(
                targetState = step,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                transitionSpec = {
                    (fadeIn(stepEffects) + slideInHorizontally(stepSpatial) { it / 12 })
                        .togetherWith(fadeOut(stepEffects))
                },
                label = "onboarding_step",
            ) { current ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (OnboardingStep.fromIndex(current)) {
                        OnboardingStep.Welcome -> WelcomeStep()
                        OnboardingStep.Language -> LanguageStep(
                            selectedTag = languageTag,
                            supported = isPerAppLocaleSupported,
                            onSelect = { language ->
                                languageTag = language.tag
                                // Шаг сохраняем ДО применения: смена локали пересоздаёт активность
                                onboardingStore.updateStep(OnboardingStep.Language.index)
                                applyAppLanguageTag(context, language.tag)
                            },
                        )

                        OnboardingStep.Appearance -> AppearanceStep(
                            glassLevel = settings.appearance.glassLevel,
                            glassScope = settings.appearance.glassScope,
                            onChoose = { choice ->
                                scope.launch {
                                    settingsStore.update { current ->
                                        val appearance = current.appearance
                                        current.copy(
                                            appearance = when (choice) {
                                                DesignChoice.Material -> appearance.copy(
                                                    glassLevel = 0,
                                                    glassScope = GlassScope.OFF,
                                                )

                                                DesignChoice.GlassBars -> appearance.copy(
                                                    glassLevel = 1,
                                                    glassScope = GlassScope.BARS,
                                                )

                                                DesignChoice.GlassSurfaces -> appearance.copy(
                                                    glassLevel = 2,
                                                    glassScope = GlassScope.SURFACES,
                                                )
                                            },
                                        )
                                    }
                                }
                            },
                        )

                        OnboardingStep.Providers -> ProvidersStep(
                            // Настроенные сверху, длинный хвост не вываливаем — полный список
                            // открывается кнопкой
                            providers = settings.providers
                                .map { it.name to it.isConfigured() }
                                .sortedByDescending { it.second }
                                .take(PROVIDER_ROWS),
                            providersReady = providersReady,
                            onOpenProviders = onOpenProviders,
                        )

                        OnboardingStep.Check -> CheckStep(
                            checks = checked,
                            onRerun = { checksRun++ },
                            onOpenProviders = onOpenProviders,
                            onRequestNotifications = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onRequestBattery = {
                                runCatching {
                                    context.startActivity(
                                        PermissionHelper.requestIgnoreBatteryOptimizationsIntent(context)
                                    )
                                }
                            },
                        )

                        OnboardingStep.Done -> DoneStep(
                            modelLabel = settings.getCurrentChatModel()?.displayName,
                            providerReady = checkById[OnboardingCheckId.Provider]?.ok == true,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (step > OnboardingStep.Welcome.index) {
                    OutlinedButton(
                        onClick = { goTo(OnboardingStep.fromIndex(step - 1)) },
                        modifier = Modifier.height(48.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                    ) {
                        Text(stringResource(R.string.onboarding_back))
                    }
                }
                Button(
                    onClick = {
                        when (val current = OnboardingStep.fromIndex(step)) {
                            OnboardingStep.Check -> goTo(OnboardingStep.Done)
                            OnboardingStep.Done -> finish()
                            else -> goTo(OnboardingStep.fromIndex(current.index + 1))
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Text(
                        stringResource(
                            when (OnboardingStep.fromIndex(step)) {
                                OnboardingStep.Welcome -> R.string.onboarding_start
                                OnboardingStep.Check -> R.string.onboarding_check_continue
                                OnboardingStep.Done -> R.string.onboarding_finish
                                else -> R.string.onboarding_next
                            }
                        )
                    )
                }
            }
        }
    }
}

private fun mascotStateFor(step: Int, providersReady: Boolean): MascotState =
    when (OnboardingStep.fromIndex(step)) {
        OnboardingStep.Welcome -> MascotState.Happy
        OnboardingStep.Language, OnboardingStep.Appearance -> MascotState.Pointing
        // Ничего не настроено — Рикка показывает на список; настроено — думает о проверке
        OnboardingStep.Providers -> if (providersReady) MascotState.Thinking else MascotState.Pointing
        OnboardingStep.Check -> MascotState.Thinking
        OnboardingStep.Done -> MascotState.Happy
    }

private fun bubbleResFor(step: Int): Int = when (OnboardingStep.fromIndex(step)) {
    OnboardingStep.Welcome -> R.string.onboarding_bubble_welcome
    OnboardingStep.Language -> R.string.onboarding_bubble_language
    OnboardingStep.Appearance -> R.string.onboarding_bubble_appearance
    OnboardingStep.Providers -> R.string.onboarding_bubble_providers
    OnboardingStep.Check -> R.string.onboarding_bubble_check
    OnboardingStep.Done -> R.string.onboarding_bubble_done
}

@Composable
private fun WelcomeStep() {
    OnboardingCard {
        OnboardingStepTitle(
            title = stringResource(R.string.onboarding_welcome_title),
            subtitle = stringResource(R.string.onboarding_welcome_subtitle),
        )
        OnboardingDivider()
        Text(
            text = stringResource(R.string.onboarding_welcome_body),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun LanguageStep(
    selectedTag: String,
    supported: Boolean,
    onSelect: (OnboardingLanguage) -> Unit,
) {
    OnboardingCard {
        OnboardingStepTitle(
            title = stringResource(R.string.onboarding_language_title),
            subtitle = stringResource(R.string.onboarding_language_subtitle),
        )
        LanguageChipRow(
            selectedTag = ONBOARDING_LANGUAGES.firstOrNull { it.tag == selectedTag }?.tag,
            enabled = true,
            onSelect = onSelect,
        )
        if (!supported) {
            Text(
                text = stringResource(R.string.onboarding_language_unsupported),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun AppearanceStep(
    glassLevel: Int,
    glassScope: GlassScope,
    onChoose: (DesignChoice) -> Unit,
) {
    val current = when {
        glassLevel <= 0 || glassScope == GlassScope.OFF -> DesignChoice.Material
        glassScope == GlassScope.BARS -> DesignChoice.GlassBars
        else -> DesignChoice.GlassSurfaces
    }
    OnboardingCard {
        OnboardingStepTitle(
            title = stringResource(R.string.onboarding_appearance_title),
            subtitle = stringResource(R.string.onboarding_appearance_subtitle),
        )
        DesignChoice.entries.forEach { choice ->
            val selected = choice == current
            Surface(
                onClick = { onChoose(choice) },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StepBadge(icon = if (choice == DesignChoice.Material) HugeIcons.PaintBoard else HugeIcons.Sparkles)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(choice.labelRes),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(choice.descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (selected) {
                        StatusPill(
                            text = stringResource(R.string.onboarding_appearance_selected),
                            positive = true,
                        )
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Text(
                text = stringResource(R.string.onboarding_appearance_glass_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OnboardingDivider()
        PreviewCard()
    }
}

private val DesignChoice.labelRes: Int
    get() = when (this) {
        DesignChoice.Material -> R.string.onboarding_appearance_material
        DesignChoice.GlassBars -> R.string.onboarding_appearance_glass_bars
        DesignChoice.GlassSurfaces -> R.string.onboarding_appearance_glass_surfaces
    }

private val DesignChoice.descRes: Int
    get() = when (this) {
        DesignChoice.Material -> R.string.onboarding_appearance_material_desc
        DesignChoice.GlassBars -> R.string.onboarding_appearance_glass_bars_desc
        DesignChoice.GlassSurfaces -> R.string.onboarding_appearance_glass_surfaces_desc
    }

/** Живой предпросмотр: собран из тех же ролей схемы, что и настоящий экран чата. */
@Composable
private fun PreviewCard() {
    OnboardingSectionLabel(stringResource(R.string.onboarding_appearance_preview))
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primary,
            ) {
                Text(
                    text = stringResource(R.string.onboarding_appearance_preview_user),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Text(
                    text = stringResource(R.string.onboarding_appearance_preview_reply),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ProvidersStep(
    providers: List<Pair<String, Boolean>>,
    providersReady: Boolean,
    onOpenProviders: () -> Unit,
) {
    OnboardingCard {
        OnboardingStepTitle(
            title = stringResource(R.string.onboarding_providers_title),
            subtitle = stringResource(R.string.onboarding_providers_subtitle),
        )
        if (providers.isEmpty()) {
            OnboardingEmptyHint(stringResource(R.string.onboarding_providers_empty))
        } else {
            providers.forEach { (name, configured) ->
                ProviderStatusRow(
                    name = name,
                    configured = configured,
                    onClick = onOpenProviders,
                )
            }
        }
        Button(
            onClick = onOpenProviders,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(
                    if (providersReady) {
                        R.string.onboarding_providers_manage
                    } else {
                        // Пустой список: кнопка называет первый конкретный шаг, а не «настройки»
                        R.string.onboarding_providers_start_openai
                    }
                )
            )
        }
    }
}

@Composable
private fun CheckStep(
    checks: List<OnboardingCheck>,
    onRerun: () -> Unit,
    onOpenProviders: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBattery: () -> Unit,
) {
    val byId = checks.associateBy { it.id }
    OnboardingCard {
        OnboardingStepTitle(
            title = stringResource(R.string.onboarding_check_title),
            subtitle = stringResource(R.string.onboarding_check_subtitle),
        )

        CheckLine(byId[OnboardingCheckId.Model]?.ok == true, OnboardingCheckId.Model, onOpenProviders)
        OnboardingDivider()
        CheckLine(byId[OnboardingCheckId.Provider]?.ok == true, OnboardingCheckId.Provider, onOpenProviders)
        OnboardingDivider()
        CheckLine(
            byId[OnboardingCheckId.Permissions]?.ok == true,
            OnboardingCheckId.Permissions,
            onRequestNotifications,
        )
        OnboardingDivider()
        CheckLine(
            byId[OnboardingCheckId.Battery]?.ok == true,
            OnboardingCheckId.Battery,
            onRequestBattery,
        )

        TextButton(onClick = onRerun) {
            Text(stringResource(R.string.onboarding_check_rerun))
        }
    }
}

@Composable
private fun CheckLine(ok: Boolean, id: OnboardingCheckId, onFix: (() -> Unit)?) {
    ChecklistRow(
        check = OnboardingCheck(id = id, ok = ok),
        label = stringResource(id.labelRes),
        detail = stringResource(if (ok) id.okRes else id.todoRes),
        fixLabel = if (ok) null else stringResource(R.string.onboarding_fix),
        onFix = onFix,
    )
}

private val OnboardingCheckId.labelRes: Int
    get() = when (this) {
        OnboardingCheckId.Model -> R.string.onboarding_check_model
        OnboardingCheckId.Provider -> R.string.onboarding_check_provider
        OnboardingCheckId.Permissions -> R.string.onboarding_check_permissions
        OnboardingCheckId.Battery -> R.string.onboarding_check_battery
    }

private val OnboardingCheckId.okRes: Int
    get() = when (this) {
        OnboardingCheckId.Model -> R.string.onboarding_check_model_ok
        OnboardingCheckId.Provider -> R.string.onboarding_check_provider_ok
        OnboardingCheckId.Permissions -> R.string.onboarding_check_permissions_ok
        OnboardingCheckId.Battery -> R.string.onboarding_check_battery_ok
    }

private val OnboardingCheckId.todoRes: Int
    get() = when (this) {
        OnboardingCheckId.Model -> R.string.onboarding_check_model_todo
        OnboardingCheckId.Provider -> R.string.onboarding_check_provider_todo
        OnboardingCheckId.Permissions -> R.string.onboarding_check_permissions_todo
        OnboardingCheckId.Battery -> R.string.onboarding_check_battery_todo
    }

@Composable
private fun DoneStep(modelLabel: String?, providerReady: Boolean) {
    OnboardingCard {
        OnboardingStepTitle(
            title = stringResource(R.string.onboarding_done_title),
            subtitle = stringResource(R.string.onboarding_done_subtitle),
        )
        OnboardingDivider()
        Text(
            text = if (providerReady) {
                stringResource(R.string.onboarding_done_ready)
            } else {
                stringResource(R.string.onboarding_done_not_ready)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (modelLabel != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OnboardingSectionLabel(stringResource(R.string.onboarding_done_model))
                StatusPill(text = modelLabel, positive = true)
            }
        }
        Text(
            text = stringResource(R.string.onboarding_done_settings_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Start,
        )
    }
}
