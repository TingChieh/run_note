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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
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
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.RunNoteGlassBackdropHost
import com.tingchieh.runnote.ui.glass.RunNoteGlassSurface
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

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

    val cornerDp = RunNoteTheme.androidSpacing.space2 + RunNoteTheme.borders.rule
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
        val cornerPx = cornerDp.toPx().coerceAtMost(h / 2f)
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
 * Interactive Liquid Glass segmented bar with a spring-animated sliding lens capsule and
 * press-and-drag Loupe scrubbing. Falls back to wrapping [RunNoteFilterChip]s at large font scales
 * so 320dp / 200% font size never truncates labels.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> RunNoteGlassSegmentBar(
    options: List<RunNoteSegmentOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (options.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val isDark = RunNoteTheme.isDark
    val reduceMotion = RunNoteTheme.reduceMotion
    val glassTier = RunNoteTheme.glassTier
    val haptic = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()
    val fontScale = LocalDensity.current.fontScale

    if (fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE) {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            options.forEach { option ->
                RunNoteFilterChip(
                    label = option.label,
                    selected = option.value == selectedValue,
                    enabled = enabled,
                    onClick = { onSelect(option.value) },
                    modifier = option.testTag?.let { Modifier.testTag(it) } ?: Modifier,
                )
            }
        }
        return
    }

    val selectedIndex = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    val latestOptions by rememberUpdatedState(options)
    val latestOnSelect by rememberUpdatedState(onSelect)

    var scrubbing by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex) }
    var dragVelocityNorm by remember { mutableFloatStateOf(0f) }
    val slideOffset = remember { Animatable(selectedIndex.toFloat()) }

    LaunchedEffect(selectedIndex, scrubbing, reduceMotion) {
        if (!scrubbing) {
            hoveredIndex = selectedIndex
            if (reduceMotion) {
                slideOffset.snapTo(selectedIndex.toFloat())
            } else {
                slideOffset.animateTo(
                    targetValue = selectedIndex.toFloat(),
                    animationSpec = spring(
                        dampingRatio = RunNoteTheme.motion.glassLensDampingRatio,
                        stiffness = RunNoteTheme.motion.glassLensStiffness,
                    ),
                )
            }
        }
    }

    val liftProgress by animateFloatAsState(
        targetValue = if (scrubbing && glassTier.isGlassActive && !reduceMotion) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 440f),
        label = "glass_seg_lift",
    )
    val stretch by animateFloatAsState(
        targetValue = if (scrubbing && !reduceMotion) dragVelocityNorm else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.62f, stiffness = 400f),
        label = "glass_seg_stretch",
    )

    val outerShape = RunNoteTheme.androidShapes.full
    val pad = RunNoteTheme.androidSpacing.space1
    val barHeight = RunNoteTheme.dimens.touchMin

    RunNoteGlassSurface(
        recipe = GlassRecipe.Chrome,
        shape = outerShape,
        baseColor = RunNoteCardDefaults.wellColor(),
        shadowElevation = RunNoteTheme.androidElevation.level1,
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight),
    ) {
        RunNoteGlassBackdropHost(
            modifier = Modifier.fillMaxSize(),
            invalidationSignal = { slideOffset.value },
            captureEnabled = scrubbing && glassTier.usesLiveBackdrop,
            backdropContent = {
                BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .pointerInput(enabled, options.size) {
                    if (!enabled || options.size <= 1) return@pointerInput
                    val slop = viewConfig.touchSlop * 0.55f
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downX = down.position.x
                        val downY = down.position.y
                        var lastX = downX
                        var grabbed = false
                        val segW = (size.width.toFloat() / latestOptions.size).coerceAtLeast(1f)
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.changedToUpIgnoreConsumed()) {
                                    if (grabbed) {
                                        change.consume()
                                        val finalIdx = hoveredIndex.coerceIn(0, latestOptions.lastIndex)
                                        latestOnSelect(latestOptions[finalIdx].value)
                                    }
                                    break
                                }
                                val dx = change.position.x - downX
                                val dy = change.position.y - downY
                                if (!grabbed) {
                                    if (abs(dy) > viewConfig.touchSlop && abs(dy) > abs(dx) * 1.15f) break
                                    if (abs(dx) > slop && abs(dx) >= abs(dy)) {
                                        grabbed = true
                                        scrubbing = true
                                    }
                                }
                                if (grabbed) {
                                    change.consume()
                                    val stepDelta = change.position.x - lastX
                                    lastX = change.position.x
                                    dragVelocityNorm = (stepDelta / segW).coerceIn(-1f, 1f)
                                    val pos = ((change.position.x / segW) - 0.5f)
                                        .coerceIn(0f, latestOptions.lastIndex.toFloat())
                                    scope.launch { slideOffset.snapTo(pos) }
                                    val nextIdx = pos.roundToInt().coerceIn(0, latestOptions.lastIndex)
                                    if (nextIdx != hoveredIndex) {
                                        hoveredIndex = nextIdx
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }
                        } finally {
                            scrubbing = false
                            dragVelocityNorm = 0f
                        }
                    }
                },
        ) {
            val segWidthDp = maxWidth / options.size
            val density = LocalDensity.current
            val segWidthPx = with(density) { segWidthDp.toPx() }
            val lensScaleX = 1f + 0.04f * liftProgress + 0.05f * abs(stretch)
            val lensScaleY = 1f + 0.04f * liftProgress - 0.03f * abs(stretch)

            // Sliding Liquid Glass Lens / Loupe capsule behind active segment
            Box(
                modifier = Modifier
                    .offset { IntOffset((slideOffset.value * segWidthPx).roundToInt(), 0) }
                    .width(segWidthDp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = lensScaleX
                        scaleY = lensScaleY
                    },
            ) {
                val lensColor = if (glassTier.isGlassActive) {
                    if (isDark) {
                        scheme.primaryContainer.copy(alpha = 0.72f)
                    } else {
                        RunNoteCardDefaults.containerColor().copy(alpha = 0.92f)
                    }
                } else {
                    scheme.secondaryContainer
                }
                val lensBorder = if (glassTier.isGlassActive) {
                    BorderStroke(
                        RunNoteTheme.borders.hairline,
                        lerp(scheme.primary, Color.White, if (isDark) 0.25f else 0.55f).copy(alpha = 0.65f),
                    )
                } else {
                    BorderStroke(RunNoteTheme.borders.hairline, scheme.outlineVariant)
                }
                Surface(
                    shape = outerShape,
                    color = lensColor,
                    border = lensBorder,
                    shadowElevation = if (liftProgress > 0.1f) {
                        RunNoteTheme.androidElevation.level2
                    } else {
                        RunNoteTheme.androidElevation.level1
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {}
            }

            // Foreground segment buttons
            Row(modifier = Modifier.fillMaxSize()) {
                options.forEachIndexed { idx, option ->
                    val isActive = if (scrubbing) idx == hoveredIndex else idx == selectedIndex
                    val textColor by animateColorAsState(
                        targetValue = if (isActive) {
                            if (isDark) scheme.onPrimaryContainer else scheme.primary
                        } else {
                            scheme.onSurfaceVariant
                        },
                        animationSpec = if (reduceMotion) snap() else tween(RunNoteTheme.motion.chartSelectionMs),
                        label = "glass_seg_label_$idx",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(outerShape)
                            .clickable(enabled = enabled, role = Role.Tab) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(option.value)
                            }
                            .semantics { selected = option.value == selectedValue }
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
                        )
                    }
                }
            }
        }
            },
            overlayContent = {
                if (liftProgress > 0.01f) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(pad),
                    ) {
                        val segWidthDp = maxWidth / options.size
                        val density = LocalDensity.current
                        val segWidthPx = with(density) { segWidthDp.toPx() }
                        val loupeScaleX = 1f + 0.06f * liftProgress + 0.06f * abs(stretch)
                        val loupeScaleY = 1f + 0.06f * liftProgress - 0.04f * abs(stretch)
                        RunNoteGlassSurface(
                            recipe = GlassRecipe.Loupe,
                            shape = outerShape,
                            tintAccent = scheme.primary,
                            opticalStrength = liftProgress,
                            lightShift = stretch * 0.45f,
                            shadowElevation = RunNoteTheme.androidElevation.level2,
                            modifier = Modifier
                                .offset { IntOffset((slideOffset.value * segWidthPx).roundToInt(), 0) }
                                .width(segWidthDp)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    scaleX = loupeScaleX
                                    scaleY = loupeScaleY
                                },
                        ) {}
                    }
                }
            },
        )
    }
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
    val shape = RunNoteTheme.androidShapes.small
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
