package me.rerere.rikkahub.ui.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import me.rerere.rikkahub.data.datastore.DesignLanguage
import me.rerere.rikkahub.ui.theme.LocalAppearance
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.ui.theme.rememberMotionEnabled
import kotlin.math.max

/**
 * 整页底色的唯一入口。
 *
 * 它存在的理由不是「换个好看的背景」，而是给玻璃一层**有东西可采的像素**：
 * 折射常量还是常量，一层纯色底下不管什么着色器都只能得到一块灰色板子。
 * 所以这里只做一件事 —— 按语言决定这层像素是平的还是带纹理的。
 *
 * - [DesignLanguage.MATERIAL3] / [DesignLanguage.MINIMAL]：铺 `colorScheme.background`。
 *   和引入这个组件之前逐像素一致（以前就是 `Modifier.background(backgroundColor)`）。
 * - [DesignLanguage.LIQUID_GLASS]：深/浅各一套的柔和光斑。底层是一条竖向渐变，
 *   上面叠四个 `radialGradient` 光斑；底色本身始终不透明，光斑只是低 alpha 的染色，
 *   所以正文对比度不会掉。AMOLED 纯黑下光斑 alpha 上限 0.24，
 *   最亮处亮度也只有白字的 1/7 左右。
 *
 * 开销：一条 `remember` 出来的 Brush + 四份「颜色 + 相对位置」，都不是每帧建的。
 * 尺寸相关的 radialGradient 在 [drawWithCache] 里算，只在这个节点尺寸变化时重建一次；
 * 绘制阶段只读缓存，不读任何状态。静止时这个节点一帧都不重绘。
 * 开动画时只有**一层** `graphicsLayer` 的位移在变（读的状态在 layer 块里，
 * 不触发重组，也不重绘画布），和 [rememberMotionEnabled] 挂钩：动画 0% 就不漂。
 *
 * 注意它不处理壁纸和聊天页的 Gemini 渐变 —— 那两样是用户显式选的，优先级更高，
 * 由调用方（`AssistantBackground`）盖在上面。
 */
@Composable
fun DesignBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val language = LocalAppearance.current.designLanguage
    val scheme = MaterialTheme.colorScheme
    when (language) {
        // 平的两个语言走同一条路径：MINIMAL 的「平」就是 M3 原来的样子
        DesignLanguage.MATERIAL3, DesignLanguage.MINIMAL ->
            Box(modifier = modifier.fillMaxSize().background(scheme.background), content = content)

        DesignLanguage.LIQUID_GLASS ->
            MeshBackground(modifier = modifier, scheme = scheme, content = content)
    }
}

/** 一个光斑：颜色（已经带好中心 alpha）、相对中心、相对长边的半径。 */
private class BackdropBlob(
    val color: Color,
    val x: Float,
    val y: Float,
    val radius: Float,
)

/**
 * 一次组合算好的背景描述。
 *
 * 单独拎出来是为了让 [remember] 的 key 只有一个：`(colorScheme, dark)`。
 * 里面全是不可变的值，换个主题才重建，其余时候连对象都不换。
 */
private class BackdropPalette(
    /** 与尺寸无关，所以直接就是一条 Brush */
    val base: Brush,
    val blobs: List<BackdropBlob>,
)

