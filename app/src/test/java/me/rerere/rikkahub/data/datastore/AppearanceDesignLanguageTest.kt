package me.rerere.rikkahub.data.datastore

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 视觉语言这一层的三个脏数据入口：盘上认不出的枚举名、老版本没有这个键、以及「切语言会不会
 * 吃掉用户自己拖过的值」。
 *
 * 第一条是这个文件存在的主要理由：一个坏掉的 `"designLanguage"` 在过去会让整段外观退回默认，
 * 用户丢掉字体、密度、震动和圆角。现在它只影响自己那一个字段。
 */
class AppearanceDesignLanguageTest {

    // 认不出的枚举值 → 该字段的默认值，邻居字段原样保留
    @Test
    fun `unknown design language falls back to material3 and keeps other fields`() {
        val raw = """{"designLanguage":"glassmorphism_v2","cornerScale":1.4,"interfaceFont":"onest"}"""

        val appearance = AppearanceJson.decodeFromString<AppearanceSetting>(raw)

        assertEquals(DesignLanguage.MATERIAL3, appearance.designLanguage)
        assertEquals(1.4f, appearance.cornerScale, 0f)
        assertEquals(InterfaceFont.ONEST, appearance.interfaceFont)
    }

    // 同一个坏值经过 DataStore 的那条路（tolerantAppearance）也不能连带清空邻居
    @Test
    fun `broken design language on disk keeps the rest of the appearance`() {
        val preferences = mutablePreferencesOf().apply {
            this[SettingsStore.APPEARANCE_SETTING] =
                """{"designLanguage":"minimal_v9","cornerScale":1.6,"uiDensity":"compact","hapticsLevel":"full"}"""
        }

        val appearance = preferences.toSettings().appearance

        assertEquals(DesignLanguage.MATERIAL3, appearance.designLanguage)
        assertEquals(1.6f, appearance.cornerScale, 0f)
        assertEquals(UiDensity.COMPACT, appearance.uiDensity)
        assertEquals(HapticsLevel.FULL, appearance.hapticsLevel)
    }

    // 升级前盘上的 JSON 里没有这两个键：读到默认值，不损失任何已有字段
    @Test
    fun `appearance written before the language existed decodes as material3`() {
        val old = """{"uiDensity":"normal","cornerScale":1.0,"glassLevel":2,"glassScope":"bars",
            "hapticsLevel":"light","interfaceFont":"golos"}"""

        val appearance = AppearanceJson.decodeFromString<AppearanceSetting>(old)

        assertEquals(DesignLanguage.MATERIAL3, appearance.designLanguage)
        assertNull(appearance.profileAppliedFor)
        // 老版本的其它设置一项都不能丢，特别是玻璃档位和覆盖范围
        assertEquals(2, appearance.glassLevel)
        assertEquals(GlassScope.BARS, appearance.glassScope)
        assertEquals(HapticsLevel.LIGHT, appearance.hapticsLevel)
        assertEquals(InterfaceFont.GOLOS, appearance.interfaceFont)
    }

    @Test
    fun `language and applied profile survive a round trip`() {
        val original = AppearanceSetting(
            designLanguage = DesignLanguage.LIQUID_GLASS,
            profileAppliedFor = DesignLanguage.LIQUID_GLASS,
            glassLevel = 3,
            cornerScale = 1.4f,
        )

        val encoded = AppearanceJson.encodeToString(original)

        assertEquals(original, AppearanceJson.decodeFromString<AppearanceSetting>(encoded))
        // 盘上的名字是契约：改了等于把已有安装的语言清零
        assertEquals(true, encoded.contains("\"designLanguage\":\"liquid_glass\""))
    }

    // null 的 profileAppliedFor 不写键：老版本读到「键不存在」，也就不会看到半截新格式
    @Test
    fun `unapplied profile is not written to disk`() {
        val encoded = AppearanceJson.encodeToString(AppearanceSetting.DEFAULT)

        assertEquals(false, encoded.contains("profileAppliedFor"))
    }

