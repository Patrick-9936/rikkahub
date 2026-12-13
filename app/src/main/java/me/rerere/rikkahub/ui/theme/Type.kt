package me.rerere.rikkahub.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.InterfaceFont

val base = Typography()
val Typography = Typography()

// Set of Material typography styles to start with
//val Typography = Typography(
//    displayLargeEmphasized = base.displayLargeEmphasized.copy(
//        fontFamily = GoogleSansFlex.Display.Emphasized.Large,
//        fontWeight = FontWeight.Bold
//    ),
//    displayMediumEmphasized = base.displayMediumEmphasized.copy(
//        fontFamily = GoogleSansFlex.Display.Emphasized.Medium,
//        fontWeight = FontWeight.Bold
//    ),
//    displaySmallEmphasized = base.displaySmallEmphasized.copy(
//        fontFamily = GoogleSansFlex.Display.Emphasized.Large,
//        fontWeight = FontWeight.Bold
//    ),
//    headlineLargeEmphasized = base.headlineLargeEmphasized.copy(
//        fontFamily = GoogleSansFlex.Headline.Emphasized.Large,
//        fontWeight = FontWeight.Bold
//    ),
//    headlineMediumEmphasized = base.headlineMediumEmphasized.copy(
//        fontFamily = GoogleSansFlex.Headline.Emphasized.Medium,
//        fontWeight = FontWeight.Bold
//    ),
//    headlineSmallEmphasized = base.headlineSmallEmphasized.copy(
//        fontFamily = GoogleSansFlex.Headline.Emphasized.Large,
//        fontWeight = FontWeight.Bold
//    ),
//    titleLargeEmphasized = base.titleLargeEmphasized.copy(
//        fontFamily = GoogleSansFlex.Title.Emphasized.Large,
//        fontWeight = FontWeight.Bold
//    ),
//    titleMediumEmphasized = base.titleMediumEmphasized.copy(
//        fontFamily = GoogleSansFlex.Title.Emphasized.Medium,
//        fontWeight = FontWeight.Bold
//    ),
//    titleSmallEmphasized = base.titleSmallEmphasized.copy(
//        fontFamily = GoogleSansFlex.Title.Emphasized.Small,
//        fontWeight = FontWeight.Bold
//    ),
//    bodyLargeEmphasized = base.bodyLargeEmphasized.copy(
//        fontFamily = GoogleSansFlex.Body.Emphasized.Large,
//        fontWeight = FontWeight.Bold
//    ),
//    bodyMediumEmphasized = base.bodyMediumEmphasized.copy(
//        fontFamily = GoogleSansFlex.Body.Emphasized.Medium,
//        fontWeight = FontWeight.Bold
//    ),
//    bodySmallEmphasized = base.bodySmallEmphasized.copy(
//        fontFamily = GoogleSansFlex.Body.Emphasized.Small,
//        fontWeight = FontWeight.Bold
//    ),
//    labelLargeEmphasized = base.labelLargeEmphasized.copy(
//        fontFamily = GoogleSansFlex.Label.Emphasized.Large,
//        fontWeight = FontWeight.Bold
//    ),
//    labelMediumEmphasized = base.labelMediumEmphasized.copy(
//        fontFamily = GoogleSansFlex.Label.Emphasized.Medium,
//        fontWeight = FontWeight.Bold
//    ),
//    labelSmallEmphasized = base.labelSmallEmphasized.copy(
//        fontFamily = GoogleSansFlex.Label.Emphasized.Small,
//        fontWeight = FontWeight.Bold
//    ),
//)

/**
 * 变体字体按字重各建一份 [Font]。
 *
 * Compose 对可变字体不会自动把 [FontWeight] 写进 wght 轴，所以每个常用字重单独声明一次
 * （和 [GoogleSansFlex] 的做法一致），粗体才不会渲染成常规体。
 */
@OptIn(ExperimentalTextApi::class)
private fun variableFontFamily(resId: Int): FontFamily = FontFamily(
    Font(
        resId = resId,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(FontWeight.Normal.weight)),
    ),
    Font(
        resId = resId,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(FontWeight.Medium.weight)),
    ),
    Font(
        resId = resId,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(FontWeight.SemiBold.weight)),
    ),
    Font(
        resId = resId,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(FontWeight.Bold.weight)),
    ),
)

/**
 * 界面字体对应的 [FontFamily]，null 表示沿用系统字体（改动前的行为）。
 *
 * 三个自带字体都带完整西里尔，Onest / Golos Text 是 OFL，Google Sans Flex 已在 APK 里。
 */
fun interfaceFontFamily(font: InterfaceFont): FontFamily? = when (font) {
    InterfaceFont.SYSTEM -> null
    InterfaceFont.GOOGLE_SANS -> variableFontFamily(R.font.google_sans_flex)
    InterfaceFont.ONEST -> variableFontFamily(R.font.onest_variable)
    InterfaceFont.GOLOS -> variableFontFamily(R.font.golos_text_variable)
}

/**
 * 把界面字体和等宽数字写进整套 [Typography]。
 *
 * 两项都是默认关闭，所以默认调用会原样返回 [Typography]——和改动前逐字节一致。
 */
fun Typography.withAppearance(
    fontFamily: FontFamily?,
    tabularNumbers: Boolean,
): Typography {
    if (fontFamily == null && !tabularNumbers) return this
    val features = if (tabularNumbers) "tnum" else null

    fun TextStyle.styled(): TextStyle {
        var styled = this
        if (fontFamily != null) styled = styled.copy(fontFamily = fontFamily)
        if (features != null) styled = styled.copy(fontFeatureSettings = features)
        return styled
    }

    return copy(
        displayLarge = displayLarge.styled(),
        displayMedium = displayMedium.styled(),
        displaySmall = displaySmall.styled(),
        headlineLarge = headlineLarge.styled(),
        headlineMedium = headlineMedium.styled(),
        headlineSmall = headlineSmall.styled(),
        titleLarge = titleLarge.styled(),
        titleMedium = titleMedium.styled(),
        titleSmall = titleSmall.styled(),
        bodyLarge = bodyLarge.styled(),
        bodyMedium = bodyMedium.styled(),
        bodySmall = bodySmall.styled(),
        labelLarge = labelLarge.styled(),
        labelMedium = labelMedium.styled(),
        labelSmall = labelSmall.styled(),
        displayLargeEmphasized = displayLargeEmphasized.styled(),
        displayMediumEmphasized = displayMediumEmphasized.styled(),
        displaySmallEmphasized = displaySmallEmphasized.styled(),
        headlineLargeEmphasized = headlineLargeEmphasized.styled(),
        headlineMediumEmphasized = headlineMediumEmphasized.styled(),
        headlineSmallEmphasized = headlineSmallEmphasized.styled(),
        titleLargeEmphasized = titleLargeEmphasized.styled(),
        titleMediumEmphasized = titleMediumEmphasized.styled(),
        titleSmallEmphasized = titleSmallEmphasized.styled(),
        bodyLargeEmphasized = bodyLargeEmphasized.styled(),
        bodyMediumEmphasized = bodyMediumEmphasized.styled(),
        bodySmallEmphasized = bodySmallEmphasized.styled(),
        labelLargeEmphasized = labelLargeEmphasized.styled(),
        labelMediumEmphasized = labelMediumEmphasized.styled(),
        labelSmallEmphasized = labelSmallEmphasized.styled(),
    )
}

@OptIn(ExperimentalTextApi::class)
val JetbrainsMono = FontFamily(
    Font(
        resId = R.font.jetbrains_mono,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(FontWeight.Normal.weight),
        )
    )
)
