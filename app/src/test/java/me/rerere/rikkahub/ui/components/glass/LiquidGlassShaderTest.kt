package me.rerere.rikkahub.ui.components.glass

import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.datastore.GlassScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 折射着色器的物理数值 + 降级路径。全部是纯函数，不需要设备。
 *
 * 这些断言把关的是「眼睛看到的那点东西确实有公式在后面」：
 * 边缘弯折随距离衰减、色散只在最外圈、specular 跟着光向、API 33 以下老实退场。
 */
class LiquidGlassShaderTest {

    @Test
    fun `rim ratio is zero at the edge and saturates inside`() {
        assertEquals(0f, glassRimRatio(0f, 20f), 0f)
        assertEquals(0.25f, glassRimRatio(5f, 20f), 1e-6f)
        assertEquals(1f, glassRimRatio(20f, 20f), 0f)
        // 比边缘带更深的地方一律夹到 1（内部不参与任何计算）
        assertEquals(1f, glassRimRatio(500f, 20f), 0f)
        // 负距离（理论上会被钳住）和零宽度都得有定义，不能返回 NaN
        assertEquals(0f, glassRimRatio(-3f, 20f), 0f)
        assertEquals(1f, glassRimRatio(5f, 0f), 0f)
    }

    @Test
    fun `refraction profile peaks at the edge and vanishes inside`() {
        assertEquals(1f, glassRefractionProfile(0f), 1e-6f)
        assertEquals(0f, glassRefractionProfile(1f), 1e-6f)

        var previous = glassRefractionProfile(0f)
        for (step in 1..10) {
            val current = glassRefractionProfile(step / 10f)
            assertTrue("profile must decrease monotonically at $step", current <= previous)
            previous = current
        }
    }

    @Test
    fun `refraction offset is strongest at the rim`() {
        assertEquals(20f, glassRefractionOffsetPx(0f, 20f), 1e-6f)
        assertEquals(0f, glassRefractionOffsetPx(1f, 20f), 1e-6f)
        assertTrue(
            glassRefractionOffsetPx(0.2f, 20f) > glassRefractionOffsetPx(0.6f, 20f)
        )
        // 负强度不能变成反向位移
        assertEquals(0f, glassRefractionOffsetPx(0f, -20f), 0f)
    }

    @Test
    fun `dispersion only lives in the outermost part of the rim`() {
        assertEquals(3f, glassDispersionOffsetPx(0f, 3f), 1e-6f)
        // 离开边缘一半就只剩 1/4，三分之二处基本看不见
        assertEquals(0.75f, glassDispersionOffsetPx(0.5f, 3f), 1e-6f)
        assertTrue(glassDispersionOffsetPx(0.67f, 3f) < 0.4f)
        assertEquals(0f, glassDispersionOffsetPx(1f, 3f), 0f)
        assertEquals(0f, glassDispersionOffsetPx(0f, 0f), 0f)
    }

    @Test
    fun `specular is zero when the normal faces away from the light`() {
        assertEquals(1f, glassSpecularGain(1f, 3f), 1e-6f)
        assertEquals(0f, glassSpecularGain(0f, 3f), 0f)
        assertEquals(0f, glassSpecularGain(-0.8f, 3f), 0f)
        // 指数越大越高光越窄：同一个夹角下强度更低
        assertTrue(glassSpecularGain(0.5f, 4f) < glassSpecularGain(0.5f, 2f))
    }

    @Test
    fun `inner shadow fades to zero inside the rim`() {
        assertEquals(0.5f, glassInnerShadowGain(0f, 4f, 0.5f), 1e-6f)
        assertTrue(glassInnerShadowGain(2f, 4f, 0.5f) < 0.5f)
        assertEquals(0f, glassInnerShadowGain(4f, 4f, 0.5f), 0f)
        assertEquals(0f, glassInnerShadowGain(40f, 4f, 0.5f), 0f)
        // 半径为 0 时不能除出 NaN
        assertEquals(0.5f, glassInnerShadowGain(0f, 0f, 0.5f), 1e-6f)
    }

    @Test
    fun `corner radii follow layout direction`() {
        val ltr = glassCornerRadiiPx(
            topStartPx = 1f,
            topEndPx = 2f,
            bottomEndPx = 3f,
            bottomStartPx = 4f,
            isLtr = true,
            maxRadiusPx = 100f,
        )
        assertEquals(1f, ltr[0], 0f)
        assertEquals(2f, ltr[1], 0f)
        assertEquals(3f, ltr[2], 0f)
        assertEquals(4f, ltr[3], 0f)

        val rtl = glassCornerRadiiPx(
            topStartPx = 1f,
            topEndPx = 2f,
            bottomEndPx = 3f,
            bottomStartPx = 4f,
            isLtr = false,
            maxRadiusPx = 100f,
        )
        // RTL 下「start」在右边，所以 TL 拿的是 topEnd
        assertEquals(2f, rtl[0], 0f)
        assertEquals(1f, rtl[1], 0f)
        assertEquals(4f, rtl[2], 0f)
        assertEquals(3f, rtl[3], 0f)
    }

