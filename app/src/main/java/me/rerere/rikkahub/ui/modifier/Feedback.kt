package me.rerere.rikkahub.ui.modifier

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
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
import me.rerere.rikkahub.ui.theme.LocalAppearance
import me.rerere.rikkahub.ui.theme.LocalHapticsDevice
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

    /**
     * Собрать effect под конкретное железо.
     *
     * `amplitudeControl = false` — это `hasAmplitudeControl() == false`: амплитуду такое
     * устройство не принимает. Часть прошивок на `createOneShot(ms, amplitude)` бросает
     * `IllegalArgumentException`, часть молча приводит её к максимуму. Поэтому без контроля
     * амплитуды собираем effect **без** неё (это и есть `DEFAULT_AMPLITUDE`) — иначе
     * «вибрация не работает» оказывается отказом не системы, а нашего собственного вызова.
     */
    fun toEffect(amplitudeControl: Boolean = true): VibrationEffect = when {
        // без контроля амплитуды просим дефолтную: one-arg перегрузки у createOneShot нет
        !amplitudeControl && isOneShot ->
            VibrationEffect.createOneShot(timings[1], VibrationEffect.DEFAULT_AMPLITUDE)
        !amplitudeControl -> VibrationEffect.createWaveform(timings, NO_REPEAT)
        isOneShot -> VibrationEffect.createOneShot(timings[1], amplitudes[1])
        else -> VibrationEffect.createWaveform(timings, amplitudes, NO_REPEAT)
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
    /**
     * Прямое попадание в мотор.
     *
     * [note] — честная пометка о том, что параметр не был передан железу (например,
     * «амплитуда проигнорирована»): без неё `Sent` врёт про то, что амплитуда 120 дошла.
     */
    data class Sent(
        val cue: HapticCue,
        val engine: HapticsEngine,
        val note: String = "",
    ) : HapticsOutcome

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
    private val managerVibrator: Vibrator?,
    private val legacyVibrator: Vibrator?,
) {
    private fun Vibrator?.hasMotor(): Boolean {
        val motor = this ?: return false
        return runCatching { motor.hasVibrator() }.getOrDefault(false)
    }

    /** 真正有马达的直连引擎；两个都没有才是 [HapticsEngine.None]。 */
    val engine: HapticsEngine
        get() = when {
            managerVibrator.hasMotor() -> HapticsEngine.VibratorManager
            legacyVibrator.hasMotor() -> HapticsEngine.Vibrator
            else -> HapticsEngine.None
        }

    /** 有些平板/模拟器有服务没有马达，`hasVibrator()` 是唯一诚实的问题 */
    val hasVibrator: Boolean get() = engine != HapticsEngine.None

    /** 振幅能不能控制。问的是当前引擎，别的引擎的能力跟它无关。 */
    val hasAmplitudeControl: Boolean
        get() = runCatching { activeVibrator()?.hasAmplitudeControl() == true }.getOrDefault(false)

    private fun activeVibrator(): Vibrator? = when {
        managerVibrator.hasMotor() -> managerVibrator
        legacyVibrator.hasMotor() -> legacyVibrator
        else -> null
    }

    /**
     * 直连引擎的排队顺序：manager → legacy。
     *
     * API < 31 的 manager 位置永远是 null，留在队里是有意的——диагностика должна
     * показать «VibratorManager: Unavailable(нет на API < 31)», а не молча его пропустить.
     */
    private fun directEngines(): List<Pair<HapticsEngine, Vibrator?>> {
        val engines = mutableListOf<Pair<HapticsEngine, Vibrator?>>()
        engines += HapticsEngine.VibratorManager to managerVibrator
        // 同一个实例不重复排队：API 31+ 老接口可能把同一个马达再包一层，
        // 真重复发就是两次震动，用户会以为「一下变重了」
        if (legacyVibrator != null && legacyVibrator !== managerVibrator) {
            engines += HapticsEngine.Vibrator to legacyVibrator
        }
        return engines
    }

    /**
     * 主路径：第一个成功的引擎赢，后面不再调用。
     *
     * 上一次失败的原因不会丢：失败才会往下走，走到最后就把最后一条原因交出去。
     */
    fun vibrate(cue: HapticCue): HapticsOutcome {
        var last: HapticsOutcome = HapticsOutcome.Unavailable(cue, "нет сервиса вибратора")
        directEngines().forEach { (engine, motor) ->
            val outcome = send(motor, engine, cue)
            if (outcome is HapticsOutcome.Sent) return outcome
            last = outcome
        }
        return last
    }

    /**
     * Диагностика: каждый прямой движок пробуется по очереди. Между попытками — [gapMs]:
     * подряд идущие вызовы система склеивает в одну вибрацию, и таблица «три Sent»
     * при одном ощутимом толчке была бы ложью.
     */
    suspend fun attemptAllSpaced(cue: HapticCue, gapMs: Long): List<HapticsAttempt> {
        val results = mutableListOf<HapticsAttempt>()
        directEngines().forEach { (engine, motor) ->
            results += HapticsAttempt(engine, send(motor, engine, cue))
            delay(gapMs)
        }
        return results
    }

    private fun send(motor: Vibrator?, engine: HapticsEngine, cue: HapticCue): HapticsOutcome {
        if (motor == null) {
            val why = when {
                engine != HapticsEngine.VibratorManager -> "сервис не получен"
                // На API < 31 VibratorManager не существует вовсе — это не отказ мотора
                Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> "нет на API < 31"
                else -> "VibratorManager.defaultVibrator = null"
            }
            return HapticsOutcome.Unavailable(cue, why)
        }
        if (!motor.hasMotor()) return HapticsOutcome.Unavailable(cue, "hasVibrator() = false")

        // 没有 `hasAmplitudeControl()` 的 мотор амплитуду не принимает: часть прошивок
        // на `createOneShot(ms, amp)` бросает IllegalArgumentException, часть молча
        // игнорирует. Поэтому ветка на оба случая, а не один `runCatching`.
        val amplitudeControl = runCatching { motor.hasAmplitudeControl() }.getOrDefault(false)
        val effect = runCatching { cue.toEffect(amplitudeControl) }.getOrElse { error ->
            return HapticsOutcome.Rejected(cue, "effect: ${error.shortLabel()}")
        }
        return runCatching { motor.vibrate(effect) }.fold(
            onSuccess = {
                HapticsOutcome.Sent(
                    cue = cue,
                    engine = engine,
                    note = if (amplitudeControl) "" else "амплитуда не передана: нет контроля",
                )
            },
            // 老机器会因振幅超出设备范围抛 IllegalArgumentException，抓不到就是崩溃
            onFailure = { HapticsOutcome.Rejected(cue, it.shortLabel()) },
        )
    }

    companion object {
        fun resolve(context: Context): HapticsDevice = runCatching {
            val fromManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                null
            }
            // 老路径也要留着：manager 的 мотор может отказать, а legacy-обёртка — нет
            val legacy = context.getSystemService(Vibrator::class.java)
            HapticsDevice(managerVibrator = fromManager, legacyVibrator = legacy)
        }.getOrElse { HapticsDevice(null, null) }
    }
}

