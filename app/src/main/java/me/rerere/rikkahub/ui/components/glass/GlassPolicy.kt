package me.rerere.rikkahub.ui.components.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import me.rerere.rikkahub.data.datastore.GlassScope
import me.rerere.rikkahub.ui.theme.LocalAppearance

/**
 * 一次算好的「在这台设备、这份设置下，每种表面怎么画」。
 *
 * 组件只问它一句 [paintFor] / [containerColorFor]，不自己拼 scope 和 level 的组合：
 * 组合散在各处就会出现「卡片是玻璃、按钮不是」这种半开状态，也就是本次改动的原始 bug。
 */
@Immutable
data class GlassPolicy(
    val scope: GlassScope,
    val level: Int,
    /** 这个层级有没有可采样的背景快照（面板永远是 false，见 [glassTargetPaint]） */
    val backdropAvailable: Boolean = true,
) {
    /** 整体是否开着（关掉或 0 级时所有表面都回到改动前的样子） */
    val isEnabled: Boolean
        get() = level > 0 && glassTargetsInScope(scope).isNotEmpty()

    /** 页面该不该录背景快照。没开或只有卡片时录了也没人采 */
    val recordingSnapshot: Boolean
        get() = glassUsesBackdropSnapshot(scope, level)

    fun levelFor(target: GlassTarget): Int = glassTargetLevel(scope, level, target)

    fun paintFor(target: GlassTarget): GlassPaint =
        glassTargetPaint(scope, level, target, backdropAvailable)

    fun tintAlphaFor(target: GlassTarget): Float = glassTargetTintAlpha(scope, level, target)

    fun isActiveFor(target: GlassTarget): Boolean = paintFor(target) != GlassPaint.NONE

    /**
     * 换掉 `Surface` / `Card` 自己的不透明白底。
     *
     * 这是整件事的关键：M3 的 Surface 用 `color` 铺一层实色，玻璃再画也是画在自己下面，
     * 屏幕上什么都看不见。开着的时候必须把它交给透明，让底色由玻璃层铺。
     */
    fun containerColorFor(target: GlassTarget, fallback: Color): Color =
        if (isActiveFor(target)) Color.Transparent else fallback
}

@Composable
fun rememberGlassPolicy(backdropAvailable: Boolean = true): GlassPolicy {
    val appearance = LocalAppearance.current
    return remember(appearance.glassScope, appearance.glassLevel, backdropAvailable) {
        GlassPolicy(
            scope = appearance.glassScope,
            level = appearance.glassLevel,
            backdropAvailable = backdropAvailable,
        )
    }
}

/**
 * 真实采样层的配额。
 *
 * 策略层已经保证只有 BAR/PANEL 会走采样，但一个屏幕里可能同时有三个弹窗；
 * 多出来的不取消玻璃，只是降到 [GlassPaint.TINT]（不采样，观感几乎不变，成本是一层实色）。
 *
 * 计数不进 snapshot：它只在组合时读一次，写 snapshot 状态会让所有玻璃节点互相重组。
 */
@Stable
class GlassLayerBudget(val capacity: Int) {
    private var used: Int = 0

    fun tryAcquire(): Boolean {
        if (used >= capacity) return false
        used++
        return true
    }

    fun release() {
        if (used > 0) used--
    }
}

val LocalGlassLayerBudget = compositionLocalOf<GlassLayerBudget?> { null }

/** 一次事务里的配额：界面根节点建一个，玻璃层自己去领，不需要把 budget 逐层传下去 */
@Composable
fun rememberGlassLayerBudget(scope: GlassScope): GlassLayerBudget {
    val capacity = glassSamplingLayerBudget(scope)
    return remember(capacity) { GlassLayerBudget(capacity) }
}

/**
 * 在组合里领一个采样名额；没有配额管理器时视为不限（单组件预览、独立页面）。
 *
 * 名额挂在 `remember` 上：每次重组不重复领，节点离开组合时归还。`DisposableEffect`
 * 的 key 里带上 slot 结果，领失败的那次也注册一个空回调，不会出现「借了不还」。
 */
@Composable
internal fun rememberGlassSamplingSlot(): Boolean {
    val budget = LocalGlassLayerBudget.current
    val granted = remember(budget) { budget?.tryAcquire() ?: true }
    DisposableEffect(budget, granted) {
        onDispose {
            if (granted) budget?.release()
        }
    }
    return granted
}
