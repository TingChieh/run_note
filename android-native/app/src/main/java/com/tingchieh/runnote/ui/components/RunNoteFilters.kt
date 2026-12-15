package com.tingchieh.runnote.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Material 3 filter chip relying on M3 `minimumInteractiveComponentSize` for a 48dp touch target
 * while keeping the 32dp visible chip height, `secondaryContainer` selection fill, and a leading
 * checkmark icon + weight bump so selection stays legible on monochrome wallpapers.
 */
@Composable
fun RunNoteFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = RunNoteTheme.reduceMotion
    val interactionSource = remember { MutableInteractionSource() }
    val chipAnimSpec = if (reduceMotion) snap() else tween<Color>(RunNoteTheme.motion.chartSelectionMs)
    val animatedContainer by animateColorAsState(
        targetValue = if (selected) scheme.primaryContainer else RunNoteCardDefaults.wellColor(),
        animationSpec = chipAnimSpec,
        label = "filter_chip_bg",
    )
    val animatedLabel by animateColorAsState(
        targetValue = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        animationSpec = chipAnimSpec,
        label = "filter_chip_fg",
    )
    val animatedBorder by animateColorAsState(
        targetValue = if (selected) {
            scheme.primary.copy(alpha = if (RunNoteTheme.isDark) 0.36f else 0.24f)
        } else {
            scheme.outlineVariant.copy(alpha = 0.72f)
        },
        animationSpec = chipAnimSpec,
        label = "filter_chip_border",
    )
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RunNoteTheme.androidShapes.full,
        label = {
            Text(
                text = label,
                style = if (selected) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
            )
        },
        leadingIcon = if (selected) {
            {
                Icon(
                    painter = painterResource(id = R.drawable.ic_rn_check),
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            }
        } else {
            null
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = animatedContainer,
            labelColor = animatedLabel,
            selectedContainerColor = animatedContainer,
            selectedLabelColor = animatedLabel,
            selectedLeadingIconColor = animatedLabel,
        ),
        elevation = FilterChipDefaults.filterChipElevation(
            elevation = RunNoteTheme.androidElevation.level0,
            pressedElevation = RunNoteTheme.androidElevation.level0,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = animatedBorder,
            selectedBorderColor = animatedBorder,
            borderWidth = RunNoteTheme.borders.hairline,
            selectedBorderWidth = RunNoteTheme.borders.hairline,
        ),
        modifier = modifier
            .animateContentSize(
                animationSpec = if (reduceMotion) snap() else tween(RunNoteTheme.motion.chartSelectionMs),
            )
            .runNotePressScale(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.95f),
    )
}

@Immutable
data class RunNoteSegmentOption<T>(
    val value: T,
    val label: String,
    val testTag: String? = null,
)

