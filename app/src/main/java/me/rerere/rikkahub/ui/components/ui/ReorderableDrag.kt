package me.rerere.rikkahub.ui.components.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableListItemScope
import me.rerere.rikkahub.ui.modifier.AppearanceHaptics
import me.rerere.rikkahub.ui.modifier.rememberAppearanceHaptics

private const val DraggingScale = 0.95f

/**
 * 统一的列表拖拽排序手势：长按整个 item 开始拖拽，带触感反馈和拖拽中的缩放效果。
 *
 * 在 `ReorderableItem { isDragging -> }` 内使用，作为 item 的 modifier：
 * ```
 * ReorderableItem(state, key) { isDragging ->
 *     MyItem(modifier = longPressReorder(isDragging))
 * }
 * ```
 */
@Composable
fun ReorderableCollectionItemScope.longPressReorder(
    isDragging: Boolean,
    enabled: Boolean = true,
): Modifier {
    val haptics = rememberAppearanceHaptics()
    return Modifier
        .draggingScale(isDragging)
        .longPressDraggableHandle(
            enabled = enabled,
            onDragStarted = { haptics.dragStarted() },
            onDragStopped = { haptics.dragStopped() },
        )
}

/**
 * [longPressReorder] 的 `ReorderableColumn` / `ReorderableRow` 版本。
 */
@Composable
fun ReorderableListItemScope.longPressReorder(
    isDragging: Boolean,
    enabled: Boolean = true,
): Modifier {
    val haptics = rememberAppearanceHaptics()
    return Modifier
        .draggingScale(isDragging)
        .longPressDraggableHandle(
            enabled = enabled,
            onDragStarted = { haptics.dragStarted() },
            onDragStopped = { haptics.dragStopped() },
        )
}

@Composable
private fun Modifier.draggingScale(isDragging: Boolean): Modifier {
    val scale by animateFloatAsState(
        targetValue = if (isDragging) DraggingScale else 1f,
        // 倍速来自外观设置：0 时 snap()，拖起来没有缩放动画
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "reorder_scale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

// 拖拽起手是「越过阈值」——有后果的动作；松手是一记落地的轻点。
// 两个都走 HapticKind，不再是 API 34 才有的 GestureThresholdActivate / GestureEnd，
// 也不会绕过 shouldVibrate。
private fun AppearanceHaptics.dragStarted() = gesture()

private fun AppearanceHaptics.dragStopped() = press()
