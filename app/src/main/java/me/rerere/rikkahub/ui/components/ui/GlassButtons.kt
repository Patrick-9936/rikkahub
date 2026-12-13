package me.rerere.rikkahub.ui.components.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassSurfaceFor
import me.rerere.rikkahub.ui.components.glass.rememberGlassPolicy

// 面板里按钮的玻璃形状。M3 expressive 的小按钮默认就是整圆（ButtonSmallTokens.ContainerShapeRound），
// 这里写 50% 圆角等于同一个形状；不把这个 shape 传给按钮本身，按钮的按压形变仍然是 M3 自己的。
private val GlassButtonShape: Shape = RoundedCornerShape(percent = 50)

/**
 * [FilledTonalButton] 的玻璃版本，给面板用（弹窗、设置卡片、工具条），不要用在滚动列表的每一项上。
 *
 * `FilledTonalButton` 自带不透明底（`secondaryContainer`），玻璃画在它下面等于没画，
 * 所以玻璃开着时把底色换成透明、由玻璃层铺；关着时颜色原样返回，观感和改动前完全一致。
 */
@Composable
fun GlassFilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = GlassButtonShape,
    content: @Composable RowScope.() -> Unit,
) {
    val policy = rememberGlassPolicy()
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.glassSurfaceFor(GlassTarget.BUTTON, shape, policy = policy),
        enabled = enabled,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = policy.containerColorFor(
                GlassTarget.BUTTON,
                MaterialTheme.colorScheme.secondaryContainer,
            ),
        ),
        content = content,
    )
}

/**
 * [OutlinedButton] 的玻璃版本。
 *
 * `OutlinedButton` 的底色本来就是透明的，所以不需要动颜色：只把玻璃铺在同一条 modifier 链上。
 * 它自己那条 `outline` 描边留着——玻璃的亮边是白的，两条一起反而更像一块有厚度的玻璃。
 */
@Composable
fun GlassOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = GlassButtonShape,
    content: @Composable RowScope.() -> Unit,
) {
    val policy = rememberGlassPolicy()
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.glassSurfaceFor(GlassTarget.BUTTON, shape, policy = policy),
        enabled = enabled,
        content = content,
    )
}
