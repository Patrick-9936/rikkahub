package me.rerere.rikkahub.ui.components.glass

import me.rerere.rikkahub.data.datastore.GlassScope

/*
 * 玻璃强度 1..3 的全部参数。这里只有纯函数：没有 Compose、没有 Android、没有采样，
 * 所以 `GlassLevelTest` 在 JVM 上直接对它们断言，不用设备就能确认「等级调了确实有东西在变」。
 *
 * 渲染路径（LiquidGlass.kt / ChatInputHaze.kt）只负责把这些数字搬到 DrawScope 和 backdrop 的
 * 效果参数上。
 */

/**
 * 玻璃底色不透明度：等级越高越透，靠边缘光和高光立住，而不是靠一块实色。
 *
 * 完全不染色的话深色壁纸会把文字吞掉，所以第 1 级留得最实。
 */
fun glassTintAlpha(level: Int): Float = when (level.coerceIn(0, 3)) {
    0 -> 0f
    1 -> 0.50f
    2 -> 0.38f
    else -> 0.28f
}

/** 兜底玻璃（没有折射时的 haze 分支）用的模糊半径，等级越高越糊；0 级不模糊 */
fun glassBlurRadiusDp(level: Int): Int = when (level.coerceIn(0, 3)) {
    0 -> 0
    1 -> 8
    2 -> 14
    else -> 20
}

/** 折射高度（单位 dp）：边缘「厚度」有多宽，等级越高弯得越宽 */
fun glassRefractionHeightDp(level: Int): Int = when (level.coerceIn(0, 3)) {
    0 -> 0
    1 -> 12
    2 -> 20
    else -> 28
}

/** 折射量（单位 dp）：弯折有多重；只放高度不放量会变成「水波纹」 */
fun glassRefractionAmountDp(level: Int): Int = when (level.coerceIn(0, 3)) {
    0 -> 0
    1 -> 16
    2 -> 28
    else -> 44
}

/**
 * 边缘亮线（1dp 纯色描边）的透明度。
 *
 * 这是纯色背景上最容易看到的线索：模糊和折射在一整块同色上都是常量，而描边是画上去的。
 */
fun glassBorderAlpha(level: Int): Float = when (level.coerceIn(0, 3)) {
    0 -> 0f
    1 -> 0.30f
    2 -> 0.46f
    else -> 0.62f
}

/** 顶部 specular 亮带的透明度（iOS 那块「玻璃上面有一层光」） */
fun glassSpecularAlpha(level: Int): Float = when (level.coerceIn(0, 3)) {
    0 -> 0f
    1 -> 0.10f
    2 -> 0.18f
    else -> 0.26f
}

/** 边缘色散（青 / 品红彩边）的透明度：纯色背景上能看出「这是一块有厚度的玻璃」 */
fun glassChromaticAlpha(level: Int): Float = when (level.coerceIn(0, 3)) {
    0 -> 0f
    1 -> 0f
    2 -> 0.16f
    else -> 0.26f
}

/**
 * 着色器里色散每通道的偏移（dp）。
 *
 * 和 [glassChromaticAlpha] 不是一回事：那是手绘彩边的透明度（没有采样时的替代品），
 * 这个是真的去采三次背景、把 R/G/B 沿法线错开。0 就代表这条 pass 只采一次。
 */
fun glassDispersionAmountDp(level: Int): Float = when (level.coerceIn(0, 3)) {
    0 -> 0f
    1 -> 0f
    2 -> 1.5f
    else -> 2.8f
}

/**
 * specular 的收窄指数：`max(n·L, 0)^falloff`。
 *
 * 越高高光越窄越硬。1 级是一整条漫射光带，3 级才是一条贴着轮廓的细线。
 */
fun glassSpecularFalloff(level: Int): Float = when (level.coerceIn(0, 3)) {
    0 -> 1f
    1 -> 2.2f
    2 -> 2.8f
    else -> 3.4f
}

/**
 * 边缘压暗强度：玻璃侧壁比正面暗。
 *
 * 没有这一层，折射出来的边缘会和内部一样亮，观感是「贴了一张纸」而不是一块有厚度的料。
 */
