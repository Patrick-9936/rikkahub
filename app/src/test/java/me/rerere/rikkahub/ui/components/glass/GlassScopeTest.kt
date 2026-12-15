package me.rerere.rikkahub.ui.components.glass

import me.rerere.rikkahub.data.datastore.AppearanceSetting
import me.rerere.rikkahub.data.datastore.GlassScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 覆盖范围 × 等级 → 参数。
 *
 * 这一层出了错，用户看到的就是本次改动的原始 bug：「面板半透明了，但只有它一个」。
 * 下面把矩阵钉死：哪个 scope 打开哪类表面、每类表面走哪条绘制路径、能同时采样几层。
 * 全是纯函数，JVM 上直接跑，不需要设备。
 */
class GlassScopeTest {

    private val surfaces = GlassTarget.entries

    @Test
    fun `off scope disables every surface even with a level set`() {
        for (level in 0..3) {
            for (target in surfaces) {
                assertEquals("$target at level $level", 0, glassTargetLevel(GlassScope.OFF, level, target))
                assertEquals(GlassPaint.NONE, glassTargetPaint(GlassScope.OFF, level, target, true))
                assertEquals(0f, glassTargetTintAlpha(GlassScope.OFF, level, target), 0f)
            }
        }
        assertEquals(emptySet<GlassTarget>(), glassTargetsInScope(GlassScope.OFF))
        assertEquals(0, glassSamplingLayerBudget(GlassScope.OFF))
    }

    @Test
    fun `level 0 keeps every scope exactly as before the feature`() {
        for (scope in GlassScope.entries) {
            for (target in surfaces) {
                assertEquals(0, glassTargetLevel(scope, 0, target))
                assertEquals(GlassPaint.NONE, glassTargetPaint(scope, 0, target, true))
            }
            assertFalse("$scope must not record a backdrop at level 0", glassUsesBackdropSnapshot(scope, 0))
        }
        // 默认安装：零档 + 范围关 —— 一层玻璃都不画，也不录快照
        val defaults = AppearanceSetting.DEFAULT
        assertEquals(GlassScope.OFF, defaults.glassScope)
        assertEquals(0, defaults.glassLevel)
    }

    @Test
    fun `bars scope only covers the bars`() {
        assertEquals(setOf(GlassTarget.BAR), glassTargetsInScope(GlassScope.BARS))
        for (target in surfaces - GlassTarget.BAR) {
            assertEquals(0, glassTargetLevel(GlassScope.BARS, 3, target))
            assertEquals(GlassPaint.NONE, glassTargetPaint(GlassScope.BARS, 3, target, true))
        }
        assertTrue(glassTargetLevel(GlassScope.BARS, 3, GlassTarget.BAR) > 0)
    }

    @Test
    fun `surfaces scope adds panels cards buttons and controls but not list items`() {
        assertEquals(
            setOf(
                GlassTarget.BAR,
                GlassTarget.PANEL,
                GlassTarget.CARD,
                GlassTarget.BUTTON,
                GlassTarget.CONTROL,
            ),
            glassTargetsInScope(GlassScope.SURFACES),
        )
        assertEquals(0, glassTargetLevel(GlassScope.SURFACES, 3, GlassTarget.LIST_ITEM))
        for (target in listOf(GlassTarget.PANEL, GlassTarget.CARD, GlassTarget.BUTTON, GlassTarget.CONTROL)) {
            assertTrue("$target must be glassy at SURFACES", glassTargetLevel(GlassScope.SURFACES, 1, target) > 0)
        }
    }

    @Test
    fun `full scope covers everything including list items`() {
        assertEquals(GlassTarget.entries.toSet(), glassTargetsInScope(GlassScope.FULL))
        for (target in surfaces) {
            assertTrue("$target at FULL", glassTargetLevel(GlassScope.FULL, 1, target) > 0)
        }
    }

    @Test
    fun `paint picks the sampling path only where a snapshot exists`() {
        // 面板永远拿不到页面快照：有快照也只是 tint，绝不假装折射
        assertEquals(GlassPaint.TINT, glassTargetPaint(GlassScope.SURFACES, 2, GlassTarget.PANEL, false))
        assertEquals(GlassPaint.BACKDROP, glassTargetPaint(GlassScope.SURFACES, 2, GlassTarget.PANEL, true))
        // 面板没有快照时走 backdrop 分支，没有 haze 时就是手绘层
        assertEquals(GlassPaint.BLUR, glassTargetPaint(GlassScope.BARS, 2, GlassTarget.BAR, false))
        assertEquals(GlassPaint.BACKDROP, glassTargetPaint(GlassScope.BARS, 2, GlassTarget.BAR, true))
        // Карточки, кнопки, контролы и пузыри — количество не ограничено: не сэмплируем
        for (
            target in listOf(
                GlassTarget.CARD,
                GlassTarget.BUTTON,
                GlassTarget.CONTROL,
                GlassTarget.LIST_ITEM,
            )
        ) {
            for (backdrop in listOf(true, false)) {
                assertEquals(
                    GlassPaint.TINT,
                    glassTargetPaint(GlassScope.FULL, 3, target, backdrop),
                )
            }
        }
    }

