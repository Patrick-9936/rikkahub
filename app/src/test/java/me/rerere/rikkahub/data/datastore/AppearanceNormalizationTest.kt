package me.rerere.rikkahub.data.datastore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 外观设置的两个入口：盘上的 JSON（[AppearanceSetting.normalized]）和设置页的滑块
 * （[glassLevelFromSlider]）。两者必须落到主题能吃的同一段范围里，否则滑块停在哪档、
 * 实际生效哪档就对不上。
 */
class AppearanceNormalizationTest {

    @Test
    fun `default appearance is already normalized`() {
        assertEquals(AppearanceSetting.DEFAULT, AppearanceSetting.DEFAULT.normalized())
    }

    @Test
    fun `corner scale is clamped to its slider range`() {
        assertEquals(CORNER_SCALE_RANGE.start, AppearanceSetting(cornerScale = -3f).normalized().cornerScale, 0f)
        assertEquals(CORNER_SCALE_RANGE.endInclusive, AppearanceSetting(cornerScale = 9f).normalized().cornerScale, 0f)
        assertEquals(1.25f, AppearanceSetting(cornerScale = 1.25f).normalized().cornerScale, 0f)
    }

    @Test
    fun `motion and contrast are clamped to 0 and 1`() {
        val tooFast = AppearanceSetting(motionScale = -1f, contrastLevel = -2f).normalized()
        assertEquals(0f, tooFast.motionScale, 0f)
        assertEquals(0f, tooFast.contrastLevel, 0f)

        val tooSlow = AppearanceSetting(motionScale = 8f, contrastLevel = 4f).normalized()
        assertEquals(1f, tooSlow.motionScale, 0f)
        assertEquals(1f, tooSlow.contrastLevel, 0f)
    }

    @Test
    fun `nan values fall back to the range start instead of leaking through`() {
        val appearance = AppearanceSetting(
            cornerScale = Float.NaN,
            motionScale = Float.NaN,
            contrastLevel = Float.NaN,
        ).normalized()
        assertEquals(CORNER_SCALE_RANGE.start, appearance.cornerScale, 0f)
        assertEquals(0f, appearance.motionScale, 0f)
        assertEquals(0f, appearance.contrastLevel, 0f)
    }

    @Test
    fun `glass level is clamped to the range the theme expects`() {
        assertEquals(0, AppearanceSetting(glassLevel = -4).normalized().glassLevel)
        assertEquals(GLASS_LEVEL_RANGE.last, AppearanceSetting(glassLevel = 12).normalized().glassLevel)
    }

    @Test
    fun `glass slider maps every reachable position into the stored level range`() {
        var value = GLASS_LEVEL_RANGE.first.toFloat()
        val max = GLASS_LEVEL_RANGE.last.toFloat()
        while (value <= max) {
            val level = glassLevelFromSlider(value)
            assertTrue("slider=$value level=$level", level in GLASS_LEVEL_RANGE)
            value += 0.05f
        }
    }

    @Test
    fun `glass slider snaps to the nearest step`() {
        assertEquals(0, glassLevelFromSlider(0f))
        assertEquals(0, glassLevelFromSlider(0.2f))
        assertEquals(1, glassLevelFromSlider(0.6f))
        assertEquals(2, glassLevelFromSlider(1.6f))
        assertEquals(3, glassLevelFromSlider(2.62f))
        // 越界和 NaN 都收进范围
        assertEquals(GLASS_LEVEL_RANGE.first, glassLevelFromSlider(-7f))
        assertEquals(GLASS_LEVEL_RANGE.last, glassLevelFromSlider(9f))
        assertEquals(GLASS_LEVEL_RANGE.first, glassLevelFromSlider(Float.NaN))
    }

    @Test
    fun `haptics level enum round trips through its serial names`() {
        // 设置页的按钮直接枚举 entries，顺序就是 OFF → LIGHT → FULL，主题按同一个枚举分支
        assertEquals(
            listOf(HapticsLevel.OFF, HapticsLevel.LIGHT, HapticsLevel.FULL),
            HapticsLevel.entries.toList(),
        )
    }
}
