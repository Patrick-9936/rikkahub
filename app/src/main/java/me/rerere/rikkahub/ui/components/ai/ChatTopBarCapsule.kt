package me.rerere.rikkahub.ui.components.ai

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.ui.components.glass.glassDropShadow
import me.rerere.rikkahub.ui.design.LocalDesign
import me.rerere.rikkahub.ui.design.SurfaceKind
import me.rerere.rikkahub.ui.design.SurfaceSpec
import me.rerere.rikkahub.ui.design.designSurfaceColor
import me.rerere.rikkahub.ui.theme.LocalLiquidGlassBackdrop

// 顶部栏按钮的浮动胶囊容器，背景效果与底部输入框保持一致；
// 背景单独一层，按 [showBackground] 淡入淡出，按钮本身始终显示
@Composable
fun ChatTopBarCapsule(
    hazeState: HazeState,
    displaySetting: DisplaySetting,
    showBackground: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    // 胶囊属于 BAR：scope 只开卡片时它不该有材料，scope = OFF 时连投影都要消失。
    // 模糊会自己铺一层底，所以底色的判断也交给同一个 spec。
    val spec = SurfaceSpec(
        kind = SurfaceKind.BAR,
        shape = CircleShape,
        containerColor = containerColor,
        backgroundPaintedByLayer = displaySetting.enableBlurEffect,
    )
    val glassLevel = LocalDesign.current.surfaces.levelFor(spec)
    val backgroundAlpha by animateFloatAsState(
        targetValue = if (showBackground) 1f else 0f,
        // 顶栏胶囊的淡入淡出也在动画方案里：0% 时瞬时出现
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "ChatTopBarCapsuleBackground",
    )
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (backgroundAlpha > 0f) {
            Surface(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = backgroundAlpha }
                    .glassDropShadow(shape = CircleShape, level = glassLevel)
                    .clip(CircleShape)
                    .chatInputHaze(
                        hazeState = hazeState,
                        displaySetting = displaySetting,
                        containerColor = containerColor,
                        shape = CircleShape,
                        glassBackdrop = LocalLiquidGlassBackdrop.current,
                    ),
                shape = CircleShape,
                // 玻璃自己那条亮边负责轮廓，别用 outlineVariant 盖掉它
                border = if (glassLevel > 0) {
                    null
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                },
                color = designSurfaceColor(spec),
                content = {},
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
