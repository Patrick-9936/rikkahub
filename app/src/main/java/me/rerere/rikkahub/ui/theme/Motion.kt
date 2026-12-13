package me.rerere.rikkahub.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.material3.MotionScheme
import kotlin.math.roundToInt

/**
 * 按 [scale]（0..1）收紧 Material 的动画时长。
 *
 * - 1.0 直接返回主题自带的方案，习惯的那套 spring 一点没变；
 * - 0 全部瞬时，给「不要动」的人；
 * - 中间值把 spring 换成按比例缩短的 tween：spring 没法通用地缩放，
 *   但设置项表达的是「快一点/慢一点」，tween 的时长能精确做到。
 */
fun scaledMotionScheme(base: MotionScheme, scale: Float): MotionScheme = when {
    scale >= 0.999f -> base
    scale <= 0.001f -> SnapMotionScheme
    else -> TweenMotionScheme(scale)
}

/** 所有 spec 立刻到位，等同 respects reduced motion。 */
private object SnapMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}

/**
 * 把三种速度映射成 220/140/320ms 的 tween，再乘 [scale]。
 *
 * 位移类用 [FastOutSlowInEasing]（起步快、收尾稳），透明度/颜色用 [LinearOutSlowInEasing]，
 * 这样缩短时长之后曲线形状还是 M3 的味道。
 */
private class TweenMotionScheme(private val scale: Float) : MotionScheme {

    private fun duration(baseMillis: Int): Int = (baseMillis * scale).roundToInt().coerceAtLeast(16)

    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
        tween(durationMillis = duration(220), easing = FastOutSlowInEasing)

    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
        tween(durationMillis = duration(140), easing = FastOutSlowInEasing)

    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
        tween(durationMillis = duration(320), easing = FastOutSlowInEasing)

    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
        tween(durationMillis = duration(220), easing = LinearOutSlowInEasing)

    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
        tween(durationMillis = duration(140), easing = LinearOutSlowInEasing)

    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
        tween(durationMillis = duration(320), easing = LinearOutSlowInEasing)
}