/** Режим звонка: при SILENT система глушит вибрацию приложения — это надо ВИДЕТЬ. */
enum class RingerMode(val label: String) {
    NORMAL("normal"),
    SILENT("silent"),
    VIBRATE("vibrate"),
    UNKNOWN("unknown"),
}

/**
 * Что говорит сама система — то, что приложение не контролирует.
 *
 * `Context` передаётся явно и один раз: класс не читает `LocalContext` и не зависит
 * от composition. Обе настройки читаются, а не «исправляются»: если система глушит
 * вибрацию, приложение обязано показать это, а не делать вид, что виноват код.
 */
class HapticsSystemProbe internal constructor(private val context: Context) {
    fun ringerMode(): RingerMode = runCatching {
        when (context.getSystemService(AudioManager::class.java)?.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> RingerMode.NORMAL
            AudioManager.RINGER_MODE_SILENT -> RingerMode.SILENT
            AudioManager.RINGER_MODE_VIBRATE -> RingerMode.VIBRATE
            else -> RingerMode.UNKNOWN
        }
    }.getOrDefault(RingerMode.UNKNOWN)

    /** `null` = прочитать не дали: некоторые прошивки закрывают настройку. */
    fun hapticFeedbackEnabled(): Boolean? = runCatching {
        Settings.System.getInt(
            context.contentResolver,
            Settings.System.HAPTIC_FEEDBACK_ENABLED,
            1,
        ) != 0
    }.getOrNull()

    companion object {
        fun from(context: Context): HapticsSystemProbe =
            HapticsSystemProbe(context.applicationContext ?: context)
    }
}

/**
 * Шесть строк диагностики — на экране всегда, а не только после нажатия.
 *
 * Две последние зависят от приложения, четыре первые — от железа и системы:
 * именно они отвечают на вопрос «есть ли мотор» и «не глушит ли его система».
 */
