package me.rerere.rikkahub.ui.components.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.ui.components.glass.GlassPolicy
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassSurfaceFor
import me.rerere.rikkahub.ui.components.glass.rememberGlassPolicy
import me.rerere.rikkahub.ui.components.glass.rememberPanelPolicy

/*
 * Выпадающие меню и снекбар — тоже поверхности, но с другой физикой, чем кнопки.
 *
 * ── Меню ──
 *
 * `DropdownMenu` живёт в отдельном Popup-окне. `SceneBackdrop` записывает слои страницы,
 * и из чужого окна их не достать: сэмплировать нечего. Поэтому здесь честно **тинт + кромка
 * + specular** (а на 2–3 уровне — ещё и «только свет» шейдером через `litOptics` у PANEL),
 * но никакого преломления и цветных каёмочек: их физически не из чего посчитать.
 * Пиксели под меню при этом реально видны — Popup-окно прозрачное, полупрозрачный контейнер
 * показывает страницу под собой. Это «матовое стекло без линзы», и назвать его линзой нельзя.
 *
 * ── Снекбар ──
 *
 * Снекбар живёт внутри окна страницы, но он не должен просвечивать: под ним текст сообщения
 * на `inverseOnSurface`. Поэтому плотность поднята до 0.82 — стекло там читается кромкой и
 * светом, а не прозрачностью. Ни одного лишнего прохода: это `GlassTarget.CONTROL`.
 */

/** Во сколько раз поднять заливку, чтобы она была не ниже [min]. Та же логика, что у кнопок. */
private fun denseScale(policy: GlassPolicy, target: GlassTarget, min: Float): Float {
    val alpha = policy.tintAlphaFor(target)
    return if (alpha <= 0f) 1f else (min / alpha).coerceAtLeast(1f)
}

/**
 * [DropdownMenu] со стеклянной поверхностью.
 *
 * Сигнатура повторяет M3-шную, поэтому замена механическая. Позиционирование не тронуто:
 * `offset` и `scrollState` пробрасываются как есть, окно остаётся M3-шным Popup-ом.
 *
 * Стекло тут — `GlassTarget.PANEL` с `rememberPanelPolicy()`: меню и правда отдельное окно,
 * и это ровно тот случай, для которого PANEL и заведён («площадь большая, штук мало»).
 */
@Composable
fun GlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    scrollState: ScrollState = rememberScrollState(),
    shape: Shape = MenuDefaults.shape,
    containerColor: Color = MenuDefaults.containerColor,
    content: @Composable ColumnScope.() -> Unit,
) {
    val policy = rememberPanelPolicy()
    val target = GlassTarget.PANEL
    val glassOn = policy.isActiveFor(target)

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.glassSurfaceFor(
            target = target,
            shape = shape,
            policy = policy,
            containerColor = containerColor,
            // 0.44 на 2 уровне — это ещё читаемое меню, но уже не текст на стекле:
            // поднимаем до 0.72, иначе строки прыгают по контрасту вместе с обоями
            tintAlphaScale = denseScale(policy, target, 0.72f),
            dropShadow = glassOn,
        ),
        offset = offset,
        scrollState = scrollState,
        shape = shape,
        containerColor = policy.containerColorFor(target, containerColor),
        // tonalElevation рисует поверх контейнера свой слой — он бы закрасил стекло
        tonalElevation = if (glassOn) 0.dp else MenuDefaults.TonalElevation,
        content = content,
    )
}

/** [SnackbarHost] со стеклянными снекбарами. Хост остаётся M3-шным — меняется только плашка. */
@Composable
fun GlassSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(
        hostState = hostState,
        modifier = modifier,
    ) { data ->
        GlassSnackbar(snackbarData = data)
    }
}

/**
 * [Snackbar] со стеклянной плашкой.
 *
 * `shape` и `containerColor` выведены (сигнатура M3), но цвета действия и текста остаются
 * M3-шными: контент снекбара — это не поверхность, его контраст важнее фактуры.
 */
@Composable
fun GlassSnackbar(
    snackbarData: SnackbarData,
    modifier: Modifier = Modifier,
    actionOnNewLine: Boolean = false,
    shape: Shape = SnackbarDefaults.shape,
    containerColor: Color = SnackbarDefaults.color,
) {
    val policy = rememberGlassPolicy()
    val target = GlassTarget.CONTROL

    Snackbar(
        snackbarData = snackbarData,
        modifier = modifier.glassSurfaceFor(
            target = target,
            shape = shape,
            policy = policy,
            containerColor = containerColor,
            tintAlphaScale = denseScale(policy, target, 0.82f),
        ),
        actionOnNewLine = actionOnNewLine,
        shape = shape,
        containerColor = policy.containerColorFor(target, containerColor),
    )
}
