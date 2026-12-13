package me.rerere.rikkahub.ui.components.glass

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
    )
}
