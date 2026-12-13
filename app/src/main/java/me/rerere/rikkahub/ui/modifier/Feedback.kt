package me.rerere.rikkahub.ui.modifier

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import me.rerere.rikkahub.data.datastore.HapticsLevel
import me.rerere.rikkahub.ui.theme.LocalHapticsLevel
import me.rerere.rikkahub.ui.theme.LocalMotionScale
import me.rerere.ui.components.motion.PressScaleDefaults
import me.rerere.ui.components.motion.pressScale

/**
 * 一次交互「有没有后果」。LIGHT 只给 [Major] 出手，FULL 两种都给。
 *
 * 分档不是按控件大小，是按用户能不能靠手感确认「这事成了」：
 * 发送、删除、拖到阈值、长按菜单算 [Major]；列表行、切页、开关算 [Minor]。
 */
enum class HapticWeight {
    Minor,
    Major,
}

/** 交互类型，决定发哪一种系统震动。 */
enum class HapticKind(val weight: HapticWeight) {
    /** 点一下，没有后果（列表行、气泡操作） */
    Press(HapticWeight.Minor),

    /** 开关/切换/展开卡片 */
    Toggle(HapticWeight.Minor),

    /** 发送、删除、确认 */
    Confirm(HapticWeight.Major),

    /** 拖拽起手/越过阈值/长按 */
    Gesture(HapticWeight.Major),
}

/**
 * 外观设置里的 `hapticsLevel` 的唯一分发点。
 *
 * 以前只有聊天输入栏的两颗按钮接了震动，设置页的开关、卡片展开、消息操作全都没有，
 * 所以「开了 FULL 也没感觉」。现在所有要震的地方都从 [rememberAppearanceHaptics] 取，
 * 档位判断只写在这一个 `when` 里：
 * - [HapticsLevel.OFF] 什么都不发；
 * - [HapticsLevel.LIGHT] 只发 [HapticWeight.Major]；
 * - [HapticsLevel.FULL] 全发。
 */
@Stable
class AppearanceHaptics internal constructor(
    private val feedback: HapticFeedback,
    private val level: HapticsLevel,
) {
    val enabled: Boolean get() = level != HapticsLevel.OFF

    fun perform(kind: HapticKind = HapticKind.Press) {
        if (!shouldVibrate(level, kind.weight)) return
        feedback.performHapticFeedback(kind.toFeedbackType())
    }

    // 常用动作的短名，调用点读起来就是「发送时震一下」
    fun press() = perform(HapticKind.Press)
    fun toggle() = perform(HapticKind.Toggle)
    fun confirm() = perform(HapticKind.Confirm)
    fun gesture() = perform(HapticKind.Gesture)
}

private fun HapticKind.toFeedbackType(): HapticFeedbackType = when (this) {
    // 轻点：键盘按键那一档，几乎所有 ROM 都实现了
    HapticKind.Press -> HapticFeedbackType.KeyboardTap
    // 切换：分段控件的刻度感
    HapticKind.Toggle -> HapticFeedbackType.SegmentTick
    // 有后果的动作：长按那一档，最明确
    HapticKind.Confirm -> HapticFeedbackType.LongPress
    // 拖拽/阈值：手势阈值确认
    HapticKind.Gesture -> HapticFeedbackType.GestureThresholdActivate
}

/**
 * 这一档要不要发这种分量的震动。
 *
 * 抽成纯函数是为了能单测：`HapticFeedbackType` 的伴生对象会碰 android.view 的常量，
 * JVM 单测里加载不了，而档位判断才是「FULL 和 OFF 到底差在哪」的答案。
 */
fun shouldVibrate(level: HapticsLevel, weight: HapticWeight): Boolean = when (level) {
    HapticsLevel.OFF -> false
    // 轻档只给「有后果」的动作：发送、删除、拖到阈值、长按
    HapticsLevel.LIGHT -> weight == HapticWeight.Major
    HapticsLevel.FULL -> true
}

@Composable
fun rememberAppearanceHaptics(): AppearanceHaptics {
    val feedback = LocalHapticFeedback.current
    val level = LocalHapticsLevel.current
    return remember(feedback, level) { AppearanceHaptics(feedback, level) }
}

/**
 * 设置页试听：选了哪一档就当场震一下，OFF 一声不响。
 *
 * 不读 [LocalHapticsLevel]，因为这一下发生在写回设置之前——控制器拿到的还是旧档位。
 */
@Composable
fun rememberHapticsPreview(): (HapticsLevel) -> Unit {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) {
        preview@{ level: HapticsLevel ->
            if (level == HapticsLevel.OFF) return@preview
            feedback.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
}

/**
 * 只加震动、不动缩放。列表整行按压时缩放会把相邻两行撕开，那种位置用这个。
 *
 * 调用方要把同一个 [interactionSource] 交给 clickable/Surface，否则读不到按压状态。
 */
@Composable
fun Modifier.hapticPress(
    interactionSource: InteractionSource,
    kind: HapticKind = HapticKind.Press,
    enabled: Boolean = true,
): Modifier {
    val haptics = rememberAppearanceHaptics()
    val pressed by interactionSource.collectIsPressedAsState()

    LaunchedEffect(pressed, haptics, kind) {
        if (pressed && enabled) {
            haptics.perform(kind)
        }
    }

    return this
}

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
    kind: HapticKind = HapticKind.Press,
): Modifier {
    val motionScale = LocalMotionScale.current

    return hapticPress(interactionSource = interactionSource, kind = kind, enabled = enabled)
        .pressScale(
            interactionSource = interactionSource,
            enabled = enabled,
            scale = scale,
            motionScale = motionScale,
        )
}
