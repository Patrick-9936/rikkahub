package me.rerere.rikkahub.ui.design

import androidx.compose.foundation.shape.CircleShape
import me.rerere.rikkahub.data.datastore.AppearanceSetting
import me.rerere.rikkahub.data.datastore.GlassScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 这一层是「换语言会不会让整棵树重组」的唯一证据，所以在 JVM 上把 `equals` 钉死。
 *
 * 背景：`DesignTokens` 里有一个接口字段（[SurfaceRenderer]）。接口默认按引用比较，
 * 如果渲染器不按策略比较，`LocalDesign` 每次组合都会拿到「新值」——读它的组件全部重组，
 * 一次普通点击就会把整页重画一遍。这里测的不是风格，是那个风险。
 */
class DesignTokensTest {

    private fun bar() = SurfaceSpec(kind = SurfaceKind.BAR, shape = CircleShape)

    private fun card() = SurfaceSpec(kind = SurfaceKind.CARD, shape = CircleShape)

    // 同一个外观、两个不同实例（盘上读出来的对象从来不是同一个引用）→ token 必须相等
    @Test
    fun `equal appearances produce equal tokens`() {
        val first = DesignTokens.of(AppearanceSetting())
        val second = DesignTokens.of(AppearanceSetting())

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        // 渲染器也必须按策略比较，否则外层 data class 的 equals 依旧会失效
        assertEquals(first.surfaces, second.surfaces)
    }

    // 相等不是「永远相等」：玻璃档位一变，token 就该不相等，否则上面的测试是空转
    @Test
    fun `tokens change when the material configuration changes`() {
        val two = DesignTokens.of(AppearanceSetting(glassLevel = 2))
        val three = DesignTokens.of(AppearanceSetting(glassLevel = 3))

        assertNotEquals(two, three)
        assertNotEquals(two.surfaces, three.surfaces)
        assertEquals(two, DesignTokens.of(AppearanceSetting(glassLevel = 2)))
    }

    // 默认设置下 MD3 渲染器就是零对象：任何表面都没有材料。
    // 这条也是「Этап 0 不改变像素」的第一道护栏——等级 0 时没有任何东西被画上去。
    @Test
    fun `material3 renderer draws nothing at level 0`() {
        val design = DesignTokens.of(AppearanceSetting.DEFAULT)

        assertEquals(0, design.surfaces.levelFor(bar()))
        assertEquals(0, design.surfaces.levelFor(card()))
        assertEquals(0f, design.surfaces.tintAlphaFor(bar()), 0f)
    }

    // 表面身份 → 玻璃类型的映射必须和迁移前的调用点一致，否则「玻璃开着但气泡不涂」这类
    // 差一档的问题会从渲染器里重新长出来
    @Test
    fun `surface kind maps to the same targets the call sites used`() {
        val design = DesignTokens.of(
            AppearanceSetting(glassLevel = 2, glassScope = GlassScope.SURFACES),
        )

        assertTrue("BAR must carry a material in SURFACES", design.surfaces.levelFor(bar()) > 0)
        assertTrue("CARD must carry a material in SURFACES", design.surfaces.levelFor(card()) > 0)
        // 整页底色和嵌入控件不在玻璃的名单里
        assertEquals(0, design.surfaces.levelFor(SurfaceSpec(SurfaceKind.PAGE, CircleShape)))
        assertEquals(0, design.surfaces.levelFor(SurfaceSpec(SurfaceKind.CONTROL, CircleShape)))
        // 气泡（LIST_ITEM）只在 FULL 才涂
        assertEquals(0, design.surfaces.levelFor(SurfaceSpec(SurfaceKind.LIST_ITEM, CircleShape)))
    }
}