@Stable
class HapticsDiagnostics(
    val hasVibrator: Boolean,
    val hasAmplitudeControl: Boolean,
    val ringerMode: RingerMode,
    val hapticFeedbackEnabled: Boolean?,
    val level: HapticsLevel,
    val engine: HapticsEngine,
) {
    fun lines(): List<String> = listOf(
        "hasVibrator: ${yesNo(hasVibrator)}",
        "hasAmplitudeControl: ${yesNo(hasAmplitudeControl)}",
        "ringerMode: ${ringerMode.label}",
        "hapticFeedbackEnabled: ${hapticFeedbackEnabled?.let(::yesNo) ?: "неизвестно"}",
        "уровень: ${level.name}",
        "движок: ${engine.label}",
    )
}

private fun yesNo(value: Boolean): String = if (value) "да" else "нет"

/** Одна попытка одного движка — строка таблицы в настройках. */
class HapticsAttempt(
    val engine: HapticsEngine,
    val outcome: HapticsOutcome,
) {
    val sent: Boolean get() = outcome is HapticsOutcome.Sent

    val verdict: String
        get() = when (val result = outcome) {
            is HapticsOutcome.Sent -> buildString {
                append("Sent(")
                append(result.cue.summary)
                if (result.note.isNotEmpty()) {
                    append(", ")
                    append(result.note)
                }
                append(")")
            }
            is HapticsOutcome.FellBack -> "FellBack(${result.cause})"
            is HapticsOutcome.Rejected -> "Rejected(${result.cause})"
            is HapticsOutcome.Unavailable -> "Unavailable(${result.cause})"
            HapticsOutcome.Skipped -> "Skipped(уровень OFF)"
        }

    /** «VibratorManager: Rejected(IllegalArgumentException)» */
    val line: String get() = "${engine.label}: $verdict"
}

/**
 * Результат кнопки-испытания одной длительности: все движки по очереди, у каждого своя строка.
 *
 * Три длительности (8/25/100 мс) нужны ровно для одного: отличить «вибрация сломана»
 * от «вибрация есть, но 8 мс мотор не успевает раскрутить».
 */
class HapticsEngineTestReport(
    val durationMs: Long,
    val attempts: List<HapticsAttempt>,
) {
    val lines: List<String> get() = attempts.map { it.line }
}

/**
 * 设置页「检查震动」跑完一次之后的完整结果。
 *
 * 用户看不到 logcat，所以每一条都必须落成一行字：要么证明参数到了硬件，
 * 要么指名道姓说哪一层拒绝了。
 */
