package me.rerere.rikkahub.ui.theme

import android.os.Build
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import kotlinx.serialization.Serializable
import me.rerere.rikkahub.ui.hooks.rememberAmoledDarkMode
import me.rerere.rikkahub.ui.hooks.rememberCurrentColorMode
import me.rerere.rikkahub.ui.hooks.rememberUserSettingsState
import me.rerere.rikkahub.utils.getActivity

private val ExtendLightColors = lightExtendColors()
private val ExtendDarkColors = darkExtendColors()
val LocalExtendColors = compositionLocalOf { ExtendLightColors }

val LocalDarkMode = compositionLocalOf { false }

private val AMOLED_DARK_BACKGROUND = Color(0xFF000000)

/** M3 默认 shape 角色，圆角倍率永远乘在它上面（嵌套主题不会缩两次） */
private val MaterialBaseShapes = Shapes()

@Serializable
enum class ColorMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Composable
fun RikkahubTheme(
    colorMode: ColorMode = rememberCurrentColorMode(),
    content: @Composable () -> Unit
) {
    val settings by rememberUserSettingsState()
    val appearance = settings.appearance

    val darkTheme = when (colorMode) {
        ColorMode.SYSTEM -> isSystemInDarkTheme()
        ColorMode.LIGHT -> false
        ColorMode.DARK -> true
    }
    val amoledDarkMode by rememberAmoledDarkMode()

    val colorScheme = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            // В этой версии Material3 у динамической схемы нет contrastLevel,
            // поэтому тот же withContrast применяем поверх результата.
            if (darkTheme) {
                dynamicDarkColorScheme(context).withContrast(appearance.contrastLevel)
            } else {
                dynamicLightColorScheme(context).withContrast(appearance.contrastLevel)
            }
        }

        else -> {
            val theme = findThemeById(settings.themeId, settings.customThemes)
                ?: findPresetTheme(settings.themeId)
            // 预设主题没有 contrast 参数，靠把描边往正文色上靠来抬对比
            theme.getColorScheme(dark = darkTheme).withContrast(appearance.contrastLevel)
        }
    }
    val colorSchemeConverted = remember(darkTheme, amoledDarkMode, colorScheme) {
        if (darkTheme && amoledDarkMode) {
            colorScheme.copy(
                background = AMOLED_DARK_BACKGROUND,
                surface = AMOLED_DARK_BACKGROUND,
            )
        } else {
            colorScheme
        }
    }
    val extendColors = if (darkTheme) ExtendDarkColors else ExtendLightColors

    // 界面字体 / 等宽数字：两项都关时原样返回已有的 Typography
    val typography = remember(appearance.interfaceFont, appearance.tabularNumbers) {
        Typography.withAppearance(
            fontFamily = interfaceFontFamily(appearance.interfaceFont),
            tabularNumbers = appearance.tabularNumbers,
        )
    }
    // 圆角倍率：只改 M3 的 Shape 角色，各处写死的 dp 不动。
    // 从 M3 默认 shape 起算而不是当前的 MaterialTheme.shapes：嵌套主题（终端页）会再走一遍
    // 这段，拿当前值当底会把倍率乘两次。
    val baseShapes = MaterialBaseShapes
    val density = LocalDensity.current
    val shapes = remember(baseShapes, appearance.cornerScale, density) {
        if (appearance.cornerScale == 1f) baseShapes else baseShapes.scaled(appearance.cornerScale, density)
    }
    // 动画速度：1.0 时返回原样的 expressive 方案
    val motionScheme = remember(appearance.motionScale) {
        scaledMotionScheme(MotionScheme.expressive(), appearance.motionScale)
    }
    // 密度：整个 UI 等比缩放（sp 也在内，紧凑 = 更小的行高）。
    // 乘的是系统密度而不是当前 LocalDensity：终端页会嵌套一层主题，乘当前值会缩两次。
    val appContext = LocalContext.current
    val systemDensity = remember(appContext) { appContext.resources.displayMetrics.density }
    val scaledDensity = remember(density, systemDensity, appearance.uiDensity) {
        if (appearance.uiDensity.scale == 1f) {
            density
        } else {
            Density(systemDensity * appearance.uiDensity.scale, density.fontScale)
        }
    }

    // 更新状态栏图标颜色
    val view = LocalView.current
    val activity = view.context.getActivity()
    // 浮窗可能使用 Application Context，没有可更新系统栏的 Activity。
    if (!view.isInEditMode && activity != null) {
        DisposableEffect(view, activity, darkTheme) {
            val window = activity.window
            val controller = WindowCompat.getInsetsController(window, view)
            val previousLightStatusBars = controller.isAppearanceLightStatusBars
            val previousLightNavigationBars = controller.isAppearanceLightNavigationBars
            controller.apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
            onDispose {
                // 嵌套主题（如终端的深色主题）退出时恢复原有系统栏图标颜色。
                controller.isAppearanceLightStatusBars = previousLightStatusBars
                controller.isAppearanceLightNavigationBars = previousLightNavigationBars
            }
        }
    }

    CompositionLocalProvider(
        LocalDarkMode provides darkTheme,
        LocalExtendColors provides extendColors,
        LocalOverscrollFactory provides null,
        LocalAppearance provides appearance,
        LocalMotionScale provides appearance.motionScale,
        LocalHapticsLevel provides appearance.hapticsLevel,
        LocalAvatarShapeOption provides appearance.avatarShape,
        LocalListItemStyle provides appearance.listStyle,
        LocalDensity provides scaledDensity,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorSchemeConverted,
            typography = typography,
            shapes = shapes,
            content = content,
            motionScheme = motionScheme,
        )
    }
}

/** 预设主题的对比度：描边往正文色靠，说明文字也提一档，避免整屏发灰 */
private fun ColorScheme.withContrast(level: Float): ColorScheme =
    if (level <= 0f) {
        this
    } else {
        val t = level.coerceIn(0f, 1f)
        copy(
            outline = lerp(outline, onSurface, t * 0.5f),
            outlineVariant = lerp(outlineVariant, onSurface, t * 0.5f),
            // 只动描边的话 0..100% 之间几乎看不出变化，次级正文一起收
            onSurfaceVariant = lerp(onSurfaceVariant, onSurface, t * 0.35f),
        )
    }

/** 把 M3 的圆角角色按 [scale] 放大/收紧，仍返回 M3 自己的 Shape 类型 */
private fun Shapes.scaled(scale: Float, density: Density): Shapes {
    val probe = Size(1000f, 1000f)

    fun CornerBasedShape.scaledShape(): CornerBasedShape {
        if (scale == 1f) return this

        fun CornerSize.scaledDp(): Dp = with(density) { (toPx(probe, density) * scale).toDp() }

        return when (this) {
            is RoundedCornerShape -> RoundedCornerShape(
                topStart = topStart.scaledDp(),
                topEnd = topEnd.scaledDp(),
                bottomEnd = bottomEnd.scaledDp(),
                bottomStart = bottomStart.scaledDp(),
            )

            is CutCornerShape -> CutCornerShape(
                topStart = topStart.scaledDp(),
                topEnd = topEnd.scaledDp(),
                bottomEnd = bottomEnd.scaledDp(),
                bottomStart = bottomStart.scaledDp(),
            )

            else -> this
        }
    }

    return Shapes(
        extraSmall = extraSmall.scaledShape(),
        small = small.scaledShape(),
        medium = medium.scaledShape(),
        large = large.scaledShape(),
        extraLarge = extraLarge.scaledShape(),
    )
}

val MaterialTheme.extendColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtendColors.current
