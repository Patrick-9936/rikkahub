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

/**
 * [ModalBottomSheet] 的玻璃版本，参数逐个对齐，调用点只换一个名字。
 *
 * 关键在于 `containerColor`：M3 的弹窗自己铺一层不透明底，玻璃画在它下面等于没画。
 * 玻璃开着时这里把底色交成透明，由 [glassSurfaceFor] 的玻璃层铺底；关着时**原样返回**
 * 调用方给的 `containerColor`，所以 `glassLevel = 0` 和改动前完全一致。
 *
 * 诚实的限制：`ModalBottomSheet` 在独立 window 里（见 M3 的 `ModalBottomSheetDialog`），
 * `LayerBackdrop` 记的是页面那棵树的图层，跨 window 采不到像素。所以这里走
 * [me.rerere.rikkahub.ui.components.glass.GlassPaint.TINT]：底色 + specular + 亮边 + 内阴影，
 * **没有折射和色散**。透出来的是被遮罩压暗的页面，观感是一块毛玻璃，而不是「什么都没有」。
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
    content: @Composable ColumnScope.() -> Unit,
) {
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
