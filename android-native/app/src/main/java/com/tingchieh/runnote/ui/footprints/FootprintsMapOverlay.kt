package com.tingchieh.runnote.ui.footprints

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.map.BasemapChoice
import com.tingchieh.runnote.map.MapCameraAction
import com.tingchieh.runnote.ui.companion.FootprintScope
import com.tingchieh.runnote.ui.companion.FootprintsUiState
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.YearStepper
import com.tingchieh.runnote.ui.navigation.RunNoteTopBarAction
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/** Container for anything floating over the map, so it stays legible on every basemap. */
@Composable
private fun MapFloatingSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RunNoteTheme.androidShapes.full,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        shadowElevation = RunNoteTheme.androidElevation.level2,
        border = BorderStroke(RunNoteTheme.borders.hairline, scheme.outlineVariant),
        content = content,
    )
}

@Composable
private fun MapIconButton(
    @DrawableRes iconRes: Int,
    description: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
) {
    MapFloatingSurface(modifier = modifier) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .defaultMinSize(minWidth = RunNoteTheme.dimens.touchMin, minHeight = RunNoteTheme.dimens.touchMin)
                .testTag(tag),
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = description,
                tint = tint ?: LocalContentColor.current,
                modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
            )
        }
    }
}

/**
 * Floating top bar: back, title, shell actions and basemap on the first line; track/heat and range
 * below, wrapping instead of overlapping on narrow screens or large fonts.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FootprintsTopControls(
    state: FootprintsUiState,
    actions: List<RunNoteTopBarAction>,
    basemap: BasemapChoice,
    onBack: () -> Unit,
    onSelectBasemap: (BasemapChoice) -> Unit,
    onSelectMode: (FootprintMode) -> Unit,
    onSelectAllYears: () -> Unit,
    onSelectYear: (Int) -> Unit,
    onPreviousYear: () -> Unit,
    onNextYear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gap = RunNoteTheme.androidSpacing.space2
    Column(
        modifier = modifier.fillMaxWidth().testTag("footprints_top_controls"),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            MapIconButton(R.drawable.ic_rn_chevron_left, "返回", "footprints_back", onBack)
            MapFloatingSurface {
                Text(
                    text = "足迹",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(horizontal = RunNoteTheme.androidSpacing.space4, vertical = gap)
                        .semantics { heading() }
                        .testTag("footprints_title"),
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            actions.forEach { action ->
                MapIconButton(
                    iconRes = action.iconRes,
                    description = action.contentDescription,
                    tag = action.testTag,
                    onClick = action.onClick,
                    enabled = action.enabled,
                    tint = action.tint,
                    modifier = action.liveRegion
                        ?.let { mode -> Modifier.semantics { liveRegion = mode } }
                        ?: Modifier,
                )
            }
            BasemapMenu(selected = basemap, onSelect = onSelectBasemap)
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            MapSegments(
                options = listOf(
                    MapSegment(FootprintMode.TRACKS, "轨迹", "footprints_mode_tracks"),
                    MapSegment(FootprintMode.HEATMAP, "热力", "footprints_mode_heatmap"),
                ),
                selected = state.mode,
                onSelect = onSelectMode,
                modifier = Modifier.testTag("footprints_mode_tabs"),
            )
            val byYear = state.scope is FootprintScope.Year
            MapSegments(
                options = listOf(
                    MapSegment(false, "全部", "footprints_scope_all"),
                    MapSegment(true, "按年", "footprints_scope_year"),
                ),
                selected = byYear,
                onSelect = { year -> if (year) onSelectYear(state.selectedYear) else onSelectAllYears() },
            )
            if (byYear) {
                MapFloatingSurface {
                    YearStepper(
                        year = state.selectedYear,
                        canDecrement = state.selectedYear > 1900,
                        canIncrement = state.selectedYear < 2100,
                        onDecrement = onPreviousYear,
                        onIncrement = onNextYear,
                        onReceiptCap = false,
                    )
                }
            }
        }
    }
}

private data class MapSegment<T>(val value: T, val label: String, val testTag: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> MapSegments(
    options: List<MapSegment<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option.value == selected,
                onClick = { onSelect(option.value) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = scheme.secondaryContainer,
                    activeContentColor = scheme.onSecondaryContainer,
                    inactiveContainerColor = scheme.surfaceContainerHigh,
                    inactiveContentColor = scheme.onSurface,
                ),
                // The row sizes itself by min intrinsic width, which for CJK text is one character;
                // report the whole label so neither it nor the check mark is squeezed.
                label = {
                    Text(
                        text = option.label,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(IntrinsicSize.Max),
                    )
                },
                modifier = Modifier.testTag(option.testTag),
            )
        }
    }
}

@Composable
private fun BasemapMenu(
    selected: BasemapChoice,
    onSelect: (BasemapChoice) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        MapIconButton(
            iconRes = R.drawable.ic_rn_layers,
            description = "底图样式，当前${selected.label}",
            tag = "footprints_layer_button",
            onClick = { expanded = true },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            BasemapChoice.entries.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(text = choice.label, style = MaterialTheme.typography.bodyLarge) },
                    trailingIcon = if (choice == selected) {
                        {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_rn_check),
                                contentDescription = null,
                                modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelect(choice)
                    },
                    modifier = Modifier
                        .semantics { this.selected = choice == selected }
                        .testTag("footprints_basemap_${choice.name.lowercase()}"),
                )
            }
        }
    }
}

@Composable
internal fun FootprintsMapControls(
    horizontal: Boolean,
    onAction: (MapCameraAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val buttons: @Composable () -> Unit = {
        MapIconButton(R.drawable.ic_rn_fit_all, "适应全部足迹", "footprints_fit_all", {
            onAction(MapCameraAction.FitAll)
        })
        MapIconButton(R.drawable.ic_rn_plus, "放大地图", "footprints_zoom_in", {
            onAction(MapCameraAction.ZoomIn)
        })
        MapIconButton(R.drawable.ic_rn_minus, "缩小地图", "footprints_zoom_out", {
            onAction(MapCameraAction.ZoomOut)
        })
    }
    val spacing = Arrangement.spacedBy(RunNoteTheme.dimens.touchGapMin)
    if (horizontal) {
        Row(modifier = modifier, horizontalArrangement = spacing) { buttons() }
    } else {
        Column(modifier = modifier, verticalArrangement = spacing) { buttons() }
    }
}

/** Small status pill for loading and refreshing, which must not hide the map. */
@Composable
internal fun FootprintsProgressPill(
    text: String,
    modifier: Modifier = Modifier,
) {
    MapFloatingSurface(modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(
            modifier = Modifier.padding(
                horizontal = RunNoteTheme.androidSpacing.space4,
                vertical = RunNoteTheme.androidSpacing.space2,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            CircularProgressIndicator(
                strokeWidth = RunNoteTheme.borders.statusStrip,
                modifier = Modifier.size(RunNoteTheme.iconSizes.control),
            )
            Text(text = text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Card for a map without data: pending or failed snapshot, empty, or offline statistics only. */
@Composable
internal fun FootprintsMapNotice(
    tag: String,
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    isError: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    // The card scrolls as a whole, so large fonts on a short map area never clip the action.
    Box(modifier = modifier.verticalScroll(rememberScrollState())) {
        Surface(
            shape = RunNoteTheme.androidShapes.large,
            color = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
            shadowElevation = RunNoteTheme.androidElevation.level2,
            modifier = Modifier.widthIn(max = RunNoteTheme.dimens.paneListWidth).testTag(tag),
        ) {
            Column(
                modifier = Modifier
                    .padding(RunNoteTheme.androidSpacing.space4)
                    .semantics {
                        liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isError) RunNoteTheme.fixed.error else scheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (actionLabel != null && onAction != null) {
                    RunNoteButton(
                        text = actionLabel,
                        onClick = onAction,
                        emphasis = RunNoteButtonEmphasis.Tonal,
                    )
                }
            }
        }
    }
}