fun glassEdgeDarkenAlpha(level: Int): Float = when (level.coerceIn(0, 3)) {
    0 -> 0f
    1 -> 0.10f
    2 -> 0.16f
    else -> 0.22f
}

/** 库自带 Highlight 的宽度（dp），等级越高越宽 */
fun glassHighlightWidthDp(level: Int): Float = when (level.coerceIn(0, 3)) {
    0 -> 0f
    1 -> 0.75f
    2 -> 1.25f
    else -> 1.75f
}

/** 库自带 Highlight 的图层 alpha */
fun glassHighlightAlpha(level: Int): Float = when (level.coerceIn(0, 3)) {
    0 -> 0f
    1 -> 0.50f
    2 -> 0.70f
    else -> 0.90f
}

/** 内阴影半径（dp）：玻璃「有厚度」的关键，压住边缘往里收 */
fun glassInnerShadowRadiusDp(level: Int): Int = when (level.coerceIn(0, 3)) {
    0 -> 0
    1 -> 6
    2 -> 10
    else -> 14
}

/** 内阴影 alpha */
fun glassInnerShadowAlpha(level: Int): Float = when (level.coerceIn(0, 3)) {
    0 -> 0f
    1 -> 0.12f
    2 -> 0.18f
    else -> 0.24f
}

/** 外投影半径（dp）：玻璃和背景之间的高度差 */
fun glassShadowRadiusDp(level: Int): Int = when (level.coerceIn(0, 3)) {
    0 -> 0
    1 -> 12
    2 -> 18
    else -> 24
}

/** 外投影 alpha */
fun glassShadowAlpha(level: Int): Float = when (level.coerceIn(0, 3)) {
    0 -> 0f
    1 -> 0.14f
    2 -> 0.20f
    else -> 0.26f
}

/** 1..3 级玻璃的全部可调参数，一次算好给渲染路径用 */
data class GlassSpec(
    val tintAlpha: Float,
    val blurRadiusDp: Int,
    val refractionHeightDp: Int,
    val refractionAmountDp: Int,
    val chromaticAberration: Boolean,
    val depthEffect: Boolean,
    val borderAlpha: Float,
    val specularAlpha: Float,
    val chromaticAlpha: Float,
    val highlightWidthDp: Float,
    val highlightAlpha: Float,
    val innerShadowRadiusDp: Int,
    val innerShadowAlpha: Float,
    val shadowRadiusDp: Int,
    val shadowAlpha: Float,
    /** 着色器里每通道色散偏移（dp），0 = 不色散（只采一次背景） */
    val dispersionAmountDp: Float,
    /** specular 指数：越大高光越窄 */
    val specularFalloff: Float,
    /** 边缘侧壁压暗强度 */
    val edgeDarkenAlpha: Float,
)

/**
 * 等级 → 具体参数。
 *
 * | 等级 | 观感 |
 * |---|---|
 * | 0 | 关，完全回到改动前的输入框 |
 * | 1 | 薄玻璃：底色最实，轻折射（无色散），细亮边 + 浅投影 |
 * | 2 | 中等：折射更宽，边缘出现青/品红色散，顶部 specular 亮带肉眼可见 |
 * | 3 | 厚玻璃：明显弯折 + 色散 + 亮带 + 内阴影，能看出「边缘厚度」 |
 */
fun glassSpec(level: Int): GlassSpec {
    val l = level.coerceIn(0, 3)
    return GlassSpec(
        tintAlpha = glassTintAlpha(l),
        blurRadiusDp = glassBlurRadiusDp(l),
        refractionHeightDp = glassRefractionHeightDp(l),
        refractionAmountDp = glassRefractionAmountDp(l),
        chromaticAberration = l >= 2,
        depthEffect = l >= 3,
        borderAlpha = glassBorderAlpha(l),
        specularAlpha = glassSpecularAlpha(l),
        chromaticAlpha = glassChromaticAlpha(l),
        highlightWidthDp = glassHighlightWidthDp(l),
        highlightAlpha = glassHighlightAlpha(l),
        innerShadowRadiusDp = glassInnerShadowRadiusDp(l),
        innerShadowAlpha = glassInnerShadowAlpha(l),
        shadowRadiusDp = glassShadowRadiusDp(l),
        shadowAlpha = glassShadowAlpha(l),
        dispersionAmountDp = glassDispersionAmountDp(l),
        specularFalloff = glassSpecularFalloff(l),
        edgeDarkenAlpha = glassEdgeDarkenAlpha(l),
    )
}

