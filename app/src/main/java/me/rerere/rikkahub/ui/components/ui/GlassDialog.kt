package me.rerere.rikkahub.ui.components.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassSurfaceFor
import me.rerere.rikkahub.ui.components.glass.rememberPanelPolicy
import me.rerere.rikkahub.ui.design.LocalOverlayHost
import me.rerere.rikkahub.ui.design.OverlayDialog

/**
 * 对话框底色的密度 —— 和菜单、弹窗同一档（`MENU_BACKDROP_ALPHA`）。
 *
 * 独立 window 里没有可采样的背景，0.35 的 tint 下面是页面正文，正文行间会透字。
 * 0.97 是「读得清」的下限，剩下 3% 只是不让它像贴纸。
 */
private const val DIALOG_BACKDROP_ALPHA: Float = 0.97f

/**
 * 玻璃色层在对话框上的份额。0 = 不画。
 *
 * 密度已经在底色里，第二层同色只会把它压暗；边、反光和内阴影不依赖 tint。
 */
private const val DIALOG_GLASS_TINT_SHARE: Float = 0f

/**
 * 玻璃对话框。
 *
 * 不用 [androidx.compose.material3.AlertDialog] / `BasicAlertDialog`：它们把内容包在自己的
 * `Surface` 里，底色写死成不透明的 `containerColor`，外面拿不到。玻璃画在那层实色下面，
 * 屏幕上就只剩一个「普通弹窗」——这正是「面板半透明了但看着不像玻璃」的根本原因。
 *
 * 这里自己起一层容器，把底色交给 [rememberPanelPolicy] 判断：
 * 玻璃开着时**不能是透明**——对话框底下就是页面正文，条目之间会透字；密度定在 0.97
 * （和菜单同一档，见 `MENU_BACKDROP_ALPHA`），玻璃只剩边、反光和内阴影。
 * 关着时原样是 `surfaceContainerHigh`。
 *
 * ── 两条路 ──
 *
 * 组合根接了 [me.rerere.rikkahub.ui.design.OverlayHost] 时，对话框画在**页面自己的 window** 里
 * （[OverlayDialog]）：`LayerBackdrop` 采得到页面，`PANEL` 走 `BACKDROP`，有折射和色散。
 *
 * 没接时仍然是 `Dialog` —— 独立 window，采不到页面的像素，玻璃只能走 `TINT`：
 * 边、反光和内阴影都在，底色是 0.97 的实色（不是透明，理由见上）。
 * `glassLevel = 0` 时这条路和改动前逐像素一致。
 *
 * 对话框不需要 `SheetState`，所以这里**不需要**调用点做任何配合：没有「先 hide 再关」的
 * 时序问题，接上宿主就自动是玻璃。这也是它和 [GlassModalBottomSheet] 的区别。
 */
@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
    contentPadding: Dp = 24.dp,
) {
    val host = LocalOverlayHost.current
    if (host != null) {
        OverlayDialog(
            host = host,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentPadding = contentPadding,
        ) {
            GlassDialogBody(
                title = title,
                text = text,
                dismissButton = dismissButton,
                confirmButton = confirmButton,
            )
        }
        return
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(),
    ) {
        val policy = rememberPanelPolicy()
        val shape = MaterialTheme.shapes.extraLarge
        val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        val glassOn = policy.isActiveFor(GlassTarget.PANEL)
        // 0.97 的实色和弹窗同一档：玻璃开着时也不能把透明度交给这层，否则页面正文
        // 从正文行间透出来。tint 关掉——密度已经在这层，玻璃只画边和反光
        val panelBackdrop = if (glassOn) {
            containerColor.copy(alpha = DIALOG_BACKDROP_ALPHA)
        } else {
            containerColor
        }

        Surface(
            modifier = modifier
                .widthIn(min = 280.dp, max = 560.dp)
                .glassSurfaceFor(
                    target = GlassTarget.PANEL,
                    shape = shape,
                    policy = policy,
                    backdrop = null,
                    containerColor = panelBackdrop,
                    tintAlphaScale = DIALOG_GLASS_TINT_SHARE,
                ),
            shape = shape,
            color = if (glassOn) panelBackdrop else policy.containerColorFor(GlassTarget.PANEL, containerColor),
            // 玻璃自己带内外阴影，再叠一层 tonal elevation 会把亮边压平
            tonalElevation = if (glassOn) 0.dp else 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .padding(contentPadding)
                    // 正文可能比窗口高：让它自己滚，而不是被 Surface 裁掉。
                    // 没有 `weight` 的子节点在这里是安全的（[GlassDialogBody] 全是 wrap 内容）
                    .verticalScroll(rememberScrollState()),
            ) {
                GlassDialogBody(
                    title = title,
                    text = text,
                    dismissButton = dismissButton,
                    confirmButton = confirmButton,
                )
            }
        }
    }
}

/**
 * 标题 / 正文 / 按钮那一坨：两条路共用的唯一一份。
 *
 * 单独抽出来是为了让「独立 window」和「同 window」两条路的排版不可能跑偏 ——
 * 复制一份的结果是其中一份迟早会被改。
 */
@Composable
private fun GlassDialogBody(
    title: (@Composable () -> Unit)?,
    text: (@Composable () -> Unit)?,
    dismissButton: (@Composable () -> Unit)?,
    confirmButton: @Composable () -> Unit,
) {
    if (title != null) {
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onSurface
        ) {
            ProvideTextStyle(MaterialTheme.typography.headlineSmall) {
                Box(modifier = Modifier.padding(bottom = 16.dp)) { title() }
            }
        }
    }
    if (text != null) {
        ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                text()
            }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dismissButton?.invoke()
        confirmButton()
    }
}

/**
 * [me.rerere.ui.components.RikkaConfirmDialog] 的玻璃版本，参数逐字对齐，可以直接换。
 *
 * 放在 app 模块而不是 `ui` 模块：那个模块不依赖 backdrop，也不该为了一个对话框把它拽进来。
 */
@Composable
fun GlassConfirmDialog(
    show: Boolean,
    title: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    text: @Composable () -> Unit,
) {
    if (!show) return

    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = text,
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(dismissText)
            }
        },
    )
}