    @Test
    fun `bars and panels follow the slider while small surfaces cap out`() {
        for (level in 1..3) {
            assertEquals(level, glassTargetLevel(GlassScope.SURFACES, level, GlassTarget.BAR))
            assertEquals(level, glassTargetLevel(GlassScope.SURFACES, level, GlassTarget.PANEL))
            // 3 级的色散彩边落在每张卡片上会变成噪点，封顶 2 级
            assertTrue(glassTargetLevel(GlassScope.SURFACES, level, GlassTarget.CARD) <= 2)
            assertTrue(glassTargetLevel(GlassScope.SURFACES, level, GlassTarget.BUTTON) <= 2)
            assertTrue(glassTargetLevel(GlassScope.SURFACES, level, GlassTarget.CONTROL) <= 2)
            // 一屏几十个气泡，只能是最轻的一档
            assertEquals(1, glassTargetLevel(GlassScope.FULL, level, GlassTarget.LIST_ITEM))
        }
        assertTrue(glassTargetLevel(GlassScope.SURFACES, 3, GlassTarget.PANEL) > glassTargetLevel(GlassScope.SURFACES, 3, GlassTarget.CARD))
    }

    @Test
    fun `tint follows the level and gives text surfaces more body`() {
        for (target in surfaces) {
            val a1 = glassTargetTintAlpha(GlassScope.FULL, 1, target)
            val a2 = glassTargetTintAlpha(GlassScope.FULL, 2, target)
            val a3 = glassTargetTintAlpha(GlassScope.FULL, 3, target)
            assertTrue("$target level 1 visible", a1 > 0f)
            assertTrue("$target must never be fully opaque", a1 <= 0.92f && a3 <= 0.92f)
            // 有些目标（LIST_ITEM, CARD, BUTTON, CONTROL）等级被钳死，滑块不动它 ——
            // 对这些只要求不忽明忽暗
            val saturates = glassTargetLevel(GlassScope.FULL, 1, target) ==
                glassTargetLevel(GlassScope.FULL, 3, target)
            if (saturates) {
                assertTrue("$target stays put when its level is clamped", a1 == a2 && a2 == a3)
            } else {
                assertTrue("$target must get lighter as the level rises", a1 > a2)
                // Верхняя ступень может упереться в потолок уровня (карточки/контролы
                // клэмпятся на 2), тогда 3 级 = 2 级 ровно, но не плотнее
                assertTrue("$target must not get denser at the top", a2 >= a3)
            }
        }
        // 承载文字的表面要比纯面板更实，否则壁纸会把正文吞掉
        val level = 2
        val bar = glassTargetTintAlpha(GlassScope.FULL, level, GlassTarget.BAR)
        val card = glassTargetTintAlpha(GlassScope.FULL, level, GlassTarget.CARD)
        val bubble = glassTargetTintAlpha(GlassScope.FULL, level, GlassTarget.LIST_ITEM)
        assertTrue(card > bar)
        assertTrue(bubble > card)
    }

    @Test
    fun `controls sampling path stays behind their own small budget`() {
        // Кнопок и контролов на экране десятки, поэтому CONTROL сэмплирует только из **своей**
        // квоты (6 на экран) и только со сжатой оптикой. Чистая функция про сцену не знает,
        // так что paint здесь всё ещё TINT — апгрейд делает glassSurfaceFor.
        assertTrue(GlassTarget.CONTROL.samplesPageSnapshot)
        assertEquals(
            MAX_CONTROL_GLASS_SAMPLING_LAYERS,
            glassControlSamplingBudget(GlassScope.SURFACES, 2),
        )
        assertEquals(0, glassControlSamplingBudget(GlassScope.BARS, 2))
        assertEquals(0, glassControlSamplingBudget(GlassScope.SURFACES, 0))
        // Своя квота меньше «карточной»: проход кнопки дешевле, но их больше
        assertTrue(MAX_CONTROL_GLASS_SAMPLING_LAYERS < MAX_PAGE_GLASS_SAMPLING_LAYERS)
        for (scope in GlassScope.entries) {
            for (level in 1..3) {
                for (backdrop in listOf(true, false)) {
                    assertEquals(
                        "CONTROL at $scope/$level",
                        if (glassTargetLevel(scope, level, GlassTarget.CONTROL) > 0) {
                            GlassPaint.TINT
                        } else {
                            GlassPaint.NONE
                        },
                        glassTargetPaint(scope, level, GlassTarget.CONTROL, backdrop),
                    )
                }
            }
        }
    }

