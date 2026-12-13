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
import me.rerere.rikkahub.ui.components.glass.glassBlurRadiusDp
import me.rerere.rikkahub.ui.components.glass.glassTintAlpha
import me.rerere.rikkahub.ui.components.glass.isLiquidGlassSupported
import me.rerere.rikkahub.ui.components.glass.liquidGlass
import me.rerere.rikkahub.ui.theme.LocalAppearance
import me.rerere.rikkahub.ui.theme.LocalDarkMode

/**
 * 输入框容器的背景效果：模糊 / 玻璃 / 液滴玻璃，未开启时原样返回。
 *
 * - `enableBlurEffect` 是模糊的开关，行为不变；
 * - 外观设置里的 `glassLevel` > 0 时换成 backdrop 的「模糊 + 折射 + 色散」单遍渲染
 *   （API 33+ 且拿到了背景快照才有效果）；
 * - 条件不满足时**不能什么都不做**：旧系统上同样要能看出玻璃开了，所以退回 haze 模糊 +
 *   半透明底色，等级决定模糊半径和透明度；
 * - 开启后容器本身需要保持半透明，底色由效果负责铺。
 */
@Composable
internal fun Modifier.chatInputHaze(
    hazeState: HazeState,
    displaySetting: DisplaySetting,
    containerColor: Color,
    shape: RoundedCornerShape,
    glassBackdrop: LayerBackdrop? = null,
): Modifier {
    val appearance = LocalAppearance.current
    val glassLevel = appearance.glassLevel
    val refraction = isLiquidGlassSupported && glassLevel > 0 && glassBackdrop != null

    if (refraction) {
        return liquidGlass(
            backdrop = glassBackdrop!!,
            shape = shape,
            level = glassLevel,
            containerColor = containerColor,
        )
    }

    val glassFallback = glassLevel > 0
    if (!displaySetting.enableBlurEffect && !glassFallback) return this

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
        return hazeGlass(
            input = HazeInput.Sources(hazeState),
            style = style,
        )
    }

    return hazeBlur(
        input = HazeInput.Sources(hazeState),
        style = HazeBlurStyle.Material3 {
            blurRadius(glassBlurRadiusDp(glassLevel).dp)
        },
    )
}

/**
 * 容器该用的底色。
 *
 * 判断条件和 [chatInputHaze] 保持一致，否则会出现「底色透明了但效果没开」的隐形容器。
 * 液态玻璃自己铺 tint，所以那里必须透明；其余情况用半透明底色，让没有折射的设备也能看出效果。
 */
@Composable
internal fun glassContainerColor(
    displaySetting: DisplaySetting,
    containerColor: Color,
    glassBackdrop: LayerBackdrop? = null,
): Color {
    val glassLevel = LocalAppearance.current.glassLevel
    val refraction = isLiquidGlassSupported && glassLevel > 0 && glassBackdrop != null
    return when {
        refraction -> Color.Transparent
        // haze 的两条分支自己铺底（玻璃样式自带 tint，模糊直接透出取样），保持原来的透明
        displaySetting.enableBlurEffect -> Color.Transparent
        // 只在「玻璃开着、但没有模糊效果」时用半透明底色兜底，等级越高越透
        glassLevel > 0 -> containerColor.copy(alpha = glassTintAlpha(glassLevel))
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
