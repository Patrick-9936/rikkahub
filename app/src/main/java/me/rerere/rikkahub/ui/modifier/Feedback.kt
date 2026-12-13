package me.rerere.rikkahub.ui.modifier

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import me.rerere.rikkahub.data.datastore.HapticsLevel
import me.rerere.rikkahub.ui.theme.LocalHapticsLevel
import me.rerere.rikkahub.ui.theme.LocalMotionScale
import me.rerere.ui.components.motion.PressScaleDefaults
import me.rerere.ui.components.motion.pressScale

/**
 * 按压回弹 + 震动，读的是外观设置里的 `motionScale` / `hapticsLevel`。
 *
 * 调用方要把同一个 [interactionSource] 交给 clickable/Surface，否则读不到按压状态。
 * 两项都关掉时这里只剩一个 identity modifier，没有额外开销。
 */
@Composable
fun Modifier.springyPress(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    scale: Float = PressScaleDefaults.Scale,
): Modifier {
    val motionScale = LocalMotionScale.current
    val hapticsLevel = LocalHapticsLevel.current
    val haptic = LocalHapticFeedback.current
    val pressed by interactionSource.collectIsPressedAsState()

    LaunchedEffect(pressed, hapticsLevel) {
        if (pressed && enabled && hapticsLevel != HapticsLevel.OFF) {
            haptic.performHapticFeedback(
                when (hapticsLevel) {
                    HapticsLevel.OFF -> return@LaunchedEffect
                    // 轻反馈：滑动/输入栏按钮那种短促的一下
                    HapticsLevel.LIGHT -> HapticFeedbackType.TextHandleMove
                    // 完整反馈：发送、删除这类有后果的操作
                    HapticsLevel.FULL -> HapticFeedbackType.LongPress
                }
            )
        }
    }

    return pressScale(
        interactionSource = interactionSource,
        enabled = enabled,
        scale = scale,
        motionScale = motionScale,
    )
}
