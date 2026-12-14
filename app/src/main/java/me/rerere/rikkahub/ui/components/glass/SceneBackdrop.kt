package me.rerere.rikkahub.ui.components.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

/*
 * ── Два снапшота одной сцены ──
 *
 * Один `layerBackdrop` записывает **всё,** что под ним: фон и прокручиваемый контент.
 * Этого хватает панелям — они лежат НАД контентом и честно видят, как он уезжает под ними.
 * Но карточке/кнопке, которая сама лежит В контенте, такой снапшот не годится:
 * в нём запечатлена она же (прошлый кадр), то есть само-сэмплирование.
 *
 * Отсюда две роли и два источника:
 *
 * | роль            | кто                             | что под ним        | снапшот |
 * |-----------------|---------------------------------|--------------------|---------|
 * | [chrome]        | BAR, PANEL (капсулы, ввод, шторки) | уезжающий контент | фон + контент |
 * | [page]          | CARD, BUTTON (карточки, кнопки) | только фон страницы | только фон |
 *
 * `page` записывается один раз и содержит **только компонент фона** (см. `AssistantBackground`),
 * поэтому его цена — одна композиция фона, а не вторая запись списка.
 *
 * ── Почему по окнам ──
 *
 * `LayerBackdrop` пишет `RenderNode` в конкретном окне. Шторки и диалоги живут в своём окне
 * (у них свой `View`), и сэмплировать оттуда чужую запись нельзя — получится пустота.
 * Поэтому «снапшот, сошедшийся с окном»: сравниваем `LocalView` (идентичность, не equals).
 * Не сошлось — поверхность ведёт себя как раньше (только заливка + кромка), без исключений.
 */

/**
 * Снапшоты одной сцены. Создаётся ровно один раз на экран (см. [rememberSceneBackdrop]).
 *
 * `null` в поле означает «этот снапшот сейчас не записывается» — при 0-м уровне, на API < 33
 * и на шейдере, который не скомпилировался, оба поля `null`, и в дереве нет ни одного `layerBackdrop`.
 */
@Stable
class SceneBackdrop internal constructor(
    /** только фон страницы: для поверхностей, которые лежат В контенте */
    val page: LayerBackdrop?,
    /** фон + прокручиваемый контент: для поверхностей, которые лежат НАД контентом */
    val chrome: LayerBackdrop?,
    /** окно, в котором записан снапшот; `null` = проверку не делаем (превью, тесты) */
    private val windowView: Any?,
) {
    /**
     * `page` для этого окна. Передан `null` (или другое окно) — снапшот чужой, отдаём `null`
     * и поверхность рисуется как без снапшота.
     */
    fun pageIn(window: Any?): LayerBackdrop? =
        if (windowView == null || windowView === window) page else null

    /** `chrome` для этого окна. Симметрично [pageIn]. */
    fun chromeIn(window: Any?): LayerBackdrop? =
        if (windowView == null || windowView === window) chrome else null
}

/**
 * Снапшоты сцены. `ChatPage` кладёт сюда оба, читают их только `glassSurfaceFor`
 * и всё, что зовёт его через `DesignSurface`.
 */
val LocalSceneBackdrop = compositionLocalOf { SceneBackdrop(page = null, chrome = null, windowView = null) }

/**
 * Завести снапшоты для экрана.
 *
 * [page]/[chrome] — запросы от [GlassPolicy] (`recordingPageSnapshot` / `recordingSnapshot`),
 * а не самостоятельные решения экрана: так гейт «включено ли стекло и во что» остаётся
 * в одном месте, и `glassLevel = 0` не создаёт ни одного лишнего слоя.
 *
 * Шейдер проверяется здесь же (`canRunLiquidGlassShader`): записывать полноэкранный слой,
 * который никто не сможет сэмплировать, — это чистая потеря кадра.
 *
 * Экран без собственного `chrome` (настройки, статистика) подключается тремя строками:
 * ```
 * val scene = rememberSceneBackdrop(page = policy.recordingPageSnapshot)
 * CompositionLocalProvider(LocalSceneBackdrop provides scene) {
 *     Box(Modifier.fillMaxSize().glassPageSource(scene)) { Background() }  // и контент рядом
 * }
 * ```
 * Внутрь `glassPageSource` кладётся **только** компонент фона.
 */
@Composable
fun rememberSceneBackdrop(
    page: Boolean = false,
    chrome: Boolean = false,
): SceneBackdrop {
    val windowView = LocalView.current
    val shaderReady = canRunLiquidGlassShader()
    // rememberLayerBackdrop в ветке — это нормально: ушёл запрос, слой уходит из композиции
    // вместе со своим RenderNode, а не остаётся висеть
    val pageBackdrop = if (page && shaderReady) rememberLayerBackdrop() else null
    val chromeBackdrop = if (chrome && shaderReady) rememberLayerBackdrop() else null
    return remember(windowView, pageBackdrop, chromeBackdrop) {
        SceneBackdrop(page = pageBackdrop, chrome = chromeBackdrop, windowView = windowView)
    }
}

/**
 * Записать в [SceneBackdrop.page] **только фон**. Ставится на контейнер с компонентом фона,
 * ничего больше внутрь не кладём: иначе в снапшот попадёт контент, и карточки начнут
 * сэмплировать сами себя.
 */
fun Modifier.glassPageSource(scene: SceneBackdrop): Modifier =
    scene.page?.let { this.layerBackdrop(it) } ?: this

/** Записать в [SceneBackdrop.chrome] фон + прокручиваемый контент (прежнее поведение). */
fun Modifier.glassChromeSource(scene: SceneBackdrop): Modifier =
    scene.chrome?.let { this.layerBackdrop(it) } ?: this

/**
 * Может ли эта поверхность сэмплировать [SceneBackdrop.page].
 *
 * BAR/PANEL живут над контентом — им нужен `chrome`. CARD/BUTTON лежат в контенте и видят
 * только фон под ним.
 *
 * LIST_ITEM (пузыри) сюда **не** входит, и это не забывчивость: их уровень прибит к 1
 * (`glassTargetLevel`), заливка там 0.84 — преломление под ней физически не разглядеть,
 * а количество на экран не ограничено (десятки) — это десятки лишних проходов размытия
 * на кадр. Как только заливка пузырей уедет в шейдер (§4.2a спеки) и появится осмысленный
 * лимит на экран, здесь будет одна строка: `LIST_ITEM -> true`.
 *
 * CONTROL (кнопки, чипы, трек `Switch`) не входит по той же причине, что и LIST_ITEM,
 * только сильнее: их на экране десятки, а площадь — 40dp. Им всегда [GlassPaint.TINT].
 */
internal val GlassTarget.samplesPageSnapshot: Boolean
    get() = when (this) {
        // Кнопки/контролы в контенте тоже стоят на фоне страницы, но их на экране десятки.
        // Им даётся тинт, а не проход сэмплирования: см. GlassTarget.CONTROL.
        GlassTarget.CARD, GlassTarget.BUTTON -> true
        GlassTarget.BAR, GlassTarget.PANEL, GlassTarget.LIST_ITEM, GlassTarget.CONTROL -> false
    }
