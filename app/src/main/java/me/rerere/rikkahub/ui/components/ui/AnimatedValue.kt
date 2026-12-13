package me.rerere.rikkahub.ui.components.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import me.rerere.rikkahub.ui.theme.LocalMotionScale
import me.rerere.ui.components.text.AnimatedDigitText
import me.rerere.ui.components.text.AnimatedNumber

/**
 * 数字滚动的应用层入口：把外观设置里的 `motionScale` 传下去。
 *
 * 组件本身在 `:ui`，只认参数；这里是唯一读设置的地方，别的地方要动画数字都走这两个。
 */
@Composable
fun AnimatedValue(
    value: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    format: (Long) -> String = { it.toString() },
) {
    AnimatedNumber(
        value = value,
        modifier = modifier,
        style = style,
        color = color,
        format = format,
        motionScale = LocalMotionScale.current,
    )
}

/** 已经格式化好的读数（成本、速度、百分比），数字滚动，符号不动 */
@Composable
fun AnimatedValueText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
) {
    AnimatedDigitText(
        text = text,
        modifier = modifier,
        style = style,
        color = color,
        motionScale = LocalMotionScale.current,
    )
}
