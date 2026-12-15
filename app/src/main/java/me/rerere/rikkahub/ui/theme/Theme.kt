package me.rerere.rikkahub.ui.theme

import android.os.Build
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.serialization.Serializable
import me.rerere.rikkahub.ui.components.glass.GlassLayerBudget
import me.rerere.rikkahub.ui.components.glass.LocalGlassLayerBudget
import me.rerere.rikkahub.ui.components.glass.LocalControlGlassLayerBudget
import me.rerere.rikkahub.ui.components.glass.glassControlSamplingBudget
import me.rerere.rikkahub.ui.components.glass.glassSamplingLayerBudget
import me.rerere.rikkahub.ui.design.DesignTokens
import me.rerere.rikkahub.ui.design.LocalDesign
import me.rerere.rikkahub.ui.hooks.rememberAmoledDarkMode
import me.rerere.rikkahub.ui.hooks.rememberCurrentColorMode
import me.rerere.rikkahub.ui.hooks.rememberUserSettingsState
import me.rerere.rikkahub.ui.modifier.rememberHapticsDevice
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

    // 这里只算主题自己的配色，对比度不在这条分支里加：动态色、预设主题、自定义主题
    // 各自返回一张干净的表，最后统一在 colorSchemeConverted 上收口。
    val baseColorScheme = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            // dynamic*ColorScheme() собирает новую таблицу цветов (десятки Color + пары
            // container/content) на каждый вызов, а baseColorScheme — ключ remember ниже.
            // Без этого кэша любая правка настроек (в том числе каждый тик слайдера) давала
            // новую ColorScheme, обнуляла remember вокруг withContrast и перерисовывала всё дерево.
            remember(context, darkTheme) {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
        }

        else -> {
            val theme = findThemeById(settings.themeId, settings.customThemes)
                ?: findPresetTheme(settings.themeId)
            theme.getColorScheme(dark = darkTheme)
        }
    }
    // 对比度必须是最后一步：AMOLED 的黑底 copy 会覆盖 background/surface，先加对比再加黑底
    // 的话描边虽然还在，但顺序一乱就容易被后来的 copy 吃掉——这里固定成最终表的唯一出口。
    val colorSchemeConverted = remember(
        darkTheme,
        amoledDarkMode,
        baseColorScheme,
        appearance.contrastLevel,
    ) {
        val amoled = if (darkTheme && amoledDarkMode) {
            baseColorScheme.copy(
                background = AMOLED_DARK_BACKGROUND,
                surface = AMOLED_DARK_BACKGROUND,
            )
        } else {
            baseColorScheme
        }
        // 预设主题没有 contrast 参数，靠把描边/次级正文往正文色上靠来抬对比
        amoled.withContrast(appearance.contrastLevel)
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

    // 玻璃采样配额：整个 App 一份，页面可以再套一层自己的（ChatPage 就是）。
    // Ключ — ёмкость, а не enum scope: у BARS/SURFACES/FULL она одинаковая (3), и раньше
    // переключение одной только области действия пересоздавало GlassLayerBudget, из-за чего
    // каждый стеклянный узел заново брал слот (remember(budget) + DisposableEffect dispose/acquire).
    val glassCapacity = glassSamplingLayerBudget(appearance.glassScope)
    val glassLayerBudget = remember(glassCapacity) { GlassLayerBudget(glassCapacity) }

    // Третья квота — контролы (кнопки, чипы, сегменты). Живёт здесь, на корне, а не в страницах:
    // контролы есть везде, включая экраны, которые про бюджет знать не должны. Считается
    // от scope × level чистой функцией — `rememberGlassPolicy()` здесь нельзя, `LocalAppearance`
    // ставится ниже в этом же CompositionLocalProvider.
    val controlCapacity = glassControlSamplingBudget(appearance.glassScope, appearance.glassLevel)
    val controlLayerBudget = remember(controlCapacity) { GlassLayerBudget(controlCapacity) }

    // 视觉语言：一个不可变对象，组件只从这里读「形状/颜色/材料/阴影」。
    // remember(appearance) 不是优化而是正确性：DesignTokens 里有接口字段，每次组合重建一个
    // 不等的新实例会让 LocalDesign 失效，于是任何一次点击都重组整棵读它的树。
    val design = remember(appearance) { DesignTokens.of(appearance) }

    // 震动器：一个 App 一个，`VibratorManager` 只在 API 31+ 存在，解析一次就够。
    // Провайдер обязателен: без него `LocalHapticsDevice` = null, и вибрация молчит
    // молча. Поддеревья страхуются `rememberLocalHapticsDevice()`, но корень даёт
    // один экземпляр на всё приложение — здесь и только здесь.
    val hapticsDevice = rememberHapticsDevice()

    CompositionLocalProvider(
        LocalDarkMode provides darkTheme,
        LocalExtendColors provides extendColors,
        LocalOverscrollFactory provides null,
        LocalAppearance provides appearance,
        LocalDesign provides design,
        LocalMotionScale provides appearance.motionScale,
        LocalHapticsLevel provides appearance.hapticsLevel,
        LocalHapticsDevice provides hapticsDevice,
        LocalAvatarShapeOption provides appearance.avatarShape,
        LocalListItemStyle provides appearance.listStyle,
        LocalGlassLayerBudget provides glassLayerBudget,
        LocalControlGlassLayerBudget provides controlLayerBudget,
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

/** 把 M3 的圆角角色按 [scale] 放大/收紧，仍返回 M3 自己的 Shape 类型 */
private fun Shapes.scaled(scale: Float, density: Density): Shapes {
    val probe = Size(1000f, 1000f)

    fun CornerBasedShape.scaledShape(): CornerBasedShape {
        if (scale == 1f) return this

        // 换算统一走 Corner.kt 的纯函数：同一个公式、同一份范围钳制，主题和常量半径不会算出两个值
        fun CornerSize.scaledDp(): Dp {
            val radius = with(density) { toPx(probe, density).toDp() }
            return scaledCornerValue(radius.value, scale).dp
        }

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

    // 五个角不够：五参数构造函数会把 largeIncreased / extraLargeIncreased / extraExtraLarge
    // 留成默认值（20/32/48dp），而输入框外壳取的正是 largeIncreased——这三个角色不缩放的话，
    // 倍率就只有一半界面认。full / none 走默认值：full 是百分比圆角，乘倍率只会算出离谱的 dp，
    // none 是直角，两者本来就不该跟倍率走。
    return Shapes(
        extraSmall = extraSmall.scaledShape(),
        small = small.scaledShape(),
        medium = medium.scaledShape(),
        large = large.scaledShape(),
        largeIncreased = largeIncreased.scaledShape(),
        extraLarge = extraLarge.scaledShape(),
        extraLargeIncreased = extraLargeIncreased.scaledShape(),
        extraExtraLarge = extraExtraLarge.scaledShape(),
    )
}

val MaterialTheme.extendColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtendColors.current
