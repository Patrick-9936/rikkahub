package me.rerere.rikkahub.data.datastore

import androidx.datastore.preferences.core.mutablePreferencesOf
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 外观设置是「同一屏调的一整段 JSON」，所以最可能出问题的地方是它在盘上丢字段、
 * 或者解码失败连带把别的设置一起清掉。这里盯住这两条。
 */
class AppearanceSettingRoundTripTest {

    // 每一项都和默认值不同，字段一丢就断
    private val nonDefault = AppearanceSetting(
        uiDensity = UiDensity.COMPACT,
        cornerScale = 0.5f,
        motionScale = 0f,
        glassLevel = 3,
        glassScope = GlassScope.FULL,
        contrastLevel = 1f,
        tabularNumbers = true,
        hapticsLevel = HapticsLevel.FULL,
        avatarShape = AvatarShapeOption.SQUIRCLE,
        listStyle = ListItemStyle.SEPARATED,
        interfaceFont = InterfaceFont.ONEST,
    )

    @Test
    fun `appearance survives a round trip through preferences`() {
        val settings = Settings(appearance = nonDefault)

        val preferences = mutablePreferencesOf().apply { putSettings(settings) }

        assertEquals(nonDefault, preferences.toSettings().appearance)
        // 整份设置也要能对回来，字段之间不能互相踩
        assertEquals(settings.appearance, preferences.toSettings().appearance)
    }

    @Test
    fun `appearance survives a round trip through json`() {
        val encoded = JsonInstant.encodeToString(nonDefault)

        assertEquals(nonDefault, JsonInstant.decodeFromString<AppearanceSetting>(encoded))
    }

    // 盘上的枚举就是这些名字，改了等于把已有安装的外观清零
    @Test
    fun `enum names on disk stay stable`() {
        val encoded = JsonInstant.encodeToString(nonDefault)

        assertTrue(encoded.contains("\"uiDensity\":\"compact\""))
        assertTrue(encoded.contains("\"avatarShape\":\"squircle\""))
        assertTrue(encoded.contains("\"listStyle\":\"separated\""))
        assertTrue(encoded.contains("\"interfaceFont\":\"onest\""))
        assertTrue(encoded.contains("\"hapticsLevel\":\"full\""))
        assertTrue(encoded.contains("\"glassScope\":\"full\""))
    }

    // 默认值必须就是「什么都没改」的样子，否则升级后界面会自己变样
    @Test
    fun `default appearance matches the shipped look`() {
        val defaults = AppearanceSetting.DEFAULT

        assertEquals(UiDensity.NORMAL, defaults.uiDensity)
        assertEquals(1f, defaults.cornerScale)
        assertEquals(1f, defaults.motionScale)
        assertEquals(0, defaults.glassLevel)
        // 覆盖范围的默认值必须是「关」：玻璃是主动开启的选项，
        // 升级/首装都不该让任何卡片、面板自己变玻璃
        assertEquals(GlassScope.OFF, defaults.glassScope)
        assertEquals(0f, defaults.contrastLevel)
        assertEquals(false, defaults.tabularNumbers)
        assertEquals(HapticsLevel.OFF, defaults.hapticsLevel)
        assertEquals(AvatarShapeOption.CIRCLE, defaults.avatarShape)
        assertEquals(ListItemStyle.CARDS, defaults.listStyle)
        assertEquals(InterfaceFont.SYSTEM, defaults.interfaceFont)
        // 空盘读出来的整份设置也必须是默认外观
        assertEquals(defaults, mutablePreferencesOf().toSettings().appearance)
    }

    // 手改过的 JSON 不能把设备上其他设置一起带走
    @Test
    fun `unreadable appearance falls back to defaults and keeps other fields`() {
        val preferences = mutablePreferencesOf().apply {
            this[SettingsStore.APPEARANCE_SETTING] = """{"cornerScale":"half"}"""
            this[SettingsStore.THEME_ID] = "custom"
            this[SettingsStore.DYNAMIC_COLOR] = false
        }

        val settings = preferences.toSettings()

        assertEquals(AppearanceSetting.DEFAULT, settings.appearance)
        assertEquals("custom", settings.themeId)
        assertEquals(false, settings.dynamicColor)
    }

    // 盘上越界的值（旧版本写的、同步来的）读回来要收回合法范围
    @Test
    fun `out of range appearance is clamped on load`() {
        val preferences = mutablePreferencesOf().apply {
            this[SettingsStore.APPEARANCE_SETTING] = JsonInstant.encodeToString(
                nonDefault.copy(cornerScale = 9f, motionScale = -2f, glassLevel = 12, contrastLevel = 3f)
            )
        }

        val appearance = preferences.toSettings().normalized().appearance

        assertEquals(CORNER_SCALE_RANGE.endInclusive, appearance.cornerScale)
        assertEquals(0f, appearance.motionScale)
        assertEquals(GLASS_LEVEL_RANGE.last, appearance.glassLevel)
        assertEquals(1f, appearance.contrastLevel)
    }
}