@Stable
class HapticsProbeReport internal constructor(
    val diagnostics: HapticsDiagnostics,
    val outcomes: List<HapticsOutcome>,
) {
    val level: HapticsLevel get() = diagnostics.level
    val hasVibrator: Boolean get() = diagnostics.hasVibrator
    val engine: HapticsEngine get() = diagnostics.engine

    /** 六行 состояния — те же, что на экране до нажатия */
    val stateLines: List<String> get() = diagnostics.lines()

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
    is HapticsOutcome.Sent -> buildString {
        append("Отправлено: ${cue.summary} · ${engine.label}")
        if (note.isNotEmpty()) append(" ($note)")
    }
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
    private val systemProbe: HapticsSystemProbe,
    val level: HapticsLevel,
) {
    val enabled: Boolean get() = level != HapticsLevel.OFF

    val hasVibrator: Boolean get() = device.hasVibrator

    val engineLabel: String get() = device.engine.label

    /**
     * Шесть строк диагностики. Читаются заново при каждом обращении: режим звонка
     * и системный выключатель меняются в любой момент, кэш тут врал бы.
     */
    val diagnostics: HapticsDiagnostics
        get() = HapticsDiagnostics(
            hasVibrator = device.hasVibrator,
            hasAmplitudeControl = device.hasAmplitudeControl,
            ringerMode = systemProbe.ringerMode(),
            hapticFeedbackEnabled = systemProbe.hapticFeedbackEnabled(),
            level = level,
            engine = device.engine,
        )

    val diagnosticLines: List<String> get() = diagnostics.lines()

    fun perform(kind: HapticKind = HapticKind.Press): HapticsOutcome {
        if (!shouldVibrate(level, kind.weight)) return HapticsOutcome.Skipped

        val cue = cueFor(kind)
        // 第一个 движок: manager → legacy. Первый успешный побеждает, причина отказа
        // предыдущего сохраняется и уходит наверх строкой.
        val direct = device.vibrate(cue)
        if (direct is HapticsOutcome.Sent) return direct

        // Второй движок, он же последний: системный канал. Зовём при ЛЮБОМ отказе
        // прямого пути (нет сервиса, нет мотора, SecurityException) — если он ответил,
        // вибрация всё-таки дошла, и диагностика обязана это показать.
        // performHapticFeedback возвращает Unit: «не упало» ≠ «мотор крутился»,
        // поэтому причина прямого отказа едет вместе с результатом.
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
        return HapticsProbeReport(diagnostics, results)
    }

    /**
     * 三颗「8 / 25 / 100 мс」按钮：通一次全部引擎，每层单独一行 результат.
     *
     * Это НЕ пользовательское взаимодействие, а испытание железа, но порог тот же:
     * на OFF кнопка не зовёт вибратор вообще — ноль вызовов остаётся нулём.
     *
     * Смысл короткого теста: 8 мс есть в таблице параметров при каждом нажатии, и если
     * мотор на 8 мс не отвечает, а на 100 отвечает — «вибрация не работает» значит
     * «слишком коротко для этого мотора», а не «сломано».
     */
    suspend fun testEngines(durationMs: Long): HapticsEngineTestReport {
        val cue = HapticCue.oneShot(durationMs, TEST_AMPLITUDE)
        if (!shouldVibrate(level, HapticWeight.Major)) {
            return HapticsEngineTestReport(
                durationMs = durationMs,
                attempts = listOf(
                    HapticsAttempt(HapticsEngine.VibratorManager, HapticsOutcome.Skipped),
                    HapticsAttempt(HapticsEngine.Vibrator, HapticsOutcome.Skipped),
                    HapticsAttempt(HapticsEngine.HapticFeedback, HapticsOutcome.Skipped),
                ),
            )
        }

        val attempts = device.attemptAllSpaced(cue, ENGINE_GAP_MS).toMutableList()
        val fallback = runCatching { feedback.performHapticFeedback(HapticFeedbackType.LongPress) }
        attempts += HapticsAttempt(
            engine = HapticsEngine.HapticFeedback,
            outcome = if (fallback.isSuccess) {
                HapticsOutcome.Sent(cue, HapticsEngine.HapticFeedback, note = "системный канал, без подтверждения")
            } else {
                HapticsOutcome.Rejected(
                    cue,
                    fallback.exceptionOrNull()?.shortLabel() ?: "нет доставки",
                )
            },
        )
        return HapticsEngineTestReport(durationMs, attempts)
    }

    companion object {
        /** 两次震动之间的间隔：短到不拖沓，长到能被当成两下 */
        const val PROBE_GAP_MS = 160L

        /** Между попытками разных движков: иначе система склеит их в одну */
        const val ENGINE_GAP_MS = 220L

        /** Амплитуда теста — максимум, чтобы «тихо» не было вторым неизвестным */
        const val TEST_AMPLITUDE = 255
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

/**
 * Гарантированный вибратор для любого поддерева.
 *
 * Тема выдаёт один экземпляр на всё приложение, но composition бывает и без провайдера
 * (диалог в отдельном окне, превью, тестовый хост). Тогда `LocalHapticsDevice` — null,
 * и резолв делается здесь, явно от `Context`; иначе «нет провайдера» выглядело бы
 * ровно как «нет вибратора», и молчание было бы неотличимо от поломки.
 */
@Composable
fun rememberLocalHapticsDevice(): HapticsDevice {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext ?: context }
    val provided = LocalHapticsDevice.current
    // remember без условного вызова @Composable: сервис открывается только если провайдера нет
    return remember(provided, appContext) { provided ?: HapticsDevice.resolve(appContext) }
}

/** `AudioManager` / `Settings` требуют Context — берём его здесь и передаём явно. */
@Composable
private fun rememberSystemProbe(): HapticsSystemProbe {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext ?: context }
    return remember(appContext) { HapticsSystemProbe.from(appContext) }
}

@Composable
fun rememberAppearanceHaptics(): AppearanceHaptics {
    val feedback = LocalHapticFeedback.current
    // Тот же источник, что у самой настройки: AppearanceSetting из темы. Отдельный
    // LocalHapticsLevel мог разойтись с ним в поддереве без провайдера — тогда слайдер
    // показывал FULL, а вызовы шли на OFF, и «не работает» было правдой.
    val level = LocalAppearance.current.hapticsLevel
    val device = rememberLocalHapticsDevice()
    val probe = rememberSystemProbe()
    return remember(device, feedback, probe, level) {
        AppearanceHaptics(device, feedback, probe, level)
    }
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
    val device = rememberLocalHapticsDevice()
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
