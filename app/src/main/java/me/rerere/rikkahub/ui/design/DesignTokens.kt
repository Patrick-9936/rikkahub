package me.rerere.rikkahub.ui.design

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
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
        /** 全局唯一的分支点。新增语言只改这里，不改任何一个屏幕。 */
        fun of(appearance: AppearanceSetting): DesignTokens = when (appearance.designLanguage) {
            DesignLanguage.MATERIAL3 -> material3Tokens(appearance)
            // Этап 0 里只有 MD3 的渲染器。У LIQUID_GLASS и MINIMAL ещё нет своего материала,
            // поэтому до Этапа 2 / Этапа 1 они разрешаются в MD3-вид: переключателя в интерфейсе
            // пока нет, сюда попадает только руками поправленный JSON.
            DesignLanguage.LIQUID_GLASS, DesignLanguage.MINIMAL -> material3Tokens(appearance)
        }
    }
}

private fun material3Tokens(appearance: AppearanceSetting): DesignTokens = DesignTokens(
    language = DesignLanguage.MATERIAL3,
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
 * 组件读语言的地方。
 *
 * 用 `compositionLocalOf` 而不是 `staticCompositionLocalOf`：换语言是**替换**这个值，
 * 不是重建整棵树。读到它的组件才重组，只读 `MaterialTheme.colorScheme` 的不会。
 */
val LocalDesign = compositionLocalOf { DesignTokens.of(AppearanceSetting.DEFAULT) }
