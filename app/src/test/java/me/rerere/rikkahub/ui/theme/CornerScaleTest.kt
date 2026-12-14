package me.rerere.rikkahub.ui.theme

import me.rerere.rikkahub.data.datastore.AppearanceSetting
import me.rerere.rikkahub.data.datastore.CORNER_SCALE_RANGE
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 圆角只有一个换算公式：设计常量 × `cornerScale`。设置页拖滑块时改的就是它，
 * 所以这条公式断了，滑块看起来就是死的。
 */
class CornerScaleTest {

    @Test
    fun `default appearance keeps every radius at the designed value`() {
        val scale = AppearanceSetting.DEFAULT.cornerScale
        assertEquals(1f, scale, 0f)
        listOf(4f, 6f, 10f, 12f, 16f, 18f, 20f, 24f).forEach { radius ->
            assertEquals(radius, scaledCornerValue(radius, scale), 0f)
        }
    }

    @Test
    fun `maximum scale multiplies the radius`() {
        // 20dp 的分组卡片 ×1.5 = 30dp，和 CardGroup 手算的老逻辑一致
        assertEquals(30f, scaledCornerValue(20f, CORNER_SCALE_RANGE.endInclusive), 0f)
        assertEquals(9f, scaledCornerValue(6f, CORNER_SCALE_RANGE.endInclusive), 0f)
    }

    @Test
    fun `minimum scale tightens the radius`() {
        assertEquals(10f, scaledCornerValue(20f, CORNER_SCALE_RANGE.start), 0f)
        assertEquals(3f, scaledCornerValue(6f, CORNER_SCALE_RANGE.start), 0f)
    }

    @Test
    fun `scale outside the slider range is clamped instead of blowing the shape up`() {
        // 盘上有手改过的 JSON 时不能让半径变成负的或者几百 dp
        assertEquals(30f, scaledCornerValue(20f, 10f), 0f)
        assertEquals(10f, scaledCornerValue(20f, 0.01f), 0f)
    }

    @Test
    fun `nan scale falls back to the designed radius`() {
        assertEquals(20f, scaledCornerValue(20f, Float.NaN), 0f)
    }

    @Test
    fun `a zero radius stays zero at every scale`() {
        assertEquals(0f, scaledCornerValue(0f, 1.5f), 0f)
        assertEquals(0f, scaledCornerValue(0f, 0.5f), 0f)
    }
}
