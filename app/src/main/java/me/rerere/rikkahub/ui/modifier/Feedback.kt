package me.rerere.rikkahub.ui.modifier

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.delay
import me.rerere.rikkahub.data.datastore.HapticsLevel
import me.rerere.rikkahub.ui.theme.LocalHapticsDevice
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

/** 交互类型，决定发哪一种震动。 */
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
 * 交互类型 → 震感。
 *
 * 这张表只服务于**兜底**路径（[HapticFeedback.performHapticFeedback]）。主路径是
 * [HapticsDevice] 直连 [Vibrator]，见 [cueFor]。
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
 * 一次震动交给硬件的参数。
 *
 * 单段脉冲（`timings.size == 2`）走 `createOneShot(duration, amplitude)`；多段走
 * `createWaveform(timings, amplitudes, -1)`。`amplitudes[i] == 0` 表示那一段是「静音」，
 * 所以 [timings] 的第一段永远是 0 毫秒的静音——波形的时间轴从「关」开始。
 */
@Stable
class HapticCue internal constructor(
    val timings: LongArray,
    val amplitudes: IntArray,
) {
    val isOneShot: Boolean get() = timings.size == 2

    /** 真正在震的毫秒数，不含中间的停顿 */
    val vibrateMs: Long
        get() = timings.indices.filter { amplitudes[it] > 0 }.sumOf { timings[it] }

    /** 最强的一段；UI 上显示的就是它 */
    val peakAmplitude: Int get() = amplitudes.maxOrNull() ?: 0

    fun toEffect(): VibrationEffect = if (isOneShot) {
        VibrationEffect.createOneShot(timings[1], amplitudes[1])
    } else {
        VibrationEffect.createWaveform(timings, amplitudes, NO_REPEAT)
    }

    /** 「8 мс, амплитуда 120」——设置页诊断行的形状 */
    val summary: String
        get() = if (isOneShot) {
            "${timings[1]} мс, амплитуда ${amplitudes[1]}"
        } else {
            "${amplitudes.count { it > 0 }} импульса, $vibrateMs мс, амплитуда $peakAmplitude"
        }

    companion object {
        private const val NO_REPEAT = -1

        fun oneShot(durationMs: Long, amplitude: Int): HapticCue =
            HapticCue(longArrayOf(0, durationMs), intArrayOf(0, amplitude))

        /** 两记连击：`amplitudes` 的 0 段是两下之间的静音 */
        fun waveform(timings: LongArray, amplitudes: IntArray): HapticCue =
            HapticCue(timings, amplitudes)
    }
}

/** 每个动作的物理参数：越有后果，越长越重 */
fun cueFor(kind: HapticKind): HapticCue = when (kind) {
    HapticKind.Press -> HapticCue.oneShot(PRESS_MS, PRESS_AMPLITUDE)
    HapticKind.Toggle -> HapticCue.oneShot(TOGGLE_MS, TOGGLE_AMPLITUDE)
    HapticKind.Confirm -> HapticCue.oneShot(CONFIRM_MS, CONFIRM_AMPLITUDE)
    // 手势是唯一「两下」的：一下起手，一下越阈值
    HapticKind.Gesture -> HapticCue.waveform(
        timings = longArrayOf(0, GESTURE_MS, GESTURE_GAP_MS, GESTURE_MS),
        amplitudes = intArrayOf(0, GESTURE_AMPLITUDE, 0, GESTURE_AMPLITUDE),
    )
}

private const val PRESS_MS = 8L
private const val PRESS_AMPLITUDE = 120
private const val TOGGLE_MS = 12L
private const val TOGGLE_AMPLITUDE = 160
private const val CONFIRM_MS = 25L
private const val CONFIRM_AMPLITUDE = 210
private const val GESTURE_MS = 16L
private const val GESTURE_GAP_MS = 40L
private const val GESTURE_AMPLITUDE = 240

/** 震动实际走的是哪个引擎。设置页原样显示这个值。 */
enum class HapticsEngine(val label: String) {
    /** API 31+：`VibratorManager.defaultVibrator` */
    VibratorManager("VibratorManager"),

