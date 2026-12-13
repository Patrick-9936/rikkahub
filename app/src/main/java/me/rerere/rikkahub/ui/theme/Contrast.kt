package me.rerere.rikkahub.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.roundToInt

/**
 * 对比度的混合系数。
 *
 * 走满时三件事同时发生，滑块拖到底一眼就能看出来：
 * - `outline` 和 `onSurfaceVariant` 直接等于正文色（100% 时完全重合）；
 * - `outlineVariant` 走 90%，还是比描边浅一档，但已经从「几乎看不见的灰线」变成实线；
 * - `surfaceContainer*` / `surfaceVariant` 往 `surface` 收，卡片和底的色差被压掉。
 *
 * 0 时所有系数都是 0，函数原样返回，外观设置默认值下的界面前后完全一致。
 */
internal const val CONTRAST_OUTLINE_WEIGHT = 1f
internal const val CONTRAST_OUTLINE_VARIANT_WEIGHT = 0.9f
internal const val CONTRAST_ON_SURFACE_VARIANT_WEIGHT = 1f
internal const val CONTRAST_SURFACE_WEIGHT = 0.35f

/**
 * 0..1 的滑杆值乘上单项权重，得到这一项要往目标色靠多少。
 *
 * 纯函数、无除法：0 和 1 是精确端点，越界被夹回，NaN 当 0 处理（`Float.NaN.coerceIn`
 * 会把 NaN 原样放过，后面线性插值再 `roundToInt` 就变成一个随机的颜色）。
 */
internal fun contrastMix(level: Float, weight: Float): Float {
    if (level.isNaN()) return 0f
    return (level.coerceIn(0f, 1f) * weight).coerceIn(0f, 1f)
}

/**
 * 两个 ARGB（32 位、alpha 在最前）之间的线性插值。
 *
 * 单独拿出来是为了单测：不依赖 Compose 的 Color、不依赖 android.graphics，
 * 纯 Long 运算，JVM 上直接跑。alpha 一起插值对不透明的主题色没有副作用。
 */
internal fun mixArgb(from: Long, to: Long, fraction: Float): Long {
    if (fraction.isNaN() || fraction <= 0f) return from
    if (fraction >= 1f) return to
    fun channel(shift: Int): Long {
        val a = (from ushr shift) and 0xFFL
        val b = (to ushr shift) and 0xFFL
        return (a + (b - a) * fraction).roundToInt().toLong().coerceIn(0L, 255L)
    }
    return (channel(24) shl 24) or
        (channel(16) shl 16) or
        (channel(8) shl 8) or
        channel(0)
}

private fun Color.argbLong(): Long = toArgb().toLong() and 0xFFFF_FFFFL

private fun Color.towards(target: Color, fraction: Float): Color =
    if (fraction <= 0f) this else Color(mixArgb(argbLong(), target.argbLong(), fraction).toInt())

/**
 * 把对比度加到**最终**配色上：动态色 / 预设主题 / 自定义主题都先算出自己的 ColorScheme，
 * AMOLED 的黑底再覆盖上去，最后才走这里。这样没有任何一条分支能把设置吃掉。
 *
 * 老的实现只把次级正文拉到正文色的 60%、`outlineVariant` 拉到 85%，在设置页上几乎看不出
 * 变化——拖到 100% 和 0% 的截图对比要靠取色器才分得出来。现在次级正文和描边走满同一档，
 * 滑块停在哪一档，屏上的辅助说明文字就在哪一档变硬。
 *
 * [RikkahubTheme] 在 `colorSchemeConverted` 之后再调用，单测直接对纯函数下断言。
 */
internal fun ColorScheme.withContrast(level: Float): ColorScheme {
    val t = if (level.isNaN()) 0f else level.coerceIn(0f, 1f)
    if (t <= 0f) return this

    val text = onSurface
    // 容器往底色收：颜色越硬，块的层次越靠描边而不是靠色差，不然满屏都是两种灰度
    val surfaceWeight = contrastMix(t, CONTRAST_SURFACE_WEIGHT)

    return copy(
        outline = outline.towards(text, contrastMix(t, CONTRAST_OUTLINE_WEIGHT)),
        outlineVariant = outlineVariant.towards(text, contrastMix(t, CONTRAST_OUTLINE_VARIANT_WEIGHT)),
        // 100% 时次级正文和正文完全同色：设置页每一条说明文字都会跟着变
        onSurfaceVariant = onSurfaceVariant.towards(text, contrastMix(t, CONTRAST_ON_SURFACE_VARIANT_WEIGHT)),
        surfaceVariant = surfaceVariant.towards(surface, surfaceWeight),
        surfaceContainerLowest = surfaceContainerLowest.towards(surface, surfaceWeight),
        surfaceContainerLow = surfaceContainerLow.towards(surface, surfaceWeight),
        surfaceContainer = surfaceContainer.towards(surface, surfaceWeight),
        surfaceContainerHigh = surfaceContainerHigh.towards(surface, surfaceWeight),
        surfaceContainerHighest = surfaceContainerHighest.towards(surface, surfaceWeight),
    )
}
