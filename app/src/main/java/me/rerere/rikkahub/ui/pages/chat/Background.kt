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
import me.rerere.rikkahub.ui.design.DesignBackground

/**
 * 聊天页背景。它自己不是取样层——调用方把它和消息列表一起放进同一个
 * `layerBackdrop` / `hazeSource` 容器里，玻璃才有「背景 + 滚动内容」可采。
 *
 * 底色必须在这里画：没有壁纸、也没开渐变时这个节点以前什么都不画，于是取样层是透明的，
 * haze 和 backdrop 都没有像素可采——玻璃永远是空的。外面那层 Surface 的底色不在取样层里，
 * 帮不上忙。
 *
 * 优先级从高到低：
 *  1. 用户手动开的 Gemini 渐变（[me.rerere.rikkahub.data.model.Assistant.useGradientBackground]）；
 *  2. 用户自己的壁纸（[me.rerere.rikkahub.data.model.Assistant.background]）；
 *  3. [DesignBackground] —— 按视觉语言给的底色。M3/Minimal 就是原来那层纯色（逐像素不变），
 *     Liquid Glass 是带光斑的纹理。
 *
 * 1、2 都盖在 3 上面而不是取代它：壁纸不透明度可以调到 1 以下，垫一层不透明的底
 * 比垫一层透明更接近以前的样子，同时也让玻璃在「壁纸调淡了」时仍然有像素可采。
 */
@Composable
fun AssistantBackground(setting: Settings, modifier: Modifier) {
    val assistant = setting.getCurrentAssistant()
    val backgroundColor = MaterialTheme.colorScheme.background
    Box(modifier = modifier.fillMaxSize()) {
        DesignBackground(modifier = Modifier.matchParentSize())

        val background = assistant.background
        when {
            assistant.useGradientBackground -> MeshGradientBackground(modifier = Modifier.matchParentSize())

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
