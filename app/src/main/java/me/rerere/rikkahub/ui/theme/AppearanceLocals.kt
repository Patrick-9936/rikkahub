package me.rerere.rikkahub.ui.theme

import androidx.compose.runtime.compositionLocalOf
import com.kyant.backdrop.backdrops.LayerBackdrop
import me.rerere.rikkahub.data.datastore.AppearanceSetting
import me.rerere.rikkahub.data.datastore.AvatarShapeOption
import me.rerere.rikkahub.data.datastore.HapticsLevel
import me.rerere.rikkahub.data.datastore.ListItemStyle

/**
 * 外观设置的分发点。
 *
 * 用 [compositionLocalOf] 而不是 static 版本：这些值在设置里随时会改，static 的那个在值变化时
 * 不会让读它的组合失效，改了没反应就是「死设置」。
 */
val LocalAppearance = compositionLocalOf { AppearanceSetting.DEFAULT }

/** 动画倍率，1 = 主题默认，0 = 瞬时。按压/数字滚动/骨架屏都读它。 */
val LocalMotionScale = compositionLocalOf { 1f }

/** 震动反馈强度，按压组件和发送按钮读它。 */
val LocalHapticsLevel = compositionLocalOf { HapticsLevel.OFF }

/** 头像轮廓，[rememberAvatarShape] 读它。 */
val LocalAvatarShapeOption = compositionLocalOf { AvatarShapeOption.CIRCLE }

/** 分组列表样式，CardGroup 读它。 */
val LocalListItemStyle = compositionLocalOf { ListItemStyle.CARDS }

/**
 * 液滴玻璃需要的「背景快照」。
 *
 * ChatPage 把整页背景记进这个 LayerBackdrop，漂浮层（输入框、顶部胶囊）再拿它做折射。
 * 没提供时玻璃层会退回 haze 的纯模糊。
 */
val LocalLiquidGlassBackdrop = compositionLocalOf<LayerBackdrop?> { null }
