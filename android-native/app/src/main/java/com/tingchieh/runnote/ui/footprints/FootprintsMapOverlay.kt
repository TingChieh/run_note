package com.tingchieh.runnote.ui.footprints

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.map.BasemapChoice
import com.tingchieh.runnote.map.MapCameraAction
import com.tingchieh.runnote.ui.companion.FootprintScope
import com.tingchieh.runnote.ui.companion.FootprintsUiState
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.YearStepper
import com.tingchieh.runnote.ui.glass.GlassParentBackdropSlice
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.LocalGlassBackdropState
import com.tingchieh.runnote.ui.glass.RunNoteGlassBackdropHost
import com.tingchieh.runnote.ui.glass.RunNoteGlassSurface
import com.tingchieh.runnote.ui.navigation.RunNoteTopBarAction
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

/** Floating Liquid Glass container for map controls so they stay luminous and legible on every basemap. */
@Composable
private fun MapFloatingSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    RunNoteGlassSurface(
        recipe = GlassRecipe.MapOverlay,
        shape = RunNoteTheme.androidShapes.full,
        shadowElevation = RunNoteTheme.androidElevation.level2,
        cornerRadiusHint = RunNoteTheme.dimens.touchMin,
        contentAlignment = Alignment.Center,
        modifier = modifier,
    ) {
        content()
    }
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
            val reduceMotion = RunNoteTheme.reduceMotion
            AnimatedVisibility(
                visible = byYear,
                enter = if (reduceMotion) {
                    EnterTransition.None
                } else {
                    expandHorizontally(tween(RunNoteTheme.motion.destinationFadeMs)) +
                        fadeIn(tween(RunNoteTheme.motion.destinationFadeMs))
                },
                exit = if (reduceMotion) {
                    ExitTransition.None
                } else {
                    shrinkHorizontally(tween(RunNoteTheme.motion.chartSelectionMs)) +
                        fadeOut(tween(RunNoteTheme.motion.chartSelectionMs))
                },
            ) {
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

@Composable
private fun <T> MapSegments(
    options: List<MapSegment<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val glassTier = RunNoteTheme.glassTier
    val reduceMotion = RunNoteTheme.reduceMotion
    val mapBackdrop = LocalGlassBackdropState.current

    val count = options.size.coerceAtLeast(1)
    val selectedIndex = options.indexOfFirst { it.value == selected }.coerceAtLeast(0)
    val maxVerticalGivePx = with(density) { RunNoteTheme.androidSpacing.space1.toPx() * 0.75f }
    var isPressing by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex) }
    var dragVelocityPxPerSec by remember { mutableFloatStateOf(0f) }
    var dragVerticalTargetPx by remember { mutableFloatStateOf(0f) }
    var lastMoveTimeMs by remember { mutableLongStateOf(0L) }
    var hostPosInWindow by remember { mutableStateOf(Offset.Zero) }
    var rowPosInWindow by remember { mutableStateOf(Offset.Zero) }
    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    var rowHeightPx by remember { mutableFloatStateOf(0f) }

    val latestOptions by rememberUpdatedState(options)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestReduceMotion by rememberUpdatedState(reduceMotion)
    val latestSelectedIndex by rememberUpdatedState(selectedIndex)
    val indexAnim = remember { Animatable(selectedIndex.toFloat()) }

    LaunchedEffect(selectedIndex, reduceMotion) {
        if (!isPressing && !isScrubbing) {
            hoveredIndex = selectedIndex
            val target = selectedIndex.toFloat()
            if (reduceMotion) {
                indexAnim.snapTo(target)
            } else if (abs(indexAnim.value - target) > 0.001f || abs(indexAnim.velocity) > 0.01f) {
                indexAnim.animateTo(
                    targetValue = target,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 380f),
                )
            }
        }
    }

    LaunchedEffect(isScrubbing, lastMoveTimeMs) {
        if (isScrubbing && abs(dragVelocityPxPerSec) > 1f) {
            delay(65L)
            dragVelocityPxPerSec = 0f
        }
    }

    val animatedIndex = indexAnim.value
    val slotSpeed = abs(indexAnim.velocity)
    val remaining = abs(animatedIndex - selectedIndex.toFloat())
    val flightLoupeTarget = if (
        !reduceMotion &&
        glassTier.usesLiveBackdrop &&
        !isPressing &&
        !isScrubbing &&
        (slotSpeed > 0.85f || remaining > 0.14f)
    ) {
        maxOf(slotSpeed / 6f, remaining * 0.9f).coerceIn(0f, 0.72f)
    } else {
        0f
    }
    val pressLoupeTarget = if (!reduceMotion && glassTier.usesLiveBackdrop && (isPressing || isScrubbing)) 1f else 0f
    val pressLoupeProgress by animateFloatAsState(
        targetValue = pressLoupeTarget,
        animationSpec = if (reduceMotion) {
            snap()
        } else if (pressLoupeTarget > 0.5f) {
            spring(dampingRatio = 0.58f, stiffness = 440f)
        } else {
            spring(dampingRatio = 0.74f, stiffness = 360f)
        },
        label = "map_segment_loupe_progress",
    )
    val flightLoupeProgress by animateFloatAsState(
        targetValue = flightLoupeTarget,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.76f, stiffness = 460f),
        label = "map_segment_flight_loupe",
    )
    val effectiveLoupe = maxOf(pressLoupeProgress, flightLoupeProgress).coerceIn(0f, 1.12f)
    val animatedVerticalGivePx by animateFloatAsState(
        targetValue = if (reduceMotion) 0f else dragVerticalTargetPx,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "map_segment_vertical_give",
    )
    val stretchAmount by animateFloatAsState(
        targetValue = if (reduceMotion) {
            0f
        } else {
            maxOf((abs(dragVelocityPxPerSec) / 1800f).coerceIn(0f, 1f), (slotSpeed / 7f).coerceIn(0f, 1f))
        },
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.52f, stiffness = 380f),
        label = "map_segment_stretch",
    )
    val slotW = if (rowWidthPx > 1f) rowWidthPx / count else 0f
    val signedVel = if (isScrubbing && slotW > 1f) dragVelocityPxPerSec / slotW else indexAnim.velocity
    val posNorm = ((animatedIndex / (count - 1).coerceAtLeast(1).toFloat()) - 0.5f) * 2f
    val lightShift by animateFloatAsState(
        targetValue = if (reduceMotion) {
            0f
        } else {
            (posNorm * 0.18f + (signedVel / 8f).coerceIn(-1f, 1f) * 0.24f).coerceIn(-0.42f, 0.42f)
        },
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.74f, stiffness = 300f),
        label = "map_segment_light",
    )

    val captureLoupe = glassTier.usesLiveBackdrop && !reduceMotion && (isPressing || isScrubbing || effectiveLoupe > 0.008f)
    val showLiveLoupe = glassTier.usesLiveBackdrop && !reduceMotion && effectiveLoupe > 0.008f
    val visualSelectedIndex = if (isPressing || isScrubbing) hoveredIndex else selectedIndex

    RunNoteGlassBackdropHost(
        captureEnabled = captureLoupe,
        invalidationSignal = { Triple(mapBackdrop?.readInvalidation(), visualSelectedIndex, animatedIndex) },
        modifier = modifier.onGloballyPositioned { hostPosInWindow = it.positionInWindow() },
        backdropContent = {
            if (captureLoupe) {
                GlassParentBackdropSlice(
                    parentBackdrop = mapBackdrop,
                    modifier = Modifier.matchParentSize(),
                )
            }
            CompositionLocalProvider(LocalGlassBackdropState provides mapBackdrop) {
                RunNoteGlassSurface(
                    recipe = GlassRecipe.MapOverlay,
                    shape = RunNoteTheme.androidShapes.full,
                    shadowElevation = RunNoteTheme.androidElevation.level2,
                    cornerRadiusHint = RunNoteTheme.dimens.touchMin,
                ) {
                    Row(
                        modifier = Modifier
                            .padding(RunNoteTheme.androidSpacing.space1)
                            .selectableGroup()
                            .onGloballyPositioned { coords ->
                                rowPosInWindow = coords.positionInWindow()
                                rowWidthPx = coords.size.width.toFloat()
                                rowHeightPx = coords.size.height.toFloat()
                            }
                            .pointerInput(count) {
                                val dragSlopPx = (viewConfig.touchSlop * 0.5f).coerceAtLeast(1f)
                                awaitEachGesture {
                                    val down = awaitFirstDown(
                                        requireUnconsumed = false,
                                        pass = PointerEventPass.Initial,
                                    )
                                    val totalW = size.width.toFloat()
                                    if (totalW <= 1f || count <= 0) return@awaitEachGesture
                                    val eachW = totalW / count
                                    val downX = down.position.x
                                    val downY = down.position.y
                                    val downTime = down.uptimeMillis
                                    var prevX = downX
                                    var prevTime = downTime
                                    val startIdx = (downX / eachW).toInt().coerceIn(0, count - 1)
                                    val grabOffsetIdx = ((downX / eachW) - 0.5f - startIdx.toFloat())
                                        .coerceIn(-0.35f, 0.35f)
                                    isPressing = true
                                    isScrubbing = false
                                    hoveredIndex = startIdx
                                    dragVelocityPxPerSec = 0f
                                    dragVerticalTargetPx = 0f
                                    scope.launch {
                                        if (latestReduceMotion) {
                                            indexAnim.snapTo(startIdx.toFloat())
                                        } else {
                                            indexAnim.animateTo(
                                                targetValue = startIdx.toFloat(),
                                                animationSpec = spring(dampingRatio = 0.72f, stiffness = 540f),
                                            )
                                        }
                                    }

                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            val released = event.type == PointerEventType.Release && !change.isConsumed
                                            val heldLong = (change.uptimeMillis - downTime) >= 180L
                                            val releaseVelSlots = (dragVelocityPxPerSec / eachW).coerceIn(-10f, 10f)
                                            if (released && (isScrubbing || heldLong)) {
                                                change.consume()
                                                latestOptions.getOrNull(hoveredIndex)?.let { latestOnSelect(it.value) }
                                            }
                                            isPressing = false
                                            isScrubbing = false
                                            dragVelocityPxPerSec = 0f
                                            dragVerticalTargetPx = 0f
                                            if (!released) {
                                                scope.launch {
                                                    if (latestReduceMotion) {
                                                        indexAnim.snapTo(latestSelectedIndex.toFloat())
                                                    } else {
                                                        indexAnim.animateTo(
                                                            targetValue = latestSelectedIndex.toFloat(),
                                                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
                                                        )
                                                    }
                                                }
                                            } else if (isScrubbing || heldLong) {
                                                scope.launch {
                                                    if (latestReduceMotion) {
                                                        indexAnim.snapTo(hoveredIndex.toFloat())
                                                    } else {
                                                        indexAnim.animateTo(
                                                            targetValue = hoveredIndex.toFloat(),
                                                            initialVelocity = releaseVelSlots,
                                                            animationSpec = spring(dampingRatio = 0.66f, stiffness = 360f),
                                                        )
                                                    }
                                                }
                                            }
                                            break
                                        }
                                        val curX = change.position.x
                                        val curTime = change.uptimeMillis
                                        val movedX = abs(curX - downX)
                                        if (!isScrubbing && movedX > dragSlopPx) {
                                            isScrubbing = true
                                        }
                                        dragVerticalTargetPx = tanh(((change.position.y - downY) / (maxVerticalGivePx * 8f)).toDouble())
                                            .toFloat() * maxVerticalGivePx
                                        if (isScrubbing) {
                                            change.consume()
                                            val dtSec = ((curTime - prevTime).coerceAtLeast(1L)) / 1000f
                                            val instantVx = (curX - prevX) / dtSec
                                            dragVelocityPxPerSec = dragVelocityPxPerSec * 0.60f + instantVx * 0.40f
                                            lastMoveTimeMs = curTime
                                            val rawIdx = (curX / eachW) - 0.5f
                                            val blend = (movedX / (eachW * 0.45f)).coerceIn(0f, 1f)
                                            val adjustedIdx = rawIdx - grabOffsetIdx * (1f - blend)
                                            val maxIdx = (count - 1).toFloat()
                                            val targetIdx = when {
                                                adjustedIdx < 0f -> adjustedIdx * 0.20f
                                                adjustedIdx > maxIdx -> maxIdx + (adjustedIdx - maxIdx) * 0.20f
                                                else -> adjustedIdx
                                            }.coerceIn(-0.14f, maxIdx + 0.14f)
                                            scope.launch {
                                                if (latestReduceMotion) {
                                                    indexAnim.snapTo(targetIdx)
                                                } else {
                                                    indexAnim.animateTo(
                                                        targetValue = targetIdx,
                                                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 1400f),
                                                    )
                                                }
                                            }
                                            val nextIdx = (curX / eachW).toInt().coerceIn(0, count - 1)
                                            if (nextIdx != hoveredIndex) {
                                                hoveredIndex = nextIdx
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                        prevX = curX
                                        prevTime = curTime
                                    }
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        options.forEachIndexed { index, option ->
                            val isSelected = index == visualSelectedIndex
                            val labelColor by animateColorAsState(
                                targetValue = if (isSelected) scheme.primary else scheme.onSurface,
                                animationSpec = if (reduceMotion) snap() else tween(130),
                                label = "map_segment_color",
                            )
                            val segmentContent: @Composable () -> Unit = {
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = RunNoteTheme.dimens.topBarPillHeight)
                                        .padding(
                                            horizontal = RunNoteTheme.androidSpacing.space3,
                                            vertical = RunNoteTheme.androidSpacing.space1,
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                                ) {
                                    if (option.value == selected) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_rn_check),
                                            contentDescription = null,
                                            tint = scheme.primary,
                                            modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                                        )
                                    }
                                    // Report full CJK label intrinsic width so neither label nor check mark squeezes.
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = labelColor,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.width(IntrinsicSize.Max),
                                    )
                                }
                            }
                            val itemModifier = Modifier
                                .clip(RunNoteTheme.androidShapes.full)
                                .selectable(
                                    selected = option.value == selected,
                                    role = Role.Tab,
                                    onClick = { onSelect(option.value) },
                                )
                                .testTag(option.testTag)
                            val restingAlpha = if (showLiveLoupe) {
                                (1f - effectiveLoupe * 2.2f).coerceIn(0f, 1f)
                            } else {
                                1f
                            }
                            if (option.value == selected && restingAlpha > 0.01f) {
                                RunNoteGlassSurface(
                                    recipe = GlassRecipe.Lens,
                                    shape = RunNoteTheme.androidShapes.full,
                                    tintAccent = scheme.primary,
                                    lightShift = lightShift,
                                    cornerRadiusHint = RunNoteTheme.dimens.topBarPillHeight,
                                    contentAlignment = Alignment.Center,
                                    modifier = itemModifier.graphicsLayer { alpha = restingAlpha },
                                ) {
                                    segmentContent()
                                }
                            } else {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = itemModifier,
                                ) {
                                    segmentContent()
                                }
                            }
                        }
                    }
                }
            }
        },
        overlayContent = {
            if (showLiveLoupe && slotW > 1f && rowHeightPx > 1f) {
                val originX = rowPosInWindow.x - hostPosInWindow.x
                val originY = rowPosInWindow.y - hostPosInWindow.y
                val clampedIndex = animatedIndex.coerceIn(-0.14f, (count - 1).toFloat() + 0.14f)
                val loupeW = slotW * (1f + 0.14f * effectiveLoupe + 0.18f * stretchAmount)
                val loupeH = rowHeightPx * (1f + 0.24f * effectiveLoupe - 0.06f * stretchAmount)
                val left = (originX + (clampedIndex + 0.5f) * slotW - loupeW * 0.5f).roundToInt()
                val top = (originY + rowHeightPx * 0.5f + animatedVerticalGivePx - loupeH * 0.5f).roundToInt()
                val widthDp = with(density) { loupeW.toDp() }
                val heightDp = with(density) { loupeH.toDp() }
                RunNoteGlassSurface(
                    recipe = GlassRecipe.Loupe,
                    shape = RunNoteTheme.androidShapes.full,
                    tintAccent = scheme.primary,
                    shadowElevation = RunNoteTheme.androidElevation.level3,
                    cornerRadiusHint = heightDp * 0.5f,
                    opticalStrength = effectiveLoupe,
                    lightShift = lightShift,
                    modifier = Modifier
                        .offset { IntOffset(x = left, y = top) }
                        .size(width = widthDp, height = heightDp)
                        .graphicsLayer { alpha = (effectiveLoupe / 0.14f).coerceIn(0f, 1f) },
                ) {}
            }
        },
    )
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
        RunNoteGlassSurface(
            recipe = GlassRecipe.MapOverlay,
            shape = RunNoteTheme.androidShapes.large,
            shadowElevation = RunNoteTheme.androidElevation.level2,
            cornerRadiusHint = RunNoteTheme.androidSpacing.space4,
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
