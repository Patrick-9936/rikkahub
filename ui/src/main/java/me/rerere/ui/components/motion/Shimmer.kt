package me.rerere.ui.components.motion

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 一道斜向高光从左扫到右，铺在内容下面。
 *
 * 渐变只在尺寸变化时建一次，每帧只挪位置——按帧重建 [Brush] 是这类效果最常见的掉帧原因。
 * [motionScale] 为 0 时返回原样，不再挂无限动画。
 */
@Composable
fun Modifier.shimmer(
    baseColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    highlightColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f),
    durationMillis: Int = 1100,
    motionScale: Float = 1f,
): Modifier {
    if (motionScale <= PressScaleDefaults.MotionThreshold) {
        return this.background(baseColor)
    }
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = (durationMillis / motionScale).toInt().coerceIn(300, 4000),
                easing = LinearEasing,
            ),
        ),
        label = "shimmer_progress",
    )
    return this
        .background(baseColor)
        .drawWithCache {
            val band = size.maxDimension * 0.55f
            val brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, highlightColor, Color.Transparent),
                start = Offset.Zero,
                end = Offset(band, band),
            )
            onDrawBehind {
                val travel = size.width + band
                translate(left = travel * progress - band) {
                    drawRect(brush)
                }
            }
        }
}

/**
 * 骨架块：底色 + 扫光，替代一个纯色占位。
 *
 * 只在列表/卡片的加载态用，别套在滚动列表的每一行上——扫光本身是无限动画。
 */
@Composable
fun ShimmerSkeleton(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    motionScale: Float = 1f,
    baseColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    highlightColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f),
) {
    Box(
        modifier = modifier
            .clip(shape)
            .shimmer(
                baseColor = baseColor,
                highlightColor = highlightColor,
                motionScale = motionScale,
            )
    )
}

/** 常用尺寸的骨架条，[width] 为 null 时铺满 */
@Composable
fun ShimmerBar(
    width: Dp? = null,
    height: Dp = 12.dp,
    modifier: Modifier = Modifier,
) {
    val sized = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
    ShimmerSkeleton(modifier = sized.height(height), shape = MaterialTheme.shapes.extraSmall)
}
