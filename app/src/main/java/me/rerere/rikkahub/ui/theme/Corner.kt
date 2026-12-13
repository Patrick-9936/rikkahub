package me.rerere.rikkahub.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.datastore.CORNER_SCALE_RANGE

/**
 * 圆角倍率的唯一换算入口。
 *
 * [MaterialTheme.shapes] 已经由 [RikkahubTheme] 按 `cornerScale` 缩过，所以走 Shape 角色的
 * 组件（Card / Dialog / Sheet / FAB / TextField 默认形状）自动跟随。剩下的是那些必须写常量
 * 的半径（消息气泡 24dp、分组列表 20dp、附件胶囊 18dp…）：它们拿 [scaledCorner] 换算，
 * 不再各自乘一遍倍率。
 *
 * 常量半径在 `@Composable` 之外无法读到 [LocalAppearance]，所以纯换算放在
 * [scaledCornerValue] 里，composable 只负责取值，单测只测纯函数。
 */
fun scaledCornerValue(radiusDp: Float, scale: Float): Float {
    // 盘上坏掉的值（NaN）按默认倍率处理：宁可没效果，也不要算出 NaN 半径让形状直接消失
    val safeScale = if (scale.isNaN()) 1f else scale.coerceIn(CORNER_SCALE_RANGE.start, CORNER_SCALE_RANGE.endInclusive)
    return radiusDp * safeScale
}

/** 把设计稿上的半径换算成当前外观设置下的半径；倍率 1 时原样返回，零开销。 */
@Composable
@ReadOnlyComposable
fun scaledCorner(radius: Dp): Dp {
    val scale = LocalAppearance.current.cornerScale
    return if (scale == 1f) radius else scaledCornerValue(radius.value, scale).dp
}

/** [scaledCorner] 的 Shape 版本，给 `shape = ...` 用。 */
@Composable
@ReadOnlyComposable
fun scaledCornerShape(radius: Dp): RoundedCornerShape = RoundedCornerShape(scaledCorner(radius))