    @Test
    fun `corner radii are clamped to half the short side`() {
        val radii = glassCornerRadiiPx(80f, 80f, 80f, 80f, isLtr = true, maxRadiusPx = 20f)
        assertTrue(radii.all { it == 20f })
        val negative = glassCornerRadiiPx(-5f, -5f, -5f, -5f, isLtr = true, maxRadiusPx = 20f)
        assertTrue(negative.all { it == 0f })
    }

    @Test
    fun `uniforms carry the level parameters in pixels`() {
        // 密度 2：20dp 的边缘带 = 40px，但短边只有 40px，必须被钳到一半
        val uniforms = liquidGlassUniforms(
            spec = glassSpec(2),
            widthPx = 200f,
            heightPx = 40f,
            paddingPx = 8f,
            radiiPx = floatArrayOf(8f, 8f, 8f, 8f),
            density = 2f,
        )
        assertEquals(200f, uniforms.widthPx, 0f)
        assertEquals(40f, uniforms.heightPx, 0f)
        // padding 是从纹理坐标回到控件坐标的平移量
        assertEquals(-8f, uniforms.offsetXPx, 0f)
        assertEquals(-8f, uniforms.offsetYPx, 0f)
        assertEquals(20f, uniforms.rimWidthPx, 0f)
        assertTrue("位移不能越过短边的一半", uniforms.refractionPx <= 20f)
        assertEquals(3f, uniforms.dispersionPx, 1e-6f)
        assertEquals(glassSpecularAlpha(2), uniforms.specularStrength, 0f)
        assertEquals(glassSpecularFalloff(2), uniforms.specularFalloff, 0f)
        assertEquals(glassEdgeDarkenAlpha(2), uniforms.edgeDarken, 0f)
        assertEquals(GLASS_LIGHT_X, uniforms.lightX, 0f)
        assertEquals(GLASS_LIGHT_Y, uniforms.lightY, 0f)
        assertEquals(8f, uniforms.radiusTopLeftPx, 0f)
        assertEquals(8f, uniforms.radiusBottomLeftPx, 0f)
    }

    @Test
    fun `level 2 is the first level with chromatic dispersion in the shader`() {
        assertEquals(0f, glassSpec(1).dispersionAmountDp, 0f)
        assertTrue(glassSpec(2).dispersionAmountDp > 0f)
        assertTrue(glassSpec(3).dispersionAmountDp > glassSpec(2).dispersionAmountDp)
        // 等级越高边缘越暗、高光越窄
        assertTrue(glassEdgeDarkenAlpha(1) < glassEdgeDarkenAlpha(3))
        assertTrue(glassSpecularFalloff(1) < glassSpecularFalloff(3))
    }

    @Test
    fun `lit shader only turns on where the optics are worth a pass`() {
        assertTrue(GLASS_LIT_MIN_LEVEL in 1..3)
        // 打开 lit 的那一级，正好是色散开始出现的那一级：1 级不付离屏缓冲的钱
        assertTrue(glassSpec(GLASS_LIT_MIN_LEVEL).dispersionAmountDp > 0f)
        assertEquals(0f, glassSpec(GLASS_LIT_MIN_LEVEL - 1).dispersionAmountDp, 0f)
    }

    @Test
    fun `level zero asks for no optics at all`() {
        val uniforms = liquidGlassUniforms(
            spec = glassSpec(0),
            widthPx = 200f,
            heightPx = 40f,
            paddingPx = 0f,
            radiiPx = floatArrayOf(8f, 8f, 8f, 8f),
            density = 2f,
        )
        // 0 级根本不会走到这里（glassSurface 直接返回原修饰符），但数值上也必须是全关
        assertEquals(0f, uniforms.refractionPx, 0f)
        assertEquals(0f, uniforms.dispersionPx, 0f)
        assertEquals(0f, uniforms.specularStrength, 0f)
        assertEquals(0f, uniforms.innerShadowStrength, 0f)
        assertEquals(0f, uniforms.edgeDarken, 0f)
        assertEquals(0f, glassTintAlpha(0), 0f)
    }

