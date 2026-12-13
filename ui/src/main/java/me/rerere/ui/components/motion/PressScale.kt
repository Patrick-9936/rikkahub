package me.rerere.ui.components.motion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer

/**
 * 按压回弹的默认参数。
 *
 * `dampingRatio` 低于 1 才会有轻微过冲（手感），`stiffness` 高一点按下立刻跟手。
 * `scale` 只收 3%，再多就开始像加载动画，不像按钮。
 */
object PressScaleDefaults {
    const val Scale = 0.97f
    const val DampingRatio = 0.6f
    const val Stiffness = 900f

    /** 低于这个倍率就当成「不要动画」，直接瞬时到位 */
    const val MotionThreshold = 0.001f
}

/**
 * 按住时按 [scale] 缩小、松手弹回。
 *
 * 需要调用方自己把 [interactionSource] 交给 clickable/Surface，否则读不到按压状态。
 * [motionScale] 来自外观设置：0 时瞬时，1 时是默认手感。
 */
@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    scale: Float = PressScaleDefaults.Scale,
    motionScale: Float = 1f,
    transformOrigin: TransformOrigin = TransformOrigin.Center,
): Modifier {
    if (!enabled) return this
    val pressed by interactionSource.collectIsPressedAsState()
    val animated by animateFloatAsState(
        targetValue = if (pressed) scale else 1f,
        animationSpec = if (motionScale <= PressScaleDefaults.MotionThreshold) {
            snap()
        } else {
            spring(
                dampingRatio = PressScaleDefaults.DampingRatio,
                stiffness = PressScaleDefaults.Stiffness,
            )
        },
        label = "press_scale",
    )
    return this.graphicsLayer {
        scaleX = animated
        scaleY = animated
        this.transformOrigin = transformOrigin
    }
}
