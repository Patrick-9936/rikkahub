package me.rerere.rikkahub.ui.pages.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getCurrentAssistant

/**
 * 聊天页背景，同时是模糊/玻璃的取样层（调用方在这上面挂 hazeSource / glassSource）。
 *
 * 底色必须在这里画：没有壁纸、也没开渐变时这个节点以前什么都不画，于是取样层是透明的，
 * haze 和 backdrop 都没有像素可采——玻璃永远是空的。外面那层 Surface 的底色不在取样层里，
 * 帮不上忙。
 *
 * 画上去的颜色和外面 Surface 的 background 相同，所以不开效果时看着和以前一模一样。
 */
@Composable
fun AssistantBackground(setting: Settings, modifier: Modifier) {
    val assistant = setting.getCurrentAssistant()
    val backgroundColor = MaterialTheme.colorScheme.background
    Box(modifier = modifier.fillMaxSize().background(backgroundColor)) {
        val background = assistant.background
        when {
            assistant.useGradientBackground -> MeshGradientBackground(modifier = Modifier.fillMaxSize())

            background != null -> {
                val backgroundOpacity = assistant.backgroundOpacity.coerceIn(0f, 1f)
                AsyncImage(
                    model = background,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(backgroundOpacity)
                )

                // 全屏渐变遮罩
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    backgroundColor.copy(alpha = 0.2f),
                                    backgroundColor.copy(alpha = 0.5f)
                                )
                            )
                        )
                )
            }
        }
    }
}