    @Test
    fun `every level keeps its shader numbers in range`() {
        for (level in 1..3) {
            val uniforms = liquidGlassUniforms(
                spec = glassSpec(level),
                widthPx = 420f,
                heightPx = 120f,
                paddingPx = 20f,
                radiiPx = floatArrayOf(24f, 24f, 24f, 24f),
                density = 2.75f,
            )
            assertTrue("refraction at $level", uniforms.refractionPx > 0f)
            assertTrue(
                "refraction must stay under the rim+cap at $level",
                uniforms.refractionPx <= glassRimWidthCapPx(420f, 120f)
            )
            assertTrue("rim at $level", uniforms.rimWidthPx > 0f)
            assertTrue("specular at $level", uniforms.specularStrength in 0f..1f)
            assertTrue("inner shadow at $level", uniforms.innerShadowStrength in 0f..1f)
            assertTrue("darken at $level", uniforms.edgeDarken in 0f..1f)
            assertTrue("dispersion at $level", uniforms.dispersionPx >= 0f)
        }
    }

    @Test
    fun `runtime shader degrades below api 33`() {
        assertFalse(glassSupportsRuntimeShader(30))
        assertFalse(glassSupportsRuntimeShader(32))
        assertTrue(glassSupportsRuntimeShader(33))
        assertTrue(glassSupportsRuntimeShader(34))
    }

    @Test
    fun `only rounded rectangles take the sdf path`() {
        // Generic/Circle 之类的形状没有圆角矩形 SDF，必须老实退回手绘层
        assertTrue(shapeSupportsLiquidGlassSdf(RoundedCornerShape(8.dp)))
        assertTrue(shapeSupportsLiquidGlassSdf(AbsoluteRoundedCornerShape(8.dp)))
        assertFalse(shapeSupportsLiquidGlassSdf(GenericShape { _, _ -> }))
    }

    @Test
    fun `layer budget hands out exactly capacity slots`() {
        val budget = GlassLayerBudget(MAX_GLASS_SAMPLING_LAYERS)
        repeat(MAX_GLASS_SAMPLING_LAYERS) {
            assertTrue(budget.tryAcquire())
        }
        assertFalse("fourth sampling layer must fall back to tint", budget.tryAcquire())
        // 归还之后名额回到池子里
        budget.release()
        assertTrue(budget.tryAcquire())
        budget.release()
        budget.release()
        // 归还多了不能变负、也不能凭空多发名额
        budget.release()
        repeat(MAX_GLASS_SAMPLING_LAYERS) { assertTrue(budget.tryAcquire()) }
        assertFalse(budget.tryAcquire())
    }

    @Test
    fun `scope still decides whether any glass is drawn`() {
        assertEquals(0, glassSamplingLayerBudget(GlassScope.OFF))
        assertEquals(MAX_GLASS_SAMPLING_LAYERS, glassSamplingLayerBudget(GlassScope.BARS))
        // 0 级不录快照：折射没有像素可采，录了也是白录
        assertFalse(glassUsesBackdropSnapshot(GlassScope.FULL, 0))
        assertTrue(glassUsesBackdropSnapshot(GlassScope.FULL, 1))
    }

    @Test
    fun `shader source declares every uniform it is fed`() {
        // uniform 名字写错不会报错，只会静默拿到 0（然后系数全零，效果凭空消失）；
        // 这里把两边钉在一起，改名字漏了一边就红
        val source = LiquidGlassRefractionShader
        val declarations = listOf(
            "uniform shader content;",
            "uniform float2 size;",
            "uniform float2 offset;",
            "uniform float4 cornerRadii;",
            "uniform float rimWidth;",
            "uniform float refraction;",
            "uniform float dispersion;",
            "uniform float specularStrength;",
            "uniform float specularFalloff;",
            "uniform float2 lightDir;",
            "uniform float innerShadow;",
            "uniform float innerShadowRadius;",
            "uniform float edgeDarken;",
        )
        for (declaration in declarations) {
            assertTrue("shader must declare `$declaration`", source.contains(declaration))
        }
        assertTrue("entry point", source.contains("half4 main(float2 coord)"))
        // 边缘之外必须原样透传：没有这一步，整块玻璃四周会变成一条黑框
        assertTrue(source.contains("return content.eval(coord);"))
    }

    @Test
    fun `path key invalidates on size change only`() {
        val base = GlassPathKey(
            shape = RoundedCornerShape(8.dp),
            widthPx = 100f,
            heightPx = 50f,
            layoutDirection = LayoutDirection.Ltr,
            density = 2f,
            fontScale = 1f,
        )
        assertEquals(base, base.copy())
        assertNotEquals(base, base.copy(widthPx = 101f))
        assertNotEquals(base, base.copy(layoutDirection = LayoutDirection.Rtl))
        assertNotEquals(base, base.copy(density = 3f))
    }
}
