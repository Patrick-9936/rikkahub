package me.rerere.rikkahub.ui.components.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingActionButtonElevation
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import me.rerere.rikkahub.ui.components.glass.GlassPolicy
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassSurfaceFor
import me.rerere.rikkahub.ui.components.glass.rememberGlassPolicy

/*
 * Стеклянные кнопки. Замена механическая: сигнатуры повторяют M3-овские (expressive-ветка,
 * то есть `shapes: ButtonShapes`, а не `shape`), поэтому `FilledTonalButton(` →
 * `GlassFilledTonalButton(` без переписывания аргументов.
 *
 * ── Почему это не то же стекло, что у карточек ──
 *
 * Все кнопки идут через [GlassTarget.CONTROL]. Он сэмплирует фон страницы (`SceneBackdrop.page`),
 * но по своей квоте (6 на экран) и со **сжатой** оптикой: blur 2–3dp, кромка 3–4dp,
 * преломление 4–6dp (`glassCompactSpec`). На 40dp высоты полный blur карточки — это шум
 * и лишняя запись, а узкая кромка по контуру видна. За квотой кнопка возвращается к
 * TINT (тинт + кромка + specular), который и был прежним видом.
 *
 * ── Три состояния, и все три честные ──
 *
 * 1. `glassLevel = 0` / выключенный scope — `glassSurfaceFor` возвращает нетронутый modifier,
 *    цвета и elevation берутся из `ButtonDefaults` без аргументов: пиксель в пиксель как до правки.
 * 2. `enabled = false` — стекло **не рисуется**: стекло не умеет «погаснуть вместе с кнопкой»,
 *    и живой тинт на disabled-кнопке читался бы как «на неё можно нажать».
 * 3. стекло включено — контейнер отдаётся стеклу (прозрачный), тинт держит бренд.
 */

/** Минимальная плотность заливки залитой кнопки: ниже бренд перестаёт читаться как бренд */
private const val FILLED_MIN_TINT: Float = 0.66f

/**
 * Контурная кнопка: стекло должно быть заметно, но кнопка не должна стать залитой.
 *
 * 0.90 от базы контрола (0.36/0.30) даёт 0.32/0.27 — это та же «матовая плита в контуре»,
 * что была раньше (0.70 × 0.50 = 0.35), и по-прежнему заметно светлее залитой кнопки (0.66).
 */
private const val OUTLINED_TINT_SHARE: Float = 0.90f

/** Нажатие на текстовую кнопку: стекло только на время press-а, и оно должно быть видно */
private const val TEXT_PRESSED_TINT_SHARE: Float = 1.35f

/**
 * Во сколько раз поднять плотность заливки, чтобы она была не ниже `min`.
 *
 * Не единица, а множитель, потому что плотность задаёт политика (уровень 1..3), а кнопка
 * знает только свой минимум. Если политика уже даёт больше — ничего не меняем.
 */
private fun fillScale(policy: GlassPolicy, target: GlassTarget, min: Float): Float {
    val alpha = policy.tintAlphaFor(target)
    return if (alpha <= 0f) 1f else (min / alpha).coerceAtLeast(1f)
}

/**
 * [Button] (заливка `primary`) со стеклом.
 *
 * Тинт — сам `primary`, поэтому кнопка остаётся брендовой; плотность приподнята до
 * [FILLED_MIN_TINT], иначе белый `onPrimary` на полупрозрачной заливке теряет контраст.
 */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    shapes: ButtonShapes = ButtonDefaults.shapes(),
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
    interactionSource: MutableInteractionSource? = null,
    border: BorderStroke? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val policy = rememberGlassPolicy()
    val target = GlassTarget.CONTROL
    val tone = MaterialTheme.colorScheme.primary
    val glassOn = enabled && policy.isActiveFor(target)
    Button(
        onClick = onClick,
        shapes = shapes,
        modifier = if (glassOn) {
            modifier.glassSurfaceFor(
                target = target,
                shape = shapes.shape,
                policy = policy,
                containerColor = tone,
                tintAlphaScale = fillScale(policy, target, FILLED_MIN_TINT),
            )
        } else {
            modifier
        },
        enabled = enabled,
        colors = if (glassOn) {
            ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = contentColorFor(tone),
            )
        } else {
            ButtonDefaults.buttonColors()
        },
        // Тональная наливка M3 кладёт поверх контейнера ещё и свой слой — он бы закрасил стекло
        elevation = if (glassOn) null else ButtonDefaults.buttonElevation(),
        border = border,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

/**
 * [FilledTonalButton] со стеклом. Тинт — `secondaryContainer`: тональная кнопка и должна
 * оставаться тональной, просто теперь с фактурой, а не плоской заливкой.
 */