/*
 * ── 覆盖范围 × 等级 → 参数 ──
 *
 * 下面这一半回答的是另一个问题：滑块说的是「多厚」，[GlassScope] 说的是「涂到哪些表面」。
 * 两者乘起来才是屏幕上真正发生的事，所以这段必须是纯函数：
 * 设置页只存两个数字/枚举，渲染层不自己做决定。
 */

/** 可以被涂上玻璃的表面类型。不是每个控件一个枚举值，同类的走同一条参数 */
enum class GlassTarget {
    /** 顶栏胶囊、输入面板：有整页背景快照，唯一能做真实折射的一类 */
    BAR,

    /** 底部弹窗、对话框：独立窗口，拿不到页面快照，只能做底色 + 亮边 */
    PANEL,

    /** CardGroup 的卡片/分组行 */
    CARD,

    /** FAB、对话框按钮、分段按钮、工具栏按钮 */
    BUTTON,

    /**
     * Ручки управления: кнопки в списках/карточках, круглые иконочные кнопки, трек `Switch`,
     * `FilterChip`, сегмент, строка меню.
     *
     * Отличие от [BUTTON] — не в толщине, а в **цене кадра**: кнопок и контролов на экране
     * десятки, и каждая с настоящим сэмплированием — это десяток лишних проходов blur/refraction
     * на кадр. Поэтому CONTROL **никогда** не сэмплирует: только тинт + кромка + specular.
     * На 40dp кнопке излом фона всё равно не разглядеть, а счётчик квоты на них не тратится —
     * значит он остаётся карточкам, где площадь в разы больше (см. GlassSurface.kt).
     */
    CONTROL,

    /** 滚动列表里的元素（消息气泡）：只有 FULL 才开，数量不可控 */
    LIST_ITEM,
}

/**
 * 一个表面最终走哪条绘制路径。
 *
 * [BACKDROP] 是唯一「真的采样」的分支（模糊 + 折射 + 色散，API 33+）；
 * [BLUR] 走 haze 的模糊，没有背景快照时用；
 * [TINT] 只是底色 + specular + 亮边 + 内阴影，不采样——便宜，纯色背景上也看得出是玻璃。
 */
enum class GlassPaint { NONE, TINT, BLUR, BACKDROP }

/** 同时参与「真实采样」的玻璃层上限。超过就退化成 [GlassPaint.TINT]，不是不给玻璃 */
const val MAX_GLASS_SAMPLING_LAYERS: Int = 3

/** 这个范围下哪些表面该有玻璃。等级 ≤ 0 由调用方另行判断（见 [glassTargetLevel]） */
fun GlassScope.enablesGlass(target: GlassTarget): Boolean = when (this) {
    GlassScope.OFF -> false
    GlassScope.BARS -> target == GlassTarget.BAR
    GlassScope.SURFACES -> target != GlassTarget.LIST_ITEM
    GlassScope.FULL -> true
}

/**
 * 某个表面实际用的等级。
 *
 * 面板跟着滑块走；卡片和按钮封顶到 2 级：它们面积小、数量多，3 级的色散彩边在每张卡片上
 * 都来一遍会变成噪点。列表项封顶到 1 级——FULL 下一个屏幕里几十个气泡，参数只能是最轻的一档。
 */
fun glassTargetLevel(scope: GlassScope, level: Int, target: GlassTarget): Int {
    if (level <= 0 || !scope.enablesGlass(target)) return 0
    val clamped = level.coerceIn(1, 3)
    return when (target) {
        GlassTarget.BAR, GlassTarget.PANEL -> clamped
        GlassTarget.CARD, GlassTarget.BUTTON, GlassTarget.CONTROL -> minOf(clamped, 2)
        GlassTarget.LIST_ITEM -> 1
    }
}