private fun backdropPalette(scheme: ColorScheme, dark: Boolean): BackdropPalette {
    val background = scheme.background

    // 底色本身也染一点：顶部最亮，到 72% 就收回 background，保证下半屏仍然好读。
    // 暗色只染 14%，亮色可以到 34%（浅色容器本身就是粉彩，混完还是浅的）。
    val topTint = if (dark) 0.14f else 0.34f
    val midTint = if (dark) 0.06f else 0.14f
    val base = Brush.verticalGradient(
        0.0f to lerp(background, scheme.primaryContainer, topTint),
        0.38f to lerp(background, scheme.tertiaryContainer, midTint),
        0.72f to background,
        1.0f to background,
    )

    // 光斑浓度：暗色 <= 0.24，亮色 <= 0.18。到了上限才在 AMOLED 黑底上看得见形状，
    // 再高白字就开始糊。
    val strong = if (dark) 0.24f else 0.18f
    val medium = if (dark) 0.17f else 0.14f
    val weak = if (dark) 0.12f else 0.10f

    val blobs = listOf(
        // 左上主色光斑，最大的一块，撑住顶栏后面的层次
        BackdropBlob(scheme.primaryContainer.copy(alpha = strong), x = 0.16f, y = 0.07f, radius = 0.78f),
        // 右上第三色偏冷/偏暖，和主色错开
        BackdropBlob(scheme.tertiaryContainer.copy(alpha = medium), x = 0.93f, y = 0.20f, radius = 0.66f),
        // 左下第二色，给滚动到底部时留一点色彩参照
        BackdropBlob(scheme.secondaryContainer.copy(alpha = weak), x = 0.06f, y = 0.76f, radius = 0.72f),
        // 右侧中间的小补丁，避免「左上亮、右下死黑」的对角线感
        BackdropBlob(scheme.primaryContainer.copy(alpha = weak), x = 0.88f, y = 0.58f, radius = 0.54f),
    )
    return BackdropPalette(base = base, blobs = blobs)
}

@Composable
private fun MeshBackground(
    modifier: Modifier,
    scheme: ColorScheme,
    content: @Composable BoxScope.() -> Unit,
) {
    val dark = LocalDarkMode.current
    val palette = remember(scheme, dark) { backdropPalette(scheme, dark) }
    val motionEnabled = rememberMotionEnabled()

    // clipToBounds 是给下面那层放大 1.18 倍用的：不裁的话光斑会画到内容上（甚至画到
    // Scaffold 的槽位外面），而且玻璃快照里会多出一圈超出屏幕的像素。
    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        if (motionEnabled) {
            // 唯一的动画层。漂移读在 graphicsLayer 里 —— 那是绘制阶段的状态，
            // 只让这一层重新合成，不重组、不重绘光斑。
            val transition = rememberInfiniteTransition(label = "design-background")
            val drift by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 48_000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "design-background-drift",
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // 放大留出位移的余量，否则平移会把边缘的透明露出来
                        scaleX = 1.18f
                        scaleY = 1.18f
                        translationX = (drift - 0.5f) * size.width * 0.14f
                        translationY = (drift - 0.5f) * size.height * 0.08f
                    },
            ) {
                BlobField(palette)
            }
        } else {
            BlobField(palette)
        }
        content()
    }
}

/**
 * 底色 + 四个光斑。
 *
 * 一层 `drawWithCache`：Brush 在尺寸变化时建一次，之后每帧只 submit 五次 drawRect。
 * 光斑用 `drawRect(brush)` 而不是 `drawCircle`：radialGradient 半径外本来就是透明的，
 * 一次矩形填充就够，省掉「按半径裁剪」的那步。
 */
@Composable
private fun BlobField(palette: BackdropPalette) {
    // Spacer 而不是空 Box：这里只需要一个会画东西的节点，不需要再套一层布局
    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val longSide = max(size.width, size.height)
                // 渐变末端用同色 alpha=0，不用 Color.Transparent：
                // sRGB 插值到「透明黑」会在边缘描一圈灰，同色淡出才是干净的柔光。
                val blobBrushes = palette.blobs.map { blob ->
                    Brush.radialGradient(
                        colors = listOf(blob.color, blob.color.copy(alpha = 0f)),
                        center = Offset(size.width * blob.x, size.height * blob.y),
                        radius = max(longSide * blob.radius, 1f),
                    )
                }
                onDrawBehind {
                    drawRect(palette.base)
                    blobBrushes.forEach { drawRect(it) }
                }
            },
    )
}
