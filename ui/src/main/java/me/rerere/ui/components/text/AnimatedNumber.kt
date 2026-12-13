package me.rerere.ui.components.text

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

/** 超过这个长度就退化成普通 Text：一个字符一层 AnimatedContent，几十个字符就不划算了 */
private const val MAX_ANIMATED_CHARS = 14

/** 数字滚动一格的时长，乘以 motionScale */
private const val DIGIT_ROLL_MILLIS = 160

/** 等宽数字，滚动时每个字符宽度不跳 */
private const val TABULAR_FEATURES = "tnum"

/**
 * 数字滚动（number-flow 的做法，用 Compose 重写）。
 *
 * 每个数字字符一层 [AnimatedContent]：数值变大时新数字从下往上顶，变小时从上往下落；
 * 小数点、货币符号、单位这些非数字字符固定不动，只当背景。
 *
 * [format] 负责把数值变成要显示的字符串（千分位、缩写 K/M、货币…都行），
 * 组件只根据字符变化做动画。**等宽数字是必须的**，否则每一格宽度变化会盖掉滚动感。
 */
@Composable
fun AnimatedNumber(
    value: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    format: (Long) -> String = { it.toString() },
    motionScale: Float = 1f,
    tabular: Boolean = true,
) {
    // 上一帧的数值只用来判断滚动方向，不进布局
    val previous = remember { mutableStateOf(value) }
    val rising = value >= previous.value
    SideEffect { previous.value = value }
    AnimatedDigitText(
        text = format(value),
        modifier = modifier,
        style = style,
        color = color,
        motionScale = motionScale,
        tabular = tabular,
        rising = rising,
    )
}

/**
 * 直接喂字符串的数字滚动，给已经格式化好的读数用（例如 `$0.0123`、`12.4 tok/s`）。
 *
 * [rising] 不传时按字符串里的数字比较（位数多的更大），保证看起来像计数器而不是字幕机。
 */
@Composable
fun AnimatedDigitText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    motionScale: Float = 1f,
    tabular: Boolean = true,
    rising: Boolean? = null,
) {
    val styled = remember(style, tabular) {
        if (tabular) style.copy(fontFeatureSettings = TABULAR_FEATURES) else style
    }
    // 没给方向时（已格式化好的读数）自己记住上一次的文本，用来判断涨还是跌
    val lastText = remember { mutableStateOf(text) }
    val risingUp = rising ?: isRising(text, lastText.value)
    SideEffect { lastText.value = text }

    if (motionScale <= 0.001f || text.length > MAX_ANIMATED_CHARS || !text.any { it.isDigit() }) {
        Text(
            text = text,
            modifier = modifier,
            style = styled,
            color = color,
            maxLines = 1,
            softWrap = false,
        )
        return
    }

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { index, char ->
            if (char.isDigit()) {
                Digit(
                    char = char,
                    index = index,
                    rising = risingUp,
                    style = styled,
                    color = color,
                    motionScale = motionScale,
                )
            } else {
                Text(
                    text = char.toString(),
                    style = styled,
                    color = color,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun Digit(
    char: Char,
    index: Int,
    rising: Boolean,
    style: TextStyle,
    color: Color,
    motionScale: Float,
) {
    val duration = (DIGIT_ROLL_MILLIS * motionScale).roundToInt().coerceAtLeast(16)
    AnimatedContent(
        targetState = char,
        transitionSpec = {
            val slide = tween<IntOffset>(durationMillis = duration, easing = FastOutSlowInEasing)
            val fade = tween<Float>(durationMillis = duration, easing = FastOutSlowInEasing)
            val enter = slideInVertically(slide) { height -> if (rising) height else -height } + fadeIn(fade)
            val exit = slideOutVertically(slide) { height -> if (rising) -height else height } + fadeOut(fade)
            enter togetherWith exit
        },
        contentAlignment = Alignment.Center,
        label = "animated_digit_$index",
    ) { target ->
        Text(
            text = target.toString(),
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * 判断数值是在涨还是在跌。
 *
 * 只比较数字部分：位数多的更大（`1.2K` → `12K`），位数一样再按字典序。
 * 非数字字符（货币符号、百分号、空格）不参与比较。
 */
private fun isRising(text: String, previousText: String?): Boolean {
    if (previousText == null) return true
    val current = text.filter { it.isDigit() }
    val previous = previousText.filter { it.isDigit() }
    if (previous.isEmpty() || current.isEmpty()) return true
    if (current.length != previous.length) return current.length > previous.length
    return current >= previous
}
