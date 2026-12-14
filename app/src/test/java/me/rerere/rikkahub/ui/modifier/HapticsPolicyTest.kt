package me.rerere.rikkahub.ui.modifier

import me.rerere.rikkahub.data.datastore.HapticsLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 震动档位的真值表。
 *
 * 用户报告的「FULL 和 OFF 没区别」就是这张表错了或者根本没被读：
 * 这里逐格断言，FULL 必须比 OFF 多，LIGHT 必须严格夹在中间。
 */
class HapticsPolicyTest {

    @Test
    fun `off never vibrates`() {
        HapticWeight.entries.forEach { weight ->
            assertFalse("weight=$weight", shouldVibrate(HapticsLevel.OFF, weight))
        }
    }

    @Test
    fun `full always vibrates`() {
        HapticWeight.entries.forEach { weight ->
            assertTrue("weight=$weight", shouldVibrate(HapticsLevel.FULL, weight))
        }
    }

    @Test
    fun `light only vibrates for actions with consequences`() {
        assertTrue(shouldVibrate(HapticsLevel.LIGHT, HapticWeight.Major))
        assertFalse(shouldVibrate(HapticsLevel.LIGHT, HapticWeight.Minor))
    }

    @Test
    fun `full covers strictly more than light and off covers nothing`() {
        var offCount = 0
        var lightCount = 0
        var fullCount = 0
        HapticWeight.entries.forEach { weight ->
            if (shouldVibrate(HapticsLevel.OFF, weight)) offCount++
            if (shouldVibrate(HapticsLevel.LIGHT, weight)) lightCount++
            if (shouldVibrate(HapticsLevel.FULL, weight)) fullCount++
        }
        assertTrue(offCount < lightCount)
        assertTrue(lightCount < fullCount)
        assertTrue(fullCount == HapticWeight.entries.size)
    }

    @Test
    fun `every interaction kind is classified`() {
        // 新增交互类型时必须先决定它算不算「有后果」，否则默认落进哪一档都是碰运气
        assertTrue(HapticKind.Press.weight == HapticWeight.Minor)
        assertTrue(HapticKind.Toggle.weight == HapticWeight.Minor)
        assertTrue(HapticKind.Confirm.weight == HapticWeight.Major)
        assertTrue(HapticKind.Gesture.weight == HapticWeight.Major)
    }

    @Test
    fun `off fires nothing across every kind`() {
        // 「при haptics = OFF ни одного вызова» — обходных путей больше нет:
        // все точки в приложении идут через shouldVibrate, а он на OFF всегда false
        var calls = 0
        HapticKind.entries.forEach { kind ->
            if (shouldVibrate(HapticsLevel.OFF, kind.weight)) calls++
        }
        assertEquals(0, calls)
    }

    @Test
    fun `every kind maps to a pattern that actually exists on old android`() {
        // 之前 Toggle 走 SegmentTick、Gesture 走 GestureThresholdActivate，这两个常量
        // 在 Android 14 以下不存在，开关和分段按钮全哑。现在只剩 Tick / Thud 两种。
        HapticKind.entries.forEach { kind ->
            val pattern = kind.pattern()
            assertEquals("kind=$kind", kind.weight == HapticWeight.Minor, pattern == HapticPattern.Tick)
        }
        assertEquals(HapticPattern.Tick, HapticKind.Press.pattern())
        assertEquals(HapticPattern.Tick, HapticKind.Toggle.pattern())
        assertEquals(HapticPattern.Thud, HapticKind.Confirm.pattern())
        assertEquals(HapticPattern.Thud, HapticKind.Gesture.pattern())
    }

    @Test
    fun `switching the level changes what the probe fires`() {
        // 「检查震动」按钮走的是同一个 shouldVibrate：OFF 零下，LIGHT 一下，FULL 两下
        val probeKinds = listOf(HapticKind.Press, HapticKind.Confirm)
        fun fired(level: HapticsLevel) = probeKinds.count { shouldVibrate(level, it.weight) }

        assertEquals(0, fired(HapticsLevel.OFF))
        assertEquals(1, fired(HapticsLevel.LIGHT))
        assertEquals(2, fired(HapticsLevel.FULL))
    }

    @Test
    fun `cue carries the planned duration and amplitude for every kind`() {
        // 换成直接 Vibrator 之后，唯一还可能悄悄坏掉的就是这张参数表：
        // 时长为 0 或振幅为 0 的 effect 在真机上什么都不做，和 OFF 长得一模一样。
        HapticKind.entries.forEach { kind ->
            val cue = cueFor(kind)
            assertTrue("kind=$kind duration", cue.vibrateMs > 0)
            assertTrue("kind=$kind amplitude", cue.peakAmplitude in 1..255)
            assertTrue("kind=$kind timing", cue.timings.all { it >= 0 })
            assertEquals("kind=$kind segments", cue.timings.size, cue.amplitudes.size)
        }
    }

    @Test
    fun `heavier actions vibrate longer and harder`() {
        // 「越有后果越重」是分档存在的理由；参数反过来就等于没有档位
        val press = cueFor(HapticKind.Press)
        val toggle = cueFor(HapticKind.Toggle)
        val confirm = cueFor(HapticKind.Confirm)

        assertTrue(press.vibrateMs < toggle.vibrateMs)
        assertTrue(toggle.vibrateMs < confirm.vibrateMs)
        assertTrue(press.peakAmplitude < toggle.peakAmplitude)
        assertTrue(toggle.peakAmplitude < confirm.peakAmplitude)
    }

