package me.rerere.rikkahub.ui.components.glass

import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import kotlin.math.max

/**
 * 液滴玻璃：在模糊之上再加一层「折射 + 色散 + 边缘高光 + 内阴影」。
 *
 * 两层效果不叠加成两次采样，而是同一个 renderEffect 链里先模糊再折射——
 * 一路 pass 同时有模糊和弯折，比 haze 一遍 + backdrop 一遍更省。
 *
 * 需要 API 33（AGSL RuntimeShader）。更低版本走 haze 模糊 + [Modifier.glassSurfaceOverlay]
 * 的手绘玻璃层，见 ChatInputHaze。
 *
 * 各等级的具体数值在 GlassLevels.kt，全部是纯函数，有单测覆盖。
 */
val isLiquidGlassSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/**
 * 记录背景快照：挂在包含「背景 + 滚动内容」的那层容器上，漂浮层再从这份快照里取像素。
 *
 * 调用方必须给它一个**真的会画东西**的节点，而且这个节点不能包含玻璃层自己：
 * 采样节点如果在快照里，就是自己采样自己。空的（或没被放置的）节点录出来的图层是透明的，
 * 折射和模糊都没有像素可采，玻璃看着就和没开一样。
 */
@Composable
fun rememberGlassBackdrop(): LayerBackdrop = rememberLayerBackdrop()

/** 把内容画进玻璃快照，配合 [Modifier.liquidGlass] 使用 */
fun Modifier.glassSource(backdrop: LayerBackdrop): Modifier = this.layerBackdrop(backdrop)

// 色散的两端。不是纯青/品红：玻璃边缘的色散是白光的溢出色，饱和度低一点才像折射而不是滤镜
private val DispersionCyan = Color(0xFF7DE8FF)
private val DispersionMagenta = Color(0xFFFF8BD4)

/**
 * 给任意表面铺玻璃：唯一的入口，[paint] 决定走哪条路径。
 *
 * - [GlassPaint.BACKDROP]：有背景快照 + API 33 时，模糊和折射、色散在同一遍 renderEffect 里，
 *   外加手绘的底色/亮带/亮边/内阴影（`onDrawSurface`）；
 * - [GlassPaint.BLUR]：没有快照（旧系统、或调用方只想要 haze 的模糊），
 *   只画手绘玻璃层，模糊交给外层的 `hazeBlur`；
 * - [GlassPaint.TINT]：完全不采样，只有底色 + specular + 亮边 + 内阴影。
 *   卡片、按钮、弹窗走这条——便宜，且在纯色背景上也明显是玻璃。
 *
 * [edges] = false 时只铺底色，不画亮带/亮边/色散。分组列表里相邻两行用它，
 * 否则每一行都自带一圈边，中间那些 2dp 的缝会变成一叠横线。
 */