/**
 * Material 3 single-choice segmented button selector for 2–4 mutually exclusive modes
 * (e.g. footprint mode, scope, appearance theme preference).
 *
 * Renders a horizontal [SingleChoiceSegmentedButtonRow] when all labels fit cleanly in equal
 * slots on a single line, and falls back to an evenly aligned vertical radio stack when narrow
 * widths or large font scales (e.g. 320dp at 200% font scale) would otherwise truncate or wrap
 * labels unevenly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> RunNoteSegmentedSelector(
    options: List<RunNoteSegmentOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (options.isEmpty()) return

    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val selectedLabelStyle = MaterialTheme.typography.titleSmall

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val chromePerSegmentPx = with(density) {
            (RunNoteTheme.androidSpacing.space3 +
                RunNoteTheme.androidSpacing.space3 +
                SegmentedButtonDefaults.IconSize +
                RunNoteTheme.androidSpacing.space2).toPx()
        }
        val estimatedMinCharWidthPx = with(density) {
            selectedLabelStyle.fontSize.toPx() * 0.5f
        }
        val singleLineFits = if (!constraints.hasBoundedWidth) {
            true
        } else if (density.fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE) {
            false
        } else {
            val slotWidthPx = constraints.maxWidth.toFloat() / options.size
            val availableTextWidthPx = (slotWidthPx - chromePerSegmentPx).coerceAtLeast(0f)
            options.all { option ->
                val measured = textMeasurer.measure(
                    text = AnnotatedString(option.label),
                    style = selectedLabelStyle,
                    maxLines = 1,
                    softWrap = false,
                )
                val effectiveWidthPx = maxOf(
                    measured.size.width.toFloat(),
                    option.label.length * estimatedMinCharWidthPx,
                )
                !measured.hasVisualOverflow && effectiveWidthPx <= availableTextWidthPx
            }
        }

        val disabledContentColor = scheme.onSurface.copy(alpha = RunNoteTheme.opacity.disabled)
        val disabledBorderColor = scheme.outlineVariant
        val disabledActiveContainer = scheme.surfaceContainerHigh
        val disabledInactiveContainer = scheme.surface
        val cardFace = RunNoteCardDefaults.containerColor()

        if (singleLineFits) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth(),
            ) {
                options.forEachIndexed { index, option ->
                    val selected = option.value == selectedValue
                    SegmentedButton(
                        selected = selected,
                        onClick = { onSelect(option.value) },
                        enabled = enabled,
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = options.size,
                            baseShape = RunNoteTheme.androidShapes.full,
                        ),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = scheme.secondaryContainer,
                            activeContentColor = scheme.onSecondaryContainer,
                            activeBorderColor = scheme.outline,
                            inactiveContainerColor = cardFace,
                            inactiveContentColor = scheme.onSurface,
                            inactiveBorderColor = scheme.outline,
                            disabledActiveContainerColor = disabledActiveContainer,
                            disabledActiveContentColor = disabledContentColor,
                            disabledActiveBorderColor = disabledBorderColor,
                            disabledInactiveContainerColor = disabledInactiveContainer,
                            disabledInactiveContentColor = disabledContentColor,
                            disabledInactiveBorderColor = disabledBorderColor,
                        ),
                        icon = {
                            SegmentedButtonDefaults.Icon(
                                active = selected,
                                activeContent = {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_rn_check),
                                        contentDescription = null,
                                        modifier = Modifier.size(SegmentedButtonDefaults.IconSize),
                                    )
                                },
                            )
                        },
                        label = {
                            Text(
                                text = option.label,
                                style = if (selected) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = if (option.testTag != null) Modifier.testTag(option.testTag) else Modifier,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.dimens.touchGapMin),
            ) {
                options.forEach { option ->
                    val selected = option.value == selectedValue
                    val containerColor = when {
                        enabled && selected -> scheme.secondaryContainer
                        enabled && !selected -> cardFace
                        selected -> disabledActiveContainer
                        else -> disabledInactiveContainer
                    }
                    val contentColor = when {
                        !enabled -> disabledContentColor
                        selected -> scheme.onSecondaryContainer
                        else -> scheme.onSurface
                    }
                    val borderColor = if (enabled) scheme.outline else disabledBorderColor
                    Surface(
                        selected = selected,
                        onClick = { onSelect(option.value) },
                        enabled = enabled,
                        shape = RunNoteTheme.androidShapes.medium,
                        color = containerColor,
                        contentColor = contentColor,
                        tonalElevation = RunNoteTheme.androidElevation.level0,
                        shadowElevation = RunNoteTheme.androidElevation.level0,
                        border = BorderStroke(RunNoteTheme.borders.hairline, borderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                            .semantics { role = Role.RadioButton }
                            .let { base ->
                                if (option.testTag != null) base.testTag(option.testTag) else base
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = RunNoteTheme.androidSpacing.space4,
                                    vertical = RunNoteTheme.androidSpacing.space3,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                        ) {
                            if (selected) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_rn_check),
                                    contentDescription = null,
                                    modifier = Modifier.size(SegmentedButtonDefaults.IconSize),
                                )
                            }
                            Text(
                                text = option.label,
                                style = if (selected) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}
