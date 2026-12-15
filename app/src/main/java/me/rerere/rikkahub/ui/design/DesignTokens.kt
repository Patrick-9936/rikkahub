package me.rerere.rikkahub.ui.design

import androidx.compose.foundation.border
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.datastore.AppearanceSetting
import me.rerere.rikkahub.data.datastore.DesignLanguage
import me.rerere.rikkahub.data.datastore.InterfaceFont
import me.rerere.rikkahub.ui.components.glass.GlassPolicy

/**
 * 语言对形状的回答：一个倍率，乘在 M3 自己的圆角角色上。
 *
 * 刻意**不**在这里存半径。M3 组件的形状只有一个来源（`MaterialTheme.shapes`），
 * 语言换的是那个来源的基准值，而不是绕过去另发一套 dp —— 否则圆角滑块在一个语言里会失灵。
 */
@Immutable
data class ShapeTokens(
    /** MATERIAL3 = 1.0：M3 的默认角色就是「没有语言」的基准 */
    val cornerScaleBase: Float = 1f,
)

/** 语言对文字的回答。null = 用系统字体。 */
@Immutable
data class TypeTokens(
    val defaultFamily: InterfaceFont? = null,
    val lineHeightScale: Float = 1f,
    val trackingEm: Float = 0f,
    val titleWeight: FontWeight = FontWeight.W600,
)

/** 语言对图标的回答。 */
@Immutable
data class IconTokens(
    val strokeWidth: Dp = 2.dp,
    /** 0..1，图标的圆角处理强度 */
    val cornerRounding: Float = 0f,
    val filledByDefault: Boolean = false,
)

enum class BackgroundKind { FLAT, MESH, MESH_DIM }

/** 语言对页面底色的回答。`requiresDetail = true` 才有东西可以被折射。 */
@Immutable
data class BackgroundTokens(
    val requiresDetail: Boolean = false,
    val defaultKind: BackgroundKind = BackgroundKind.FLAT,
    val scrimAlpha: Float = 1f,
)

/** 语言对动效的回答。motionScale 仍然是用户那个乘数，乘在这套基准上。 */
@Immutable
data class MotionTokens(
    val defaultSpatialMs: Int = 220,
    val fastSpatialMs: Int = 140,
    val slowSpatialMs: Int = 320,
    val effectsMs: Int = 220,
    val allowOvershoot: Boolean = true,
)

/**
 * 一个视觉语言的全部内容，组合一次，之后组件只读它。
 *
 * 这是「不要到处 `if (language == …)`」的那一半：分支只在 [of] 里出现一次，
 * 组件拿到的是一个不可变对象，语言之间没有别的差别。
 *
 * 稳定性要求：整棵树的 [LocalDesign] 只在 [equals] 变化时才失效，所以这里必须保持
 * 结构相等 —— 见 [Material3SurfaceRenderer] 为什么是 data class 而不是 object。
 */
@Immutable
data class DesignTokens(
    val language: DesignLanguage,
    val surfaces: SurfaceRenderer,
    val shape: ShapeTokens,
    val type: TypeTokens,
    val icons: IconTokens,
    val background: BackgroundTokens,
    val motion: MotionTokens,
) {
    companion object {
        /**
         * 全局唯一的分支点。新增语言只改这里，不改任何一个屏幕。
         *
         * `language` 必须如实回报选择，不能让 LG/MINIMAL 悄悄变成 MATERIAL3 —— 现在
         * `BackgroundTokens.defaultKind` 和设置页的语言预览都读这个字段，它一撒谎，
         * 背景就永远是平的，预览三个人长得一模一样。
         */
        fun of(appearance: AppearanceSetting): DesignTokens = when (appearance.designLanguage) {
            DesignLanguage.MATERIAL3 -> material3Tokens(appearance)
            // Этап 2 还没到：材料仍然是今天那套（玻璃还是老的独立设置），但语言已经是
            // LIQUID_GLASS，背景也声明成 MESH —— 渲染层照这个往下接就行。
            DesignLanguage.LIQUID_GLASS -> material3Tokens(appearance).copy(
                language = DesignLanguage.LIQUID_GLASS,
                background = BackgroundTokens(
                    requiresDetail = true,
                    defaultKind = BackgroundKind.MESH,
                    scrimAlpha = 0.72f,
                ),
            )
            DesignLanguage.MINIMAL -> minimalTokens()
        }
    }
}