    /** 老路径：`getSystemService(Vibrator::class.java)` */
    Vibrator("Vibrator"),

    /** 直连不可用，只剩视图自带的 haptic feedback */
    HapticFeedback("haptic feedback"),

    /** 连服务都没拿到 */
    None("нет"),
}

/** 一次震动请求的下场。设置页把它翻译成一行字。 */
sealed interface HapticsOutcome {
    /** 直接交给了 [Vibrator]，不经过系统的「触感反馈」开关 */
    data class Sent(val cue: HapticCue, val engine: HapticsEngine) : HapticsOutcome

    /** 直连没成，走了 [HapticFeedback.performHapticFeedback] */
    data class FellBack(val cue: HapticCue, val cause: String) : HapticsOutcome

    /** 系统抛了 SecurityException / IllegalArgumentException */
    data class Rejected(val cue: HapticCue, val cause: String) : HapticsOutcome

    /** 没有马达、没有服务，兜底也没成 */
    data class Unavailable(val cue: HapticCue, val cause: String) : HapticsOutcome

    /** 档位过滤掉了，一次都没调用 */
    data object Skipped : HapticsOutcome
}

private fun HapticsOutcome.causeOrEmpty(): String = when (this) {
    is HapticsOutcome.FellBack -> cause
    is HapticsOutcome.Rejected -> cause
    is HapticsOutcome.Unavailable -> cause
    else -> ""
}

private fun Throwable.shortLabel(): String = when (this) {
    is SecurityException -> "SecurityException"
    is IllegalArgumentException -> "IllegalArgumentException"
    else -> javaClass.simpleName
}

/**
 * 直连硬件的那一层，一个进程（更准确：一个 composition）只解析一次。
 *
 * 为什么不再以 `performHapticFeedback` 为主：`View.performHapticFeedback` 走的是系统
 * 「触感反馈（点按/长按时的震动）」通道，MIUI/HyperOS、OneUI、ColorOS 都会按自己的
 * 开关和强度曲线二次裁决，第三方应用拿到的常常是**静默丢弃**——返回 false 也不抛异常，
 * 代码看起来完全正确，机器一声不响。[Vibrator] 是另一条路：只有 `VIBRATE` 权限
 * （已经在 manifest 里）和静音/勿扰策略能拦它。
 */
@Stable
class HapticsDevice internal constructor(
    private val vibrator: Vibrator?,
    val engine: HapticsEngine,
) {
    /** 有些平板/模拟器有服务没有马达，`hasVibrator()` 是唯一诚实的问题 */
    val hasVibrator: Boolean
        get() = runCatching { vibrator?.hasVibrator() == true }.getOrDefault(false)

    fun vibrate(cue: HapticCue): HapticsOutcome {
        val device = vibrator ?: return HapticsOutcome.Unavailable(cue, "нет сервиса вибратора")
        if (!hasVibrator) return HapticsOutcome.Unavailable(cue, "hasVibrator() = false")
        return runCatching { device.vibrate(cue.toEffect()) }.fold(
            onSuccess = { HapticsOutcome.Sent(cue, engine) },
            // 老机器会因振幅超出设备范围抛 IllegalArgumentException，抓不到就是崩溃
            onFailure = { HapticsOutcome.Rejected(cue, it.shortLabel()) },
        )
    }

    companion object {
        fun resolve(context: Context): HapticsDevice = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(VibratorManager::class.java)
                val fromManager = manager?.defaultVibrator
                if (fromManager != null) return HapticsDevice(fromManager, HapticsEngine.VibratorManager)
            }
            val legacy = context.getSystemService(Vibrator::class.java)
            if (legacy != null) HapticsDevice(legacy, HapticsEngine.Vibrator)
            else HapticsDevice(null, HapticsEngine.None)
        }.getOrElse { HapticsDevice(null, HapticsEngine.None) }
    }
}

