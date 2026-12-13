package me.rerere.rikkahub.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 对比度只做三件事：把 `outline` / `outlineVariant` / `onSurfaceVariant` 往 `onSurface` 拉。
 * 这里盯住纯函数——它不依赖 Compose 运行时，跑在 JVM 上，改权重时先在这里断。
 */
class ContrastMathTest {

    private val weights = listOf(
        CONTRAST_OUTLINE_WEIGHT,
        CONTRAST_OUTLINE_VARIANT_WEIGHT,
        CONTRAST_ON_SURFACE_VARIANT_WEIGHT,
    )

    @Test
    fun `zero level leaves every channel exactly where it was`() {
        weights.forEach { weight ->
            assertEquals(0f, contrastMix(0f, weight), 0f)
        }
    }

    @Test
    fun `full level reaches the weight exactly`() {
        assertEquals(1f, contrastMix(1f, CONTRAST_OUTLINE_WEIGHT), 0f)
        assertEquals(
            CONTRAST_OUTLINE_VARIANT_WEIGHT,
            contrastMix(1f, CONTRAST_OUTLINE_VARIANT_WEIGHT),
            0f,
        )
    }

    @Test
    fun `level is clamped to 0 and 1`() {
        assertEquals(0f, contrastMix(-4f, 1f), 0f)
        assertEquals(1f, contrastMix(9f, 1f), 0f)
    }

    @Test
    fun `nan level is treated as off instead of producing a random colour`() {
        assertEquals(0f, contrastMix(Float.NaN, 1f), 0f)
        // 混合系数是 0 时 mixArgb 必须原样返回，不能把 NaN 带进 roundToInt
        assertEquals(0x11223344L, mixArgb(0x11223344L, 0xFFEEDDCCL, contrastMix(Float.NaN, 1f)))
    }

    @Test
    fun `mix is monotonic across the whole slider range`() {
        var previous = -1f
        var level = 0f
        while (level <= 1f) {
            val mix = contrastMix(level, CONTRAST_OUTLINE_WEIGHT)
            assertTrue("level=$level mix=$mix previous=$previous", mix > previous)
            previous = mix
            level += 0.05f
        }
    }

    @Test
    fun `mix never divides by zero and stays finite for any weight`() {
        listOf(0f, 0.001f, 1f, 10_000f, -3f).forEach { weight ->
            val value = contrastMix(0.5f, weight)
            assertTrue("weight=$weight value=$value", value.isFinite())
            assertTrue("weight=$weight value=$value", value in 0f..1f)
        }
    }

    @Test
    fun `mixing from black to white walks the channels linearly`() {
        val from = 0xFF000000L
        val to = 0xFFFFFFFFL
        assertEquals(from, mixArgb(from, to, 0f))
        assertEquals(to, mixArgb(from, to, 1f))
        assertEquals(0xFF808080L, mixArgb(from, to, 0.5019608f))
        // 端点外不越界
        assertEquals(from, mixArgb(from, to, -1f))
        assertEquals(to, mixArgb(from, to, 2f))
    }

    @Test
    fun `dragging the slider to 100 percent moves outline onto the body colour`() {
        val outline = 0xFF79747EL // 中等灰，典型 M3 light 描边
        val onSurface = 0xFF1D1B20L // 正文色
        val mixed = mixArgb(outline, onSurface, contrastMix(1f, CONTRAST_OUTLINE_WEIGHT))
        assertEquals(onSurface, mixed)
        // 0% 时必须停回原色，「默认外观不变」靠这一条
        assertEquals(outline, mixArgb(outline, onSurface, contrastMix(0f, CONTRAST_OUTLINE_WEIGHT)))
    }

    @Test
    fun `secondary text closes less than the outline so hierarchy survives`() {
        // 100% 时描边比次级正文收得更狠，否则整屏一样硬
        assertTrue(CONTRAST_OUTLINE_WEIGHT > CONTRAST_OUTLINE_VARIANT_WEIGHT)
        assertTrue(CONTRAST_OUTLINE_VARIANT_WEIGHT > CONTRAST_ON_SURFACE_VARIANT_WEIGHT)
        assertTrue(CONTRAST_ON_SURFACE_VARIANT_WEIGHT > 0f)
    }
}
