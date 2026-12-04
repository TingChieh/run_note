package com.tingchieh.runnote.ui.components

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Material 3 filter chip enforcing a 48dp touch target, `secondaryContainer` selection fill,
 * and a leading checkmark icon + weight bump so selection stays legible on monochrome wallpapers.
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
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = RunNoteTheme.androidShapes.small,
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
                    modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
                )
            }
        } else {
            null
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = scheme.surfaceContainerLow,
            labelColor = scheme.onSurfaceVariant,
            selectedContainerColor = scheme.secondaryContainer,
            selectedLabelColor = scheme.onSecondaryContainer,
            selectedLeadingIconColor = scheme.onSecondaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = scheme.outline,
            selectedBorderColor = Color.Transparent,
        ),
        modifier = modifier.defaultMinSize(
            minWidth = RunNoteTheme.dimens.touchMin,
            minHeight = RunNoteTheme.dimens.touchMin,
        ),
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
    val scheme = MaterialTheme.colorScheme
    SingleChoiceSegmentedButtonRow(
        modifier = modifier.fillMaxWidth(),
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
                ),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = scheme.secondaryContainer,
                    activeContentColor = scheme.onSecondaryContainer,
                    activeBorderColor = scheme.outline,
                    inactiveContainerColor = scheme.surfaceContainerLow,
                    inactiveContentColor = scheme.onSurface,
                    inactiveBorderColor = scheme.outline,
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
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                modifier = if (option.testTag != null) Modifier.testTag(option.testTag) else Modifier,
            )
        }
    }
}
