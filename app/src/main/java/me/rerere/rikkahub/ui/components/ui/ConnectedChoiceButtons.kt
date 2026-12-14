package me.rerere.rikkahub.ui.components.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEachIndexed
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassSurfaceFor
import me.rerere.rikkahub.ui.components.glass.rememberGlassPolicy
import me.rerere.rikkahub.ui.modifier.rememberAppearanceHaptics

// 连接式单选按钮组，选中项更宽；选项不多（两到四个）时用来代替下拉框
@Composable
fun <T> ConnectedChoiceButtons(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    // 未选中按钮的底色，要和所在容器的底色拉开
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    minHeight: Dp = 48.dp,
    content: @Composable (option: T, selected: Boolean) -> Unit,
) {
    ConnectedButtons(
        options = options,
        isSelected = { it == selected },
        onClick = { option, isSelected -> if (!isSelected) onSelect(option) },
        role = Role.RadioButton,
        growSelected = true,
        modifier = modifier.selectableGroup(),
        containerColor = containerColor,
        minHeight = minHeight,
        content = content,
    )
}

// 连接式多选按钮组，每个按钮各自开关
@Composable
fun <T> ConnectedMultiChoiceButtons(
    options: List<T>,
    selected: Collection<T>,
    onToggle: (option: T, checked: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    minHeight: Dp = 48.dp,
    content: @Composable (option: T, selected: Boolean) -> Unit,
) {
    ConnectedButtons(
        options = options,
        isSelected = { it in selected },
        onClick = { option, isSelected -> onToggle(option, !isSelected) },
        role = Role.Checkbox,
        // 多选时可能同时选中好几个，都变宽没有意义
        growSelected = false,
        modifier = modifier,
        containerColor = containerColor,
        minHeight = minHeight,
        content = content,
    )
}

@Composable
private fun <T> ConnectedButtons(
    options: List<T>,
    isSelected: (T) -> Boolean,
    onClick: (option: T, isSelected: Boolean) -> Unit,
    role: Role,
    growSelected: Boolean,
    modifier: Modifier,
    containerColor: Color,
    minHeight: Dp,
    content: @Composable (option: T, selected: Boolean) -> Unit,
) {
    // 分段按钮是设置页里改得最频繁的控件，拨一下要有一下
    val haptics = rememberAppearanceHaptics()
    // 属于 CONTROL：SURFACES 及以上才上玻璃，而且只做「底色 + 亮边」——按钮组在设置页
    // 一屏能有十几颗，采样名额留给卡片。形状直接取 M3 解析好的那个，保证玻璃的圆角和按钮本身
    // 完全重合；玻璃关着时这里原样返回，一点不变
    val policy = rememberGlassPolicy()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.fastForEachIndexed { index, option ->
            val selected = isSelected(option)
            val weight by animateFloatAsState(
                targetValue = if (selected && growSelected) 1.3f else 1f,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            )
            val shapes = when (index) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            ToggleButton(
                checked = selected,
                onCheckedChange = {
                    haptics.toggle()
                    onClick(option, selected)
                },
                modifier = Modifier
                    .weight(weight)
                    .heightIn(min = minHeight)
                    .semantics { this.role = role }
                    .glassSurfaceFor(
                        target = GlassTarget.CONTROL,
                        shape = shapes.shape,
                        policy = policy,
                        containerColor = containerColor,
                        edges = false,
                    ),
                shapes = shapes,
                colors = ToggleButtonDefaults.colors(
                    containerColor = policy.containerColorFor(GlassTarget.CONTROL, containerColor),
                ),
                // 6dp，不是 8dp：四个选项并排时左右各让出 2dp 就是 4dp 的正文字宽，
                // 恰好是「Поверхности」放不下、必须缩到 11sp 再变省略号的那一档
                contentPadding = PaddingValues(horizontal = 6.dp),
            ) {
                content(option, selected)
            }
        }
    }
}

// 按钮组里的一行文字，选中时前面带图标
@Composable
fun ConnectedChoiceLabel(
    text: String,
    selected: Boolean,
    icon: ImageVector? = null,
) {
    if (icon != null) {
        AnimatedVisibility(
            visible = selected,
            enter = expandHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(),
            exit = shrinkHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(),
        ) {
            Row {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                )
                Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
            }
        }
    }
    Text(
        text = text,
        // 几个按钮并排时较长的译文放不下，自动缩小字号。
        // `softWrap` 故意留默认的 true：`autoSize` 靠「这一行被省略号截断了吗」判断溢出，
        // 配 `softWrap = false` 时那段判断走的是另一套分支，字号干脆不会缩 —— 结果就是
        // 14sp 的「Повер…」。缩不下去时还有 11sp 的下限和省略号兜底，不会溢出到按钮外面。
        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 14.sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
