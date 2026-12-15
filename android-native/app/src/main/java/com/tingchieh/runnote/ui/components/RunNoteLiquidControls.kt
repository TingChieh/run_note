package com.tingchieh.runnote.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.tingchieh.runnote.ui.glass.GlassParentBackdropSlice
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.LocalGlassBackdropState
import com.tingchieh.runnote.ui.glass.RunNoteGlassBackdropHost
import com.tingchieh.runnote.ui.glass.RunNoteGlassSurface
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Thick tactile rounded liquid progress bar matching the Editorial Bento check-in track family:
 * recessed well with subtle top sheen, horizontal gradient fill, and crisp embedded white grip
 * bar (or a subtle dashed well with soft anchor dots when at zero).
 */
@Composable
fun RunNoteLiquidProgressBar(
    progress: Float,
    tone: Color,
    modifier: Modifier = Modifier,
    height: Dp = RunNoteTheme.androidSpacing.space6 + RunNoteTheme.androidSpacing.space1,
    animateReveal: Boolean = true,
) {
    val isDark = RunNoteTheme.isDark
    val well = RunNoteCardDefaults.wellColor()
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val reduceMotion = RunNoteTheme.reduceMotion
    val clamped = progress.coerceIn(0f, 1f)
    var revealed by remember { mutableStateOf(reduceMotion || !animateReveal) }
    LaunchedEffect(Unit) { revealed = true }
    val animated by animateFloatAsState(
        targetValue = if (revealed) clamped else 0f,
        animationSpec = if (reduceMotion) snap() else RunNoteMotionSpecs.dataBarSpring(),
        label = "rn_liquid_progress",
    )

    val hairlineDp = RunNoteTheme.borders.hairline
    val ruleDp = RunNoteTheme.borders.rule
    val handleWidthDp = RunNoteTheme.androidSpacing.space1
    val handleInsetDp = RunNoteTheme.androidSpacing.space2

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val w = size.width
        val h = size.height
        val cornerPx = h / 2f
        val corner = CornerRadius(cornerPx, cornerPx)
        val hairlinePx = hairlineDp.toPx()
        val rulePx = ruleDp.toPx()
        val handleW = handleWidthDp.toPx() * 0.85f
        val handleInset = handleInsetDp.toPx() * 0.85f
        val handleH = h * 0.48f
        val y = h / 2f

        val trackPath = Path().apply {
            addRoundRect(RoundRect(Rect(0f, 0f, w, h), corner))
        }

        // 1. Recessed well background
        drawRoundRect(
            color = well,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = corner,
        )

        // 2. Border: subtle dashed outline at 0% to look intentional, hairline otherwise
        if (clamped <= 0.001f) {
            val dashLen = handleInset * 0.75f
            drawRoundRect(
                color = lerp(outlineVariant, tone, if (isDark) 0.22f else 0.24f),
                topLeft = Offset(hairlinePx / 2f, hairlinePx / 2f),
                size = Size(w - hairlinePx, h - hairlinePx),
                cornerRadius = corner,
                style = Stroke(
                    width = hairlinePx,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashLen, dashLen * 0.75f), 0f),
                ),
            )
            // Soft scale anchor dots inside empty well
            val dotInset = h * 0.55f
            val dotSpan = (w - dotInset * 2f).coerceAtLeast(1f)
            val dotColor = tone.copy(alpha = if (isDark) 0.36f else 0.30f)
            listOf(0f, 0.33f, 0.67f, 1f).forEach { stop ->
                drawCircle(
                    color = dotColor,
                    radius = rulePx * 0.85f,
                    center = Offset(dotInset + dotSpan * stop, y),
                )
            }
        } else {
            drawRoundRect(
                color = outlineVariant.copy(alpha = if (isDark) 0.52f else 0.70f),
                topLeft = Offset(hairlinePx / 2f, hairlinePx / 2f),
                size = Size(w - hairlinePx, h - hairlinePx),
                cornerRadius = corner,
                style = Stroke(width = hairlinePx),
            )
            val minFill = (handleInset * 2f + handleW).coerceAtMost(w)
            val fillWidth = if (animated <= 0.001f) {
                0f
            } else {
                (minFill + (w - minFill).coerceAtLeast(0f) * animated).coerceIn(0f, w)
            }
            if (fillWidth > 0.5f) {
                val startColor = lerp(well, tone, if (isDark) 0.45f else 0.38f)
                val fillBrush = Brush.horizontalGradient(
                    colors = listOf(startColor, tone),
                    startX = 0f,
                    endX = fillWidth,
                )
                clipPath(trackPath) {
                    drawRoundRect(
                        brush = fillBrush,
                        topLeft = Offset.Zero,
                        size = Size(fillWidth, h),
                        cornerRadius = corner,
                    )
                    // Soft top inner sheen
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.16f else 0.26f),
                                Color.Transparent,
                            ),
                            startY = 0f,
                            endY = h * 0.52f,
                        ),
                        topLeft = Offset.Zero,
                        size = Size(fillWidth, h * 0.52f),
                        cornerRadius = corner,
                    )
                }
                // Crisp embedded white vertical handle bar at leading edge
                val handleX = (fillWidth - handleInset - handleW / 2f).coerceIn(handleInset, w - handleInset)
                val handleCorner = CornerRadius(handleW / 2f, handleW / 2f)
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.14f),
                    topLeft = Offset(handleX - handleW / 2f, y - handleH / 2f + hairlinePx),
                    size = Size(handleW, handleH),
                    cornerRadius = handleCorner,
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.92f),
                    topLeft = Offset(handleX - handleW / 2f, y - handleH / 2f),
                    size = Size(handleW, handleH),
                    cornerRadius = handleCorner,
                )
            }
        }
    }
}

