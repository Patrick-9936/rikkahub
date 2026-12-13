package me.rerere.rikkahub.ui.components.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import me.rerere.rikkahub.data.datastore.ListItemStyle
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassSurfaceFor
import me.rerere.rikkahub.ui.components.glass.rememberGlassPolicy
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.modifier.hapticPress
import me.rerere.rikkahub.ui.modifier.rememberAppearanceHaptics
import me.rerere.rikkahub.ui.theme.scaledCorner
import me.rerere.rikkahub.ui.theme.LocalListItemStyle

private val CardGroupCorner = 20.dp
private const val CARD_GAP_DP = 2f
private const val SEPARATED_GAP_DP = 10f
private val CardGroupInnerCorner = 4.dp

private data class CardGroupItem(
    val onClick: (() -> Unit)?,
    val modifier: Modifier,
    val overlineContent: (@Composable () -> Unit)?,
    val headlineContent: (@Composable () -> Unit)?,
    val supportingContent: (@Composable () -> Unit)?,
    val leadingContent: (@Composable () -> Unit)?,
    val trailingContent: (@Composable () -> Unit)?,
    val colors: ListItemColors?,
    // 不为空时是表单项，标题行下方接这块内容
    val formContent: (@Composable ColumnScope.() -> Unit)? = null,
)

@DslMarker
private annotation class CardGroupDsl

@CardGroupDsl
interface CardGroupScope {
    fun item(
        onClick: (() -> Unit)? = null,
        modifier: Modifier = Modifier,
        overlineContent: (@Composable () -> Unit)? = null,
        supportingContent: (@Composable () -> Unit)? = null,
        leadingContent: (@Composable () -> Unit)? = null,
        trailingContent: (@Composable () -> Unit)? = null,
        colors: ListItemColors? = null,
        headlineContent: @Composable () -> Unit,
    )

    // 表单项：标题行下方带一块自定义内容（输入框、滑块等），不传标题时整项都是自定义内容
    fun formItem(
        modifier: Modifier = Modifier,
        headlineContent: (@Composable () -> Unit)? = null,
        supportingContent: (@Composable () -> Unit)? = null,
        leadingContent: (@Composable () -> Unit)? = null,
        trailingContent: (@Composable () -> Unit)? = null,
        content: @Composable ColumnScope.() -> Unit,
    )
}

private class CardGroupScopeImpl : CardGroupScope {
    val items = mutableListOf<CardGroupItem>()

    override fun item(
        onClick: (() -> Unit)?,
        modifier: Modifier,
        overlineContent: (@Composable () -> Unit)?,
        supportingContent: (@Composable () -> Unit)?,
        leadingContent: (@Composable () -> Unit)?,
        trailingContent: (@Composable () -> Unit)?,
        colors: ListItemColors?,
        headlineContent: @Composable () -> Unit,
    ) {
        items.add(
            CardGroupItem(
                onClick = onClick,
                modifier = modifier,
                overlineContent = overlineContent,
                headlineContent = headlineContent,
                supportingContent = supportingContent,
                leadingContent = leadingContent,
                trailingContent = trailingContent,
                colors = colors,
            )
        )
    }

    override fun formItem(
        modifier: Modifier,
        headlineContent: (@Composable () -> Unit)?,
        supportingContent: (@Composable () -> Unit)?,
        leadingContent: (@Composable () -> Unit)?,
        trailingContent: (@Composable () -> Unit)?,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        items.add(
            CardGroupItem(
                onClick = null,
                modifier = modifier,
                overlineContent = null,
                headlineContent = headlineContent,
                supportingContent = supportingContent,
                leadingContent = leadingContent,
                trailingContent = trailingContent,
                colors = null,
                formContent = content,
            )
        )
    }
}

// 带开关的项，点整行也能切换
fun CardGroupScope.switchItem(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    headlineContent: @Composable () -> Unit,
) = item(
    onClick = if (enabled) {
        { onCheckedChange(!checked) }
    } else null,
    modifier = modifier,
    supportingContent = supportingContent,
    leadingContent = leadingContent,
    trailingContent = {
        AppearanceSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    },
    headlineContent = headlineContent,
)

/** 开关自带的震动：设置页几十个开关，是「开了 FULL 有没有感觉」最直接的证据 */
@Composable
private fun AppearanceSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean,
) {
    val haptics = rememberAppearanceHaptics()
    Switch(
        checked = checked,
        onCheckedChange = { value ->
            haptics.toggle()
            onCheckedChange(value)
        },
        enabled = enabled,
    )
}

