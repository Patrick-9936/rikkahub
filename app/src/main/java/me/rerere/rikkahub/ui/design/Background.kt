package me.rerere.rikkahub.ui.design

import android.graphics.Bitmap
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import me.rerere.rikkahub.data.datastore.DesignLanguage
import me.rerere.rikkahub.ui.theme.LocalAppearance
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.ui.theme.rememberMotionEnabled
import kotlin.math.max
import kotlin.random.Random

/**
 * 整页底色的唯一入口。
 *
 * 它存在的理由不是「换个好看的背景」，而是给玻璃一层**有东西可采的像素**：
 * 折射常量还是常量，一层纯色底下不管什么着色器都只能得到一块灰色板子。
 * 所以这里只做一件事 —— 按语言决定这层像素是平的还是带纹理的。
 *
 * - [DesignLanguage.MATERIAL3] / [DesignLanguage.MINIMAL]：铺 `colorScheme.background`。
 *   和引入这个组件之前逐像素一致（以前就是 `Modifier.background(backgroundColor)`）。
 * - [DesignLanguage.LIQUID_GLASS]：大块的饱和色光斑 + 沿对角线的一次明暗过渡 + 极轻的
 *   有序噪声。底色本身始终不透明，侧边始终回到 `background`，所以正文对比度不会掉。
 *
 * ── 为什么是这四块光斑 ──
 *
 * 参考实现里能看到的东西是一句话：**大块的、彼此错开的色团，颜色从左上来，到右下收回**。
 * 四块就够撑住这个结构：
 *
 * | # | 颜色                 | alpha (dark / light) | 中心      | 半径  | роль |
 * |---|----------------------|----------------------|-----------|-------|------|
 * | 1 | `primary`            | 0.35 / 0.20          | .08, .02  | 0.90  | блик-источник в левом верхнем углу |
 * | 2 | `primaryContainer`   | 0.50 / 0.36          | .24, .20  | 1.05  | главная масса, под заголовком |
 * | 3 | `tertiaryContainer`  | 0.46 / 0.30          | .96, .12  | 0.86  | встречная масса справа, от неё идёт диагональ |
 * | 4 | `secondaryContainer` | 0.40 / 0.26          | .78, .80  | 0.98  | нижний правый противовес, под полем ввода |
 *
 * Пятое и шестое пятно сознательно не добавлены: каждое — ещё один полноэкранный drawRect
 * на кадр, а «пёстро под списком сообщений» — это ровно то, чего надо избегать. Пятна
 * считаются по `longSide` (0.86–1.05), то есть на телефоне это ~400–500dp — крупные массы,
 * а не конфетти.
 *
 * ── 底色的对角线 ──
 *
 * 底层不是竖渐变，而是从左上的主色到右下的 `background`。垂直于这条线的等值线是斜的，
 * 于是「上面亮、下面暗」不再是一条水平分界（那条线在任何滚动位置都和列表打架），
 * 而是一个随着滚动内容缓缓变化的坡度。
 *
 * ── 噪声 ──
 *
 * 96×96 px 的灰度噪点平铺，`BlendMode.Overlay` + alpha 0.055（暗）/ 0.045（亮）。
 * Overlay 对中间调做对比抖动，正好压掉大渐变上的色带；纯黑区域它不动，所以 AMOLED 的
 * 黑还是黑。这一层只有一次 `drawRect`，而且**不**放进漂移层里：它不该跟着光斑动。
 *
 * 开销：一条 `remember` 出来的 Brush 列表 + 一张 36KB 的噪点图，都不是每帧建的。
 * 尺寸相关的渐变在 [drawWithCache] 里算，只在这个节点尺寸变化时重建一次；绘制阶段只读缓存，
 * 不读任何状态。静止时这个节点一帧都不重绘。开动画时只有**一层** `graphicsLayer` 的位移在变
 * （读的状态在 layer 块里，不触发重组，也不重绘画布），和 [rememberMotionEnabled] 挂钩。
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

/** 一个色团：颜色（已经带好中心 alpha）、相对中心、相对长边的半径。 */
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
    /** 对角渐变的锚点。像素坐标要等尺寸，所以存的是「相对位置 + 颜色」 */
    val baseStops: List<Pair<Float, Color>>,
    val blobs: List<BackdropBlob>,
    /** 噪声的图层 alpha：够压色带，又不至于让画面起沙 */
    val grainAlpha: Float,
)