    @Test
    fun `one shot cues stay single segment and gesture is a waveform`() {
        assertTrue(cueFor(HapticKind.Press).isOneShot)
        assertTrue(cueFor(HapticKind.Toggle).isOneShot)
        assertTrue(cueFor(HapticKind.Confirm).isOneShot)
        // 手势是唯一的两记连击：起手一下，越阈值一下
        assertFalse(cueFor(HapticKind.Gesture).isOneShot)
        // 数的是「在震的段」，不是 timings 里的正数（中间 40 мс 的静音也是正数）
        assertEquals(2, cueFor(HapticKind.Gesture).amplitudes.count { it > 0 })
    }

    @Test
    fun `summary names the numbers the user sees in settings`() {
        val summary = cueFor(HapticKind.Press).summary
        assertTrue(summary, summary.contains("8 мс"))
        assertTrue(summary, summary.contains("120"))
    }

    @Test
    fun `diagnostics always show six lines`() {
        val lines = HapticsDiagnostics(
            hasVibrator = false,
            hasAmplitudeControl = false,
            ringerMode = RingerMode.SILENT,
            hapticFeedbackEnabled = false,
            level = HapticsLevel.LIGHT,
            engine = HapticsEngine.HapticFeedback,
        ).lines()
        assertEquals(6, lines.size)
        assertTrue(lines[0], lines[0].contains("hasVibrator"))
        assertTrue(lines[0], lines[0].contains("нет"))
        assertTrue(lines[1], lines[1].contains("hasAmplitudeControl"))
        // Режим звонка — причина, по которой вибрацию глушит СИСТЕМА, и её надо видеть
        assertTrue(lines[2], lines[2].contains("ringerMode"))
        assertTrue(lines[2], lines[2].contains("silent"))
        assertTrue(lines[3], lines[3].contains("hapticFeedbackEnabled"))
        assertTrue(lines[3], lines[3].contains("нет"))
        assertTrue(lines[4], lines[4].contains("LIGHT"))
        assertTrue(lines[5], lines[5].contains("haptic feedback"))
    }

    @Test
    fun `unknown system switch is printed as unknown not as off`() {
        // `null` значит «прочитать не дали», а не «выключено»: врать про причину хуже,
        // чем признать, что причина неизвестна
        val lines = HapticsDiagnostics(
            hasVibrator = true,
            hasAmplitudeControl = true,
            ringerMode = RingerMode.UNKNOWN,
            hapticFeedbackEnabled = null,
            level = HapticsLevel.FULL,
            engine = HapticsEngine.VibratorManager,
        ).lines()
        assertTrue(lines[3], lines[3].contains("неизвестно"))
        assertTrue(lines[2], lines[2].contains("unknown"))
    }

    @Test
    fun `probe on off says the level blocked it, not that the device is silent`() {
        val report = HapticsProbeReport(
            diagnostics = diagnostics(HapticsLevel.OFF, hasVibrator = true, engine = HapticsEngine.VibratorManager),
            outcomes = listOf(HapticsOutcome.Skipped, HapticsOutcome.Skipped),
        )
        assertEquals(0, report.fired)
        assertTrue(report.resultLine, report.resultLine.contains("OFF"))
        assertEquals(6, report.stateLines.size)
    }

    @Test
    fun `probe on light reports one of two`() {
        val cue = cueFor(HapticKind.Confirm)
        val report = HapticsProbeReport(
            diagnostics = diagnostics(HapticsLevel.LIGHT, hasVibrator = true, engine = HapticsEngine.VibratorManager),
            outcomes = listOf(
                HapticsOutcome.Skipped,
                HapticsOutcome.Sent(cue, HapticsEngine.VibratorManager),
            ),
        )
        assertEquals(1, report.fired)
        assertTrue(report.resultLine, report.resultLine.contains("1 из 2"))
        assertTrue(report.resultLine, report.resultLine.contains("Отправлено"))
    }

    private fun diagnostics(
        level: HapticsLevel,
        hasVibrator: Boolean,
        engine: HapticsEngine,
    ) = HapticsDiagnostics(
        hasVibrator = hasVibrator,
        hasAmplitudeControl = false,
        ringerMode = RingerMode.NORMAL,
        hapticFeedbackEnabled = true,
        level = level,
        engine = engine,
    )

    @Test
    fun `every outcome has a human readable line`() {
        val cue = cueFor(HapticKind.Press)
        val lines = listOf(
            HapticsOutcome.Sent(cue, HapticsEngine.VibratorManager).describe(),
            HapticsOutcome.FellBack(cue, "no vibrator").describe(),
            HapticsOutcome.Rejected(cue, "SecurityException").describe(),
            HapticsOutcome.Unavailable(cue, "hasVibrator() = false").describe(),
            HapticsOutcome.Skipped.describe(),
        )
        lines.forEach { assertTrue(it, it.isNotBlank()) }
        assertTrue(lines[2], lines[2].contains("SecurityException"))
        assertTrue(lines[3], lines[3].contains("недоступен"))
    }
}
