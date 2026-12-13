package me.rerere.rikkahub.ui.components.glass

import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow

/**
 * 液滴玻璃：在模糊之上再加一层「折射 + 色散 + 边缘高光」。
 *
 * 两层效果不叠加成两次采样，而是同一个 renderEffect 链里先模糊再折射——
 * 一路 pass 同时有模糊和弯折，比 haze 一遍 + backdrop 一遍更省。
 *
 * 需要 API 33（AGSL RuntimeShader）。更低版本走 [glassTintAlpha] + haze 的兜底，
 * 见 ChatInputHaze。
 */
val isLiquidGlassSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/**
 * 记录背景快照：挂在整页背景上，漂浮层再从这份快照里取像素。
 *
 * 调用方必须给它一个**真的会画东西**的节点：空的（或没被放置的）节点录出来的图层
 * 是透明的，折射和模糊都没有像素可采，玻璃看着就和没开一样。
 */
@Composable
fun rememberGlassBackdrop(): LayerBackdrop = rememberLayerBackdrop()

/** 把内容画进玻璃快照，配合 [Modifier.liquidGlass] 使用 */
fun Modifier.glassSource(backdrop: LayerBackdrop): Modifier = this.layerBackdrop(backdrop)

/**
 * 玻璃底色不透明度：等级越高越透，靠边缘光和高光立住，而不是靠一块实色。
 *
 * 完全不染色的话深色壁纸会把文字吞掉，所以第 1 级留得最实。
 */
fun glassTintAlpha(level: Int): Float = when (level.coerceIn(0, 3)) {
    0 -> 0f
    1 -> 0.55f
    2 -> 0.45f
    else -> 0.34f
}

/** 兜底玻璃（没有折射时的 haze 分支）用的模糊半径，等级越高越糊 */
fun glassBlurRadiusDp(level: Int): Int = when (level.coerceIn(0, 3)) {
    0 -> 12
    1 -> 10
    2 -> 14
    else -> 18
}

/**
 * 玻璃强度 1..3 的具体参数。
 *
 * 折射高度决定边缘「厚度」有多宽，折射量决定弯折有多重；两者一起放大才像玻璃，
 * 只放大其中一个会变成「水波纹」或者「毛玻璃」。
 */
private data class GlassSpec(
    val refractionHeight: Float,
    val refractionAmount: Float,
    val blurRadius: Float,
    val chromaticAberration: Boolean,
    val depthEffect: Boolean,
)

private fun glassSpec(level: Int): GlassSpec = when (level) {
    1 -> GlassSpec(
        refractionHeight = 10f,
        refractionAmount = 14f,
        blurRadius = 8f,
        chromaticAberration = false,
        depthEffect = false,
    )

    2 -> GlassSpec(
        refractionHeight = 16f,
        refractionAmount = 24f,
        blurRadius = 10f,
        chromaticAberration = true,
        depthEffect = false,
    )

    else -> GlassSpec(
        refractionHeight = 24f,
        refractionAmount = 34f,
        blurRadius = 12f,
        chromaticAberration = true,
        depthEffect = true,
    )
}

/**
 * 给漂浮层铺玻璃。
 *
 * [level] 来自外观设置的 `glassLevel`（1..3），0 不该走到这里。[containerColor] 以
 * [tintAlpha] 的透明度盖在折射结果上。
 *
 * 背景是一块纯色时折射和模糊都看不出来（没有纹理可弯），所以边缘高光和柔和投影是
 * 必须的：它们让「开没开玻璃」在纯色背景上也一眼能分辨。
 */
@Composable
fun Modifier.liquidGlass(
    backdrop: LayerBackdrop,
    shape: Shape,
    level: Int,
    containerColor: Color,
    tintAlpha: Float = glassTintAlpha(level),
): Modifier {
    val spec = remember(level) { glassSpec(level) }
    if (level <= 0) return this
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            blur(radius = spec.blurRadius.dp.toPx())
            // lens 只认圆角矩形，传进来别的形状会直接抛异常：跳过折射，至少还有模糊
            if (shape is CornerBasedShape) {
                lens(
                    refractionHeight = spec.refractionHeight.dp.toPx(),
                    refractionAmount = spec.refractionAmount.dp.toPx(),
                    depthEffect = spec.depthEffect,
                    chromaticAberration = spec.chromaticAberration,
                )
            }
            // 折射会把底下压暗一点，提一点饱和度和对比补回来
            colorControls(brightness = 0.02f, contrast = 1.04f, saturation = 1.08f)
        },
        highlight = {
            // 等级越高，边缘那道反光越亮
            Highlight(width = (0.5f + level * 0.25f).dp, alpha = 0.35f + level * 0.1f)
        },
        shadow = {
            // 玻璃和背景之间要有一层软投影，否则看着像贴纸而不是一块玻璃
            Shadow(radius = (8 + level * 4).dp, color = Color.Black.copy(alpha = 0.18f))
        },
        onDrawSurface = {
            drawRect(color = containerColor.copy(alpha = tintAlpha))
        },
    )
}