private fun backdropPalette(scheme: ColorScheme, dark: Boolean): BackdropPalette {
    val background = scheme.background

    // 底层：从左上（主色）沿对角线收到右下的 background。
    // 暗色染到 0.42 就够，再高顶部白字开始掉对比；浅色可以到 0.58 —— 浅色容器本身是粉彩。
    val baseStops = if (dark) {
        listOf(
            0.00f to lerp(background, scheme.primaryContainer, 0.42f),
            0.34f to lerp(background, scheme.tertiaryContainer, 0.18f),
            0.68f to lerp(background, scheme.secondaryContainer, 0.10f),
            1.00f to background,
        )
    } else {
        listOf(
            0.00f to lerp(background, scheme.primaryContainer, 0.58f),
            0.40f to lerp(background, scheme.tertiaryContainer, 0.24f),
            0.75f to background,
            1.00f to background,
        )
    }

    // 色团。暗色 0.35–0.50、浅色 0.20–0.36：上限不是小心，是测量过的 ——
    // `primary` 在暗色主题里是**亮**色调（≈ #D0BCFF），0.35 叠在近黑底上给出
    // sRGB ≈ 0.34，白字对它是 7:1，再往上就开始糊；容器色是深色，所以可以给到 0.50。
    val blobs = if (dark) {
        listOf(
            BackdropBlob(scheme.primary.copy(alpha = 0.35f), x = 0.08f, y = 0.02f, radius = 0.90f),
            BackdropBlob(scheme.primaryContainer.copy(alpha = 0.50f), x = 0.24f, y = 0.20f, radius = 1.05f),
            BackdropBlob(scheme.tertiaryContainer.copy(alpha = 0.46f), x = 0.96f, y = 0.12f, radius = 0.86f),
            BackdropBlob(scheme.secondaryContainer.copy(alpha = 0.40f), x = 0.78f, y = 0.80f, radius = 0.98f),
        )
    } else {
        listOf(
            BackdropBlob(scheme.primary.copy(alpha = 0.20f), x = 0.08f, y = 0.02f, radius = 0.90f),
            BackdropBlob(scheme.primaryContainer.copy(alpha = 0.36f), x = 0.24f, y = 0.20f, radius = 1.05f),
            BackdropBlob(scheme.tertiaryContainer.copy(alpha = 0.30f), x = 0.96f, y = 0.12f, radius = 0.86f),
            BackdropBlob(scheme.secondaryContainer.copy(alpha = 0.26f), x = 0.78f, y = 0.80f, radius = 0.98f),
        )
    }

    return BackdropPalette(
        baseStops = baseStops,
        blobs = blobs,
        grainAlpha = if (dark) 0.055f else 0.045f,
    )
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
 * 底色 + 四个色团 + 一层噪声。
 *
 * 一层 `drawWithCache`：Brush 在尺寸变化时建一次，之后每帧只 submit 六次 drawRect
 * （底色、四团、噪声）。色团用 `drawRect(brush)` 而不是 `drawCircle`：radialGradient
 * 半径外本来就是透明的，一次矩形填充就够，省掉「按半径裁剪」的那步。
 *
 * 噪声在这里而不是在 [MeshBackground] 外面，是为了让它在同一个缓存节点里跟着尺寸走；
 * 平铺的随机图放大 1.18 倍看不出来（它本来就没有「正确尺寸」）。
 */
@Composable
private fun BlobField(palette: BackdropPalette) {
    // 36KB 一张图，只在进程里建一次；同一次组合的多块背景共用（同一实例进 remember）
    val grain = remember { grainTile() }
    val grainBrush = remember(grain) {
        ShaderBrush(ImageShader(grain, TileMode.Repeated, TileMode.Repeated))
    }

    // Spacer 而不是空 Box：这里只需要一个会画东西的节点，不需要再套一层布局
    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val longSide = max(size.width, size.height)
                // 对角渐变：左上 → 右下。垂直于它的等亮度线是斜的，滚动内容不会撞上
                // 一条水平的明暗分界。
                val base = Brush.linearGradient(
                    *palette.baseStops.toTypedArray(),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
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
                    drawRect(base)
                    blobBrushes.forEach { drawRect(it) }
                    // 噪声最后画：Overlay 只抖动亮度，不改色相，也不碰纯黑
                    drawRect(
                        brush = grainBrush,
                        alpha = palette.grainAlpha,
                        blendMode = BlendMode.Overlay,
                    )
                }
            },
    )
}

/**
 * 一张 [GRAIN_TILE_PX]² 的灰度噪点，固定种子 —— 每次启动都是同一张图，
 * 否则「静止时一帧都不重绘」这件事会被一张随机图打破（每个进程都要重建）。
 *
 * 取值 64..192 围绕 128：Overlay 混合模式下 128 = 中性，偏离多少抖多少。
 */
private fun grainTile(): ImageBitmap {
    val random = Random(0x5EED)
    val pixels = IntArray(GRAIN_TILE_PX * GRAIN_TILE_PX) {
        val v = 64 + random.nextInt(129)
        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    return Bitmap.createBitmap(pixels, GRAIN_TILE_PX, GRAIN_TILE_PX, Bitmap.Config.ARGB_8888)
        .asImageBitmap()
}

/** Плитка шума в px. 96 на плотности 3.0 — это ~32dp: повтор не читается как решётка */
private const val GRAIN_TILE_PX = 96
