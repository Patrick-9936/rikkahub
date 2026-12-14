package me.rerere.rikkahub.ui.design

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import me.rerere.rikkahub.ui.components.glass.GlassPolicy
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassSurfaceFor

/** 一个表面在语言里的身份。策略按它决定材料强度和绘制路径。 */
enum class SurfaceKind {
    /** 整页底色：不参与任何材料，只是「这是个表面」 */
    PAGE,

    /** 顶栏胶囊、输入面板：浮在滚动内容之上的一条 */
    BAR,

    /** 底部弹窗、对话框：独立窗口里的一块 */
    PANEL,

    /** 分组列表的卡片/行 */
    CARD,

    /** 滚动列表里的元素（消息气泡） */
    LIST_ITEM,

    /** FAB、对话框按钮、分段按钮、工具栏按钮 */
    BUTTON,

    /** 开关、勾选框这类嵌在别的表面里的小控件：только тинт, без сэмплирования */
    CONTROL,
}

/** 底色的高度档位。和 M3 的 surface 角色一一对应，语言可以重解释它。 */
enum class SurfaceTone { Base, Low, High, Highest }

/**
 * 一个表面的完整描述：形状、颜色档位、材料、描边、阴影。
 *
 * 标记 [Immutable] 是承诺稳定性，所以 [shape] 必须是稳定的 Shape（`RoundedCornerShape`、
 * `CircleShape` 这些），不能是每次重组新建的 `Path` 包装 —— 否则 Compose 会放弃跳过重组，
 * 这个缝合过去就白缝了。
 */
@Immutable
data class SurfaceSpec(
    val kind: SurfaceKind,
    val shape: Shape,
    val tone: SurfaceTone = SurfaceTone.Low,
    /** 画不画外圈描边：粘在一起的分组行只有第一行和最后一行有 */
    val edges: Boolean = true,
    val dropShadow: Boolean = false,
    /**
     * 组件自己已经选好的底色。null = 按 [tone] 从 colorScheme 取。
     *
     * 需要这个口子是因为真实调用点并不总是取标准角色：列表行取 `surfaceBright`，
     * 气泡取调用方算好的颜色，卡片可以由调用者整份替换 colors。让语言看到真实底色，
     * 材料才能和它对齐（玻璃的 tint 就是从这来的）。
     */
    val containerColor: Color? = null,
    /**
     * 底色由外部的效果层画（haze 模糊），容器本身必须透明。
     *
     * 这是 MD3 时期的既有约定：模糊开着时输入框的底色是透明，让模糊结果直接透出来。
     * 语言层要能表达「这块不用我铺底」，否则替换调用点会多盖一层实色。
     */
    val backgroundPaintedByLayer: Boolean = false,
)

/**
 * 表面渲染器：语言对「形状 + 颜色 + 材料 + 阴影」的唯一回答。
 *
 * 为什么是行为而不是数据：颜色是数据，材料是一次绘制；两者必须同时给出，否则组件里又会
 * 出现「Surface 一条线、玻璃另一条线，谁忘了配对就漏一个」。这里的四个方法就是配对的替代品。
 */
@Immutable
interface SurfaceRenderer {
    /** 0 = 这个语言不画材料，交给普通表面 */
    fun levelFor(spec: SurfaceSpec): Int

    fun tintAlphaFor(spec: SurfaceSpec): Float

    /** 底色。材料自己铺底时是 `Color.Transparent`。 */
    @Composable
    fun colorFor(spec: SurfaceSpec): Color

    /** 材料层：画在底色之上/之下的一切。没有材料时原样返回 modifier。 */
    @Composable
    fun decorate(modifier: Modifier, spec: SurfaceSpec): Modifier
}

/**
 * [me.rerere.rikkahub.data.datastore.DesignLanguage.MATERIAL3] 的渲染器。
 *
 * 「零对象」的意思是：语言自己不引入任何材料。改动之前 MD3 就是这个样子 —— 它没有语言层，
 * 玻璃是 [me.rerere.rikkahub.data.datastore.AppearanceSetting] 里一个独立设置。
 * 所以这里如实返回**今天的样子**：策略怎么算，它就怎么答。
 *
 * 为什么不直接 `levelFor = 0` + `decorate = { it }`：那样开着玻璃的用户在换上这个缝的瞬间
 * 会丢掉卡片、气泡上的玻璃，而这一步的验收标准是「像素级不变」。等玻璃搬进
 * Liquid Glass 语言（见 §2.1 的三个实现），这三个方法自然塌成常量，那时候才是删这段的时机。
 *
 * [policy] 是构造参数而不是组合里读的：这样 [DesignTokens.of] 是纯函数，可以在 JVM 测试里
 * 比较两个 token 对象是否相等 —— 也就是「换个 appearance 会不会让整棵树的 LocalDesign 失效」
 * 这件事能被测出来，而不是靠肉眼。
 */
@Immutable
data class Material3SurfaceRenderer(
    val policy: GlassPolicy,
) : SurfaceRenderer {

    override fun levelFor(spec: SurfaceSpec): Int =
        spec.kind.glassTarget?.let(policy::levelFor) ?: 0

    override fun tintAlphaFor(spec: SurfaceSpec): Float =
        spec.kind.glassTarget?.let(policy::tintAlphaFor) ?: 0f

    @Composable
    override fun colorFor(spec: SurfaceSpec): Color {
        // 材料自己铺底时不交实色，否则玻璃/模糊全被盖死；这就是改动前后一直在用的那条规则
        val drawnByMaterial = spec.kind.glassTarget?.let(policy::isActiveFor) ?: false
        if (drawnByMaterial || spec.backgroundPaintedByLayer) return Color.Transparent
        return spec.containerColor ?: MaterialTheme.colorScheme.toneColor(spec.tone)
    }

    @Composable
    override fun decorate(modifier: Modifier, spec: SurfaceSpec): Modifier {
        val target = spec.kind.glassTarget ?: return modifier
        return modifier.glassSurfaceFor(
            target = target,
            shape = spec.shape,
            policy = policy,
            containerColor = spec.containerColor ?: MaterialTheme.colorScheme.toneColor(spec.tone),
            edges = spec.edges,
            dropShadow = spec.dropShadow,
        )
    }
}

/** 表面身份 → 玻璃策略里的表面类型。整页底色和嵌入式小控件不在玻璃的名单里。 */
private val SurfaceKind.glassTarget: GlassTarget?
    get() = when (this) {
        SurfaceKind.PAGE -> null
        SurfaceKind.BAR -> GlassTarget.BAR
        SurfaceKind.PANEL -> GlassTarget.PANEL
        SurfaceKind.CARD -> GlassTarget.CARD
        SurfaceKind.LIST_ITEM -> GlassTarget.LIST_ITEM
        SurfaceKind.BUTTON -> GlassTarget.BUTTON
        SurfaceKind.CONTROL -> GlassTarget.CONTROL
    }

/** 档位 → M3 的 surface 角色。语言想给别的颜色时走 [SurfaceSpec.containerColor]。 */
internal fun ColorScheme.toneColor(tone: SurfaceTone): Color = when (tone) {
    SurfaceTone.Base -> surface
    SurfaceTone.Low -> surfaceContainerLow
    SurfaceTone.High -> surfaceContainerHigh
    SurfaceTone.Highest -> surfaceContainerHighest
}
