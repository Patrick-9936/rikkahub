package me.rerere.rikkahub.ui.modifier

import me.rerere.rikkahub.data.datastore.HapticsLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Цепочка движков.
 *
 * Таблица на экране настроек — это ровно [HapticsAttempt.line], а не отдельная
 * сборка строк в UI. Здесь её и проверяем: если строка врёт про причину отказа,
 * пользователь снова останется с «не работает» без адреса.
 */
class HapticsCascadeTest {

    @Test
    fun `attempt line names engine result and cause`() {
        val cue = HapticCue.oneShot(120L, 210)

        val rejected = HapticsAttempt(
            engine = HapticsEngine.VibratorManager,
            outcome = HapticsOutcome.Rejected(cue, "IllegalArgumentException"),
        )
        assertEquals("VibratorManager: Rejected(IllegalArgumentException)", rejected.line)
        assertFalse(rejected.sent)

        val sent = HapticsAttempt(
            engine = HapticsEngine.Vibrator,
            outcome = HapticsOutcome.Sent(cue, HapticsEngine.Vibrator),
        )
        assertEquals("Vibrator: Sent(120 мс, амплитуда 210)", sent.line)
        assertTrue(sent.sent)
    }

    @Test
    fun `sent without amplitude control says so instead of pretending`() {
        // Без hasAmplitudeControl() амплитуда не уходит в мотор. Молчать об этом нельзя:
        // иначе «Sent» читается как «120 дошло», а дошла только длительность
        val cue = HapticCue.oneShot(100L, 255)
        val attempt = HapticsAttempt(
            engine = HapticsEngine.Vibrator,
            outcome = HapticsOutcome.Sent(
                cue = cue,
                engine = HapticsEngine.Vibrator,
                note = "амплитуда не передана: нет контроля",
            ),
        )
        assertTrue(attempt.line, attempt.line.contains("нет контроля"))
    }

    @Test
    fun `unavailable keeps the cause for the next layer`() {
        val cue = HapticCue.oneShot(8L, 255)
        val attempt = HapticsAttempt(
            engine = HapticsEngine.VibratorManager,
            outcome = HapticsOutcome.Unavailable(cue, "hasVibrator() = false"),
        )
        assertEquals("VibratorManager: Unavailable(hasVibrator() = false)", attempt.line)
    }

    @Test
    fun `engine test report prints one line per engine`() {
        val cue = HapticCue.oneShot(25L, 255)
        val report = HapticsEngineTestReport(
            durationMs = 25L,
            attempts = listOf(
                HapticsAttempt(HapticsEngine.VibratorManager, HapticsOutcome.Rejected(cue, "SecurityException")),
                HapticsAttempt(HapticsEngine.Vibrator, HapticsOutcome.Sent(cue, HapticsEngine.Vibrator)),
                HapticsAttempt(HapticsEngine.HapticFeedback, HapticsOutcome.Sent(cue, HapticsEngine.HapticFeedback)),
            ),
        )
        assertEquals(3, report.lines.size)
        assertTrue(report.lines[0], report.lines[0].startsWith("VibratorManager: Rejected"))
        assertTrue(report.lines[1], report.lines[1].startsWith("Vibrator: Sent"))
        assertTrue(report.lines[2], report.lines[2].startsWith("haptic feedback: Sent"))
    }

    @Test
    fun `three durations are the three buttons and they grow`() {
        // 8 / 25 / 100 — ровно те три, что стоят кнопками рядом
        listOf(8, 25, 100).forEach { ms ->
            val cue = HapticCue.oneShot(ms.toLong(), 255)
            assertEquals(ms.toLong(), cue.vibrateMs)
            assertTrue(cue.summary, cue.summary.contains("$ms мс"))
        }
        assertTrue(HapticCue.oneShot(8L, 255).vibrateMs < HapticCue.oneShot(25L, 255).vibrateMs)
        assertTrue(HapticCue.oneShot(25L, 255).vibrateMs < HapticCue.oneShot(100L, 255).vibrateMs)
    }

    @Test
    fun `skipped test never claims success`() {
        val report = HapticsEngineTestReport(
            durationMs = 100L,
            attempts = listOf(
                HapticsAttempt(HapticsEngine.VibratorManager, HapticsOutcome.Skipped),
                HapticsAttempt(HapticsEngine.Vibrator, HapticsOutcome.Skipped),
                HapticsAttempt(HapticsEngine.HapticFeedback, HapticsOutcome.Skipped),
            ),
        )
        assertEquals(3, report.lines.size)
        assertTrue(report.lines.all { it.contains("Skipped") })
        assertTrue(report.attempts.none { it.sent })
    }

    @Test
    fun `off blocks the engine test exactly like it blocks a tap`() {
        // «При OFF — ноль вызовов» распространяется и на кнопки-испытания:
        // OFF никогда не зовёт вибратор, даже из диагностики
        assertFalse(shouldVibrate(HapticsLevel.OFF, HapticWeight.Major))
        assertFalse(shouldVibrate(HapticsLevel.OFF, HapticWeight.Minor))
        // Остальные две ступени испытание не блокируют: оно всегда весит Major
        assertTrue(shouldVibrate(HapticsLevel.LIGHT, HapticWeight.Major))
        assertTrue(shouldVibrate(HapticsLevel.FULL, HapticWeight.Major))
    }
}
