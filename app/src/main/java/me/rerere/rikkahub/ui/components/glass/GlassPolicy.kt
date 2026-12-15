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

    /**
     * Нужно ли записывать второй снапшот — **только фон** (`SceneBackdrop.page`).
     *
     * Он обслуживает поверхности, которые лежат В контенте (карточки, кнопки, контролы): из `chrome`
     * они получили бы свой же прошлый кадр, а под ними на самом деле лежит фон страницы.
     * Условие то же, что у [recordingSnapshot], — «есть ли кто-то, кто будет сэмплировать»:
     * без таких поверхностей в scope этот слой был бы чистой потерей полного экрана.
     */
    val recordingPageSnapshot: Boolean
        get() = level > 0 && (
            scope.enablesGlass(GlassTarget.CARD) ||
                scope.enablesGlass(GlassTarget.BUTTON) ||
                scope.enablesGlass(GlassTarget.CONTROL)
            )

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

/**
 * 配额的第二档：**маленькие** сэмплирующие поверхности (карточки, кнопки).
 *
 * Почему отдельная квота, а не та же тройка: библиотека пишет слой в размер узла
 * (`recordLayer(layer, size = node.size + 2*padding)`), то есть проход карточки — это карточка,
 * а не экран. Считать их «слоями как панели» бессмысленно: на экране настроек карточек больше
 * трёх, и жёсткая тройка превратила бы половину в серые плиты — ровно тот баг, который чиним.
 *
 * Восемь — это примерно одна площадь экрана средних карточек: дальше кончится уже не качество,
 * а честный кадровый бюджет, и лишние карточки возвращаются к [GlassPaint.TINT] (как без стекла).
 */
const val MAX_PAGE_GLASS_SAMPLING_LAYERS: Int = 8

val LocalPageGlassLayerBudget = compositionLocalOf<GlassLayerBudget?> { null }

/**
 * Третья квота: **контролы** — кнопки, чипы, сегменты, иконочные кнопки.
 *
 * Отдельная от квоты карточек, потому что цена разная: карточка — это запись размером в карточку
 * и blur 8–20dp, контрол — запись 40×40dp и blur 2–3dp (`glassCompactSpec`). Смешать их в одном
 * счётчике значило бы либо отобрать слоты у карточек, либо разрешить контролам съесть кадр.
 *
 * Шесть на экран. Считаем по площади, а не по штукам: 6 × 40×40dp = 9 600dp² ≈ 2.6% кадра
 * 412×892dp — меньше, чем одна карточка. Двадцатая кнопка на экране настроек остаётся на
 * [GlassPaint.TINT], и это не деградация: тинт + кромка + specular — ровно прежний вид.
 */
const val MAX_CONTROL_GLASS_SAMPLING_LAYERS: Int = 6

val LocalControlGlassLayerBudget = compositionLocalOf<GlassLayerBudget?> { null }

/** 一次事务里的配额：界面根节点建一个，玻璃层自己去领，不需要把 budget 逐层传下去 */
@Composable
fun rememberGlassLayerBudget(scope: GlassScope): GlassLayerBudget {
    val capacity = glassSamplingLayerBudget(scope)
    return remember(capacity) { GlassLayerBudget(capacity) }
}

/** Квота для карточек/кнопок. Отдельная от [rememberGlassLayerBudget]: у них разная цена кадра */
@Composable
fun rememberPageGlassLayerBudget(policy: GlassPolicy = rememberGlassPolicy()): GlassLayerBudget {
    val capacity = if (policy.recordingPageSnapshot) MAX_PAGE_GLASS_SAMPLING_LAYERS else 0
    return remember(capacity) { GlassLayerBudget(capacity) }
}

/**
 * Квота для контролов — считается от scope × level, без чтения `GlassPolicy`.
 *
 * Так её можно завести в `AppTheme`: провайдер `LocalAppearance` ставится в том же
 * `CompositionLocalProvider`, и `rememberGlassPolicy()` там прочитал бы ещё внешнее (дефолтное)
 * значение. Чистая функция от двух полей настройки — единственный способ не зависеть от порядка.
 */
fun glassControlSamplingBudget(scope: GlassScope, level: Int): Int =
    if (glassTargetLevel(scope, level, GlassTarget.CONTROL) > 0) {
        MAX_CONTROL_GLASS_SAMPLING_LAYERS
    } else {
        0
    }

/** То же, что [rememberPageGlassLayerBudget], но для контролов. */
@Composable
fun rememberControlGlassLayerBudget(scope: GlassScope, level: Int): GlassLayerBudget {
    val capacity = glassControlSamplingBudget(scope, level)
    return remember(capacity) { GlassLayerBudget(capacity) }
}

/**
 * 在组合里领一个采样名额；没有配额管理器时视为不限（单组件预览、独立页面）。
 *
 * 名额挂在 `remember` 上：每次重组不重复领，节点离开组合时归还。`DisposableEffect`
 * 的 key 里带上 slot 结果，领失败的那次也注册一个空回调，不会出现「借了不还」。
 */
@Composable
internal fun rememberGlassSamplingSlot(): Boolean =
    rememberSamplingSlot(LocalGlassLayerBudget.current)

/** То же, но из [LocalPageGlassLayerBudget]: маленькая квота карточек и кнопок. */
@Composable
internal fun rememberPageGlassSamplingSlot(): Boolean =
    rememberSamplingSlot(LocalPageGlassLayerBudget.current)

/**
 * Слот контрола. Берётся из [LocalControlGlassLayerBudget] — и это единственное место,
 * где `null` в composition local **не** означает «без лимита»: контролов на экране десятки,
 * и провайдер, которого забыли поставить, не должен молча разрешить все. Без квоты —
 * честный отказ, то есть прежний [GlassPaint.TINT].
 */
@Composable
internal fun rememberControlGlassSamplingSlot(): Boolean {
    val budget = LocalControlGlassLayerBudget.current ?: return false
    return rememberSamplingSlot(budget)
}

@Composable
private fun rememberSamplingSlot(budget: GlassLayerBudget?): Boolean {
    val granted = remember(budget) { budget?.tryAcquire() ?: true }
    DisposableEffect(budget, granted) {
        onDispose {
            if (granted) budget?.release()
        }
    }
    return granted
}
