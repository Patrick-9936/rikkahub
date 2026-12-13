package me.rerere.rikkahub.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.roundToInt

/**
 * 对比度的混合系数。
 *
 * 描边走满：100% 时 `outline` 等于正文色，输入框边框和分割线一眼可见；
 * `outlineVariant` 只走 85%，仍比正文浅一档，不至于把所有装饰线都变成实心黑条；
 * `onSurfaceVariant` 走 60%，次级正文和辅助说明在 100% 时明显变实，但不至于和正文一样。
 *
 * 0 时三个系数都是 0，函数原样返回，外观设置默认值下的界面前后完全一致。
 */
internal const val CONTRAST_OUTLINE_WEIGHT = 1f
internal const val CONTRAST_OUTLINE_VARIANT_WEIGHT = 0.85f
internal const val CONTRAST_ON_SURFACE_VARIANT_WEIGHT = 0.6f

/**
 * 0..1 的滑杆值乘上单项权重，得到这一项要往正文色靠多少。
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
 * [RikkahubTheme] 在 `colorSchemeConverted` 之后再调用，单测直接对纯函数下断言。
 */
internal fun ColorScheme.withContrast(level: Float): ColorScheme {
    val t = if (level.isNaN()) 0f else level.coerceIn(0f, 1f)
    if (t <= 0f) return this
    return copy(
        outline = outline.towards(onSurface, contrastMix(t, CONTRAST_OUTLINE_WEIGHT)),
        outlineVariant = outlineVariant.towards(onSurface, contrastMix(t, CONTRAST_OUTLINE_VARIANT_WEIGHT)),
        // 只动描边的话 0..100% 之间几乎看不出变化，次级正文一起收
        onSurfaceVariant = onSurfaceVariant.towards(onSurface, contrastMix(t, CONTRAST_ON_SURFACE_VARIANT_WEIGHT)),
    )
}
