package me.rerere.rikkahub.ui.components.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassSurfaceFor
import me.rerere.rikkahub.ui.components.glass.rememberPanelPolicy
import me.rerere.rikkahub.ui.design.LocalOverlayHost
import me.rerere.rikkahub.ui.design.OverlayBottomSheet

/**
 * [ModalBottomSheet] 的玻璃版本，参数逐个对齐，调用点只换一个名字。
 *
 * 关键在于 `containerColor`：M3 的弹窗自己铺一层不透明底，玻璃画在它下面等于没画。
 * 玻璃开着时这里把底色交成透明，由 [glassSurfaceFor] 的玻璃层铺底；关着时**原样返回**
 * 调用方给的 `containerColor`，所以 `glassLevel = 0` 和改动前完全一致。
 *
 * ── 两条路 ──
 *
 * 1. **默认（`useOverlayHost = false`）**：`ModalBottomSheet`。行为、动画、`sheetState`
 *    全是 M3 自己的，和改动之前一模一样。代价是它在**独立 window** 里，
 *    `LayerBackdrop` 记的是页面那棵树，跨 window 采不到像素 —— 所以玻璃走
 *    [me.rerere.rikkahub.ui.components.glass.GlassPaint.TINT]：底色 + specular + 亮边 +
 *    内阴影，**没有折射和色散**。透出来的是被遮罩压暗的页面，观感是一块毛玻璃。
 *
 * 2. **`useOverlayHost = true` 且组合根接了 [me.rerere.rikkahub.ui.design.OverlayHost]**：
 *    面板画在页面自己的 window 里（见 [OverlayBottomSheet]），拿到的是页面的真快照，
 *    于是 `PANEL` 走 `BACKDROP`：模糊 + 折射 + 色散，玻璃第一次真的在“折射底下那层页面”。
 *
 * 为什么开关默认关：这条路**不读 `sheetState`**。`SheetState` 的锚点由 `ModalBottomSheet`
 * 内部更新（`updateAnchors` 是 internal），没有它就没有锚点，而现有 9 个调用点会先
 * `sheetState.hide()` 再关布尔量。搬到这里之后 `hide()` 既没有锚点可动、也拿不到
 * 退场动画的时机。要让某处真正吃到折射，那个调用点必须改成：
 *
 * ```
 * // 之前
 * fun dismiss() = scope.launch { sheetState.hide(); state.close() }
 * // 之后（浮层会自己演完下滑再回调）
 * fun dismiss() = state.close()
 * ```
 *
 * 换句话说：这里默认不动，是因为改这一处会让另外 9 处悄悄退化，而不是因为这条路没写完。
 */
@Composable
fun GlassModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden),
    sheetGesturesEnabled: Boolean = true,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    // 用调用方给的底色去推内容色：玻璃把底色换成透明之后，M3 内部再推就会退化成
    // LocalContentColor，标题会跟着外层页面走
    contentColor: Color = contentColorFor(containerColor),
    tonalElevation: Dp = 0.dp,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    useOverlayHost: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val host = LocalOverlayHost.current
    if (useOverlayHost && host != null) {
        OverlayBottomSheet(
            host = host,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            shape = shape,
            containerColor = containerColor,
            contentColor = contentColor,
            tonalElevation = tonalElevation,
            dragHandle = dragHandle,
            sheetGesturesEnabled = sheetGesturesEnabled,
            content = content,
        )
        return
    }

    val policy = rememberPanelPolicy()
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier.glassSurfaceFor(
            target = GlassTarget.PANEL,
            shape = shape,
            policy = policy,
            backdrop = null,
            containerColor = containerColor,
        ),
        sheetState = sheetState,
        sheetGesturesEnabled = sheetGesturesEnabled,
        shape = shape,
        containerColor = policy.containerColorFor(GlassTarget.PANEL, containerColor),
        contentColor = contentColor,
        // 玻璃自带内外阴影；tonal elevation 会在上面再糊一层实色
        tonalElevation = if (policy.isActiveFor(GlassTarget.PANEL)) 0.dp else tonalElevation,
        dragHandle = dragHandle,
        properties = properties,
        content = content,
    )
}
