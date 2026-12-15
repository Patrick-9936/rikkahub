package me.rerere.rikkahub.ui.components.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRowScope
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassSurfaceFor
import me.rerere.rikkahub.ui.components.glass.rememberGlassPolicy

/*
 * Мелкие контролы: `Switch`, `FilterChip`, `SegmentedButton`.
 *
 * У всех трёх логика и жесты остаются M3-шными — меняется только то, чем залит фон.
 * Все они идут через [GlassTarget.CONTROL]: тинт в полосе 0.28–0.36, кромка, «срез» света
 * сверху. Чип и сегмент, у которых есть свой контейнер-`Surface`, дополнительно сэмплируют
 * фон страницы из **своей** квоты (6 на экран) со сжатой оптикой; трек `Switch` — нет
 * (см. ниже).
 *
 * Честно про возможности:
 * - у `FilterChip` и `SegmentedButton` контейнер — это `Surface` внутри M3, поэтому
 *   поверх него можно положить полноценный стеклянный слой (тинт + кромка + specular);
 * - у `Switch` контейнер — это **трек**, который M3 рисует сам внутри `SwitchImpl`.
 *   Ни `Modifier`, ни `colors` не дают положить слой на трек, поэтому стекло там —
 *   только полупрозрачная заливка трека. Ни кромки, ни specular, ни refraction.
 *   Это тинт, и в отчёте он назван тинтом.
 */

/** Плотность заливки трека `Switch`: ниже 0.5 трек перестаёт читаться как «включено» */
private const val SWITCH_TRACK_MIN_ALPHA: Float = 0.55f

/**
 * [Switch] со стеклянным треком.
 *
 * `colors` намеренно не выведен: подмешать пользовательские цвета в стеклянный трек нельзя —
 * `SwitchColors` не умеет «взять мои цвета и сделать их полупрозрачными», а молча
 * проигнорировать переданные цвета хуже, чем не принимать их вовсе.
 */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
) {
    val policy = rememberGlassPolicy()
    val glassOn = policy.isActiveFor(GlassTarget.CONTROL)
    val trackAlpha = policy.tintAlphaFor(GlassTarget.CONTROL).coerceAtLeast(SWITCH_TRACK_MIN_ALPHA)

    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        thumbContent = thumbContent,
        enabled = enabled,
        colors = if (glassOn) {
            val onTone = MaterialTheme.colorScheme.primary
            val offTone = MaterialTheme.colorScheme.surfaceContainerHighest
            SwitchDefaults.colors(
                checkedTrackColor = onTone.copy(alpha = trackAlpha),
                uncheckedTrackColor = offTone.copy(alpha = trackAlpha),
                disabledCheckedTrackColor = onTone.copy(alpha = trackAlpha * 0.6f),
                disabledUncheckedTrackColor = offTone.copy(alpha = trackAlpha * 0.6f),
            )
        } else {
            // Стекло выключено — ровно M3, ни одного своего цвета
            SwitchDefaults.colors()
        },
        interactionSource = interactionSource,
    )
}

/**
 * [FilterChip] со стеклянной подложкой.
 *
 * Чип в каталоге M3 бывает «плоским» (фон прозрачный, только контур) и выбранным
 * (`secondaryContainer`). Стекло накладывается на оба состояния: невыбранный получает
 * лёгкую плиту, выбранный — ту же брендовую заливку, но с фактурой. Логика `selected`
 * не трогается: `onClick` — M3-шный, состояние снаружи.
 */
@Composable
fun GlassFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    shape: Shape = FilterChipDefaults.shape,
    interactionSource: MutableInteractionSource? = null,
) {
    val policy = rememberGlassPolicy()
    val target = GlassTarget.CONTROL
    // Выключенный контрол не может выглядеть как живой: стекло не гаснет вместе с ним,
    // поэтому у disabled его просто нет — остаются ровные M3-цвета
    val glassOn = enabled && policy.isActiveFor(target)
    val tint = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = if (glassOn) {
            modifier.glassSurfaceFor(
                target = target,
                shape = shape,
                policy = policy,
                containerColor = tint,
            )
        } else {
            modifier
        },
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        shape = shape,
        colors = if (glassOn) {
            // Контейнер отдаём стеклу, иначе M3 закрасит его поверх тинта
            FilterChipDefaults.filterChipColors(
                containerColor = Color.Transparent,
                selectedContainerColor = Color.Transparent,
            )
        } else {
            FilterChipDefaults.filterChipColors()
        },
        interactionSource = interactionSource,
    )
}

/**
 * [SegmentedButton] (single-choice) со стеклянной подложкой.
 *
 * Это extension на `SingleChoiceSegmentedButtonRowScope`, потому что M3-шный
 * `SegmentedButton` — тоже extension: без строки он не знает свои кромки. Замена механическая:
 * внутри `SingleChoiceSegmentedButtonRow { }` пишем `GlassSegmentedButton(selected = …)`.
 *
 * `icon`/`colors`/`border`/`contentPadding` не выведены: у сегмента контейнер активного
 * состояния — `secondaryContainer`, и если вызывающий начнёт подменять цвета, стекло
 * потеряет бренд. Компромисс сознательный: сегменты в проекте везде дефолтные.
 */
@Composable
fun SingleChoiceSegmentedButtonRowScope.GlassSegmentedButton(
    selected: Boolean,
    onClick: () -> Unit,
    // Форма обязательна: у сегмента в ряду свои кромки (`SegmentedButtonDefaults.itemShape`),
    // дефолт соврал бы на первом/последнем сегменте и развалил бы стыки группы
    shape: Shape,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: @Composable () -> Unit,
) {
    val policy = rememberGlassPolicy()
    val target = GlassTarget.CONTROL
    val glassOn = enabled && policy.isActiveFor(target)

    SegmentedButton(
        selected = selected,
        onClick = onClick,
        shape = shape,
        modifier = if (glassOn) {
            modifier.glassSurfaceFor(
                target = target,
                shape = shape,
                policy = policy,
                containerColor = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
            )
        } else {
            modifier
        },
        enabled = enabled,
        colors = if (glassOn) {
            SegmentedButtonDefaults.colors(
                activeContainerColor = Color.Transparent,
                inactiveContainerColor = Color.Transparent,
            )
        } else {
            SegmentedButtonDefaults.colors()
        },
        label = label,
    )
}
