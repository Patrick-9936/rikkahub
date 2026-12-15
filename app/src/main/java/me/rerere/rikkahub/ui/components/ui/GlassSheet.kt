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
 * 弹窗底色的密度。
 *
 * 0.97 —— 和菜单同一档（`MENU_BACKDROP_ALPHA`）：这是「下面的条目不透出来」的最低值，
 * 剩下的 3% 只是不让面板看着像一张贴纸。弹窗跑在自己的 window 里，没有模糊也没有折射，
 * 读得清字只能靠这层实色。
 */
private const val SHEET_BACKDROP_ALPHA: Float = 0.97f

/**
 * 玻璃色层在弹窗上的份额。0 = 不画。
 *
 * 密度已经由 [SHEET_BACKDROP_ALPHA] 的底色承担，再来一层同色只会把它压暗；
 * 边、反光、内阴影与 tint 无关，所以「玻璃感」仍然留在轮廓上。
 */
private const val SHEET_GLASS_TINT_SHARE: Float = 0f

/**
 * [ModalBottomSheet] 的玻璃版本，参数逐个对齐，调用点只换一个名字。
 *
 * 关键在于 `containerColor`：M3 的弹窗自己铺一层不透明底，玻璃画在它下面等于没画。
 * 玻璃开着时底色由这一层自己交代，但**不是透明**：弹窗在自己的 window 里，底下就是消息
 * 正文，「诚实的半透明」读起来不是玻璃，是坏掉的界面（条目之间透字）。所以密度定在 0.97
 * （和菜单同一档，见 `MENU_BACKDROP_ALPHA`），玻璃只剩边、反光和内阴影；
 * 关着时**原样返回**调用方给的 `containerColor`，所以 `glassLevel = 0` 和改动前完全一致。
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
    // 用调用方给的底色去推内容色：玻璃改的是不透明度，色相仍然是调用方那一档，
    // M3 内部再推就会退化成 LocalContentColor，标题会跟着外层页面走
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
    val target = GlassTarget.PANEL
    val glassOn = policy.isActiveFor(target)

    // 弹窗的底色。玻璃开着时也不能把「密实」交给玻璃层：`PANEL` 的 tint 被锁在 0.35，
    // 而在独立 window 里没有可采样的背景，0.35 下面就是消息正文——条目之间会透字。
    // 所以底层自己铺 0.97（和菜单同一档），玻璃的 tint 设为 0：密度已经在这层，
    // 玻璃只画边、反光和内阴影。`glassLevel = 0` 时这里原样返回调用方的颜色。
    val panelBackdrop = if (glassOn) {
        containerColor.copy(alpha = SHEET_BACKDROP_ALPHA)
    } else {
        containerColor
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier.glassSurfaceFor(
            target = target,
            shape = shape,
            policy = policy,
            backdrop = null,
            containerColor = panelBackdrop,
            tintAlphaScale = SHEET_GLASS_TINT_SHARE,
        ),
        sheetState = sheetState,
        sheetGesturesEnabled = sheetGesturesEnabled,
        shape = shape,
        containerColor = if (glassOn) panelBackdrop else policy.containerColorFor(target, containerColor),
        contentColor = contentColor,
        // 玻璃自带内外阴影；tonal elevation 会在上面再糊一层实色
        tonalElevation = if (glassOn) 0.dp else tonalElevation,
        dragHandle = dragHandle,
        properties = properties,
        content = content,
    )
}