// 分组里第 index 项的形状，给不方便走 CardGroup 的列表（比如可拖拽排序的）用。
// style 没有默认值：以前默认 CARDS，七个列表忘了传就永远按卡片画，FLAT 和 CARDS 长得一模一样。
// 现在漏传是编译错误，样式改一处就全跟着变。
@Composable
fun cardGroupItemShape(
    index: Int,
    count: Int,
    style: ListItemStyle,
): Shape {
    // 圆角倍率跟着外观设置走：这一组列表就是设置页本身，用户拖圆角滑块时
    // 盯着看的正是它们，写死 20.dp 会让滑块看起来毫无作用
    val corner = scaledCorner(CardGroupCorner)
    val inner = scaledCorner(CardGroupInnerCorner)
    val geometry = cardGroupItemGeometry(style, index, count, corner.value, inner.value)
    return RoundedCornerShape(
        topStart = geometry.topDp.dp,
        topEnd = geometry.topDp.dp,
        bottomStart = geometry.bottomDp.dp,
        bottomEnd = geometry.bottomDp.dp,
    )
}

/**
 * 一项在组里的几何：上下圆角 + 与下一项之间的空隙，单位是 dp。
 *
 * 纯数据、不读 Compose，单测能直接断言三种样式的差别：
 * - [ListItemStyle.CARDS] 拼成一张卡：首尾圆到外沿、中间只留 4dp 内角、2dp 缝；
 * - [ListItemStyle.FLAT] 一整块平板：全直角、零缝，行与行只靠内容分开；
 * - [ListItemStyle.SEPARATED] 每项独立：四角都圆、10dp 呼吸。
 *
 * 之前 FLAT 和 CARDS 的间距都是 2dp、形状分支也走同一条（非 CARDS 就整块圆角），
 * 所以切到 FLAT 什么都不变——「列表样式」看起来像死设置。
 */
internal data class CardGroupItemGeometry(
    val topDp: Float,
    val bottomDp: Float,
    val gapDp: Float,
)

internal fun cardGroupItemGeometry(
    style: ListItemStyle,
    index: Int,
    count: Int,
    outerCornerDp: Float,
    innerCornerDp: Float,
): CardGroupItemGeometry = when (style) {
    ListItemStyle.CARDS -> CardGroupItemGeometry(
        topDp = if (index == 0) outerCornerDp else innerCornerDp,
        bottomDp = if (index == count - 1) outerCornerDp else innerCornerDp,
        gapDp = CARD_GAP_DP,
    )

    ListItemStyle.FLAT -> CardGroupItemGeometry(topDp = 0f, bottomDp = 0f, gapDp = 0f)
    ListItemStyle.SEPARATED -> CardGroupItemGeometry(
        topDp = outerCornerDp,
        bottomDp = outerCornerDp,
        gapDp = SEPARATED_GAP_DP,
    )
}

/** 相邻两项之间的空隙由 [cardGroupItemGeometry] 给出，这里只负责换算成 Dp */
private fun listItemSpacing(style: ListItemStyle): Dp =
    cardGroupItemGeometry(style, index = 0, count = 0, outerCornerDp = 0f, innerCornerDp = 0f).gapDp.dp

// 列表项开头带圆形底色的图标
@Composable
fun CardGroupIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    val animatedContainerColor by animateColorAsState(
        targetValue = containerColor,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    val animatedContentColor by animateColorAsState(
        targetValue = contentColor,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    Box(
        modifier = modifier
            .size(40.dp)
            .background(animatedContainerColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = animatedContentColor,
        )
    }
}

// 标题行右侧显示当前取值的小标签，比如滑块的数值
@Composable
fun CardGroupValue(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            // 等宽数字，拖动滑块时标签宽度不跳
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
    }
}

@Composable
private fun CardGroupFormItem(
    item: CardGroupItem,
    formContent: @Composable ColumnScope.() -> Unit,
    count: Int,
    index: Int,
    style: ListItemStyle,
) {
    val shape = cardGroupItemShape(index, count, style)
    // 卡片属于 CARD：SURFACES 及以上才有玻璃，默认 BARS 时这段完全不介入
    val policy = rememberGlassPolicy()
    Surface(
        modifier = item.modifier
            .fillMaxWidth()
            .glassSurfaceFor(
                target = GlassTarget.CARD,
                shape = shape,
                policy = policy,
                containerColor = CustomColors.listItemColors.containerColor,
                edges = hasOuterEdges(index, count, style),
            ),
        shape = shape,
        color = policy.containerColorFor(GlassTarget.CARD, CustomColors.listItemColors.containerColor),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (item.headlineContent != null || item.leadingContent != null || item.trailingContent != null) {
                Row(
                    // 和 ListItem 一致：带说明文字时，两侧内容靠上对齐
                    verticalAlignment = if (item.supportingContent != null) Alignment.Top else Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item.leadingContent?.invoke()
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        item.headlineContent?.let { headline ->
                            ProvideTextStyle(MaterialTheme.typography.bodyLarge, headline)
                        }
                        item.supportingContent?.let { supporting ->
                            CompositionLocalProvider(
                                LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant
                            ) {
                                ProvideTextStyle(MaterialTheme.typography.bodyMedium, supporting)
                            }
                        }
                    }
                    item.trailingContent?.invoke()
                }
            }
            formContent()
        }
    }
}