/**
 * 表面 → 绘制路径。
 *
 * [backdropAvailable] 在面板上是 false：底部弹窗和对话框跑在独立的 window 里，
 * 取样的是那层 window 自己的图层，拿不到页面内容。那里诚实地只做底色 + 亮边，
 * 不假装有折射（详见 GlassSurface.kt 的注释）。
 *
 * CARD/BUTTON/LIST_ITEM здесь остаются [GlassPaint.TINT] — это ответ про **эту** функцию,
 * которая ничего не знает о сцене. Апгрейд до настоящего сэмплирования делает
 * `glassSurfaceFor`: карточка и кнопка при наличии `SceneBackdrop.page` сэмплируют фон
 * страницы (см. `SceneBackdrop.kt`). Так чистая функция остаётся чистой, а её тесты не врут.
 *
 * [GlassTarget.CONTROL] остаётся TINT **навсегда** и здесь, и в `glassSurfaceFor`:
 * `samplesPageSnapshot` для него false. Это не «пока не доделали» — это бюджет кадра.
 */
fun glassTargetPaint(
    scope: GlassScope,
    level: Int,
    target: GlassTarget,
    backdropAvailable: Boolean,
): GlassPaint {
    if (glassTargetLevel(scope, level, target) <= 0) return GlassPaint.NONE
    return when (target) {
        GlassTarget.BAR -> if (backdropAvailable) GlassPaint.BACKDROP else GlassPaint.BLUR
        GlassTarget.PANEL -> if (backdropAvailable) GlassPaint.BACKDROP else GlassPaint.TINT
        GlassTarget.CARD, GlassTarget.BUTTON, GlassTarget.LIST_ITEM, GlassTarget.CONTROL ->
            GlassPaint.TINT
    }
}

/**
 * 表面的底色不透明度。
 *
 * 面板沿用滑块那一套「越厚越透」；卡片/按钮/气泡要承载文字，在基础值上补一点实色，
 * 否则 3 级玻璃配浅色壁纸会把正文吞掉。上限 0.92：再怎么玻璃也得能读。
 */
fun glassTargetTintAlpha(scope: GlassScope, level: Int, target: GlassTarget): Float {
    val effective = glassTargetLevel(scope, level, target)
    if (effective <= 0) return 0f
    val bump = when (target) {
        GlassTarget.BAR -> 0f
        GlassTarget.PANEL -> 0.06f
        GlassTarget.CARD -> 0.22f
        GlassTarget.BUTTON, GlassTarget.CONTROL -> 0.20f
        GlassTarget.LIST_ITEM -> 0.34f
    }
    return (glassTintAlpha(effective) + bump).coerceIn(0f, 0.92f)
}

/** 这个范围下一共有哪些表面会被涂上玻璃，设置页的说明文字和测试都用它 */
fun glassTargetsInScope(scope: GlassScope): Set<GlassTarget> =
    GlassTarget.entries.filter { scope.enablesGlass(it) }.toSet()

/**
 * 允许同时做真实采样的层数 — для полноэкранных поверхностей.
 *
 * 顶栏胶囊左右各一个，加上输入面板，就是三层——再多是不可能的，因为只有这三处属于 BAR。
 * Карточки и кнопки здесь не считаются: их проход ограничен размером узла, а не экрана,
 * и у них своя квота (`MAX_PAGE_GLASS_SAMPLING_LAYERS`, см. GlassPolicy.kt).
 */
fun glassSamplingLayerBudget(scope: GlassScope): Int = when (scope) {
    GlassScope.OFF -> 0
    GlassScope.BARS, GlassScope.SURFACES, GlassScope.FULL -> MAX_GLASS_SAMPLING_LAYERS
}

/**
 * 页面要不要录一份背景快照（`layerBackdrop`）。
 *
 * 关掉或者只开卡片时录了也没人采，等于白付一整屏离屏图层的钱，所以这里和渲染条件绑死。
 */
fun glassUsesBackdropSnapshot(scope: GlassScope, level: Int): Boolean =
    level > 0 && scope.enablesGlass(GlassTarget.BAR)
