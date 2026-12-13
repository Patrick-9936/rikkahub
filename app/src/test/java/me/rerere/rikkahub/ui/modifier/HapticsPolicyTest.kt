package me.rerere.rikkahub.ui.modifier

import me.rerere.rikkahub.data.datastore.HapticsLevel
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
}
