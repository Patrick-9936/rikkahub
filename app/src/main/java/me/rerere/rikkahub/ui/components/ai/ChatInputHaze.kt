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
import me.rerere.rikkahub.ui.components.glass.isLiquidGlassSupported
import me.rerere.rikkahub.ui.components.glass.liquidGlass
import me.rerere.rikkahub.ui.theme.LocalAppearance
import me.rerere.rikkahub.ui.theme.LocalDarkMode

/**
 * 输入框容器的背景效果：模糊 / 玻璃 / 液滴玻璃，未开启时原样返回。
 *
 * - `enableBlurEffect` 仍然是总开关，行为不变；
 * - 外观设置里的 `glassLevel` > 0 时换成 backdrop 的「模糊 + 折射 + 色散」单遍渲染
 *   （API 33+ 才有效果；低版本自动退回 haze）；
 * - 开启后容器本身需要保持透明，[containerColor] 由效果负责铺底和着色。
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
    val refraction = isLiquidGlassSupported && appearance.glassLevel > 0 && glassBackdrop != null
    if (!displaySetting.enableBlurEffect && !refraction) return this

    if (refraction) {
        return liquidGlass(
            backdrop = glassBackdrop!!,
            shape = shape,
            level = appearance.glassLevel,
            containerColor = containerColor,
        )
    }

    return when (displaySetting.backgroundEffectType) {
        BackgroundEffectType.BLUR -> hazeBlur(
            input = HazeInput.Sources(hazeState),
            style = HazeBlurStyle.Material3 {
                blurRadius(12.dp)
            },
        )

        BackgroundEffectType.GLASS -> {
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
            hazeGlass(
                input = HazeInput.Sources(hazeState),
                style = style,
            )
        }
    }
}

/**
 * 容器该用的底色：效果开启时透明，让效果自己铺底。
 *
 * 判断条件和 [chatInputHaze] 保持一致，否则会出现「底色透明了但效果没开」的隐形容器。
 */
@Composable
internal fun glassContainerColor(
    displaySetting: DisplaySetting,
    containerColor: Color,
    glassBackdrop: LayerBackdrop? = null,
): Color {
    val glassLevel = LocalAppearance.current.glassLevel
    val refraction = isLiquidGlassSupported && glassLevel > 0 && glassBackdrop != null
    return if (displaySetting.enableBlurEffect || refraction) Color.Transparent else containerColor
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
