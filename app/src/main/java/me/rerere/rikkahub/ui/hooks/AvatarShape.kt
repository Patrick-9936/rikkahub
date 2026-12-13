package me.rerere.rikkahub.ui.hooks

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import kotlin.math.roundToInt
import me.rerere.rikkahub.data.datastore.AvatarShapeOption
import me.rerere.rikkahub.ui.theme.LocalAvatarShapeOption
import me.rerere.rikkahub.ui.theme.rememberMotionEnabled

/**
 * 头像轮廓：加载中始终用旋转的饼干形，加载完按外观设置切圆/方圆/圆角方。
 *
 * 只有一个入口，所以头像出现在聊天、列表、设置页时形状都是一致的。
 * 动画关掉（`motionScale = 0`）时饼干形不转，停在 0 度——形状还是那个形状，
 * 但没有一圈一圈的转动。
 */
@Composable
fun rememberAvatarShape(loading: Boolean): Shape {
    val option = LocalAvatarShapeOption.current
    if (loading) {
        val motionEnabled = rememberMotionEnabled()
        if (!motionEnabled) {
            return MaterialShapes.Cookie6Sided.toShape(0)
        }
        val infiniteTransition = rememberInfiniteTransition(label = "avatar_shape")
        val rotateAngle = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 3000,
                    easing = LinearEasing
                ),
            )
        )
        return MaterialShapes.Cookie6Sided.toShape(rotateAngle.value.roundToInt())
    }
    return when (option) {
        AvatarShapeOption.CIRCLE -> CircleShape
        // 接近 iOS squircle 的连续曲率，用百分比圆角近似
        AvatarShapeOption.SQUIRCLE -> RoundedCornerShape(percent = 34)
        AvatarShapeOption.ROUNDED_SQUARE -> RoundedCornerShape(percent = 22)
    }
}