/**
 * Compact tinted semantic status pill (`踏实`, `接近达成`, `状态良好`, `连续 4 周`, etc.) with
 * guaranteed dark/light contrast against its tinted container.
 */
@Composable
fun RunNoteTintedStatusPill(
    text: String,
    tone: Color,
    modifier: Modifier = Modifier,
    showDot: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = RunNoteTheme.isDark
    val container = tone.copy(alpha = if (isDark) 0.20f else 0.13f)
    val ink = lerp(tone, scheme.onSurface, if (isDark) 0.20f else 0.34f)
    Surface(
        shape = RunNoteTheme.androidShapes.full,
        color = container,
        contentColor = ink,
        modifier = modifier.semantics(mergeDescendants = true) {},
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = RunNoteTheme.androidSpacing.space3,
                vertical = RunNoteTheme.androidSpacing.space1,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(RunNoteTheme.androidSpacing.space1 + RunNoteTheme.borders.rule)
                        .background(tone, RunNoteTheme.androidShapes.full),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ink,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Floating Liquid Glass readout capsule used above interactive scrubbed charts and 7-day bars.
 * Uses [RunNoteGlassSurface] when glass is enabled and falls back cleanly to a crisp surface pill
 * in Solid / Power Save mode.
 */
@Composable
fun RunNoteGlassReadoutChip(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RunNoteTheme.androidShapes.full
    RunNoteGlassSurface(
        recipe = GlassRecipe.Chrome,
        shape = shape,
        baseColor = RunNoteCardDefaults.containerColor(),
        shadowElevation = RunNoteTheme.androidElevation.level2,
        cornerRadiusHint = RunNoteTheme.dimens.topBarPillHeight * 0.5f,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = RunNoteTheme.androidSpacing.space3,
                vertical = RunNoteTheme.androidSpacing.space1 + RunNoteTheme.borders.rule,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            content = content,
        )
    }
}

/**
 * Interactive Liquid Glass segmented bar matching the floating bottom navigation dock's optical
 * and tactile physics: frosted [GlassRecipe.Dock] shell, resting [GlassRecipe.Lens] capsule with
 * primary top micro-bar, and an unclipped overhanging [GlassRecipe.Loupe] droplet that blooms
 * immediately on touch-down, stretches with drag velocity, yields elastically along Y, and
 * refracts the live segment labels through GPU AGSL Snell's-law optics.
 *
 * Pass `selectedValue = null` when the underlying value is custom (no preset highlighted).
 * Falls back to wrapping [RunNoteFilterChip]s at large font scales (`>= 1.5x`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> RunNoteGlassSegmentBar(
    options: List<RunNoteSegmentOption<T>>,
    selectedValue: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    surroundingColor: Color = MaterialTheme.colorScheme.surface,
) {
    if (options.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = RunNoteTheme.reduceMotion
    val glassTier = RunNoteTheme.glassTier
    val haptic = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    if (density.fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE) {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            options.forEach { option ->
                RunNoteFilterChip(
                    label = option.label,
                    selected = selectedValue != null && option.value == selectedValue,
                    enabled = enabled,
                    onClick = { onSelect(option.value) },
                    modifier = option.testTag?.let { Modifier.testTag(it) } ?: Modifier,
                )
            }
        }
        return
    }

    val count = options.size
    val selectedIndex = if (selectedValue == null) -1 else options.indexOfFirst { it.value == selectedValue }
    val latestOptions by rememberUpdatedState(options)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestSelectedIndex by rememberUpdatedState(selectedIndex)
    val latestReduceMotion by rememberUpdatedState(reduceMotion)
    val parentBackdrop = LocalGlassBackdropState.current

    var isPressing by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var tapBloomToken by remember { mutableLongStateOf(0L) }
    var tapBlooming by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex.coerceAtLeast(0)) }
    var dragVelocityPxPerSec by remember { mutableFloatStateOf(0f) }
    var dragVerticalTargetPx by remember { mutableFloatStateOf(0f) }
    var lastMoveTimeMs by remember { mutableLongStateOf(0L) }
    val indexAnim = remember { Animatable(selectedIndex.coerceAtLeast(0).toFloat()) }

    var innerHostPosInWindow by remember { mutableStateOf(Offset.Zero) }
    var slotAreaPosInWindow by remember { mutableStateOf(Offset.Zero) }
    var slotAreaWidthPx by remember { mutableFloatStateOf(0f) }
    var slotAreaHeightPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(selectedIndex, isPressing, isScrubbing, reduceMotion) {
        if (!isPressing && !isScrubbing && selectedIndex >= 0) {
            hoveredIndex = selectedIndex
            if (reduceMotion) {
                indexAnim.snapTo(selectedIndex.toFloat())
            } else {
                indexAnim.animateTo(
                    targetValue = selectedIndex.toFloat(),
                    animationSpec = spring(
                        dampingRatio = RunNoteTheme.motion.glassLensDampingRatio,
                        stiffness = RunNoteTheme.motion.glassLensStiffness,
                    ),
                )
            }
        }
    }
    LaunchedEffect(tapBloomToken) {
        if (tapBloomToken > 0L && glassTier.isGlassActive && !reduceMotion) {
            tapBlooming = true
            delay(180L)
            tapBlooming = false
        }
    }
    LaunchedEffect(isScrubbing, lastMoveTimeMs) {
        if (isScrubbing && abs(dragVelocityPxPerSec) > 1f) {
            delay(75L)
            dragVelocityPxPerSec = 0f
        }
    }

    val activeLoupe = (isPressing || isScrubbing || tapBlooming) && !reduceMotion
    val loupeProgress by animateFloatAsState(
        targetValue = if (activeLoupe) 1f else 0f,
        animationSpec = if (reduceMotion) {
            snap()
        } else if (activeLoupe) {
            spring(dampingRatio = 0.56f, stiffness = 460f)
        } else {
            spring(dampingRatio = 0.78f, stiffness = 360f)
        },
        label = "glass_seg_loupe_progress",
    )
    val effectiveLoupe = loupeProgress.coerceIn(0f, 1.15f)
    val slotWidthEstimatePx = if (slotAreaWidthPx > 1f) slotAreaWidthPx / count else 240f
    val normalizedVelocity = (dragVelocityPxPerSec / (slotWidthEstimatePx * 4.5f)).coerceIn(-1f, 1f)
    val stretchAmount by animateFloatAsState(
        targetValue = if (isScrubbing && !reduceMotion) abs(normalizedVelocity) else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.54f, stiffness = 420f),
        label = "glass_seg_stretch",
    )
    val animatedVerticalGivePx by animateFloatAsState(
        targetValue = if ((isPressing || isScrubbing) && !reduceMotion) dragVerticalTargetPx else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.52f, stiffness = 420f),
        label = "glass_seg_vertical_give",
    )
    val dynamicLightShift by animateFloatAsState(
        targetValue = if (isScrubbing && !reduceMotion) normalizedVelocity * 0.45f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 340f),
        label = "glass_seg_light_shift",
    )

    val outerShape = RunNoteTheme.androidShapes.full
    val pad = RunNoteTheme.androidSpacing.space1
    val barHeight = RunNoteTheme.dimens.touchMin
    val bleed = RunNoteTheme.androidSpacing.space3
    val bleedPx = with(density) { bleed.roundToPx() }
    val maxVerticalGivePx = with(density) { RunNoteTheme.androidSpacing.space2.toPx() }

    val visualSelectedIndex = if (isPressing || isScrubbing) hoveredIndex else selectedIndex
    val captureLoupeBackdrop = glassTier.usesLiveBackdrop &&
        !reduceMotion &&
        (isPressing || isScrubbing || tapBlooming || effectiveLoupe > 0.008f)
    val showLiveLoupe = glassTier.isGlassActive && !reduceMotion && effectiveLoupe > 0.008f

    RunNoteGlassBackdropHost(
        captureEnabled = captureLoupeBackdrop,
        invalidationSignal = {
            Triple(parentBackdrop?.readInvalidation(), visualSelectedIndex, indexAnim.value)
        },
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val loose = constraints.copy(
                    maxHeight = if (constraints.hasBoundedHeight) {
                        constraints.maxHeight + bleedPx * 2
                    } else {
                        constraints.maxHeight
                    },
                )
                val placeable = measurable.measure(loose)
                layout(placeable.width, (placeable.height - bleedPx * 2).coerceAtLeast(0)) {
                    placeable.place(0, -bleedPx)
                }
            }
            .onGloballyPositioned { coords ->
                innerHostPosInWindow = coords.positionInWindow()
            },
        backdropContent = {
            // Paint opaque pixels across the bleed margins only while capturing so the overhanging
            // Loupe refracts clean surrounding surface with zero transparent gaps or shadow cutouts.
            if (captureLoupeBackdrop) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(surroundingColor),
                )
                GlassParentBackdropSlice(
                    parentBackdrop = parentBackdrop,
                    modifier = Modifier.matchParentSize(),
                )
            }
            CompositionLocalProvider(LocalGlassBackdropState provides parentBackdrop) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = bleed),
                ) {
                    RunNoteGlassSurface(
                        recipe = GlassRecipe.Dock,
                        shape = outerShape,
                        baseColor = RunNoteCardDefaults.containerColor(),
                        shadowElevation = RunNoteTheme.androidElevation.level2,
                        cornerRadiusHint = barHeight * 0.5f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(barHeight),
                    ) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(RunNoteCardDefaults.wellColor().copy(alpha = 0.42f))
                                .padding(pad)
                                .onGloballyPositioned { coords ->
                                    slotAreaPosInWindow = coords.positionInWindow()
                                    slotAreaWidthPx = coords.size.width.toFloat()
                                    slotAreaHeightPx = coords.size.height.toFloat()
                                }
                                .pointerInput(enabled, count) {
                                    if (!enabled || count <= 1) return@pointerInput
                                    val dragSlopPx = (viewConfig.touchSlop * 0.55f).coerceAtLeast(1f)
                                    val verticalCancelSlopPx = viewConfig.touchSlop
                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial,
                                        )
                                        val totalW = size.width.toFloat()
                                        if (totalW <= 1f) return@awaitEachGesture
                                        val slotW = totalW / count
                                        val downX = down.position.x
                                        val downY = down.position.y
                                        val downTime = down.uptimeMillis
                                        var prevX = downX
                                        var prevTime = downTime
                                        val startIdx = (downX / slotW).toInt().coerceIn(0, count - 1)
                                        val grabOffsetIdx = ((downX / slotW) - 0.5f - startIdx.toFloat())
                                            .coerceIn(-0.35f, 0.35f)
                                        var latestRawIdx = startIdx.toFloat()
                                        var cancelledToScroll = false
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

                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) {
                                                    val released = event.type == PointerEventType.Release && !change.isConsumed
                                                    val heldLong = (change.uptimeMillis - downTime) >= 180L
                                                    val releaseVelSlots = (dragVelocityPxPerSec / slotW).coerceIn(-12f, 12f)
                                                    val finalIdx = if (isScrubbing && abs(releaseVelSlots) > 3.2f) {
                                                        (latestRawIdx + releaseVelSlots * 0.055f)
                                                            .roundToInt()
                                                            .coerceIn(0, count - 1)
                                                    } else {
                                                        hoveredIndex
                                                    }
                                                    if (released && (isScrubbing || heldLong)) {
                                                        change.consume()
                                                        hoveredIndex = finalIdx
                                                        latestOptions.getOrNull(finalIdx)?.let { opt ->
                                                            latestOnSelect(opt.value)
                                                        }
                                                    } else if (released && !cancelledToScroll) {
                                                        tapBloomToken += 1L
                                                    }
                                                    if (!released || cancelledToScroll) {
                                                        val restIdx = latestSelectedIndex.coerceAtLeast(0)
                                                        scope.launch {
                                                            if (latestReduceMotion) {
                                                                indexAnim.snapTo(restIdx.toFloat())
                                                            } else {
                                                                indexAnim.animateTo(
                                                                    targetValue = restIdx.toFloat(),
                                                                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
                                                                )
                                                            }
                                                        }
                                                    } else if (isScrubbing || heldLong) {
                                                        scope.launch {
                                                            if (latestReduceMotion) {
                                                                indexAnim.snapTo(finalIdx.toFloat())
                                                            } else {
                                                                indexAnim.animateTo(
                                                                    targetValue = finalIdx.toFloat(),
                                                                    initialVelocity = releaseVelSlots,
                                                                    animationSpec = spring(dampingRatio = 0.66f, stiffness = 360f),
                                                                )
                                                            }
                                                        }
                                                    }
                                                    break
                                                }
                                                val curX = change.position.x
                                                val curY = change.position.y
                                                val curTime = change.uptimeMillis
                                                val movedX = abs(curX - downX)
                                                val movedY = abs(curY - downY)
                                                if (!isScrubbing && movedY > verticalCancelSlopPx && movedY > movedX * 1.15f) {
                                                    cancelledToScroll = true
                                                    break
                                                }
                                                if (!isScrubbing && movedX > dragSlopPx && movedX >= movedY) {
                                                    isScrubbing = true
                                                }
                                                val dy = curY - downY
                                                dragVerticalTargetPx = tanh((dy / (maxVerticalGivePx * 8f)).toDouble())
                                                    .toFloat() * maxVerticalGivePx
                                                if (isScrubbing) {
                                                    change.consume()
                                                    val dtSec = ((curTime - prevTime).coerceAtLeast(1L)) / 1000f
                                                    val instantVx = (curX - prevX) / dtSec
                                                    dragVelocityPxPerSec = dragVelocityPxPerSec * 0.60f + instantVx * 0.40f
                                                    lastMoveTimeMs = curTime
                                                    val rawIdx = (curX / slotW) - 0.5f
                                                    val blend = (movedX / (slotW * 0.45f)).coerceIn(0f, 1f)
                                                    val adjustedIdx = rawIdx - grabOffsetIdx * (1f - blend)
                                                    latestRawIdx = adjustedIdx
                                                    val maxIdx = (count - 1).toFloat()
                                                    val targetIdx = when {
                                                        adjustedIdx < 0f -> adjustedIdx * 0.22f
                                                        adjustedIdx > maxIdx -> maxIdx + (adjustedIdx - maxIdx) * 0.22f
                                                        else -> adjustedIdx
                                                    }.coerceIn(-0.15f, maxIdx + 0.15f)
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
                                                    val nextHover = (curX / slotW).toInt().coerceIn(0, count - 1)
                                                    if (nextHover != hoveredIndex) {
                                                        hoveredIndex = nextHover
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                }
                                                prevX = curX
                                                prevTime = curTime
                                            }
                                        } finally {
                                            isPressing = false
                                            isScrubbing = false
                                            dragVelocityPxPerSec = 0f
                                            dragVerticalTargetPx = 0f
                                        }
                                    }
                                },
                        ) {
                            val slotWidth = maxWidth / count
                            val clampedIndex = indexAnim.value.coerceIn(-0.15f, (count - 1).toFloat() + 0.15f)
                            val restingLensAlpha = if (showLiveLoupe) {
                                (1f - effectiveLoupe * 2.2f).coerceIn(0f, 1f)
                            } else {
                                1f
                            }

                            // Resting translucent Glass Lens capsule + signature primary top micro-bar
                            if (selectedIndex >= 0 && restingLensAlpha > 0.01f) {
                                val stretchScaleX = if (reduceMotion) 1f else 1f + stretchAmount * 0.12f
                                val stretchScaleY = if (reduceMotion) 1f else 1f - stretchAmount * 0.05f
                                Box(modifier = Modifier.matchParentSize()) {
                                    RunNoteGlassSurface(
                                        recipe = GlassRecipe.Lens,
                                        shape = outerShape,
                                        tintAccent = scheme.primary,
                                        lightShift = dynamicLightShift,
                                        cornerRadiusHint = (barHeight - pad * 2) * 0.5f,
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .width(slotWidth)
                                            .offset {
                                                IntOffset(
                                                    x = (slotWidth.toPx() * clampedIndex).roundToInt(),
                                                    y = 0,
                                                )
                                            }
                                            .graphicsLayer {
                                                alpha = restingLensAlpha
                                                scaleX = stretchScaleX
                                                scaleY = stretchScaleY
                                            },
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .padding(top = RunNoteTheme.borders.rule)
                                                .size(
                                                    width = RunNoteTheme.dimens.glassLensIndicatorWidth,
                                                    height = RunNoteTheme.borders.rule,
                                                )
                                                .background(scheme.primary, outerShape),
                                        )
                                    }
                                }
                            }

                            // Foreground segment labels
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .selectableGroup(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                options.forEachIndexed { idx, option ->
                                    val isActive = idx == visualSelectedIndex
                                    val underActiveLoupe = isActive && (isPressing || isScrubbing) && !reduceMotion
                                    val textColor by animateColorAsState(
                                        targetValue = if (isActive) scheme.primary else scheme.onSurfaceVariant,
                                        animationSpec = if (reduceMotion) snap() else tween(RunNoteTheme.motion.chartSelectionMs),
                                        label = "glass_seg_label_$idx",
                                    )
                                    val labelScale by animateFloatAsState(
                                        targetValue = if (underActiveLoupe) 1.07f else 1f,
                                        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.52f, stiffness = 480f),
                                        label = "glass_seg_scale_$idx",
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(outerShape)
                                            .selectable(
                                                selected = selectedValue != null && option.value == selectedValue,
                                                enabled = enabled,
                                                role = Role.Tab,
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onSelect(option.value)
                                                },
                                            )
                                            .let { base -> option.testTag?.let { base.testTag(it) } ?: base },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = option.label,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                            ),
                                            color = textColor,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.graphicsLayer {
                                                scaleX = labelScale
                                                scaleY = labelScale
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        overlayContent = {
            if (showLiveLoupe && slotAreaWidthPx > 1f && slotAreaHeightPx > 1f) {
                val slotW = slotAreaWidthPx / count
                val slotOriginX = slotAreaPosInWindow.x - innerHostPosInWindow.x
                val slotOriginY = slotAreaPosInWindow.y - innerHostPosInWindow.y
                val clampedIndex = indexAnim.value.coerceIn(-0.15f, (count - 1).toFloat() + 0.15f)
                // Volume-conserving liquid jelly expansion overhanging above/below the bar.
                val padPx = with(density) { pad.toPx() }
                val hostWidthPx = slotAreaWidthPx + padPx * 2f
                val loupeW = (slotW * (1f + 0.10f * effectiveLoupe + 0.16f * stretchAmount))
                    .coerceIn(slotW * 0.90f, hostWidthPx.coerceAtLeast(slotW))
                val loupeH = (slotAreaHeightPx * (1f + 0.28f * effectiveLoupe - 0.08f * stretchAmount))
                    .coerceAtLeast(slotAreaHeightPx)
                val centerX = slotOriginX + (clampedIndex + 0.5f) * slotW
                val centerY = slotOriginY + slotAreaHeightPx * 0.5f + animatedVerticalGivePx
                val loupeLeft = (centerX - loupeW * 0.5f)
                    .coerceIn(0f, (hostWidthPx - loupeW).coerceAtLeast(0f))
                    .roundToInt()
                val loupeTop = (centerY - loupeH * 0.5f).roundToInt()
                val loupeWidthDp = with(density) { loupeW.toDp() }
                val loupeHeightDp = with(density) { loupeH.toDp() }

                RunNoteGlassSurface(
                    recipe = GlassRecipe.Loupe,
                    shape = outerShape,
                    tintAccent = scheme.primary,
                    shadowElevation = RunNoteTheme.androidElevation.level3,
                    cornerRadiusHint = loupeHeightDp * 0.5f,
                    opticalStrength = effectiveLoupe,
                    lightShift = dynamicLightShift,
                    modifier = Modifier
                        .offset { IntOffset(x = loupeLeft, y = loupeTop) }
                        .size(width = loupeWidthDp, height = loupeHeightDp)
                        .graphicsLayer {
                            alpha = (effectiveLoupe / 0.14f).coerceIn(0f, 1f)
                        },
                ) {}
            }
        },
    )
}

/**
 * Minimal vector route sparkline badge for Today's footprints summary card: a soft recessed well
 * containing a curved emerald route path from start point to coral finish point.
 */
@Composable
fun RunNoteRouteSparkBadge(
    modifier: Modifier = Modifier,
) {
    val well = RunNoteCardDefaults.wellColor()
    val border = MaterialTheme.colorScheme.outlineVariant
    val routeColor = RunNoteTheme.fixed.mapRoute
    val endColor = RunNoteTheme.fixed.mapEndpointEnd
    val shape = RunNoteTheme.androidShapes.medium
    val hairline = RunNoteTheme.borders.hairline
    val rule = RunNoteTheme.borders.rule

    Surface(
        shape = shape,
        color = well,
        border = BorderStroke(hairline, border),
        modifier = modifier
            .width(RunNoteTheme.androidSpacing.space12 + RunNoteTheme.androidSpacing.space4)
            .height(RunNoteTheme.androidSpacing.space10)
            .clearAndSetSemantics {},
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = RunNoteTheme.androidSpacing.space2, vertical = RunNoteTheme.androidSpacing.space2),
        ) {
            val w = size.width
            val h = size.height
            val start = Offset(w * 0.08f, h * 0.80f)
            val end = Offset(w * 0.92f, h * 0.22f)
            val path = Path().apply {
                moveTo(start.x, start.y)
                cubicTo(w * 0.24f, h * 0.24f, w * 0.42f, h * 0.78f, w * 0.56f, h * 0.44f)
                cubicTo(w * 0.68f, h * 0.16f, w * 0.78f, h * 0.58f, end.x, end.y)
            }
            val strokePx = rule.toPx() * 1.15f
            drawPath(
                path = path,
                color = routeColor.copy(alpha = 0.22f),
                style = Stroke(width = strokePx * 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = path,
                color = routeColor,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            val dotR = rule.toPx() * 1.35f
            drawCircle(color = routeColor, radius = dotR, center = start)
            drawCircle(color = endColor, radius = dotR * 1.05f, center = end)
        }
    }
}
