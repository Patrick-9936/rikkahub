package me.rerere.rikkahub.ui.components.glass

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import com.kyant.backdrop.backdrops.LayerBackdrop
import me.rerere.rikkahub.ui.theme.LocalLiquidGlassBackdrop

/**
 * 策略感知的玻璃入口：组件只需要说「我是哪类表面」，scope × level 的组合由 [GlassPolicy] 决定。
 *
 * 用法（`Surface` / `Card` 一定要同时把底色交给 [glassContainerColorFor]，否则实色底把玻璃盖住）：
 *
 * ```
 * val policy = rememberGlassPolicy()
 * Surface(
 *     modifier = Modifier.glassSurfaceFor(GlassTarget.CARD, shape, policy),
 *     shape = shape,
 *     color = policy.containerColorFor(GlassTarget.CARD, MaterialTheme.colorScheme.surfaceContainerLow),
 * ) { ... }
 * ```
 *
 * ── Какой снапшот сэмплирует эта поверхность ──
 *
 * [GlassTarget] решает не только толщину, но и **что** под поверхностью:
 *
 * | цель                   | лежит                 | снапшот | почему |
 * |------------------------|-----------------------|---------|--------|
 * | [GlassTarget.BAR]      | над контентом         | `chrome`| под ней уезжает список — этот излом и нужен |
 * | [GlassTarget.PANEL]    | над контентом / своё окно | `chrome` | то же; в своём окне снапшот не сходится и остаётся TINT |
 * | [GlassTarget.CARD]     | в контенте            | `page`  | под карточкой только фон: `chrome` был бы самосэмплингом |
 * | [GlassTarget.BUTTON]   | в контенте            | `page`  | то же |
 * | [GlassTarget.CONTROL]  | в контенте            | `page`  | то же, но **своя квота (6) и сжатая оптика** — см. ниже |
 * | [GlassTarget.LIST_ITEM]| в контенте            | —       | слишком много на экран; пока остаётся TINT (см. [samplesPageSnapshot]) |
 *
 * Снапшоты живут в [LocalSceneBackdrop] (`Chrome` + `page`, см. `SceneBackdrop.kt`).
 * `LocalLiquidGlassBackdrop` остался для `chrome`: его читают панель ввода и капсулы напрямую.
 */
@Composable
fun Modifier.glassSurfaceFor(
    target: GlassTarget,
    shape: Shape,
    policy: GlassPolicy = rememberGlassPolicy(),
    backdrop: LayerBackdrop? = LocalLiquidGlassBackdrop.current,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    edges: Boolean = true,
    dropShadow: Boolean = false,
    /**
     * Множитель плотности заливки поверх [GlassPolicy.tintAlphaFor].
     *
     * Нужен там, где одна и та же цель рисует поверхности с разной ролью: `OutlinedButton`
     * не должен получить ту же плотность, что залитая тональная кнопка, иначе он перестаёт
     * быть контурным. Единица = ровно поведение до этого параметра.
     */
    tintAlphaScale: Float = 1f,
    /**
     * Разрешено ли этой поверхности сэмплировать фон (`false` — сразу TINT).
     *
     * Нужно снекбару: он лежит в том же окне, снапшот достать может, но под ним —
     * текст сообщения, который он обязан перекрывать. Плотность 0.82 показывает blur
     * сквозь себя всё равно на 18%, а сэмплирование при этом оплачивается. Значит `false`.
     */
    allowSampling: Boolean = true,
): Modifier {
    val level = policy.levelFor(target)
    if (level <= 0) return this
    val paint = policy.paintFor(target)
    if (paint == GlassPaint.NONE) return this

    val scene = LocalSceneBackdrop.current
    val window = LocalView.current
    // Что под этой поверхностью: у BAR/PANEL — хром (фон + список), у карточки/кнопки — только фон.
    // `chrome` для карточки не годится принципиально: она сама записана в этот снапшот,
    // и сэмплирование вернуло бы её собственный прошлый кадр.
    val snapshot = when {
        paint == GlassPaint.BACKDROP -> scene.chromeIn(window) ?: backdrop
        allowSampling && target.samplesPageSnapshot && paint == GlassPaint.TINT -> scene.pageIn(window)
        else -> null
    }

    // Карточка/кнопка/контрол с настоящим фоном под собой: это уже не «подсвеченная плита», а стекло.
    // Ветка включается только когда снапшот реально есть и платформа умеет шейдер.
    // `brandFill` (tintAlphaScale > 1) — залитая кнопка, которая просит плотность 0.66:
    // сквозь неё всё равно ничего не видно, значит платить за сэмплирование нечем.
    val brandFill = tintAlphaScale > 1f
    val samplesPage = allowSampling && !brandFill && target.samplesPageSnapshot &&
        paint == GlassPaint.TINT && snapshot != null && isLiquidGlassSupported &&
        canRunLiquidGlassShader()
    // Маленькие поверхности считаются по своей квоте (карточка = проход размером с карточку,
    // контрол = проход размером с кнопку и своя, отдельная шестёрка). Исчерпали — та же
    // поверхность возвращается к TINT, без полу-стеклянного вида.
    val slotGranted = !samplesPage || rememberSamplingSlotFor(target)

    val effectivePaint = when {
        samplesPage && slotGranted -> GlassPaint.BACKDROP
        samplesPage -> GlassPaint.TINT
        else -> paint
    }
    val effectiveBackdrop = if (effectivePaint == GlassPaint.BACKDROP) snapshot else null

    // Под настоящим преломлением плоской заливке не нужно столько плотности, сколько ей нужно
    // было без него: 0.72 (карточка 2 уровня) гасил бы излом фона на две трети.
    // Контролы — исключение: их тинт уже нормирован в полосу 0.28–0.36 (`glassTargetTintAlpha`),
    // и делить его ещё раз значит стереть подпись на кнопке.
    val sampledShare = when {
        !samplesPage || !slotGranted -> 1f
        target == GlassTarget.CONTROL -> 1f
        else -> SAMPLED_SURFACE_TINT_SHARE
    }
    val tintAlpha = (policy.tintAlphaFor(target) * sampledShare * tintAlphaScale).coerceIn(0f, 1f)
    // Если тинт выключен (`tintAlphaScale = 0`), но вызывающий дал готовую подложку —
    // рисуем заливку её собственной плотностью. Так меню остаётся меню: у него подложка
    // `surfaceContainerHigh` на 0.97, и без неё пункты просвечивают сквозь текст сообщения.
    // Двойной заливки нет: M3-Surface кладёт тот же цвет, суммы не видно.
    val fillAlpha = if (tintAlpha > 0f) tintAlpha else containerColor.alpha.coerceIn(0f, 1f)

    // Сжатая оптика: только для контролов и только когда они реально сэмплируют.
    // На кнопке 40dp полный blur из `glassSpec` — запись в две кнопки ради шума.
    val compactSpec = remember(level, target) {
        if (target == GlassTarget.CONTROL) glassCompactSpec(level) else null
    }

    var modifier: Modifier = this
    if (dropShadow) {
        // 投影必须在 clip 之前，否则会被 Surface 内部的形状裁剪吃掉
        modifier = modifier.glassDropShadow(shape = shape, level = level)
    }
    return modifier.glassSurfaceInternal(
        backdrop = effectiveBackdrop,
        shape = shape,
        level = level,
        containerColor = containerColor,
        tintAlpha = fillAlpha,
        paint = effectivePaint,
        edges = edges,
        // 弹窗/对话框拿不到快照，但面积大、数量少：值得给它们一遍「只打光」的着色器。
        // 卡片/按钮不走这条（见 GlassLitEffect.kt 开头）
        litOptics = target == GlassTarget.PANEL,
        // Слот уже взят выше из «маленькой» квоты — второй раз не забираем
        takesSamplingSlot = !samplesPage,
        // Группа карточек нарезана на строки: записи нужен запас, иначе стык строк виден.
        // Контролам он нужен по другой причине — их `blur` 2–3dp при записи ровно в размер
        // узла упирается в край (`TileMode.Clamp` повторяет крайний пиксель), и стекло
        // обрезается по контуру. 1.5×blur — это 3–5dp запаса, стоимость копеечная,
        // а клип по форме ставится снаружи (`glassClipToShape`), так что наружу ничего не лезет.
        overdrawPadding = samplesPage,
        specOverride = if (effectivePaint == GlassPaint.BACKDROP) compactSpec else null,
        // Кромка контрола — единственное место, где видна «толщина»: держим её заметнее
        rimBoost = if (target == GlassTarget.CONTROL) CONTROL_RIM_BOOST else 1f,
    )
}

