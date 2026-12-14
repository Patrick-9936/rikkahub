package me.rerere.rikkahub.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import com.kyant.backdrop.backdrops.LayerBackdrop
import me.rerere.rikkahub.data.datastore.AppearanceSetting
import me.rerere.rikkahub.data.datastore.AvatarShapeOption
import me.rerere.rikkahub.data.datastore.HapticsLevel
import me.rerere.rikkahub.data.datastore.ListItemStyle
import me.rerere.rikkahub.ui.modifier.HapticsDevice

/**
 * 外观设置的分发点。
 *
 * 用 [compositionLocalOf] 而不是 static 版本：这些值在设置里随时会改，static 的那个在值变化时
 * 不会让读它的组合失效，改了没反应就是「死设置」。
 */
val LocalAppearance = compositionLocalOf { AppearanceSetting.DEFAULT }

/** 动画倍率，1 = 主题默认，0 = 瞬时。按压/数字滚动/骨架屏都读它。 */
val LocalMotionScale = compositionLocalOf { 1f }

/**
 * 震动反馈强度，按压组件和发送按钮读它。
 *
 * 这是从 [LocalAppearance] 派生的便捷读取点；分发层（`rememberAppearanceHaptics`）
 * 直接读 `LocalAppearance.current.hapticsLevel` —— 唯一真相源。
 * 默认 OFF：没有提供者的子树直接沉默，而这一点会在诊断六行里显示成
 * 「уровень: OFF」，不会被误读成马达坏了。
 */
val LocalHapticsLevel = compositionLocalOf { HapticsLevel.OFF }

/**
 * 直连硬件的震动器，整个 App 一份。
 *
 * 用 static 版本：这个对象一次解析、永不变化，读到它的组合不需要因为它的「更新」失效
 * （它也不会更新）。解析本身有成本（`VibratorManager` / 系统服务），所以由主题在根部
 * 提供，页面和控件只读 [LocalHapticsDevice]。
 *
 * 值为 `null` 是「没有提供者」，不是「没有马达」：读者走
 * `rememberLocalHapticsDevice()`，它在没有提供者时自己从 `LocalContext` 解析，
 * и «нет провайдера» не превращается в молчаливую вибрацию.
 */
val LocalHapticsDevice = staticCompositionLocalOf<HapticsDevice?> { null }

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
