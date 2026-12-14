package me.rerere.rikkahub.ui.components.glass

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.kyant.backdrop.backdrops.LayerBackdrop
import me.rerere.rikkahub.ui.theme.LocalLiquidGlassBackdrop

/**
 * 策略感知的玻璃入口：组件只需要说「我是哪类表面」，scope × level 的组合由 [GlassPolicy] 决定。
 *
 * 用法（`Surface` / `Card` 一定要同时把底色交给 [glassContainerColorFor]，否则实色底把玻璃盖住）：
 *
 * ```
 * val policy = rememberGlassPolicy()
 * Surface(
 *     modifier = Modifier.glassSurfaceFor(GlassTarget.CARD, shape, policy),
 *     shape = shape,
 *     color = policy.containerColorFor(GlassTarget.CARD, MaterialTheme.colorScheme.surfaceContainerLow),
 * ) { ... }
 * ```
 */
@Composable
fun Modifier.glassSurfaceFor(
    target: GlassTarget,
    shape: Shape,
    policy: GlassPolicy = rememberGlassPolicy(),
    backdrop: LayerBackdrop? = LocalLiquidGlassBackdrop.current,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    edges: Boolean = true,
    dropShadow: Boolean = false,
): Modifier {
    val level = policy.levelFor(target)
    if (level <= 0) return this
    val paint = policy.paintFor(target)
    // 只有真的会走折射的层级才把快照递下去：拿到快照却只做 tint 时，多一条 modifier 没有意义
    val effectiveBackdrop = if (paint == GlassPaint.BACKDROP) backdrop else null
    var modifier: Modifier = this
    if (dropShadow) {
        // 投影必须在 clip 之前，否则会被 Surface 内部的形状裁剪吃掉
        modifier = modifier.glassDropShadow(shape = shape, level = level)
    }
    return modifier.glassSurface(
        backdrop = effectiveBackdrop,
        shape = shape,
        level = level,
        containerColor = containerColor,
        tintAlpha = policy.tintAlphaFor(target),
        paint = paint,
        edges = edges,
        // 弹窗/对话框拿不到快照，但面积大、数量少：值得给它们一遍「只打光」的着色器。
        // 卡片/按钮/气泡不走这条（见 GlassLitEffect.kt 开头）
        litOptics = target == GlassTarget.PANEL,
    )
}

/**
 * 弹窗 / 底部弹窗 / 对话框这一类「独立 window」用的策略。
 *
 * 关键差别只有一个：`backdropAvailable = false`。这些控件跑在自己的 window 里，
 * `LayerBackdrop` 记的是页面那棵树的图层，跨 window 采不到像素——硬接上去的结果是
 * 「玻璃看着和没开一样」。所以 PANEL 只有底色 + specular + 亮边 + 内阴影：
 * 底下透出的是被遮罩压暗的页面，观感是一块毛玻璃，但确实**没有折射和色散**。
 */
@Composable
fun rememberPanelPolicy(): GlassPolicy = rememberGlassPolicy(backdropAvailable = false)

/**
 * `Surface` / `Card` 的底色：玻璃开着时必须是透明，让玻璃层自己铺底。
 *
 * 这是「面板变半透明但看着不像玻璃」这个 bug 的根因：只把 alpha 调低，Surface 仍然铺一层
 * 实色，底下的模糊和折射全被盖住，剩下的只是「淡淡的纯色」。
 */
@Composable
fun glassContainerColorFor(
    target: GlassTarget,
    fallback: Color,
    policy: GlassPolicy = rememberGlassPolicy(),
): Color = policy.containerColorFor(target, fallback)
