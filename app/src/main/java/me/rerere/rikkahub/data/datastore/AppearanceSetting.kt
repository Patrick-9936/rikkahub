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
    /**
     * 玻璃覆盖到哪些表面。默认 [GlassScope.OFF]：玻璃是「主动开启」的选项，装完就是干净的 M3，
     * 不动这一项就一层玻璃也不会画，也不会录页面快照（见 `GlassPolicy.recordingSnapshot`）。
     * 打开只有三个入口：语言切成 Liquid Glass、走一遍首启向导、或手动改这一项。
     */
    val glassScope: GlassScope = GlassScope.OFF,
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
    /** 整套视觉语言；[DesignLanguage.MATERIAL3] = 改动前的样子 */
    val designLanguage: DesignLanguage = DesignLanguage.MATERIAL3,
    /**
     * 已经为哪个语言应用过推荐档位（见 [withProfileOf]）。
     *
     * null = 一次都没应用过，也就是这次改动之前的全部安装。字段只由 UI 在切换语言时写，
     * 读盘/归一化都不碰它 —— 否则用 `copy()` 手工造出来的设置会显得「档位已经应用过」。
     */
    val profileAppliedFor: DesignLanguage? = null,
) {
    companion object {
        val DEFAULT = AppearanceSetting()
    }
}

/**
 * 整套视觉语言。
 *
 * 三个，不再多：所谓「紧凑/终端」风格是 [DesignLanguage.MINIMAL] + 紧凑密度 + 纯列表样式，
 * 单独给它一个语言只会把「字段 × 语言」这张表撑大一倍，而它的渲染和 MINIMAL 一模一样。
 */
@Serializable
enum class DesignLanguage(
    /** 这个语言有没有带折射的材料。策略层唯一读的开关。 */
    val supportsGlass: Boolean,
) {
    @SerialName("material3")
    MATERIAL3(supportsGlass = false),

    @SerialName("liquid_glass")
    LIQUID_GLASS(supportsGlass = true),

    @SerialName("minimal")
    MINIMAL(supportsGlass = false),
}

/**
 * 语言给「用户没动过的字段」准备的推荐档位。
 *
 * 用 [AppearanceSetting.DEFAULT] 的同一个默认值，所以 `null` 表示「和 MATERIAL3 一样」：
 * 每个语言只需要写自己真正不同的那几项。
 */
internal data class AppearanceProfile(
    val cornerScale: Float = AppearanceSetting.DEFAULT.cornerScale,
    val glassLevel: Int = AppearanceSetting.DEFAULT.glassLevel,
    val glassScope: GlassScope = AppearanceSetting.DEFAULT.glassScope,
    val avatarShape: AvatarShapeOption = AppearanceSetting.DEFAULT.avatarShape,
    val listStyle: ListItemStyle = AppearanceSetting.DEFAULT.listStyle,
    val motionScale: Float = AppearanceSetting.DEFAULT.motionScale,
)

/** 推荐档位表。MATERIAL3 就是默认值本身 —— 它就是「没有语言」。 */
internal val DesignLanguage.profile: AppearanceProfile
    get() = when (this) {
        DesignLanguage.MATERIAL3 -> AppearanceProfile()
        DesignLanguage.LIQUID_GLASS -> AppearanceProfile(
            cornerScale = 1.15f,
            glassLevel = 2,
            glassScope = GlassScope.SURFACES,
            avatarShape = AvatarShapeOption.SQUIRCLE,
            listStyle = ListItemStyle.CARDS,
            motionScale = 1f,
        )
        // 玻璃在这个语言里不被读取，档位归零只是别让「没玻璃却有玻璃档位」看起来像 bug
        DesignLanguage.MINIMAL -> AppearanceProfile(
            cornerScale = 0.7f,
            glassLevel = 0,
            glassScope = GlassScope.OFF,
            avatarShape = AvatarShapeOption.ROUNDED_SQUARE,
            listStyle = ListItemStyle.SEPARATED,
            motionScale = 1f,
        )
    }

