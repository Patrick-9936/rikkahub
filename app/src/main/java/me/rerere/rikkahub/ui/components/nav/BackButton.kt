package me.rerere.rikkahub.ui.components.nav

import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.modifier.rememberAppearanceHaptics
import me.rerere.rikkahub.ui.theme.CustomColors

@Composable
fun BackButton(modifier: Modifier = Modifier) {
    val navController = LocalNavController.current
    // 顶栏图标也是「按一下」，走和列表行同一条震动分发
    val haptics = rememberAppearanceHaptics()
    // HugeIcons 的 ImageVector 不带 autoMirror，Compose 不会帮我们翻。RTL(ar) 下把
    // 「返回」箭头横向翻过来，否则箭头指着阅读的起点而不是终点。
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    FilledTonalIconButton(
        onClick = {
            haptics.press()
            navController.popBackStack()
        },
        modifier = modifier,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = CustomColors.listItemColors.containerColor),
    ) {
        Icon(
            imageVector = HugeIcons.ArrowLeft01,
            contentDescription = stringResource(R.string.back),
            modifier = Modifier.scale(scaleX = if (isRtl) -1f else 1f, scaleY = 1f),
        )
    }
}