private fun material3Tokens(appearance: AppearanceSetting): DesignTokens = DesignTokens(
    language = DesignLanguage.MATERIAL3,
    // 材料只从这里读 `glassScope` / `glassLevel`，所以「Material 3 = 没有玻璃」不是靠这里
    // 硬归零来保证的，而是靠**写入侧**的三条不变量：
    //   1. 默认值就是 0 级 + scope OFF（[AppearanceSetting.DEFAULT]）；
    //   2. 切到没有玻璃的语言时 [AppearanceSetting.withProfileOf] 强制归零；
    //   3. 「重置外观」写回 [AppearanceSetting.DEFAULT]。
    // 这里不写 `if (language == MATERIAL3) level = 0`：玻璃是独立于语言的旧开关，
    // 首启向导（OnboardingStep.Appearance）正是靠「语言仍是 MATERIAL3 + 打开玻璃」工作，
    // 在这里归零会让向导里选的那档玻璃变成死按钮。零档时 GlassPolicy.isEnabled 为 false，
    // 所有表面拿到的都是改动前的实色，一层玻璃都不会画。
    surfaces = Material3SurfaceRenderer(
        policy = GlassPolicy(
            scope = appearance.glassScope,
            level = appearance.glassLevel,
        ),
    ),
    shape = ShapeTokens(),
    type = TypeTokens(),
    icons = IconTokens(),
    background = BackgroundTokens(),
    motion = MotionTokens(),
)

/**
 * MINIMAL：没有材料、没有阴影，只有一档实色和一条发丝边。
 *
 * 底色刻意比 MD3 更平：`Low` 和 `Base` 是同一个颜色，行与行之间靠 1dp 描边分开，
 * 不靠高度。这样它和 MATERIAL3 在同一个屏幕上就是两种东西，而不只是「少了玻璃」。
 *
 * 圆角不在 `ShapeTokens` 里另立一套：语言只给建议档位（`cornerScale = 0.7`，由
 * `withProfileOf` 写进设置），真正生效的仍然是 `MaterialTheme.shapes` 那一个来源 ——
 * 否则圆角滑块在 MINIMAL 下会失灵（见规范 §5.2 第 2 条）。
 */
private fun minimalTokens(): DesignTokens = DesignTokens(
    language = DesignLanguage.MINIMAL,
    // 玻璃在 MINIMAL 里不被读取：策略怎么算都不看，渲染器直接返回 0
    surfaces = MinimalSurfaceRenderer,
    shape = ShapeTokens(),
    type = TypeTokens(
        lineHeightScale = 1.04f,
        trackingEm = 0.02f,
        titleWeight = FontWeight.W400,
    ),
    icons = IconTokens(
        strokeWidth = 1.5.dp,
        cornerRounding = 0.5f,
        filledByDefault = false,
    ),
    background = BackgroundTokens(
        requiresDetail = false,
        defaultKind = BackgroundKind.FLAT,
        scrimAlpha = 1f,
    ),
    motion = MotionTokens(
        defaultSpatialMs = 140,
        fastSpatialMs = 90,
        slowSpatialMs = 200,
        effectsMs = 120,
        allowOvershoot = false,
    ),
)

/**
 * [DesignLanguage.MINIMAL] 的渲染器：没有材料，没有阴影，只有一条 1dp 描边。
 *
 * 为什么是 `object` 而不是 `data class`：它没有任何参数，单例天然满足
 * [DesignTokens] 对结构相等的要求（同一个引用永远相等），也就不会让 `LocalDesign` 白白失效。
 *
 * 描边只看 [SurfaceSpec.edges]：拼成一张卡的分组行中间那一行如果也画，两条相邻的横线
 * 会叠成一条 2dp 的粗线，看起来像列表被切开了。
 *
 * 阴影（[SurfaceSpec.dropShadow]）故意不实现：平的语言里影子会把零间距的行糊在一起，
 * 而留白和描边已经把层次说清楚了。
 */
object MinimalSurfaceRenderer : SurfaceRenderer {

    override fun levelFor(spec: SurfaceSpec): Int = 0

    override fun tintAlphaFor(spec: SurfaceSpec): Float = 0f

    @Composable
    override fun colorFor(spec: SurfaceSpec): Color {
        // 底色由效果层（haze）画时容器必须透明，否则实色把模糊结果盖死
        if (spec.backgroundPaintedByLayer) return Color.Transparent
        return spec.containerColor ?: MaterialTheme.colorScheme.minimalToneColor(spec.tone)
    }

    @Composable
    override fun decorate(modifier: Modifier, spec: SurfaceSpec): Modifier {
        if (!spec.edges) return modifier
        return modifier.border(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
            shape = spec.shape,
        )
    }
}

/** 平到只有一档：`Low` 与 `Base` 同色，`High` / `Highest` 才各抬一级 */
private fun ColorScheme.minimalToneColor(tone: SurfaceTone): Color = when (tone) {
    SurfaceTone.Base, SurfaceTone.Low -> surface
    SurfaceTone.High -> surfaceContainer
    SurfaceTone.Highest -> surfaceContainerHigh
}

/**
 * 组件读语言的地方。
 *
 * 用 `compositionLocalOf` 而不是 `staticCompositionLocalOf`：换语言是**替换**这个值，
 * 不是重建整棵树。读到它的组件才重组，只读 `MaterialTheme.colorScheme` 的不会。
 */
val LocalDesign = compositionLocalOf { DesignTokens.of(AppearanceSetting.DEFAULT) }