/**
 * 切换到 [language] 时用它推荐的档位填一遍。
 *
 * 规则只有一条：**值属于用户，语言只决定怎么解释它**。所以只补写仍然等于默认值的字段，
 * 用户手动拖过的圆角、开过的玻璃等级原样留下。同一个语言重复调用是幂等的。
 *
 * 唯一的例外是**没有玻璃的语言**：切过去一定把 [glassLevel] / [glassScope] 归零。
 * 这里「值属于用户」让位给「切换必须诚实」—— 语言里没有玻璃，屏幕上还留着玻璃层，
 * 页面还在为它录背景快照（见 `GlassPolicy.recordingSnapshot`），就是「切回了 Material 3，
 * 界面还是坏的」那个 bug 本身。档位不算丢：切回 Liquid Glass 时推荐档位会重新写进去。
 *
 * 只能从 UI 的切换动作里调（`updateAppearance { it.withProfileOf(language) }`），
 * 绝不能在 [normalized] 里调：那样「重置成默认」和「应用档位」会在每次读盘时互相打。
 */
internal fun AppearanceSetting.withProfileOf(language: DesignLanguage): AppearanceSetting {
    val defaults = AppearanceSetting.DEFAULT
    val glassIsOff = glassLevel == defaults.glassLevel && glassScope == defaults.glassScope
    // 语言没变、玻璃也确实关着 —— 没有要补的字段
    if (profileAppliedFor == language && (language.supportsGlass || glassIsOff)) return this
    val target = language.profile
    return copy(
        cornerScale = if (cornerScale == defaults.cornerScale) target.cornerScale else cornerScale,
        glassLevel = when {
            // 没有玻璃的语言：档位只有一个合法值
            !language.supportsGlass -> 0
            glassLevel == defaults.glassLevel -> target.glassLevel
            else -> glassLevel
        },
        glassScope = when {
            !language.supportsGlass -> GlassScope.OFF
            glassScope == defaults.glassScope -> target.glassScope
            else -> glassScope
        },
        avatarShape = if (avatarShape == defaults.avatarShape) target.avatarShape else avatarShape,
        listStyle = if (listStyle == defaults.listStyle) target.listStyle else listStyle,
        motionScale = if (motionScale == defaults.motionScale) target.motionScale else motionScale,
        designLanguage = language,
        profileAppliedFor = language,
    )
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

/**
 * 玻璃的覆盖范围。
 *
 * 一个滑块控制「多厚」，这个枚举控制「涂到哪些表面」。拆成两个是因为它们的花费完全不同：
 * 厚度只影响单个节点的着色，覆盖范围决定屏幕上有多少层玻璃同时参与采样。
 * 面板（底栏 / 顶栏）有真实背景快照可以做折射；卡片、按钮、列表项拿不到快照，
 * 只能做「底色 + 亮边 + specular」的廉价玻璃，所以默认只开 [BARS]。
 */
@Serializable
enum class GlassScope {
    /** 完全关闭（默认值）：即使 [AppearanceSetting.glassLevel] > 0 也按改动前的样子渲染 */
    @SerialName("off")
    OFF,

    /** 只有顶栏胶囊和输入面板（Liquid Glass 档位里的第一档，和引入范围设置之前的行为一样） */
    @SerialName("bars")
    BARS,

    /** 面板 + 卡片/分组列表 + 对话框/底部弹窗 + 按钮 */
    @SerialName("surfaces")
    SURFACES,

    /** 上面全部 + 消息气泡等滚动列表里的元素（最重，逐项着色） */
    @SerialName("full")
    FULL,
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
val CORNER_SCALE_RANGE = 0f..2f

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

/**
 * 把外观设置收回合法范围；读盘后和每次修改后都会走一遍。
 *
 * 刻意**不**看 [AppearanceSetting.designLanguage]：一旦这里出现 `when (language)`，
 * 「解码 → 归一化 → 切语言」的顺序就会开始丢数据（切到没有玻璃的语言时把档位清零，
 * 再切回来就找不到了）。语言只决定怎么解释这些值，不决定它们能不能存在。
 */
internal fun AppearanceSetting.normalized(): AppearanceSetting = copy(
    // 0f в диапазоне теперь значит «прямые углы» — битое значение не должно давать их молча
    cornerScale = if (cornerScale.isNaN()) 1f
    else cornerScale.sanitized(CORNER_SCALE_RANGE.start, CORNER_SCALE_RANGE.endInclusive),
    motionScale = motionScale.sanitized(0f, 1f),
    // 语言没有玻璃也要原样留着档位：用户切回来的时候值还在（见 §1.4 的表）
    glassLevel = glassLevel.coerceIn(GLASS_LEVEL_RANGE.start, GLASS_LEVEL_RANGE.endInclusive),
    contrastLevel = contrastLevel.sanitized(0f, 1f),
)