/**
 * Во сколько раз усилить кромку (specular + цветная кайма) у контролов.
 *
 * Причина — площадь: на 40dp кнопке широкая полоса света не помещается, и «стеклянность»
 * держится одной линией по контуру. Без усиления она тонет в собственном тинте.
 */
private const val CONTROL_RIM_BOOST: Float = 1.5f

/**
 * Слот для сэмплирующей поверхности: у контролов своя квота, у остальных «маленьких» — своя.
 *
 * Ветка не «условный remember»: `target` для конкретного узла не меняется между композициями,
 * поэтому порядок вызовов стабилен.
 */
@Composable
private fun rememberSamplingSlotFor(target: GlassTarget): Boolean = when (target) {
    GlassTarget.CONTROL -> rememberControlGlassSamplingSlot()
    else -> rememberPageGlassSamplingSlot()
}

/**
 * Сколько от заливки остаётся поверхности, под которой **настоящее** преломление.
 *
 * Единица = прежняя плотность (без стекла не читалось), 0 = прозрачное стекло.
 * 0.72 — компромисс: излом фона на кромке уже видно, а строка текста ещё держится
 * на пёстрой обоях. Меняется здесь и только здесь.
 */
private const val SAMPLED_SURFACE_TINT_SHARE: Float = 0.72f

/**
 * 弹窗 / 底部弹窗 / 对话框这一类「独立 window」用的策略。
 *
 * 关键差别只有一个：`backdropAvailable = false`。这些控件跑在自己的 window 里，
 * `LayerBackdrop` 记的是页面那棵树的图层，跨 window 采不到像素——硬接上去的结果是
 * 「玻璃看着和没开一样」。所以 PANEL 只有底色 + specular + 亮边 + 内阴影：
 * 底下透出的是被遮罩压暗的页面，观感是一块毛玻璃，但确实**没有折射和色散**。
 */
@Composable
fun rememberPanelPolicy(): GlassPolicy = rememberGlassPolicy(backdropAvailable = false)

/**
 * `Surface` / `Card` 的底色：玻璃开着时必须是透明，让玻璃层自己铺底。
 *
 * 这是「面板变半透明但看着不像玻璃」这个 bug 的根因：只把 alpha 调低，Surface 仍然铺一层
 * 实色，底下的模糊和折射全被盖住，剩下的只是「淡淡的纯色」。
 */
@Composable
fun glassContainerColorFor(
    target: GlassTarget,
    fallback: Color,
    policy: GlassPolicy = rememberGlassPolicy(),
): Color = policy.containerColorFor(target, fallback)
