package me.rerere.rikkahub.data.datastore

import kotlin.math.roundToInt
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 外观设置：密度、圆角、动画、玻璃、对比度、数字、震动、头像形状、列表样式、界面字体。
 *
 * 分散在 [Settings] 顶层会让 PreferencesStore 多出十几个 key，而这些都是「同一屏调的一个东西」，
 * 所以跟着 [DisplaySetting] 的做法统一存成一段 JSON。
 *
 * 所有默认值都等于改动前的表现：不解码这个 key 的老安装读到的就是现在的界面。
 */
@Serializable
data class AppearanceSetting(
    /** 全局 dp 缩放：紧凑 0.9×、标准 1.0×、宽松 1.1× */
    val uiDensity: UiDensity = UiDensity.NORMAL,
    /** Material 圆角倍率，1.0 = 主题默认 */
    val cornerScale: Float = 1f,
    /** 动画速度：1.0 = 主题默认，0 = 全部瞬时（reduce motion） */
    val motionScale: Float = 1f,
    /** 0 = 关闭；1..3 = 玻璃强度（倒角折射 + 色散），需要 API 33+ */
    val glassLevel: Int = 0,
    /** 0 = 普通，1 = 高对比度（文字/描边更硬） */
    val contrastLevel: Float = 0f,
    /** 界面文字统一使用等宽数字（tnum），数字滚动时宽度不跳 */
    val tabularNumbers: Boolean = false,
    /** 按压/发送/删除的震动反馈强度 */
    val hapticsLevel: HapticsLevel = HapticsLevel.OFF,
    /** 头像轮廓 */
    val avatarShape: AvatarShapeOption = AvatarShapeOption.CIRCLE,
    /** 分组列表（设置页、提供商列表）的样式 */
    val listStyle: ListItemStyle = ListItemStyle.CARDS,
    /** 界面字体；SYSTEM = 系统默认（改动前的样子） */
    val interfaceFont: InterfaceFont = InterfaceFont.SYSTEM,
) {
    companion object {
        val DEFAULT = AppearanceSetting()
    }
}

@Serializable
enum class UiDensity(
    /** 乘到 [androidx.compose.ui.unit.Density.density] 上的系数 */
    val scale: Float,
) {
    @SerialName("compact")
    COMPACT(0.9f),

    @SerialName("normal")
    NORMAL(1f),

    @SerialName("comfortable")
    COMFORTABLE(1.1f),
}

@Serializable
enum class HapticsLevel {
    @SerialName("off")
    OFF,

    @SerialName("light")
    LIGHT,

    @SerialName("full")
    FULL,
}

@Serializable
enum class AvatarShapeOption {
    @SerialName("circle")
    CIRCLE,

    @SerialName("squircle")
    SQUIRCLE,

    @SerialName("rounded_square")
    ROUNDED_SQUARE,
}

@Serializable
enum class ListItemStyle {
    @SerialName("cards")
    CARDS,

    @SerialName("flat")
    FLAT,

    @SerialName("separated")
    SEPARATED,
}

@Serializable
enum class InterfaceFont {
    @SerialName("system")
    SYSTEM,

    @SerialName("google_sans")
    GOOGLE_SANS,

    @SerialName("onest")
    ONEST,

    @SerialName("golos")
    GOLOS,
}

/** 玻璃强度等级：0 = 关，3 = 最重。设置页的滑块和 [AppearanceSetting.glassLevel] 共用。 */
val GLASS_LEVEL_RANGE = 0..3

/** 圆角倍率的可选范围，设置页的滑块也用它 */
val CORNER_SCALE_RANGE = 0.5f..1.5f

/**
 * 玻璃滑块（`0f..3f` 的连续值）→ 盘上的整数档。
 *
 * 设置页的 Slider 和 [normalized] 用同一套取整+夹取规则，滑块停在哪一格，
 * 主题读到的就是哪一档，不会出现「滑到 3 显示 3 实际存 2」。
 */
fun glassLevelFromSlider(value: Float): Int =
    if (value.isNaN()) GLASS_LEVEL_RANGE.start
    else value.roundToInt().coerceIn(GLASS_LEVEL_RANGE.start, GLASS_LEVEL_RANGE.endInclusive)

/** NaN 在 `coerceIn` 里会原样穿过，落到一个非法值上；盘上的 JSON 坏掉时按区间起点处理 */
private fun Float.sanitized(floor: Float, ceiling: Float): Float =
    if (isNaN()) floor else coerceIn(floor, ceiling)

/** 把外观设置收回合法范围；读盘后和每次修改后都会走一遍 */
internal fun AppearanceSetting.normalized(): AppearanceSetting = copy(
    cornerScale = cornerScale.sanitized(CORNER_SCALE_RANGE.start, CORNER_SCALE_RANGE.endInclusive),
    motionScale = motionScale.sanitized(0f, 1f),
    glassLevel = glassLevel.coerceIn(GLASS_LEVEL_RANGE.start, GLASS_LEVEL_RANGE.endInclusive),
    contrastLevel = contrastLevel.sanitized(0f, 1f),
)