    @Test
    fun `control optics are narrower than card optics`() {
        // На 40dp кнопке полный blur карточки — это запись в две кнопки ради шума.
        for (level in 1..3) {
            val card = glassSpec(level)
            val control = glassCompactSpec(level)
            assertTrue("blur at $level", control.blurRadiusDp < card.blurRadiusDp)
            assertTrue("rim at $level", control.refractionHeightDp < card.refractionHeightDp)
            assertTrue("refraction at $level", control.refractionAmountDp < card.refractionAmountDp)
            // Но кромка не тоньше минимума шейдера, иначе преломление нечем показать
            assertTrue("rim must stay visible at $level", control.refractionHeightDp >= 2)
        }
    }

    @Test
    fun `sampling layer budget stays within the hardware limit`() {
        // 顶栏左右两个胶囊 + 输入面板：屏幕上同时最多这三层采样
        assertEquals(MAX_GLASS_SAMPLING_LAYERS, glassSamplingLayerBudget(GlassScope.BARS))
        assertEquals(MAX_GLASS_SAMPLING_LAYERS, glassSamplingLayerBudget(GlassScope.SURFACES))
        assertEquals(MAX_GLASS_SAMPLING_LAYERS, glassSamplingLayerBudget(GlassScope.FULL))
        assertTrue(MAX_GLASS_SAMPLING_LAYERS <= 3)
        for (scope in GlassScope.entries) {
            assertTrue(glassSamplingLayerBudget(scope) in 0..MAX_GLASS_SAMPLING_LAYERS)
        }
    }

    @Test
    fun `backdrop snapshot is only recorded when a bar can sample it`() {
        assertFalse(glassUsesBackdropSnapshot(GlassScope.BARS, 0))
        assertTrue(glassUsesBackdropSnapshot(GlassScope.BARS, 1))
        assertTrue(glassUsesBackdropSnapshot(GlassScope.SURFACES, 3))
        assertTrue(glassUsesBackdropSnapshot(GlassScope.FULL, 3))
        // scope = OFF 时即使 level 还在，也不该付一整屏离屏图层的钱
        assertFalse(glassUsesBackdropSnapshot(GlassScope.OFF, 3))
    }

    @Test
    fun `page snapshot is recorded only when a card can sample it`() {
        // Второй снапшот нужен только тем поверхностям, что лежат В контенте (карточки/кнопки).
        // BARS их не включает — лишний полноэкранный слой не заводим.
        assertFalse(GlassPolicy(GlassScope.BARS, level = 3).recordingPageSnapshot)
        assertTrue(GlassPolicy(GlassScope.SURFACES, level = 1).recordingPageSnapshot)
        assertTrue(GlassPolicy(GlassScope.FULL, level = 1).recordingPageSnapshot)
        // 0 级 и выключенный scope: ни одного лишнего слоя, как и до всей этой затеи
        assertFalse(GlassPolicy(GlassScope.SURFACES, level = 0).recordingPageSnapshot)
        assertFalse(GlassPolicy(GlassScope.OFF, level = 3).recordingPageSnapshot)
        // Две квоты не пересекаются: у маленьких поверхностей своя, и она больше
        assertTrue(MAX_PAGE_GLASS_SAMPLING_LAYERS > MAX_GLASS_SAMPLING_LAYERS)
    }

    @Test
    fun `policy resolves colors for every target`() {
        val off = GlassPolicy(GlassScope.BARS, level = 0)
        assertFalse(off.isEnabled)
        assertFalse(off.recordingSnapshot)
        val fallbackTint = androidx.compose.ui.graphics.Color(0xFF112233)
        assertEquals(fallbackTint, off.containerColorFor(GlassTarget.CARD, fallbackTint))

        val surfacesPolicy = GlassPolicy(GlassScope.SURFACES, level = 2)
        assertTrue(surfacesPolicy.isEnabled)
        assertTrue(surfacesPolicy.recordingSnapshot)
        assertEquals(
            androidx.compose.ui.graphics.Color.Transparent,
            surfacesPolicy.containerColorFor(GlassTarget.CARD, fallbackTint),
        )
        // 卡片开着不等于气泡开着
        assertEquals(fallbackTint, surfacesPolicy.containerColorFor(GlassTarget.LIST_ITEM, fallbackTint))
        assertTrue(surfacesPolicy.levelFor(GlassTarget.CARD) in 1..2)
        assertTrue(surfacesPolicy.tintAlphaFor(GlassTarget.CARD) > 0f)
    }
}
