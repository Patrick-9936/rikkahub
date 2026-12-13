package me.rerere.rikkahub.ui.components.ai

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.material3.Material3
import dev.chrisbanes.haze.glass.GlassDefaults
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.GlassStyleScope
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.glass.material3.material3
import me.rerere.rikkahub.data.datastore.BackgroundEffectType
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.ui.components.glass.GlassPaint
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassBlurRadiusDp
import me.rerere.rikkahub.ui.components.glass.glassSurface
import me.rerere.rikkahub.ui.components.glass.glassSurfaceOverlay
import me.rerere.rikkahub.ui.components.glass.isLiquidGlassSupported
import me.rerere.rikkahub.ui.components.glass.rememberGlassPolicy
import me.rerere.rikkahub.ui.theme.LocalDarkMode

// 没开玻璃、只开了「模糊」时用的半径，行为和改动前一致
private const val PlainBlurRadiusDp = 12

/**
 * 输入框容器的背景效果：模糊 / 玻璃 / 液滴玻璃，未开启时原样返回。
 *
 * - `enableBlurEffect` 是模糊的开关，行为不变；
 * - 外观里的 `glassScope` 允许这类表面、`glassLevel` > 0、API 33+ 且拿到背景快照时，用 backdrop 的
 *   「模糊 + 折射 + 色散」单遍渲染，外加手绘的描边/亮带/内阴影；
 * - 条件不满足时**不能什么都不做**：旧系统上同样要能看出玻璃开了。那里退回 haze 模糊 +
 *   [glassSurfaceOverlay]（底色 + 亮边 + 顶部亮带 + 色散彩边 + 内阴影），
 *   和 API 33+ 的观感差在「没有折射」，而不是「什么都没有」；
 * - 开启后容器本身保持透明，底色由效果自己铺（见 [glassContainerColor]）。
 */
@Composable
internal fun Modifier.chatInputHaze(
    hazeState: HazeState,
    displaySetting: DisplaySetting,
    containerColor: Color,
    shape: RoundedCornerShape,
    glassBackdrop: LayerBackdrop? = null,
    target: GlassTarget = GlassTarget.BAR,
): Modifier {
    // scope × level 的组合在策略里算：BARS 只有面板吃玻璃，SURFACES/FULL 才开始涂卡片和按钮
    val policy = rememberGlassPolicy()
    val glassLevel = policy.levelFor(target)
    val paint = policy.paintFor(target)

    if (glassLevel > 0 && paint == GlassPaint.BACKDROP && glassBackdrop != null && isLiquidGlassSupported) {
        return glassSurface(
            backdrop = glassBackdrop,
            shape = shape,
            level = glassLevel,
            containerColor = containerColor,
            tintAlpha = policy.tintAlphaFor(target),
            paint = GlassPaint.BACKDROP,
        )
    }

    val glassFallback = glassLevel > 0
    if (!displaySetting.enableBlurEffect && !glassFallback) return this

    var modifier = this
    if (displaySetting.enableBlurEffect && displaySetting.backgroundEffectType == BackgroundEffectType.GLASS) {
        val darkMode = LocalDarkMode.current
        val baseStyle = GlassStyle.material3(
            containerColor = containerColor,
            tint = containerColor.copy(alpha = 0.3f),
        )
        // 2.1.0 起样式按实例比较，记住它，避免每次重组都换一个新样式
        val style = remember(baseStyle, darkMode, shape) {
            baseStyle.then {
                appearanceResponse(dark = darkMode)
                // Keep background text from competing with the input text.
                optics {
                    copy(
                        blurRadius = OpticalSizeValue.Fixed(16.dp),
                        depth = OpticalSizeValue.Fixed(0.5f),
                    )
                }
                shape(shape)
            }
        }
        modifier = modifier.hazeGlass(
            input = HazeInput.Sources(hazeState),
            style = style,
        )
    } else if (displaySetting.enableBlurEffect || glassFallback) {
        modifier = modifier.hazeBlur(
            input = HazeInput.Sources(hazeState),
            style = HazeBlurStyle.Material3 {
                blurRadius(
                    if (glassFallback) glassBlurRadiusDp(glassLevel).dp else PlainBlurRadiusDp.dp
                )
            },
        )
    }

    // 没有折射的时候，「像玻璃」全靠这一层：底色 + 亮边 + 顶部亮带 + 色散 + 内阴影
    return modifier.glassSurfaceOverlay(
        shape = shape,
        level = glassLevel,
        tintColor = containerColor,
        tintAlpha = policy.tintAlphaFor(target),
    )
}

/**
 * 容器该用的底色。
 *
 * 判断条件和 [chatInputHaze] 保持一致，否则会出现「底色透明了但效果没开」的隐形容器。
 * 玻璃开着时底色一律透明：tint 由玻璃层自己铺在模糊结果之上，
 * 交给 Surface 再盖一层会在模糊上面糊一块实色，把效果压没。
 */
@Composable
internal fun glassContainerColor(
    displaySetting: DisplaySetting,
    containerColor: Color,
    glassBackdrop: LayerBackdrop? = null,
    target: GlassTarget = GlassTarget.BAR,
): Color {
    val policy = rememberGlassPolicy()
    return when {
        // 玻璃自己的 tint 在效果层里铺，这里必须透明
        policy.isActiveFor(target) -> Color.Transparent
        // haze 的两条分支自己铺底（玻璃样式自带 tint，模糊直接透出取样），保持原来的透明
        displaySetting.enableBlurEffect -> Color.Transparent
        else -> containerColor
    }
}

// Haze 按系统夜间模式选玻璃的明暗预设，应用内单独设置主题时会选错（深色主题下被提亮发白），
// 所以按应用主题显式写入。深色数值对应库里 internal 的 GlassStyle.regularDark。
private fun GlassStyleScope.appearanceResponse(dark: Boolean) {
    if (dark) {
        specularIntensity(0.38f)
        edgeShadow(Color.Black.copy(alpha = 0.32f))
        ambientResponse(0.08f)
        contrast(0.08f)
        whitePoint(-0.22f)
        chromaMultiplier(1.1f)
    } else {
        specularIntensity(GlassDefaults.specularIntensity)
        edgeShadow(GlassDefaults.edgeShadow)
        ambientResponse(GlassDefaults.ambientResponse)
        contrast(GlassDefaults.contrast)
        whitePoint(GlassDefaults.whitePoint)
        chromaMultiplier(GlassDefaults.chromaMultiplier)
    }
}