/** 三行诊断：设备有没有马达、当前档位、走的哪个引擎。纯函数，好测也好读。 */
fun hapticsStateLines(
    hasVibrator: Boolean,
    level: HapticsLevel,
    engine: HapticsEngine,
): List<String> = listOf(
    "hasVibrator: ${if (hasVibrator) "да" else "нет"}",
    "уровень: ${level.name}",
    "движок: ${engine.label}",
)

/**
 * 设置页「检查震动」跑完一次之后的完整结果。
 *
 * 用户看不到 logcat，所以每一条都必须落成一行字：要么证明参数到了硬件，
 * 要么指名道姓说哪一层拒绝了。
 */
@Stable
class HapticsProbeReport internal constructor(
    val level: HapticsLevel,
    val hasVibrator: Boolean,
    val engine: HapticsEngine,
    val outcomes: List<HapticsOutcome>,
) {
    val stateLines: List<String> get() = hapticsStateLines(hasVibrator, level, engine)

    val fired: Int get() = outcomes.count { it !is HapticsOutcome.Skipped }

    val resultLine: String
        get() {
            if (fired == 0) {
                return "Уровень OFF — вибратор не вызывался. Переключите на LIGHT или FULL."
            }
            val tail = outcomes.filter { it !is HapticsOutcome.Skipped }.joinToString(" · ") { it.describe() }
            return "${level.name}: сработало $fired из ${outcomes.size} · $tail"
        }
}

fun HapticsOutcome.describe(): String = when (this) {
    is HapticsOutcome.Sent -> "Отправлено: ${cue.summary} · ${engine.label}"
    is HapticsOutcome.FellBack -> "Через haptic feedback: ${cue.summary} (прямой вибратор: $cause)"
    is HapticsOutcome.Rejected -> "Система отклонила ($cause)"
    is HapticsOutcome.Unavailable -> "Вибратор недоступен на устройстве ($cause)"
    HapticsOutcome.Skipped -> "Уровень OFF — вызовов вибратора не было"
}

/**
 * 外观设置里的 `hapticsLevel` 的唯一分发点。
 *
 * 档位判断只写在 [shouldVibrate] 里，震动怎么发只写在 [perform] 里：
 * - [HapticsLevel.OFF] 什么都不发（连 [HapticsDevice] 都不碰）；
 * - [HapticsLevel.LIGHT] 只发 [HapticWeight.Major]；
 * - [HapticsLevel.FULL] 全发。
 */
@Stable
class AppearanceHaptics internal constructor(
    private val device: HapticsDevice,
    private val feedback: HapticFeedback,
    val level: HapticsLevel,
) {
    val enabled: Boolean get() = level != HapticsLevel.OFF

    val hasVibrator: Boolean get() = device.hasVibrator

    val engineLabel: String get() = device.engine.label

    /** 设置页那三行状态 */
    val diagnostics: List<String> get() = hapticsStateLines(device.hasVibrator, level, device.engine)

    fun perform(kind: HapticKind = HapticKind.Press): HapticsOutcome {
        if (!shouldVibrate(level, kind.weight)) return HapticsOutcome.Skipped

        val cue = cueFor(kind)
        val direct = device.vibrate(cue)
        when (direct) {
            is HapticsOutcome.Sent -> return direct
            // 系统明确拒绝（SecurityException / 振幅非法）：兜底只会静默吞掉，
            // 不如把原因原样留给设置页，用户才知道是权限还是参数
            is HapticsOutcome.Rejected -> return direct
            else -> Unit
        }

        // 兜底：视图自带的 haptic feedback。不需要 VIBRATE 权限，但受系统触感开关
        // 和厂商曲线管辖——只当直连真的失败时才走，绝不和直连重复发。
        // HapticFeedback.performHapticFeedback возвращает Unit, то есть «не упало»
        // значит «отправлено, отказ не пришёл»
        val delivered = runCatching {
            feedback.performHapticFeedback(kind.pattern().toFeedbackType())
        }.isSuccess

        return if (delivered) HapticsOutcome.FellBack(cue, direct.causeOrEmpty())
        else HapticsOutcome.Unavailable(cue, direct.causeOrEmpty())
    }

    // 常用动作的短名，调用点读起来就是「发送时震一下」
    fun press(): HapticsOutcome = perform(HapticKind.Press)
    fun toggle(): HapticsOutcome = perform(HapticKind.Toggle)
    fun confirm(): HapticsOutcome = perform(HapticKind.Confirm)
    fun gesture(): HapticsOutcome = perform(HapticKind.Gesture)

    /**
     * 设置页那颗「检查震动」按钮：轻点 + 有后果的动作各来一下，并把结果带回来。
     *
     * 和真实点击完全同一条链（同一份档位判断、同一个 [HapticsDevice]），所以：
     * - OFF 一声不响，报告写明是档位拦的；
     * - LIGHT 只有第二下（Major）；
     * - FULL 两下都有。
     *
     * 两下之间留 [PROBE_GAP_MS]：贴在一起发会被系统并成一次。
     */
    suspend fun probe(): HapticsProbeReport {
        val results = mutableListOf<HapticsOutcome>()
        results += perform(HapticKind.Press)
        delay(PROBE_GAP_MS)
        results += perform(HapticKind.Confirm)
        return HapticsProbeReport(level, device.hasVibrator, device.engine, results)
    }

    companion object {
        /** 两次震动之间的间隔：短到不拖沓，长到能被当成两下 */
        const val PROBE_GAP_MS = 160L
    }
}

