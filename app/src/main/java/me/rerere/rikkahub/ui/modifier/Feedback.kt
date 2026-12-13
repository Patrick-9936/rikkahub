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
import kotlinx.coroutines.delay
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
 * 震感的两种「物理」档位，和 [HapticKind] 一一对应。
 *
 * 抽成独立枚举是为了让映射能被 JVM 单测覆盖：[HapticFeedbackType] 的伴生对象要碰
 * android.view 的常量表，单测里加载不了，而「哪个动作发哪一档」正是要断言的映射本身。
 */
enum class HapticPattern {
    /** 短促的一点，像键盘按键 */
    Tick,

    /** 一记长按，最有存在感 */
    Thud,
}

/**
 * 交互类型 → 震感。列表行和开关是轻点，有后果的动作是长按。
 *
 * 这里刻意只用 `KeyboardTap` 和 `LongPress` 两种系统常量：
 * 之前 `Toggle` 走 `SegmentTick`、`Gesture` 走 `GestureThresholdActivate`，这两个
 * 常量在 Android 14 以下根本没有，`performHapticFeedback` 拿到一个未知常量直接返回
 * false——设置页那几个开关和分段按钮在旧机器上就是「怎么点都不震」。
 */
internal fun HapticKind.pattern(): HapticPattern = when (this) {
    HapticKind.Press, HapticKind.Toggle -> HapticPattern.Tick
    HapticKind.Confirm, HapticKind.Gesture -> HapticPattern.Thud
}

private fun HapticPattern.toFeedbackType(): HapticFeedbackType = when (this) {
    HapticPattern.Tick -> HapticFeedbackType.KeyboardTap
    HapticPattern.Thud -> HapticFeedbackType.LongPress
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
    val level: HapticsLevel,
) {
    val enabled: Boolean get() = level != HapticsLevel.OFF

    fun perform(kind: HapticKind = HapticKind.Press) {
        if (!shouldVibrate(level, kind.weight)) return
        feedback.performHapticFeedback(kind.pattern().toFeedbackType())
    }

    // 常用动作的短名，调用点读起来就是「发送时震一下」
    fun press() = perform(HapticKind.Press)
    fun toggle() = perform(HapticKind.Toggle)
    fun confirm() = perform(HapticKind.Confirm)
    fun gesture() = perform(HapticKind.Gesture)

    /**
     * 设置页那颗「检查震动」按钮走的路径：轻点 + 有后果的动作各来一下。
     *
     * 全部经过 [perform]，也就是和真实点击完全同一条链（同一份档位判断、同一个
     * `LocalHapticFeedback`），不是另开一个 Vibrator。所以：
     * - OFF 一声不响；
     * - LIGHT 只有第二下（Major）；
     * - FULL 两下都有。
     *
     * 两下之间留 [PROBE_GAP_MS]：贴在一起发会被系统并成一次，用户就分不出这两档了。
     */
    suspend fun probe() {
        perform(HapticKind.Press)
        delay(PROBE_GAP_MS)
        perform(HapticKind.Confirm)
    }

    companion object {
        /** 两次震动之间的间隔：短到不拖沓，长到能被当成两下 */
        const val PROBE_GAP_MS = 160L
    }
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
 * 这里直接用 `LongPress`：不管新档位是 LIGHT 还是 FULL，先让手感落地，再让
 * 「检查震动」按钮去证明档位真的改了行为。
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

    // 按下那一刻就发，不等抬手：抬手才震的手感是「点完了才响」，像慢半拍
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