@Composable
fun GlassFilledTonalButton(
    onClick: () -> Unit,
    shapes: ButtonShapes = ButtonDefaults.shapes(),
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
    interactionSource: MutableInteractionSource? = null,
    border: BorderStroke? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val policy = rememberGlassPolicy()
    val target = GlassTarget.CONTROL
    val tone = MaterialTheme.colorScheme.secondaryContainer
    val glassOn = enabled && policy.isActiveFor(target)
    FilledTonalButton(
        onClick = onClick,
        shapes = shapes,
        modifier = if (glassOn) {
            modifier.glassSurfaceFor(
                target = target,
                shape = shapes.shape,
                policy = policy,
                containerColor = tone,
                tintAlphaScale = fillScale(policy, target, FILLED_MIN_TINT),
            )
        } else {
            modifier
        },
        enabled = enabled,
        colors = if (glassOn) {
            ButtonDefaults.filledTonalButtonColors(
                containerColor = Color.Transparent,
                contentColor = contentColorFor(tone),
            )
        } else {
            ButtonDefaults.filledTonalButtonColors()
        },
        elevation = if (glassOn) null else ButtonDefaults.filledTonalButtonElevation(),
        border = border,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

/**
 * [OutlinedButton] со стеклом.
 *
 * У него нет своей заливки, поэтому стекло здесь работает как «матовое стекло в контуре»:
 * тинт намеренно жидкий ([OUTLINED_TINT_SHARE]), иначе контурная кнопка превращается
 * в залитую и перестаёт отличаться от [GlassFilledTonalButton]. Свою `outline`-кромку
 * кнопка оставляет — она складывается со стеклянной кромкой в две линии, и это читается
 * как толщина стекла. `border` не выведен намеренно: дефолт M3 (`outlinedButtonBorder`)
 * и есть тот контур, который нужен.
 */
@Composable
fun GlassOutlinedButton(
    onClick: () -> Unit,
    shapes: ButtonShapes = ButtonDefaults.shapes(),
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val policy = rememberGlassPolicy()
    val glassOn = enabled && policy.isActiveFor(GlassTarget.CONTROL)
    OutlinedButton(
        onClick = onClick,
        shapes = shapes,
        modifier = if (glassOn) {
            modifier.glassSurfaceFor(
                target = GlassTarget.CONTROL,
                shape = shapes.shape,
                policy = policy,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                tintAlphaScale = OUTLINED_TINT_SHARE,
            )
        } else {
            modifier
        },
        enabled = enabled,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

/**
 * [TextButton] со стеклом **только на время нажатия**.
 *
 * У текстовой кнопки нет фона by design: постоянная заливка превратила бы её в
 * [GlassFilledTonalButton] и убила весь смысл контурной иерархии. Поэтому стекло появляется
 * ровно на press — это и есть «нажатие как прикосновение к стеклу», и стоит оно ноль
 * в кадре, пока кнопка не нажата.
 */
@Composable
fun GlassTextButton(
    onClick: () -> Unit,
    shapes: ButtonShapes = ButtonDefaults.shapes(),
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val policy = rememberGlassPolicy()
    // Свой источник только если вызывающий не дал: иначе не увидеть press и не показать стекло
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val pressedGlass = if (pressed && enabled && policy.isActiveFor(GlassTarget.CONTROL)) {
        Modifier.glassSurfaceFor(
            target = GlassTarget.CONTROL,
            shape = shapes.shape,
            policy = policy,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            tintAlphaScale = TEXT_PRESSED_TINT_SHARE,
        )
    } else {
        Modifier
    }
    TextButton(
        onClick = onClick,
        shapes = shapes,
        modifier = modifier.then(pressedGlass),
        enabled = enabled,
        contentPadding = contentPadding,
        interactionSource = interactions,
        content = content,
    )
}

/**
 * [FloatingActionButton] со стеклом.
 *
 * FAB на экране один, но сэмплировать ему всё равно нечего разглядеть: площадь 56dp, а
 * под ним обычно список, который он же и перекрывает. Тинт — `primaryContainer`,
 * тот же, что у M3, поэтому кнопка остаётся узнаваемой.
 */
@Composable
fun GlassFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = FloatingActionButtonDefaults.shape,
    containerColor: Color = FloatingActionButtonDefaults.containerColor,
    contentColor: Color = contentColorFor(containerColor),
    elevation: FloatingActionButtonElevation = FloatingActionButtonDefaults.elevation(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val policy = rememberGlassPolicy()
    val target = GlassTarget.CONTROL
    val glassOn = policy.isActiveFor(target)
    FloatingActionButton(
        onClick = onClick,
        modifier = if (glassOn) {
            modifier.glassSurfaceFor(
                target = target,
                shape = shape,
                policy = policy,
                containerColor = containerColor,
                tintAlphaScale = fillScale(policy, target, FILLED_MIN_TINT),
                // FAB приподнят над списком — проекция тут часть смысла, а не декор
                dropShadow = true,
            )
        } else {
            modifier
        },
        shape = shape,
        containerColor = if (glassOn) Color.Transparent else containerColor,
        contentColor = contentColor,
        elevation = elevation,
        interactionSource = interactionSource,
        content = content,
    )
}

/** [ExtendedFloatingActionButton] (вариант с `RowScope`-контентом) со стеклом. */
@Composable
fun GlassExtendedFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = FloatingActionButtonDefaults.extendedFabShape,
    containerColor: Color = FloatingActionButtonDefaults.containerColor,
    contentColor: Color = contentColorFor(containerColor),
    elevation: FloatingActionButtonElevation = FloatingActionButtonDefaults.elevation(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val policy = rememberGlassPolicy()
    val target = GlassTarget.CONTROL
    val glassOn = policy.isActiveFor(target)
    ExtendedFloatingActionButton(
        onClick = onClick,
        modifier = if (glassOn) {
            modifier.glassSurfaceFor(
                target = target,
                shape = shape,
                policy = policy,
                containerColor = containerColor,
                tintAlphaScale = fillScale(policy, target, FILLED_MIN_TINT),
                dropShadow = true,
            )
        } else {
            modifier
        },
        shape = shape,
        containerColor = if (glassOn) Color.Transparent else containerColor,
        contentColor = contentColor,
        elevation = elevation,
        interactionSource = interactionSource,
        content = content,
    )
}

/**
 * [IconButton] со стеклом — **только если у кнопки есть фон**.
 *
 * [containerColor] = [Color.Unspecified] (по умолчанию) означает «кнопка без фона»:
 * тогда это ровно M3-шный IconButton, ни тинта, ни кромки. Так сделано намеренно:
 * иконочные кнопки без фона — это иконка в контенте, а не поверхность; натянуть на них
 * стеклянный диск значит превратить их в чипы. Круглые кнопки топбара, у которых фон есть,
 * передают свой цвет сюда.
 */
@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = if (containerColor.isSpecified) contentColorFor(containerColor) else Color.Unspecified,
    shapes: IconButtonShapes = IconButtonDefaults.shapes(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val policy = rememberGlassPolicy()
    val target = GlassTarget.CONTROL
    val hasBackground = containerColor.isSpecified
    val glassOn = hasBackground && enabled && policy.isActiveFor(target)
    IconButton(
        onClick = onClick,
        shapes = shapes,
        modifier = if (glassOn) {
            modifier.glassSurfaceFor(
                target = target,
                shape = shapes.shape,
                policy = policy,
                containerColor = containerColor,
                tintAlphaScale = fillScale(policy, target, FILLED_MIN_TINT),
            )
        } else {
            modifier
        },
        enabled = enabled,
        colors = if (hasBackground) {
            IconButtonDefaults.iconButtonColors(
                containerColor = if (glassOn) Color.Transparent else containerColor,
                contentColor = contentColor,
            )
        } else {
            // Без фона — ровно M3: прозрачный контейнер, дефолтный цвет иконки
            IconButtonDefaults.iconButtonColors()
        },
        interactionSource = interactionSource,
        content = content,
    )
}

/** [FilledTonalIconButton] со стеклом: круглый близнец [GlassFilledTonalButton]. */
@Composable
fun GlassFilledTonalIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = contentColorFor(containerColor),
    shapes: IconButtonShapes = IconButtonDefaults.shapes(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val policy = rememberGlassPolicy()
    val target = GlassTarget.CONTROL
    val glassOn = enabled && policy.isActiveFor(target)
    FilledTonalIconButton(
        onClick = onClick,
        shapes = shapes,
        modifier = if (glassOn) {
            modifier.glassSurfaceFor(
                target = target,
                shape = shapes.shape,
                policy = policy,
                containerColor = containerColor,
                tintAlphaScale = fillScale(policy, target, FILLED_MIN_TINT),
            )
        } else {
            modifier
        },
        enabled = enabled,
        colors = if (glassOn) {
            IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = Color.Transparent,
                contentColor = contentColor,
            )
        } else {
            IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = containerColor,
                contentColor = contentColor,
            )
        },
        interactionSource = interactionSource,
        content = content,
    )
}
