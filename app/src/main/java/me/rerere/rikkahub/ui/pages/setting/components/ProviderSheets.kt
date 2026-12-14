package me.rerere.rikkahub.ui.pages.setting.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassSurfaceFor
import me.rerere.rikkahub.ui.components.glass.rememberPanelPolicy
import me.rerere.rikkahub.ui.components.ui.GlassModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.ui.AutoAIIcon
import me.rerere.rikkahub.ui.components.ui.cardGroupItemShape
import me.rerere.rikkahub.ui.pages.onboarding.MascotGlow
import me.rerere.rikkahub.ui.pages.onboarding.MascotState
import me.rerere.rikkahub.ui.pages.onboarding.RikkaMascot
import me.rerere.rikkahub.ui.theme.LocalListItemStyle

/**
 * Подсказка от Рикки: маскот + одна фраза + одно действие.
 *
 * Стоит там, где человек упёрся в «дальше не работает, но непонятно почему» — например
 * провайдер включён, а модель не выбрана. Показывать только когда есть что сказать: когда
 * всё настроено, блок не рисуется вовсе и не мешает списку.
 */
@Composable
internal fun ProviderMascotHint(
    state: MascotState,
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.size(72.dp)) {
                MascotGlow(modifier = Modifier.fillMaxSize())
                RikkaMascot(state = state, modifier = Modifier.fillMaxSize())
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = text, style = MaterialTheme.typography.bodyMedium)
                if (actionLabel != null && onAction != null) {
                    Button(
                        onClick = onAction,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                    ) {
                        Text(actionLabel)
                    }
                }
            }
        }
    }
}

// 新建服务商时先选类型的面板
@Composable
internal fun <T> ProviderTypeSheet(
    title: String,
    types: List<T>,
    typeName: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    GlassModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        ),
        // без флага шит открывается отдельным окном мимо LocalOverlayHost — без scrim
        useOverlayHost = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                types.fastForEachIndexed { index, type ->
                    val name = typeName(type)
                    val rowShape = cardGroupItemShape(index, types.size, LocalListItemStyle.current)
                    val rowColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    val policy = rememberPanelPolicy()
                    Surface(
                        onClick = { onSelect(type) },
                        shape = rowShape,
                        modifier = Modifier.glassSurfaceFor(
                            target = GlassTarget.CARD,
                            shape = rowShape,
                            policy = policy,
                            containerColor = rowColor,
                            // 行之间本来就有 2dp 缝，每行都画一整圈亮边会变成一叠横线
                            edges = false,
                        ),
                        color = policy.containerColorFor(GlassTarget.CARD, rowColor),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AutoAIIcon(
                                name = name,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = name,
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(HugeIcons.ArrowRight01, contentDescription = null)
                        }
                    }
                }
            }
        }
    }
}

// 新建 / 编辑服务商的面板：标题、表单、底部的取消和确认；确认之前改动只留在面板里
@Composable
internal fun <T> ProviderEditSheet(
    title: String,
    initial: T,
    confirmText: String,
    onConfirm: (T) -> Unit,
    onDismiss: () -> Unit,
    content: @Composable (value: T, onValueChange: (T) -> Unit, modifier: Modifier) -> Unit,
) {
    var current by remember(initial) { mutableStateOf(initial) }

    GlassModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        ),
        useOverlayHost = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.8f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            content(current, { current = it }, Modifier.weight(1f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = {
                        onConfirm(current)
                        onDismiss()
                    }
                ) {
                    Text(confirmText)
                }
            }
        }
    }
}