/**
 * 这一行是不是整组的「外沿」：拼成一张卡（CARDS）或者一整块平板（FLAT）时，
 * 只有首尾行画亮边，中间行只铺底色；否则每行四边都带 1dp 亮圈，
 * 零/2dp 的缝会变成一叠横线。SEPARATED 每项独立，四边都要。
 */
private fun hasOuterEdges(index: Int, count: Int, style: ListItemStyle): Boolean = when (style) {
    ListItemStyle.CARDS, ListItemStyle.FLAT -> index == 0 || index == count - 1
    ListItemStyle.SEPARATED -> true
}

@Composable
private fun CardGroupListItem(
    item: CardGroupItem,
    count: Int,
    index: Int,
    style: ListItemStyle,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // 几何统一由 cardGroupItemGeometry 决定：FLAT 是直角整块，CARDS 首尾圆中间方
    val corner = scaledCorner(CardGroupCorner)
    val inner = scaledCorner(CardGroupInnerCorner)
    val geometry = cardGroupItemGeometry(style, index, count, corner.value, inner.value)
    val expandsOnPress = style == ListItemStyle.CARDS
    // 只有拼成一张卡时，按下的那一行才把内角张开成外角；FLAT/SEPARATED 不动
    val topCorner by animateDpAsState(
        targetValue = if (expandsOnPress && isPressed) corner else geometry.topDp.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
    )
    val bottomCorner by animateDpAsState(
        targetValue = if (expandsOnPress && isPressed) corner else geometry.bottomDp.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
    )

    val itemShape = RoundedCornerShape(
        topStart = topCorner,
        topEnd = topCorner,
        bottomStart = bottomCorner,
        bottomEnd = bottomCorner,
    )
    val policy = rememberGlassPolicy()
    val baseColors = item.colors ?: CustomColors.listItemColors

    ListItem(
        headlineContent = item.headlineContent ?: {},
        modifier = item.modifier
            .fillMaxWidth()
            // 玻璃画在 clip 之前：底色 + 亮边要铺满整行，再由 clip 收成圆角
            .glassSurfaceFor(
                target = GlassTarget.CARD,
                shape = itemShape,
                policy = policy,
                containerColor = baseColors.containerColor,
                edges = hasOuterEdges(index, count, style),
            )
            .clip(itemShape)
            .then(
                if (item.onClick != null) {
                    Modifier
                        // 列表行的按压：只震不缩，整行缩放会把相邻两项撕开
                        .hapticPress(interactionSource)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = LocalIndication.current,
                            onClick = item.onClick,
                        )
                } else Modifier
            ),
        overlineContent = item.overlineContent,
        supportingContent = item.supportingContent,
        leadingContent = item.leadingContent,
        trailingContent = item.trailingContent,
        // ListItem 自己会铺一层不透明底色，玻璃开着时必须让出来，否则效果被实色盖死
        colors = if (policy.isActiveFor(GlassTarget.CARD)) {
            baseColors.copy(containerColor = Color.Transparent)
        } else {
            baseColors
        },
    )
}

@Composable
fun CardGroup(
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    content: CardGroupScope.() -> Unit,
) {
    // Cache the scope across recompositions instead of allocating a fresh CardGroupScopeImpl
    // + N CardGroupItem records every time the parent recomposes. On dense pages (the
    // Local Tools toggle list has 30+ rows) the per-tap allocation churn raced the
    // Switch's 150ms thumb-slide for main-thread frames and animations dropped to a
    // visible <10 fps. Reusing the scope and clearing its items in place avoids the
    // churn without changing the public DSL.
    val scope = remember { CardGroupScopeImpl() }
    scope.items.clear()
    scope.content()

    Column(modifier = modifier) {
        if (title != null) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
                ProvideTextStyle(MaterialTheme.typography.titleSmallEmphasized) {
                    Box(modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp)) {
                        title()
                    }
                }
            }
        }
        val count = scope.items.size
        val style = LocalListItemStyle.current
        val spacing = listItemSpacing(style)
        scope.items.fastForEachIndexed { index, item ->
            val formContent = item.formContent
            if (formContent != null) {
                CardGroupFormItem(item = item, formContent = formContent, count = count, index = index, style = style)
            } else {
                CardGroupListItem(item = item, count = count, index = index, style = style)
            }
            if (index != count - 1) {
                Spacer(modifier = Modifier.height(spacing))
            }
        }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun CardGroupPreview() {
    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text("Card Group")
                },
                colors = CustomColors.topBarColors,
            )
        },
        containerColor = CustomColors.topBarColors.containerColor,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            CardGroup(
                modifier = Modifier.padding(horizontal = 16.dp),
                title = { Text("About") },
            ) {
                item(
                    headlineContent = { Text("第一项") },
                )
                item(
                    headlineContent = { Text("第二项") },
                    supportingContent = { Text("支持文本") },
                )
                item(
                    onClick = {},
                    headlineContent = { Text("第三项") },
                    trailingContent = { Text("→") },
                )
            }
        }
    }
}
