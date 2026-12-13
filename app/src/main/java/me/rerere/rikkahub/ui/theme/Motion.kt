package me.rerere.rikkahub.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import kotlin.math.roundToInt

/**
 * 「动画关掉了」的分界。滑块停在 0 就是这一档，再往上都按倍率算。
 *
 * 阈值不是 0 而是 0.001：盘上的 JSON 可能是 1e-9 这种手改值，那不该让整屏动画
 * 卡在一个永远不会结束的 16ms 过渡上。
 */
const val MOTION_OFF_THRESHOLD = 0.001f

/**
 * 动画的三种档位。抽成枚举是为了让「0 倍速 = 瞬时」这条能被 JVM 单测钉住：
 * [MotionScheme] / `snap()` 在单测里不一定加载得起来，而这个判断才是设置的含义。
 */
internal enum class MotionBucket {
    /** 全部瞬时，等同 reduced motion */
    Snap,

    /** 按比例缩短的 tween */
    Scaled,

    /** 主题原速，一点不动 */
    Native,
}

internal fun motionBucket(scale: Float): MotionBucket = when {
    scale.isNaN() -> MotionBucket.Snap
    scale >= 0.999f -> MotionBucket.Native
    scale <= MOTION_OFF_THRESHOLD -> MotionBucket.Snap
    else -> MotionBucket.Scaled
}

/**
 * 按 [scale]（0..1）收紧 Material 的动画时长。
 *
 * - 1.0 直接返回主题自带的方案，习惯的那套 spring 一点没变；
 * - 0 全部瞬时，给「不要动」的人；
 * - 中间值把 spring 换成按比例缩短的 tween：spring 没法通用地缩放，
 *   但设置项表达的是「快一点/慢一点」，tween 的时长能精确做到。
 */
fun scaledMotionScheme(base: MotionScheme, scale: Float): MotionScheme =
    when (motionBucket(scale)) {
        MotionBucket.Native -> base
        MotionBucket.Snap -> SnapMotionScheme
        MotionBucket.Scaled -> TweenMotionScheme(scale)
    }

/**
 * 这一帧还需不需要动。
 *
 * 自画的循环动画（shimmer 扫光、头像旋转、等待脉冲、ASR 电平条）不走 `motionScheme`，
 * 只认这个开关：0 倍速时它们必须停在原地，否则「动画 0%」就是个假设置。
 */
@Composable
fun rememberMotionEnabled(): Boolean = motionBucket(LocalMotionScale.current) != MotionBucket.Snap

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