@Composable
fun Modifier.glassSurface(
    backdrop: LayerBackdrop?,
    shape: Shape,
    level: Int,
    containerColor: Color,
    tintAlpha: Float = glassTintAlpha(level),
    paint: GlassPaint = GlassPaint.BACKDROP,
    edges: Boolean = true,
): Modifier {
    if (level <= 0 || paint == GlassPaint.NONE) return this
    // 想采样但拿不到快照/系统太老：退到手绘层，而不是什么都不画
    val wantsSample = paint == GlassPaint.BACKDROP && backdrop != null && isLiquidGlassSupported
    if (!wantsSample) {
        return glassSurfaceOverlay(
            shape = shape,
            level = level,
            tintColor = containerColor,
            tintAlpha = tintAlpha,
            edges = edges,
        )
    }
    // 采样层配额用完（一屏多个弹窗时就可能撞上）：同样退到手绘层，观感几乎不变
    if (!rememberGlassSamplingSlot()) {
        return glassSurfaceOverlay(
            shape = shape,
            level = level,
            tintColor = containerColor,
            tintAlpha = tintAlpha,
            edges = edges,
        )
    }

    val spec = remember(level) { glassSpec(level) }
    return this.drawBackdrop(
        backdrop = backdrop!!,
        shape = { shape },
        effects = {
            blur(radius = spec.blurRadiusDp.dp.toPx())
            // lens 只支持 RoundedRectangularShape / CornerBasedShape，别的形状会直接抛异常
            if (shape is CornerBasedShape) {
                lens(
                    refractionHeight = spec.refractionHeightDp.dp.toPx(),
                    refractionAmount = spec.refractionAmountDp.dp.toPx(),
                    depthEffect = spec.depthEffect,
                    chromaticAberration = spec.chromaticAberration,
                )
            }
            // 折射会把底下压暗一点，提一点饱和度和对比补回来
            colorControls(brightness = 0.02f, contrast = 1.04f, saturation = 1.08f)
        },
        highlight = {
            Highlight(
                width = spec.highlightWidthDp.dp,
                blurRadius = (spec.highlightWidthDp * 0.6f).dp,
                alpha = spec.highlightAlpha,
            )
        },
        shadow = null,
        innerShadow = {
            InnerShadow(
                radius = spec.innerShadowRadiusDp.dp,
                offset = DpOffset(0.dp, spec.innerShadowRadiusDp.dp / 2f),
                color = Color.Black.copy(alpha = spec.innerShadowAlpha),
            )
        },
        onDrawSurface = {
            drawGlassSurface(
                shape = shape,
                level = level,
                tintColor = containerColor,
                tintAlpha = tintAlpha,
                edges = edges,
            )
        },
    )
}

/**
 * 老入口，等同于 [glassSurface] 的 `BACKDROP` 分支。
 *
 * 输入框和顶栏胶囊一直调它，保留是为了不改那两处的 call site。
 */
@Composable
fun Modifier.liquidGlass(
    backdrop: LayerBackdrop,
    shape: Shape,
    level: Int,
    containerColor: Color,
    tintAlpha: Float = glassTintAlpha(level),
): Modifier = glassSurface(
    backdrop = backdrop,
    shape = shape,
    level = level,
    containerColor = containerColor,
    tintAlpha = tintAlpha,
    paint = GlassPaint.BACKDROP,
)


/**
 * 外投影。必须画在**玻璃节点之外**：M3 的 Surface 内部会把整条修饰符链 clip 到形状上，
 * backdrop 自带的 Shadow 也在那层裁剪里，所以它在输入框上永远是看不见的。
 *
 * 放在 `.clip(shape)` 之前，投影由单独一层 graphicsLayer 画，不会被裁掉。
 */
fun Modifier.glassDropShadow(shape: Shape, level: Int): Modifier {
    if (level <= 0) return this
    val radius = glassShadowRadiusDp(level)
    val alpha = glassShadowAlpha(level)
    if (radius <= 0 || alpha <= 0f) return this
    return this.shadow(
        elevation = (radius * 0.5f).dp,
        shape = shape,
        clip = false,
        ambientColor = Color.Black.copy(alpha = alpha * 0.6f),
        spotColor = Color.Black.copy(alpha = alpha),
    )
}

/**
 * 手绘玻璃层：底色 + 顶部亮带 + 色散彩边 + 1dp 亮边 + 底部内阴影。
 *
 * 只画不采样，所以哪儿都能用：API 33 以下贴在 haze 模糊上，就是「没有折射但确实是一块玻璃」；
 * API 33+ 由 [Modifier.glassSurface] 的 `onDrawSurface` 复用同一份代码。
 *
 * [edges] = false：只铺底色。分组列表里相邻的行用它，不然每行一圈描边会把整组切成一叠横线。
 */