    @Test
    fun `switch to liquid glass fills only untouched fields`() {
        // 用户拖过圆角、开过玻璃、选过字体：这些是用户的，语言不许覆盖
        val touched = AppearanceSetting(
            cornerScale = 1.3f,
            glassLevel = 3,
            interfaceFont = InterfaceFont.ONEST,
        )

        val switched = touched.withProfileOf(DesignLanguage.LIQUID_GLASS)

        assertEquals(1.3f, switched.cornerScale, 0f)
        assertEquals(3, switched.glassLevel)
        assertEquals(InterfaceFont.ONEST, switched.interfaceFont)
        // 没动过的字段拿到语言推荐的档位
        assertEquals(AvatarShapeOption.SQUIRCLE, switched.avatarShape)
        assertEquals(DesignLanguage.LIQUID_GLASS, switched.designLanguage)
        assertEquals(DesignLanguage.LIQUID_GLASS, switched.profileAppliedFor)
    }

    @Test
    fun `switch to liquid glass from defaults applies the whole profile`() {
        val switched = AppearanceSetting.DEFAULT.withProfileOf(DesignLanguage.LIQUID_GLASS)

        assertEquals(1.15f, switched.cornerScale, 0f)
        assertEquals(2, switched.glassLevel)
        assertEquals(GlassScope.SURFACES, switched.glassScope)
        assertEquals(AvatarShapeOption.SQUIRCLE, switched.avatarShape)
        assertEquals(ListItemStyle.CARDS, switched.listStyle)
    }

    // 同一个语言重复切换是幂等的：返回同一个对象，不会因为「第二次应用」再写一遍字段
    @Test
    fun `applying the same profile twice changes nothing`() {
        val once = AppearanceSetting.DEFAULT.withProfileOf(DesignLanguage.LIQUID_GLASS)
        val twice = once.withProfileOf(DesignLanguage.LIQUID_GLASS)

        assertSame(once, twice)
    }

    // 回到 MD3 之后，手拖的半径还在 —— 验收清单第 4 条
    @Test
    fun `manual corner scale survives switching languages`() {
        val manual = AppearanceSetting(cornerScale = 1.3f)

        val glasses = manual.withProfileOf(DesignLanguage.LIQUID_GLASS)
        val minimal = glasses.withProfileOf(DesignLanguage.MINIMAL)

        assertEquals(1.3f, minimal.cornerScale, 0f)
        assertEquals(DesignLanguage.MINIMAL, minimal.designLanguage)
    }

    // 切到没有玻璃的语言再切回来：档位还是 3 —— 验收清单第 5 条
    @Test
    fun `glass level survives a switch away from liquid glass`() {
        val glassy = AppearanceSetting(
            designLanguage = DesignLanguage.MATERIAL3,
            glassLevel = 3,
            glassScope = GlassScope.SURFACES,
        )

        val normalized = glassy.normalized()

        assertEquals(3, normalized.glassLevel)
        assertEquals(GlassScope.SURFACES, normalized.glassScope)
    }

    // 切到没有玻璃的语言时玻璃必须归零：否则屏幕上还留着玻璃层，页面还在为它录快照
    @Test
    fun `switching to a language without glass turns glass off`() {
        val glassy = AppearanceSetting(
            designLanguage = DesignLanguage.LIQUID_GLASS,
            profileAppliedFor = DesignLanguage.LIQUID_GLASS,
            glassLevel = 2,
            glassScope = GlassScope.SURFACES,
        )

        val flat = glassy.withProfileOf(DesignLanguage.MATERIAL3)

        assertEquals(0, flat.glassLevel)
        assertEquals(GlassScope.OFF, flat.glassScope)
        assertEquals(DesignLanguage.MATERIAL3, flat.designLanguage)
        // 档位不算丢：切回 Liquid Glass 时推荐档位会重新写进去
        val back = flat.withProfileOf(DesignLanguage.LIQUID_GLASS)
        assertEquals(2, back.glassLevel)
        assertEquals(GlassScope.SURFACES, back.glassScope)
    }

    // normalized() 不看语言：它只夹范围，不解释
    @Test
    fun `normalization keeps the language untouched`() {
        val appearance = AppearanceSetting(
            designLanguage = DesignLanguage.MINIMAL,
            profileAppliedFor = DesignLanguage.MINIMAL,
            cornerScale = 99f,
        ).normalized()

        assertEquals(DesignLanguage.MINIMAL, appearance.designLanguage)
        assertEquals(DesignLanguage.MINIMAL, appearance.profileAppliedFor)
        assertEquals(CORNER_SCALE_RANGE.endInclusive, appearance.cornerScale, 0f)
    }
}
