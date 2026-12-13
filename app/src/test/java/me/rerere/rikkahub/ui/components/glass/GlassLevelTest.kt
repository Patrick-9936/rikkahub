package me.rerere.rikkahub.ui.components.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 外观设置里的玻璃滑块「调了没反应」是真实出现过的 bug：等级写进了设置、读出来也对，
 * 但渲染参数几乎不随等级变，于是 1 级和 3 级看起来一模一样。
 *
 * 这些断言把关的是 GlassLevels.kt 的纯函数，不需要设备：
 * 0 级必须全关，1..3 级必须每一档都明显更强。
 */
class GlassLevelTest {

    @Test
    fun `level 0 turns every glass parameter off`() {
        assertEquals(0f, glassTintAlpha(0), 0f)
        assertEquals(0, glassBlurRadiusDp(0))
        assertEquals(0, glassRefractionHeightDp(0))
        assertEquals(0, glassRefractionAmountDp(0))
        assertEquals(0f, glassBorderAlpha(0), 0f)
        assertEquals(0f, glassSpecularAlpha(0), 0f)
        assertEquals(0f, glassChromaticAlpha(0), 0f)
        assertEquals(0f, glassHighlightWidthDp(0), 0f)
        assertEquals(0f, glassHighlightAlpha(0), 0f)
        assertEquals(0, glassInnerShadowRadiusDp(0))
        assertEquals(0f, glassInnerShadowAlpha(0), 0f)
        assertEquals(0, glassShadowRadiusDp(0))
        assertEquals(0f, glassShadowAlpha(0), 0f)
    }

    @Test
    fun `tint gets more transparent as level rises`() {
        val a1 = glassTintAlpha(1)
        val a2 = glassTintAlpha(2)
        val a3 = glassTintAlpha(3)
        assertTrue("1 level must still keep text readable", a1 > 0.4f)
        assertTrue(a1 > a2)
        assertTrue(a2 > a3)
        // 相邻两档至少差 10% 不透明度，滑一下能看出来
        assertTrue(a1 - a2 >= 0.1f)
        assertTrue(a2 - a3 >= 0.1f)
    }

    @Test
    fun `blur and refraction grow with level`() {
        assertTrue(glassBlurRadiusDp(1) < glassBlurRadiusDp(2))
        assertTrue(glassBlurRadiusDp(2) < glassBlurRadiusDp(3))
        assertTrue(glassRefractionHeightDp(1) < glassRefractionHeightDp(2))
        assertTrue(glassRefractionHeightDp(2) < glassRefractionHeightDp(3))
        assertTrue(glassRefractionAmountDp(1) < glassRefractionAmountDp(2))
        assertTrue(glassRefractionAmountDp(2) < glassRefractionAmountDp(3))
    }

    @Test
    fun `every static cue is visible from level 1 up`() {
        for (level in 1..3) {
            assertTrue("border at $level", glassBorderAlpha(level) > 0f)
            assertTrue("specular at $level", glassSpecularAlpha(level) > 0f)
            assertTrue("highlight at $level", glassHighlightAlpha(level) > 0f)
            assertTrue("inner shadow at $level", glassInnerShadowAlpha(level) > 0f)
            assertTrue("outer shadow at $level", glassShadowAlpha(level) > 0f)
        }
    }

    @Test
    fun `static cues get stronger with level`() {
        assertTrue(glassBorderAlpha(1) < glassBorderAlpha(2))
        assertTrue(glassBorderAlpha(2) < glassBorderAlpha(3))
        assertTrue(glassSpecularAlpha(1) < glassSpecularAlpha(2))
        assertTrue(glassSpecularAlpha(2) < glassSpecularAlpha(3))
        assertTrue(glassHighlightAlpha(1) < glassHighlightAlpha(2))
        assertTrue(glassHighlightAlpha(2) < glassHighlightAlpha(3))
        assertTrue(glassShadowAlpha(1) < glassShadowAlpha(2))
        assertTrue(glassShadowAlpha(2) < glassShadowAlpha(3))
        assertTrue(glassShadowRadiusDp(1) < glassShadowRadiusDp(2))
        assertTrue(glassShadowRadiusDp(2) < glassShadowRadiusDp(3))
        assertTrue(glassInnerShadowAlpha(1) < glassInnerShadowAlpha(2))
        assertTrue(glassInnerShadowAlpha(2) < glassInnerShadowAlpha(3))
    }

    @Test
    fun `chromatic fringe starts at level 2 and depth effect at level 3`() {
        val spec1 = glassSpec(1)
        val spec2 = glassSpec(2)
        val spec3 = glassSpec(3)
        assertEquals(0f, spec1.chromaticAlpha, 0f)
        assertFalse(spec1.chromaticAberration)
        assertFalse(spec1.depthEffect)

        assertTrue(spec2.chromaticAlpha > 0f)
        assertTrue(spec2.chromaticAberration)
        assertFalse(spec2.depthEffect)

        assertTrue(spec3.chromaticAlpha > spec2.chromaticAlpha)
        assertTrue(spec3.chromaticAberration)
        assertTrue(spec3.depthEffect)
    }

    @Test
    fun `glassSpec mirrors the per level helpers`() {
        for (level in 0..3) {
            val spec = glassSpec(level)
            assertEquals(glassTintAlpha(level), spec.tintAlpha, 0f)
            assertEquals(glassBlurRadiusDp(level), spec.blurRadiusDp)
            assertEquals(glassRefractionHeightDp(level), spec.refractionHeightDp)
            assertEquals(glassRefractionAmountDp(level), spec.refractionAmountDp)
            assertEquals(glassBorderAlpha(level), spec.borderAlpha, 0f)
            assertEquals(glassSpecularAlpha(level), spec.specularAlpha, 0f)
            assertEquals(glassChromaticAlpha(level), spec.chromaticAlpha, 0f)
            assertEquals(glassHighlightAlpha(level), spec.highlightAlpha, 0f)
            assertEquals(glassShadowRadiusDp(level), spec.shadowRadiusDp)
            assertEquals(glassShadowAlpha(level), spec.shadowAlpha, 0f)
        }
    }

    @Test
    fun `levels outside the slider range are clamped`() {
        assertEquals(glassTintAlpha(0), glassTintAlpha(-5), 0f)
        assertEquals(glassBorderAlpha(0), glassBorderAlpha(-1), 0f)
        assertEquals(glassTintAlpha(3), glassTintAlpha(9), 0f)
        assertEquals(glassBorderAlpha(3), glassBorderAlpha(99), 0f)
    }
}