fun Modifier.glassSurfaceOverlay(
    shape: Shape,
    level: Int,
    tintColor: Color,
    tintAlpha: Float = glassTintAlpha(level),
    edges: Boolean = true,
): Modifier {
    if (level <= 0) return this
    return this.drawBehind {
        drawGlassSurface(
            shape = shape,
            level = level,
            tintColor = tintColor,
            tintAlpha = tintAlpha,
            edges = edges,
        )
    }
}

/**
 * 玻璃表面的自发光部分。必须在 shape 的裁剪里画，否则圆角处会露出方角。
 *
 * 绘制顺序：底色 → 顶部 specular 亮带 → 顶部亮线 → 色散彩边 → 亮描边 → 底部内阴影。
 */
fun DrawScope.drawGlassSurface(
    shape: Shape,
    level: Int,
    tintColor: Color,
    tintAlpha: Float = glassTintAlpha(level),
    edges: Boolean = true,
) {
    if (level <= 0) return
    val path = shape.toGlassPath(size, layoutDirection, this)
    val borderWidth = 1.dp.toPx()
    val specular = if (edges) glassSpecularAlpha(level) else 0f
    val borderAlpha = if (edges) glassBorderAlpha(level) else 0f
    val chromatic = if (edges) glassChromaticAlpha(level) else 0f

    clipPath(path) {
        if (tintAlpha > 0f) {
            drawRect(color = tintColor.copy(alpha = tintAlpha))
        }

        // 顶部一层从上往下淡出的光：玻璃「朝上」的那面反的是环境光
        if (specular > 0f) {
            val band = max(size.height * 0.55f, borderWidth * 6f)
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = specular),
                    0.35f to Color.White.copy(alpha = specular * 0.28f),
                    1f to Color.Transparent,
                    startY = 0f,
                    endY = band,
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, band),
            )

            // 顶边那道亮线：两端淡出，像 iOS 玻璃上面被光切了一刀
            val rim = borderWidth * 1.6f
            clipRect(left = 0f, top = 0f, right = size.width, bottom = rim * 2f) {
                drawPath(
                    path = path,
                    brush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.12f to Color.White.copy(alpha = specular),
                        0.5f to Color.White.copy(alpha = (specular * 1.35f).coerceAtMost(1f)),
                        0.88f to Color.White.copy(alpha = specular),
                        1f to Color.Transparent,
                        startX = 0f,
                        endX = size.width,
                    ),
                    style = Stroke(width = rim),
                )
            }
        }

        // 色散：左右两边各溢出一个色，中间透明，模拟折射把白光拆开
        if (chromatic > 0f) {
            drawPath(
                path = path,
                brush = Brush.horizontalGradient(
                    0f to DispersionCyan.copy(alpha = chromatic),
                    0.5f to Color.Transparent,
                    1f to DispersionMagenta.copy(alpha = chromatic),
                    startX = 0f,
                    endX = size.width,
                ),
                style = Stroke(width = borderWidth * 2f),
            )
        }

        // 1dp 亮描边。描边是以路径为中心画的，裁剪后只留里面半条，所以要两倍宽才对得上 1dp
        if (borderAlpha > 0f) {
            drawPath(
                path = path,
                color = Color.White.copy(alpha = borderAlpha),
                style = Stroke(width = borderWidth * 2f),
            )
        }

        // 底边的内阴影：贴着下面那圈压暗，玻璃才有厚度
        if (specular > 0f) {
            val startY = size.height * 0.7f
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black.copy(alpha = specular * 0.5f),
                    startY = startY,
                    endY = size.height,
                ),
                topLeft = Offset(0f, startY),
                size = Size(size.width, size.height - startY),
            )
        }
    }
}

// Shape → Path。Outline 的三种情况都要认，否则自定义形状会直接抛异常
private fun Shape.toGlassPath(
    size: Size,
    layoutDirection: LayoutDirection,
    density: Density,
): Path {
    return when (val outline = createOutline(size, layoutDirection, density)) {
        is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
        is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
        is Outline.Generic -> outline.path
    }
}