/**
 * 这一档要不要发这种分量的震动。
 *
 * 抽成纯函数是为了能单测。注意它只看档位和权重，不看设备——「没有马达」是
 * [HapticsDevice.hasVibrator] 的事，不是档位的事。
 */
fun shouldVibrate(level: HapticsLevel, weight: HapticWeight): Boolean = when (level) {
    HapticsLevel.OFF -> false
    // 轻档只给「有后果」的动作：发送、删除、拖到阈值、长按
    HapticsLevel.LIGHT -> weight == HapticWeight.Major
    HapticsLevel.FULL -> true
}

/** 一个 composition 只解析一次服务；主题在根部提供，页面/控件只读。 */
@Composable
fun rememberHapticsDevice(): HapticsDevice {
    val context = LocalContext.current
    val appContext = context.applicationContext ?: context
    return remember(appContext) { HapticsDevice.resolve(appContext) }
}

@Composable
fun rememberAppearanceHaptics(): AppearanceHaptics {
    val feedback = LocalHapticFeedback.current
    val level = LocalHapticsLevel.current
    // 正常情况由主题提供；预览/浮窗里没有就本地解析一份，避免每帧重开服务
    val device = LocalHapticsDevice.current ?: rememberHapticsDevice()
    return remember(device, feedback, level) { AppearanceHaptics(device, feedback, level) }
}

/**
 * 设置页试听：选了哪一档就当场震一下，OFF 一声不响。
 *
 * 不读 [LocalHapticsLevel]，因为这一下发生在写回设置之前——控制器拿到的还是旧档位。
 * 用 [HapticKind.Confirm] 的参数：不管新档位是 LIGHT 还是 FULL，先让手感落地，
 * 再让「检查震动」按钮去证明档位真的改了行为。
 */
@Composable
fun rememberHapticsPreview(): (HapticsLevel) -> HapticsOutcome {
    val device = LocalHapticsDevice.current ?: rememberHapticsDevice()
    val feedback = LocalHapticFeedback.current
    return remember(device, feedback) {
        preview@{ level: HapticsLevel ->
            if (level == HapticsLevel.OFF) return@preview HapticsOutcome.Skipped
            val cue = cueFor(HapticKind.Confirm)
            val direct = device.vibrate(cue)
            if (direct is HapticsOutcome.Sent) return@preview direct
            val delivered = runCatching {
                feedback.performHapticFeedback(HapticFeedbackType.LongPress)
            }.isSuccess
            if (delivered) HapticsOutcome.FellBack(cue, direct.causeOrEmpty()) else direct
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
