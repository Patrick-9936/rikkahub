package me.rerere.rikkahub.ui.components.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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

/**
 * 玻璃对话框。
 *
 * 不用 [androidx.compose.material3.AlertDialog] / `BasicAlertDialog`：它们把内容包在自己的
 * `Surface` 里，底色写死成不透明的 `containerColor`，外面拿不到。玻璃画在那层实色下面，
 * 屏幕上就只剩一个「普通弹窗」——这正是「面板半透明了但看着不像玻璃」的根本原因。
 *
 * 这里自己起一层 `Dialog` + `Surface`，把底色交给 [rememberGlassPolicy] 判断：
 * 玻璃开着时是 `Color.Transparent`，底色由玻璃层铺。
 *
 * 诚实的限制：弹窗跑在独立 window 里，拿不到页面的 `LayerBackdrop`，
 * 所以**没有折射和色散**，只有底色 + specular + 亮边 + 内阴影，透出来的是被压暗的页面。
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
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(),
    ) {
        val policy = rememberPanelPolicy()
        val shape = MaterialTheme.shapes.extraLarge
        val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh

        Surface(
            modifier = modifier
                .widthIn(min = 280.dp, max = 560.dp)
                .glassSurfaceFor(
                    target = GlassTarget.PANEL,
                    shape = shape,
                    policy = policy,
                    backdrop = null,
                    containerColor = containerColor,
                ),
            shape = shape,
            color = policy.containerColorFor(GlassTarget.PANEL, containerColor),
            // 玻璃自己带内外阴影，再叠一层 tonal elevation 会把亮边压平
            tonalElevation = if (policy.isActiveFor(GlassTarget.PANEL)) 0.dp else 6.dp,
        ) {
            Column(modifier = Modifier.padding(contentPadding)) {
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
        }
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
