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
}
