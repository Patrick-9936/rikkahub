package me.rerere.rikkahub.ui.components.ui

import me.rerere.rikkahub.data.datastore.ListItemStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 三种列表样式的几何。
 *
 * 用户报「列表样式改了没反应」的原因就在这里：FLAT 以前和 CARDS 走同一条分支
 * （间距都是 2dp、形状都取整块圆角），切过去屏上一模一样。
 */
class CardGroupGeometryTest {

    private val outer = 20f
    private val inner = 4f

    private fun geometry(style: ListItemStyle, index: Int, count: Int) =
        cardGroupItemGeometry(style, index, count, outer, inner)

    @Test
    fun `cards stack into one block with square inner corners`() {
        val first = geometry(ListItemStyle.CARDS, 0, 3)
        assertEquals(outer, first.topDp, 0f)
        assertEquals(inner, first.bottomDp, 0f)
        assertEquals(2f, first.gapDp, 0f)

        val middle = geometry(ListItemStyle.CARDS, 1, 3)
        assertEquals(inner, middle.topDp, 0f)
        assertEquals(inner, middle.bottomDp, 0f)

        val last = geometry(ListItemStyle.CARDS, 2, 3)
        assertEquals(inner, last.topDp, 0f)
        assertEquals(outer, last.bottomDp, 0f)
    }

    @Test
    fun `a single row keeps both outer corners`() {
        val only = geometry(ListItemStyle.CARDS, 0, 1)
        assertEquals(outer, only.topDp, 0f)
        assertEquals(outer, only.bottomDp, 0f)
    }

    @Test
    fun `flat is one slab with no corners and no gaps`() {
        (0 until 3).forEach { index ->
            val flat = geometry(ListItemStyle.FLAT, index, 3)
            assertEquals("index=$index", 0f, flat.topDp, 0f)
            assertEquals("index=$index", 0f, flat.bottomDp, 0f)
            assertEquals("index=$index", 0f, flat.gapDp, 0f)
        }
    }

    @Test
    fun `separated rounds every row and breathes`() {
        (0 until 3).forEach { index ->
            val separated = geometry(ListItemStyle.SEPARATED, index, 3)
            assertEquals("index=$index", outer, separated.topDp, 0f)
            assertEquals("index=$index", outer, separated.bottomDp, 0f)
            assertEquals("index=$index", 10f, separated.gapDp, 0f)
        }
    }

    @Test
    fun `flat really differs from cards`() {
        // 这条就是用户那句话的回归测试：切样式必须看得出来
        val cards = geometry(ListItemStyle.CARDS, 0, 2)
        val flat = geometry(ListItemStyle.FLAT, 0, 2)
        assertNotEquals(cards.topDp, flat.topDp)
        assertNotEquals(cards.gapDp, flat.gapDp)
    }

    @Test
    fun `every style is distinguishable from every other`() {
        val samples = ListItemStyle.entries.map { it to geometry(it, 0, 3) }
        samples.forEach { (styleA, a) ->
            samples.forEach { (styleB, b) ->
                if (styleA != styleB) {
                    assertNotEquals("$styleA vs $styleB", a, b)
                }
            }
        }
    }

    @Test
    fun `gaps run flat below cards below separated`() {
        val flat = geometry(ListItemStyle.FLAT, 0, 2).gapDp
        val cards = geometry(ListItemStyle.CARDS, 0, 2).gapDp
        val separated = geometry(ListItemStyle.SEPARATED, 0, 2).gapDp
        assertTrue("flat=$flat cards=$cards separated=$separated", flat < cards)
        assertTrue("flat=$flat cards=$cards separated=$separated", cards < separated)
    }
}
