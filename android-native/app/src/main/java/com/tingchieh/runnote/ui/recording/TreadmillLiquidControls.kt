package com.tingchieh.runnote.ui.recording

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.recording.ManualActivityDraft
import com.tingchieh.runnote.recording.TreadmillMath
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteGlassReadoutChip
import com.tingchieh.runnote.ui.components.RunNoteTintedStatusPill
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.RunNoteGlassBackdropHost
import com.tingchieh.runnote.ui.glass.RunNoteGlassSurface
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidRadius
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val SLIDER_HOLD_ENGAGE_MS = 95L
private const val SLIDER_TAP_BLOOM_MS = 210L

/** Pure-Canvas vector treadmill icon matching the Editorial Bento iconography. */
@Composable
fun TreadmillVectorGlyph(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val strokeWidthDp = RunNoteTheme.borders.rule
    Canvas(modifier = modifier.clearAndSetSemantics {}) {
        val w = size.width
        val h = size.height
        val sw = (strokeWidthDp.toPx() * 1.05f).coerceAtLeast(1.5f)
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Base belt & angled console column
        val frame = Path().apply {
            moveTo(w * 0.14f, h * 0.72f)
            lineTo(w * 0.68f, h * 0.72f)
            lineTo(w * 0.84f, h * 0.24f)
        }
        drawPath(frame, color = tint, style = stroke)
        // Console handrail
        drawLine(
            color = tint,
            start = Offset(w * 0.68f, h * 0.24f),
            end = Offset(w * 0.88f, h * 0.24f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
        // Floor bar
        drawLine(
            color = tint,
            start = Offset(w * 0.18f, h * 0.86f),
            end = Offset(w * 0.66f, h * 0.86f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
        // Runner stride motif above belt
        drawCircle(
            color = tint,
            radius = sw * 0.95f,
            center = Offset(w * 0.44f, h * 0.28f),
        )
        val stride = Path().apply {
            moveTo(w * 0.30f, h * 0.56f)
            lineTo(w * 0.42f, h * 0.41f)
            lineTo(w * 0.52f, h * 0.48f)
            lineTo(w * 0.60f, h * 0.38f)
        }
        drawPath(stride, color = tint, style = stroke)
    }
}

/** Crisp two-bar vector Pause glyph matching RunNote's icon stroke language. */
@Composable
fun TreadmillPauseGlyph(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.clearAndSetSemantics {}) {
        val barW = (size.width * 0.24f).coerceAtLeast(2f)
        val barH = size.height * 0.72f
        val top = (size.height - barH) / 2f
        val corner = CornerRadius(barW / 2f, barW / 2f)
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.20f, top),
            size = Size(barW, barH),
            cornerRadius = corner,
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.80f - barW, top),
            size = Size(barW, barH),
            cornerRadius = corner,
        )
    }
}

/** Animated live recording dot or paused icon badge for [TreadmillActivePage] top bar. */
@Composable
fun TreadmillPhaseIndicatorBadge(
    isRecording: Boolean,
    accent: Color,
    pausedTone: Color,
    ink: Color,
    surface: Color,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = RunNoteTheme.reduceMotion
    val pulseAlpha = if (isRecording && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "tm_live_pulse")
        val anim by transition.animateFloat(
            initialValue = 0.16f,
            targetValue = 0.40f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "tm_live_pulse_alpha",
        )
        anim
    } else {
        0.24f
    }
    val badgeBg by animateColorAsState(
        targetValue = if (isRecording) {
            lerp(surface, accent, 0.14f)
        } else {
            lerp(surface, pausedTone, 0.22f)
        },
        animationSpec = if (reduceMotion) snap() else tween(220),
        label = "tm_phase_badge_bg",
    )
    Box(
        modifier = modifier
            .size(RunNoteTheme.androidSpacing.space6)
            .background(badgeBg, RunNoteTheme.androidShapes.full),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = isRecording,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.78f, animationSpec = tween(200))) togetherWith
                        (fadeOut(tween(130)) + scaleOut(targetScale = 0.78f, animationSpec = tween(130)))
                }
            },
            label = "tm_phase_badge_icon",
        ) { live ->
            if (live) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(color = accent.copy(alpha = pulseAlpha), radius = size.minDimension * 0.38f, center = center)
                    drawCircle(color = accent, radius = size.minDimension * 0.20f, center = center)
                }
            } else {
                TreadmillPauseGlyph(
                    tint = lerp(ink, pausedTone, 0.18f),
                    modifier = Modifier.size(RunNoteTheme.androidSpacing.space3),
                )
            }
        }
    }
}

/** Minimal vector screen-awake sun/bulb glyph for the [TreadmillActivePage] keep-awake toggle. */
@Composable
fun TreadmillKeepAwakeGlyph(
    awake: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val hairlineDp = RunNoteTheme.borders.hairline
    Canvas(modifier = modifier.clearAndSetSemantics {}) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.22f
        val sw = (hairlineDp.toPx() * 1.45f).coerceAtLeast(1.6f)
        if (awake) {
            drawCircle(color = tint, radius = r, center = Offset(cx, cy))
            val inner = size.minDimension * 0.34f
            val outer = size.minDimension * 0.47f
            for (i in 0 until 8) {
                val angle = i * (Math.PI / 4.0)
                val cosA = kotlin.math.cos(angle).toFloat()
                val sinA = kotlin.math.sin(angle).toFloat()
                drawLine(
                    color = tint,
                    start = Offset(cx + cosA * inner, cy + sinA * inner),
                    end = Offset(cx + cosA * outer, cy + sinA * outer),
                    strokeWidth = sw,
                    cap = StrokeCap.Round,
                )
            }
        } else {
            drawCircle(
                color = tint,
                radius = size.minDimension * 0.28f,
                center = Offset(cx, cy),
                style = Stroke(width = sw),
            )
            drawLine(
                color = tint,
                start = Offset(size.width * 0.18f, size.height * 0.82f),
                end = Offset(size.width * 0.82f, size.height * 0.18f),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** Circular floating Liquid Glass top-bar icon button (48dp touch target, 36dp visual capsule). */
@Composable
fun TreadmillGlassIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
) {
    val visualSize = RunNoteTheme.dimens.topBarPillHeight
    Box(
        modifier = modifier.defaultMinSize(
            minWidth = RunNoteTheme.touchTargets.minAndroid,
            minHeight = RunNoteTheme.touchTargets.minAndroid,
        ),
        contentAlignment = Alignment.Center,
    ) {
        RunNoteGlassSurface(
            recipe = GlassRecipe.MapOverlay,
            shape = RunNoteTheme.androidShapes.full,
            baseColor = RunNoteCardDefaults.containerColor(),
            shadowElevation = RunNoteTheme.androidElevation.level1,
            modifier = Modifier.size(visualSize),
        ) {
            IconButton(
                onClick = onClick,
                enabled = enabled,
                modifier = Modifier.fillMaxSize(),
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = contentDescription,
                    tint = tint,
                    modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                )
            }
        }
    }
}

/** Subtle concentric track-arc background wash behind the PreRun Liquid Glass header. */
@Composable
fun TreadmillHeaderTrackWash(modifier: Modifier = Modifier) {
    val isDark = RunNoteTheme.isDark
    val primary = MaterialTheme.colorScheme.primary
    val accent = RunNoteTheme.fixed.wellbeingSleep
    val strokeDp = RunNoteTheme.borders.hairline
    Canvas(modifier = modifier.clearAndSetSemantics {}) {
        val w = size.width
        val h = size.height
        val cx = w * 0.72f
        val cy = h * 0.24f
        val washRadius = minOf(w * 0.56f, (h - cy).coerceAtLeast(1f) * 0.96f)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    primary.copy(alpha = if (isDark) 0.14f else 0.11f),
                    primary.copy(alpha = if (isDark) 0.04f else 0.03f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = washRadius,
            ),
        )
        val strokePx = strokeDp.toPx() * 1.25f
        val maxRy = (h - cy).coerceAtLeast(1f) * 0.78f
        listOf(0.40f to primary, 0.29f to accent, 0.19f to primary).forEach { (factor, color) ->
            val rx = w * factor
            val ry = (h * factor * 0.85f).coerceAtMost(maxRy)
            drawOval(
                color = color.copy(alpha = if (isDark) 0.16f else 0.11f),
                topLeft = Offset(cx - rx, cy - ry),
                size = Size(rx * 2f, ry * 2f),
                style = Stroke(width = strokePx),
            )
        }
    }
}

/**
 * Thick tactile liquid-pill slider matching the Check-In slider family:
 * clean resting liquid fill with embedded white grip bar (no resting bubble),
 * instant press-down crystal Liquid Glass Loupe bloom with optical edge magnification,
 * and optional floating [RunNoteGlassReadoutChip] above the thumb while active.
 */
@Composable
fun TreadmillLiquidSlider(
    label: String,
    valueText: String,
    fraction: Float,
    tone: Color,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    readoutText: String? = null,
    enabled: Boolean = true,
    steps: Int = 0,
    wellColor: Color = RunNoteCardDefaults.wellColor(),
    faceColor: Color = RunNoteCardDefaults.containerColor(),
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    dotColorBase: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    currentValue: Float = fraction,
    onSetAccessibleValue: ((Float) -> Boolean)? = null,
) {
    val isDark = RunNoteTheme.isDark
    val reduceMotion = RunNoteTheme.reduceMotion
    val glassTier = RunNoteTheme.glassTier
    val glassActive = glassTier.isGlassActive
    val disabledAlpha = RunNoteTheme.opacity.disabled
    val haptic = LocalHapticFeedback.current
    val clamped = fraction.coerceIn(0f, 1f)

    var pressing by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var tapBloomToken by remember { mutableLongStateOf(0L) }
    var tapBlooming by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(clamped) }
    var dragSpeedRatio by remember { mutableFloatStateOf(0f) }
    var dragDirection by remember { mutableFloatStateOf(0f) }
    var lastDragMoveMs by remember { mutableLongStateOf(0L) }
    var lastStepIndex by remember { mutableStateOf(-1) }
    val latestOnFraction by rememberUpdatedState(onFractionChange)

    SideEffect {
        if (!dragging) dragFraction = clamped
    }
    LaunchedEffect(enabled) {
        if (!enabled) {
            pressing = false
            dragging = false
            tapBlooming = false
            dragSpeedRatio = 0f
            dragDirection = 0f
        }
    }
    LaunchedEffect(tapBloomToken) {
        if (tapBloomToken > 0L && glassActive && !reduceMotion) {
            tapBlooming = true
            delay(SLIDER_TAP_BLOOM_MS)
            tapBlooming = false
        }
    }
    LaunchedEffect(dragging, lastDragMoveMs) {
        if (dragging && abs(dragSpeedRatio) > 0.01f) {
            delay(60L)
            dragSpeedRatio = 0f
            dragDirection = 0f
        }
    }

    val targetFraction = if (dragging && !reduceMotion) dragFraction else clamped
    val shown by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = when {
            reduceMotion -> snap()
            dragging -> spring(dampingRatio = 0.85f, stiffness = 1400f)
            else -> spring(dampingRatio = 0.72f, stiffness = 460f)
        },
        label = "tm_slider_val",
    )
    val bloomActive = (pressing || dragging || tapBlooming) && glassActive && !reduceMotion
    val lensProgress by animateFloatAsState(
        targetValue = if (bloomActive) 1f else 0f,
        animationSpec = if (reduceMotion || !glassActive) {
            snap()
        } else if (bloomActive) {
            spring(dampingRatio = 0.74f, stiffness = 460f)
        } else {
            spring(dampingRatio = 0.84f, stiffness = 340f)
        },
        label = "tm_slider_loupe",
    )
    val trackBreath by animateFloatAsState(
        targetValue = if ((pressing || dragging) && !reduceMotion) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "tm_slider_breath",
    )
    val stretchFraction by animateFloatAsState(
        targetValue = if (dragging && glassActive && !reduceMotion) dragSpeedRatio else 0f,
        animationSpec = if (reduceMotion || !glassActive) snap() else spring(dampingRatio = 0.54f, stiffness = 420f),
        label = "tm_slider_stretch",
    )
    val shimmerShift by animateFloatAsState(
        targetValue = if (dragging && glassActive && !reduceMotion) dragDirection else 0f,
        animationSpec = if (reduceMotion || !glassActive) snap() else spring(dampingRatio = 0.72f, stiffness = 340f),
        label = "tm_slider_shimmer",
    )

    val touchHeightDp = RunNoteTheme.dimens.touchMin
    val verticalInsetDp = RunNoteTheme.androidSpacing.space1
    val cornerRadiusDp = RunNoteTheme.androidSpacing.space3
    val handleWidthDp = RunNoteTheme.androidSpacing.space1
    val handleInsetDp = RunNoteTheme.androidSpacing.space2
    val hairlineDp = RunNoteTheme.borders.hairline
    val ruleDp = RunNoteTheme.borders.rule
    val maxStretchDp = RunNoteTheme.dimens.glassSliderMaxStretch

    fun pick(x: Float, width: Int, inset: Float) {
        val usable = (width - 2f * inset).coerceAtLeast(1f)
        val raw = ((x - inset) / usable).coerceIn(0f, 1f)
        dragFraction = raw
        if (steps > 0) {
            val stepIdx = (raw * steps).roundToInt().coerceIn(0, steps)
            if (stepIdx != lastStepIndex) {
                lastStepIndex = stepIdx
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
        latestOnFraction(raw)
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val totalWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val touchHeightPx = with(density) { touchHeightDp.toPx() }.coerceAtLeast(1f)
        val hairlinePx = with(density) { hairlineDp.toPx() }
        val rulePx = with(density) { ruleDp.toPx() }
        val vPadPx = with(density) { verticalInsetDp.toPx() } + hairlinePx * (1f - trackBreath)
        val trackHeightPx = (touchHeightPx - vPadPx * 2f).coerceAtLeast(rulePx * 4f)
        val handleWPx = with(density) { handleWidthDp.toPx() }
        val handleInsetPx = with(density) { handleInsetDp.toPx() }
        val handleHPx = trackHeightPx * 0.46f
        val minStubWidthPx = handleInsetPx * 2f + handleWPx * 2.2f
        val fillRightPx = minStubWidthPx + (totalWidthPx - minStubWidthPx).coerceAtLeast(0f) * shown
        val restHandleX = (fillRightPx - handleInsetPx - handleWPx / 2f)
            .coerceIn(handleInsetPx, (totalWidthPx - handleInsetPx).coerceAtLeast(handleInsetPx))

        val p = lensProgress.coerceAtLeast(0f)
        val pClamped = p.coerceIn(0f, 1f)
        val glassAlpha = (pClamped * pClamped * (3f - 2f * pClamped)).coerceIn(0f, 1f)
        val stretchPx = with(density) { maxStretchDp.toPx() } * stretchFraction * pClamped

        // Keep Loupe strictly inside the opaque 48dp backdrop box so live Snell refraction never
        // touches transparent edges or HWUI shadow cutouts.
        val liftW = (trackHeightPx * 1.38f + stretchPx).coerceAtMost(totalWidthPx)
        val liftH = (touchHeightPx - rulePx * 1.5f)
            .coerceAtMost(trackHeightPx * 1.12f) * (1f - 0.08f * stretchFraction * pClamped)
        val startW = liftW * 0.56f
        val startH = liftH * 0.64f
        val loupeW = (startW + (liftW - startW) * p).coerceIn(startW, totalWidthPx)
        val loupeH = (startH + (liftH - startH) * p).coerceIn(startH, touchHeightPx - rulePx)
        val halfW = loupeW / 2f
        val liftedCx = fillRightPx.coerceIn(halfW, (totalWidthPx - halfW).coerceAtLeast(halfW))
        val cx = restHandleX + (liftedCx - restHandleX) * pClamped
        val loupeLeft = (cx - halfW).coerceIn(0f, (totalWidthPx - loupeW).coerceAtLeast(0f))
        val loupeTop = ((touchHeightPx - loupeH) / 2f).coerceAtLeast(0f)
        val showReadout = (pressing || dragging) && !readoutText.isNullOrBlank()
        var chipWidthPx by remember { mutableIntStateOf(0) }
        var chipHeightPx by remember { mutableIntStateOf(0) }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(touchHeightDp)
                .alpha(if (enabled) 1f else disabledAlpha)
                .clearAndSetSemantics {
                    contentDescription = label
                    stateDescription = valueText
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = currentValue.coerceIn(valueRange.start, valueRange.endInclusive),
                        range = valueRange,
                        steps = steps,
                    )
                    if (enabled) {
                        setProgress { target ->
                            if (onSetAccessibleValue != null) {
                                onSetAccessibleValue(target)
                            } else {
                                val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
                                latestOnFraction(((target - valueRange.start) / span).coerceIn(0f, 1f))
                                true
                            }
                        }
                    } else {
                        disabled()
                    }
                }
                .pointerInput(enabled, steps) {
                    if (!enabled) return@pointerInput
                    val inset = size.height * 0.25f
                    val stretchNorm = maxStretchDp.toPx().coerceAtLeast(1f) * 3f
                    val slop = viewConfiguration.touchSlop
                    val horizontalPickupSlop = slop * 0.45f

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        val pointerId: PointerId = down.id
                        val downPos = down.position
                        val downTime = down.uptimeMillis
                        pressing = true
                        dragSpeedRatio = 0f
                        dragDirection = 0f
                        var engaged = false
                        var cancelledToScroll = false
                        var lastX = downPos.x
                        var remainingMs = SLIDER_HOLD_ENGAGE_MS

                        try {
                            while (!engaged && !cancelledToScroll) {
                                val event = withTimeoutOrNull(remainingMs) {
                                    awaitPointerEvent(PointerEventPass.Main)
                                }
                                if (event == null) {
                                    engaged = true
                                    dragging = true
                                    pick(lastX, size.width, inset)
                                    break
                                }
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                remainingMs = (SLIDER_HOLD_ENGAGE_MS - (change.uptimeMillis - downTime)).coerceAtLeast(1L)
                                if (change.isConsumed) {
                                    cancelledToScroll = true
                                    break
                                }
                                if (change.changedToUpIgnoreConsumed()) {
                                    change.consume()
                                    pick(change.position.x, size.width, inset)
                                    tapBloomToken += 1L
                                    break
                                }
                                val dx = change.position.x - downPos.x
                                val dy = change.position.y - downPos.y
                                lastX = change.position.x
                                if (abs(dy) > slop && abs(dy) > abs(dx) * 1.15f) {
                                    cancelledToScroll = true
                                    break
                                }
                                if (abs(dx) > horizontalPickupSlop && abs(dx) >= abs(dy)) {
                                    engaged = true
                                    dragging = true
                                    change.consume()
                                    pick(change.position.x, size.width, inset)
                                }
                            }
                            if (engaged) {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (change.changedToUpIgnoreConsumed()) {
                                        change.consume()
                                        break
                                    }
                                    val stepDx = change.position.x - lastX
                                    lastX = change.position.x
                                    if (abs(stepDx) > 0.25f) {
                                        change.consume()
                                        dragSpeedRatio = (abs(stepDx) / stretchNorm).coerceIn(0f, 1f)
                                        dragDirection = (stepDx / stretchNorm).coerceIn(-1f, 1f)
                                        lastDragMoveMs = change.uptimeMillis
                                        pick(change.position.x, size.width, inset)
                                    }
                                }
                            }
                        } finally {
                            pressing = false
                            dragging = false
                            dragSpeedRatio = 0f
                            dragDirection = 0f
                        }
                    }
                },
        ) {
            RunNoteGlassBackdropHost(
                modifier = Modifier.fillMaxSize(),
                invalidationSignal = { Triple(shown, lensProgress, stretchFraction) },
                captureEnabled = (bloomActive || p > 0.008f) && glassTier.usesLiveBackdrop,
                backdropContent = {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(faceColor),
                    ) {
                        val w = size.width
                        val vPad = vPadPx
                        val h = (size.height - vPad * 2f).coerceAtLeast(rulePx * 4f)
                        val top = vPad
                        val cornerPx = cornerRadiusDp.toPx().coerceAtMost(h / 2f)
                        val corner = CornerRadius(cornerPx, cornerPx)
                        val y = top + h / 2f

                        val trackTopLeft = Offset(0f, top)
                        val trackSize = Size(w, h)
                        val trackPath = Path().apply {
                            addRoundRect(RoundRect(Rect(trackTopLeft, trackSize), corner))
                        }

                        // 1. Recessed rounded well (composited over faceColor so alpha is always opaque)
                        drawRoundRect(color = wellColor, topLeft = trackTopLeft, size = trackSize, cornerRadius = corner)
                        drawRoundRect(
                            color = borderColor.copy(alpha = borderColor.alpha * if (isDark) 0.55f else 0.72f),
                            topLeft = Offset(hairlinePx / 2f, top + hairlinePx / 2f),
                            size = Size(w - hairlinePx, h - hairlinePx),
                            cornerRadius = corner,
                            style = Stroke(width = hairlinePx),
                        )

                        // 2. Anchor dots
                        val fillRight = minStubWidthPx + (w - minStubWidthPx).coerceAtLeast(0f) * shown
                        val dotInset = h * 0.40f
                        val dotSpan = (w - dotInset * 2f).coerceAtLeast(1f)
                        val dotRadius = rulePx * 0.90f
                        val dotColor = lerp(dotColorBase, tone, 0.32f).copy(alpha = if (isDark) 0.28f else 0.24f)
                        listOf(0.25f, 0.50f, 0.75f, 1f).forEach { stop ->
                            val stopX = dotInset + dotSpan * stop
                            if (stopX > fillRight + dotRadius * 2.5f) {
                                drawCircle(color = dotColor, radius = dotRadius, center = Offset(stopX, y))
                            }
                        }

                        // 3. Liquid gradient fill
                        val safeWell = if (wellColor.alpha < 0.99f) {
                            lerp(faceColor, wellColor.copy(alpha = 1f), wellColor.alpha)
                        } else {
                            wellColor
                        }
                        val fillStart = lerp(safeWell, tone, if (isDark) 0.48f else 0.42f)
                        val fillBrush = Brush.horizontalGradient(
                            colors = listOf(fillStart, tone),
                            startX = 0f,
                            endX = fillRight.coerceAtLeast(1f),
                        )
                        clipPath(trackPath) {
                            drawRoundRect(
                                brush = fillBrush,
                                topLeft = trackTopLeft,
                                size = Size(fillRight.coerceAtLeast(minStubWidthPx), h),
                                cornerRadius = corner,
                            )
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color.White.copy(alpha = if (isDark) 0.16f else 0.26f), Color.Transparent),
                                    startY = top,
                                    endY = top + h * 0.50f,
                                ),
                                topLeft = trackTopLeft,
                                size = Size(fillRight.coerceAtLeast(minStubWidthPx), h * 0.50f),
                                cornerRadius = corner,
                            )
                        }
                    }
                },
                overlayContent = {
                    // 4. Genuine GPU AGSL Liquid Glass Loupe refracting the live track boundary on touch/drag
                    if (glassActive && p > 0.008f) {
                        val loupeWidthDp = with(density) { loupeW.toDp() }
                        val loupeHeightDp = with(density) { loupeH.toDp() }
                        RunNoteGlassSurface(
                            recipe = GlassRecipe.Loupe,
                            shape = RunNoteTheme.androidShapes.full,
                            baseColor = faceColor,
                            tintAccent = tone,
                            shadowElevation = RunNoteTheme.androidElevation.level2,
                            cornerRadiusHint = loupeHeightDp * 0.5f,
                            opticalStrength = glassAlpha,
                            lightShift = shimmerShift * 0.45f,
                            modifier = Modifier
                                .offset { IntOffset(loupeLeft.roundToInt(), loupeTop.roundToInt()) }
                                .size(width = loupeWidthDp, height = loupeHeightDp)
                                .graphicsLayer {
                                    alpha = (pClamped / 0.16f).coerceIn(0f, 1f)
                                },
                        ) {}
                    }

                    // 5. Single continuous vertical grip bar on top (clean at rest, zero double-bar inside Loupe)
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val y = size.height / 2f
                        val coreW = handleWPx * (1f + 0.18f * pClamped)
                        val coreH = handleHPx * (1f + 0.16f * pClamped)
                        val coreCorner = CornerRadius(coreW / 2f, coreW / 2f)
                        drawRoundRect(
                            color = Color.Black.copy(alpha = 0.14f + 0.06f * glassAlpha),
                            topLeft = Offset(cx - coreW / 2f, y - coreH / 2f + hairlinePx),
                            size = Size(coreW, coreH),
                            cornerRadius = coreCorner,
                        )
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.94f + 0.04f * glassAlpha),
                            topLeft = Offset(cx - coreW / 2f, y - coreH / 2f),
                            size = Size(coreW, coreH),
                            cornerRadius = coreCorner,
                        )
                    }
                },
            )
        }

        // Floating Liquid Glass Readout Chip centered accurately above the active Loupe
        val chipGapPx = with(density) { RunNoteTheme.androidSpacing.space1.toPx() }
        val fallbackOffsetY = with(density) { (RunNoteTheme.androidSpacing.space8 + RunNoteTheme.androidSpacing.space1).toPx() }
        val chipX = if (chipWidthPx > 0) {
            (cx - chipWidthPx / 2f).coerceIn(0f, (totalWidthPx - chipWidthPx).coerceAtLeast(0f))
        } else {
            0f
        }
        val chipY = if (chipHeightPx > 0) {
            -(chipHeightPx + chipGapPx)
        } else {
            -fallbackOffsetY
        }
        AnimatedVisibility(
            visible = showReadout,
            enter = if (reduceMotion) fadeIn(snap()) else fadeIn() + scaleIn(initialScale = 0.90f),
            exit = if (reduceMotion) fadeOut(snap()) else fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .offset { IntOffset(chipX.roundToInt(), chipY.roundToInt()) }
                .onSizeChanged {
                    chipWidthPx = it.width
                    chipHeightPx = it.height
                },
        ) {
            RunNoteGlassReadoutChip {
                Text(
                    text = readoutText.orEmpty(),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Interactive horizontal treadmill distance ruler dial:
 * clean hairline reticle at rest; pressing or swiping left/right pans ticks smoothly in 0.01 km
 * steps and immediately blooms a crystal [GlassRecipe.Loupe] magnifying capsule over the center.
 */
@Composable
fun TreadmillDistanceRulerDial(
    distanceKm: Double,
    onDistanceKmChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = RunNoteTheme.isDark
    val reduceMotion = RunNoteTheme.reduceMotion
    val glassTier = RunNoteTheme.glassTier
    val haptic = LocalHapticFeedback.current
    val latestDistance by rememberUpdatedState(distanceKm)
    val latestOnChange by rememberUpdatedState(onDistanceKmChange)

    var scrubbing by remember { mutableStateOf(false) }
    var dragDirection by remember { mutableFloatStateOf(0f) }
    var lastTenthTick by remember { mutableStateOf((distanceKm * 10.0).roundToInt()) }

    val loupeProgress by animateFloatAsState(
        targetValue = if (scrubbing && glassTier.isGlassActive && !reduceMotion) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else if (scrubbing) {
            spring(dampingRatio = 0.74f, stiffness = 440f)
        } else {
            spring(dampingRatio = 0.84f, stiffness = 360f)
        },
        label = "dial_loupe_progress",
    )

    val dialHeight = RunNoteTheme.dimens.touchMin
    val loupeWidth = RunNoteTheme.androidSpacing.space12 + RunNoteTheme.androidSpacing.space4
    val loupeHeight = dialHeight
    val wellColor = RunNoteCardDefaults.wellColor()
    val cardFace = RunNoteCardDefaults.containerColor()
    val cornerDp = RunNoteTheme.androidSpacing.space3
    val hairlineDp = RunNoteTheme.borders.hairline
    val ruleDp = RunNoteTheme.borders.rule
    val tickStepSpacingDp = RunNoteTheme.androidSpacing.space2

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(dialHeight)
            .semantics {
                contentDescription = "滑动调整跑步机距离"
                stateDescription = String.format(Locale.ROOT, "%.2f 公里", distanceKm)
            }
            .testTag("treadmill_distance_dial"),
        contentAlignment = Alignment.Center,
    ) {
        RunNoteGlassBackdropHost(
            modifier = Modifier.fillMaxSize(),
            invalidationSignal = { Pair(distanceKm, loupeProgress) },
            captureEnabled = (scrubbing || loupeProgress > 0.008f) && glassTier.usesLiveBackdrop,
            backdropContent = {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(cardFace)
                        .pointerInput(enabled) {
                            if (!enabled) return@pointerInput
                            val slop = viewConfiguration.touchSlop
                            val pxPerTenthKm = tickStepSpacingDp.toPx() * 2f
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = true)
                                val downPos = down.position
                                var engaged = false
                                var cancelled = false
                                var lastX = downPos.x
                                var accumKm = latestDistance
                                scrubbing = true
                                try {
                                    while (!engaged && !cancelled) {
                                        val event = awaitPointerEvent(PointerEventPass.Main)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (change.isConsumed || change.changedToUpIgnoreConsumed()) {
                                            cancelled = true
                                            break
                                        }
                                        val dx = change.position.x - downPos.x
                                        val dy = change.position.y - downPos.y
                                        if (abs(dy) > slop && abs(dy) > abs(dx) * 1.15f) {
                                            cancelled = true
                                            break
                                        }
                                        if (abs(dx) > slop * 0.35f && abs(dx) >= abs(dy)) {
                                            engaged = true
                                            change.consume()
                                            lastX = change.position.x
                                        }
                                    }
                                    if (engaged) {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Main)
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (change.changedToUpIgnoreConsumed()) {
                                                change.consume()
                                                break
                                            }
                                            val dx = change.position.x - lastX
                                            lastX = change.position.x
                                            if (abs(dx) > 0.25f) {
                                                change.consume()
                                                // Pulling tape left increases distance, like spinning a physical ruler.
                                                val deltaKm = -(dx / pxPerTenthKm) * 0.1
                                                accumKm = (accumKm + deltaKm).coerceIn(
                                                    TreadmillMath.MIN_DISTANCE_KM,
                                                    TreadmillMath.MAX_DISTANCE_KM,
                                                )
                                                dragDirection = (dx / pxPerTenthKm).coerceIn(-1f, 1f)
                                                val rounded = TreadmillMath.roundDistanceKm(accumKm)
                                                val tenth = (rounded * 10.0).roundToInt()
                                                if (tenth != lastTenthTick) {
                                                    lastTenthTick = tenth
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                latestOnChange(rounded)
                                            }
                                        }
                                    }
                                } finally {
                                    scrubbing = false
                                    dragDirection = 0f
                                }
                            }
                        },
                ) {
                    val w = size.width
                    val h = size.height
                    val cornerPx = cornerDp.toPx()
                    val corner = CornerRadius(cornerPx, cornerPx)
                    val hairlinePx = hairlineDp.toPx()
                    val rulePx = ruleDp.toPx()
                    val trackPath = Path().apply {
                        addRoundRect(RoundRect(Rect(Offset.Zero, size), corner))
                    }

                    drawRoundRect(color = wellColor, cornerRadius = corner)
                    drawRoundRect(
                        color = scheme.outlineVariant.copy(alpha = if (isDark) 0.55f else 0.72f),
                        topLeft = Offset(hairlinePx / 2f, hairlinePx / 2f),
                        size = Size(w - hairlinePx, h - hairlinePx),
                        cornerRadius = corner,
                        style = Stroke(width = hairlinePx),
                    )

                    // Draw fine 0.05 km ticks scrolling past center
                    val centerX = w / 2f
                    val stepPx = tickStepSpacingDp.toPx()
                    val centerTickUnits = distanceKm * 20.0 // 1 unit = 0.05 km
                    val halfCount = ((w / 2f) / stepPx).toInt() + 2
                    val startUnit = floor(centerTickUnits).toInt() - halfCount
                    val endUnit = floor(centerTickUnits).toInt() + halfCount
                    val bottomY = h - rulePx * 2.5f

                    clipPath(trackPath) {
                        for (u in startUnit..endUnit) {
                            if (u < 0) continue
                            val x = centerX + ((u - centerTickUnits) * stepPx).toFloat()
                            if (x < -stepPx || x > w + stepPx) continue
                            val isMajor = u % 10 == 0 // 0.5 km
                            val isMid = !isMajor && u % 2 == 0 // 0.1 km
                            val tickH = when {
                                isMajor -> h * 0.48f
                                isMid -> h * 0.34f
                                else -> h * 0.22f
                            }
                            val edgeFade = (1f - (abs(x - centerX) / (w * 0.52f))).coerceIn(0.18f, 1f)
                            val color = when {
                                isMajor -> scheme.onSurface.copy(alpha = 0.66f * edgeFade)
                                isMid -> scheme.onSurfaceVariant.copy(alpha = 0.48f * edgeFade)
                                else -> scheme.onSurfaceVariant.copy(alpha = 0.28f * edgeFade)
                            }
                            drawLine(
                                color = color,
                                start = Offset(x, bottomY),
                                end = Offset(x, bottomY - tickH),
                                strokeWidth = if (isMajor) rulePx else hairlinePx * 1.25f,
                                cap = StrokeCap.Round,
                            )
                        }

                        // Crisp center hairline reticle (clean at rest)
                        drawLine(
                            color = scheme.primary,
                            start = Offset(centerX, rulePx * 2f),
                            end = Offset(centerX, bottomY),
                            strokeWidth = rulePx * 1.25f,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            },
            overlayContent = {
                if (loupeProgress > 0.02f) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        RunNoteGlassSurface(
                            recipe = GlassRecipe.Loupe,
                            shape = RunNoteTheme.androidShapes.large,
                            tintAccent = scheme.primary,
                            opticalStrength = loupeProgress,
                            lightShift = dragDirection * 0.35f,
                            shadowElevation = RunNoteTheme.androidElevation.level2,
                            cornerRadiusHint = RunNoteAndroidRadius.large,
                            modifier = Modifier
                                .width(loupeWidth)
                                .height(loupeHeight)
                                .alpha(loupeProgress.coerceIn(0f, 1f)),
                        ) {}
                    }
                }
            },
        )
    }
}

/**
 * Editorial Receipt indoor mileage ruler card for [ActivityDetailScreen] when a treadmill run has
 * no GPS route. Clean resting liquid gradient bar + proportional km ticks; pressing and dragging
 * anywhere along the bar blooms a crystal Liquid Glass Loupe + floating split readout chip.
 */
@Composable
fun TreadmillDetailRulerCard(
    activity: ActivityItem,
    shoeName: String?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = RunNoteTheme.isDark
    val reduceMotion = RunNoteTheme.reduceMotion
    val glassTier = RunNoteTheme.glassTier
    val haptic = LocalHapticFeedback.current
    val totalKm = (activity.distanceM / 1000.0).coerceAtLeast(0.01)
    val durationSec = activity.primaryDurationSeconds
    val avgSpeedKmh = durationSec?.let { TreadmillMath.speedKmhFromMetrics(activity.distanceM, it) }

    var scrubFraction by remember(activity.id) { mutableStateOf<Float?>(null) }
    var lastHapticHalfKm by remember(activity.id) { mutableStateOf(-1) }
    val scrubbing = scrubFraction != null
    val activeFrac = scrubFraction ?: 1f

    val loupeProgress by animateFloatAsState(
        targetValue = if (scrubbing && glassTier.isGlassActive && !reduceMotion) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else if (scrubbing) {
            spring(dampingRatio = 0.74f, stiffness = 450f)
        } else {
            spring(dampingRatio = 0.84f, stiffness = 360f)
        },
        label = "detail_ruler_loupe",
    )

    val kmStep = when {
        totalKm <= 6.5 -> 1
        totalKm <= 14.0 -> 2
        totalKm <= 30.0 -> 5
        else -> 10
    }
    val majorTicks = remember(totalKm, kmStep) {
        buildList {
            var km = 0
            while (km.toDouble() <= totalKm - 0.18 * kmStep) {
                add(km)
                km += kmStep
            }
            if (isEmpty()) add(0)
        }
    }

    val scrubKm = (totalKm * activeFrac).coerceIn(0.0, totalKm)
    val scrubSec = durationSec?.let { it * activeFrac }
    val paceText = CompanionFormatters.formatPaceValue(activity.avgPaceSecondsPerKm)
    val readoutLabel = buildString {
        append(String.format(Locale.ROOT, "%.1f km", scrubKm))
        if (scrubSec != null && scrubSec > 0.0) {
            append(" · ")
            append(formatElapsed((scrubSec * 1000.0).roundToLong()))
        }
        if (paceText != CompanionFormatters.MISSING_VALUE) {
            append(" · ")
            append(paceText)
            append("/km")
        }
    }

    Surface(
        shape = RunNoteCardDefaults.shape,
        color = RunNoteCardDefaults.containerColor(),
        contentColor = scheme.onSurface,
        tonalElevation = RunNoteTheme.androidElevation.level0,
        shadowElevation = RunNoteTheme.androidElevation.level0,
        border = BorderStroke(RunNoteTheme.borders.hairline, scheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("activity_treadmill_ruler_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunNoteTheme.androidSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    TreadmillVectorGlyph(
                        tint = scheme.primary,
                        modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                    )
                    Text(
                        text = "室内里程标尺 · 无 GPS",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface,
                    )
                }
                activity.inclinePct?.let { incline ->
                    RunNoteTintedStatusPill(
                        text = "坡度 ${TreadmillMath.formatInclinePct(incline)}",
                        tone = RunNoteTheme.fixed.wellbeingEnergy,
                    )
                }
            }

            // Interactive scrubbable liquid ruler with Loupe & glass readout
            val barTrackHeight = RunNoteTheme.androidSpacing.space8
            val wellColor = RunNoteCardDefaults.wellColor()
            val cornerDp = RunNoteTheme.androidSpacing.space3
            val handleW = RunNoteTheme.androidSpacing.space1
            val handleInset = RunNoteTheme.androidSpacing.space2
            val hairlineDp = RunNoteTheme.borders.hairline
            val ruleDp = RunNoteTheme.borders.rule
            val tone = scheme.primary
            val loupeW = RunNoteTheme.androidSpacing.space10
            val loupeH = RunNoteTheme.androidSpacing.space10 + RunNoteTheme.androidSpacing.space1

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val density = LocalDensity.current
                val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                val cardFace = RunNoteCardDefaults.containerColor()
                var readoutWidthPx by remember { mutableIntStateOf(0) }
                var readoutHeightPx by remember { mutableIntStateOf(0) }
                val fallbackChipHalfW = with(density) { (RunNoteTheme.androidSpacing.space12 + RunNoteTheme.androidSpacing.space6).toPx() }
                val readoutX = if (readoutWidthPx > 0) {
                    (widthPx * activeFrac - readoutWidthPx / 2f).coerceIn(0f, (widthPx - readoutWidthPx).coerceAtLeast(0f))
                } else {
                    (widthPx * activeFrac - fallbackChipHalfW).coerceIn(0f, (widthPx - fallbackChipHalfW * 2f).coerceAtLeast(0f))
                }
                val readoutGapPx = with(density) { RunNoteTheme.androidSpacing.space1.toPx() }
                val readoutOffsetY = if (readoutHeightPx > 0) {
                    readoutHeightPx + readoutGapPx
                } else {
                    with(density) { RunNoteTheme.androidSpacing.space10.toPx() }
                }

                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1)) {
                    // Reserve gentle top room for the floating glass readout chip when scrubbing
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RunNoteTheme.dimens.touchMin),
                        contentAlignment = Alignment.Center,
                    ) {
                        RunNoteGlassBackdropHost(
                            modifier = Modifier.fillMaxSize(),
                            invalidationSignal = { Pair(activeFrac, loupeProgress) },
                            captureEnabled = (scrubbing || loupeProgress > 0.008f) && glassTier.usesLiveBackdrop,
                            backdropContent = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(cardFace)
                                        .pointerInput(activity.id, totalKm) {
                                            val slop = viewConfiguration.touchSlop
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = true)
                                                val downPos = down.position
                                                var engaged = false
                                                var cancelled = false
                                                fun commit(x: Float) {
                                                    val frac = (x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                    scrubFraction = frac
                                                    val halfKm = (totalKm * frac * 2.0).roundToInt()
                                                    if (halfKm != lastHapticHalfKm) {
                                                        lastHapticHalfKm = halfKm
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                }
                                                try {
                                                    while (!engaged && !cancelled) {
                                                        val event = withTimeoutOrNull(SLIDER_HOLD_ENGAGE_MS) {
                                                            awaitPointerEvent(PointerEventPass.Main)
                                                        }
                                                        if (event == null) {
                                                            engaged = true
                                                            commit(downPos.x)
                                                            break
                                                        }
                                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                        if (change.isConsumed || change.changedToUpIgnoreConsumed()) {
                                                            cancelled = true
                                                            break
                                                        }
                                                        val dx = change.position.x - downPos.x
                                                        val dy = change.position.y - downPos.y
                                                        if (abs(dy) > slop && abs(dy) > abs(dx) * 1.15f) {
                                                            cancelled = true
                                                            break
                                                        }
                                                        if (abs(dx) > slop * 0.4f && abs(dx) >= abs(dy)) {
                                                            engaged = true
                                                            change.consume()
                                                            commit(change.position.x)
                                                        }
                                                    }
                                                    if (engaged) {
                                                        while (true) {
                                                            val event = awaitPointerEvent(PointerEventPass.Main)
                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                            if (change.changedToUpIgnoreConsumed()) {
                                                                change.consume()
                                                                break
                                                            }
                                                            change.consume()
                                                            commit(change.position.x)
                                                        }
                                                    }
                                                } finally {
                                                    scrubFraction = null
                                                    lastHapticHalfKm = -1
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Canvas(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(barTrackHeight),
                                    ) {
                                        val w = size.width
                                        val h = size.height
                                        val corner = CornerRadius(cornerDp.toPx().coerceAtMost(h / 2f), cornerDp.toPx().coerceAtMost(h / 2f))
                                        val hairlinePx = hairlineDp.toPx()
                                        val fillStart = lerp(wellColor, tone, if (isDark) 0.50f else 0.42f)
                                        val trackPath = Path().apply {
                                            addRoundRect(RoundRect(Rect(Offset.Zero, size), corner))
                                        }
                                        drawRoundRect(color = wellColor, cornerRadius = corner)
                                        clipPath(trackPath) {
                                            drawRoundRect(
                                                brush = Brush.horizontalGradient(listOf(fillStart, tone)),
                                                cornerRadius = corner,
                                            )
                                            drawRoundRect(
                                                brush = Brush.verticalGradient(
                                                    listOf(Color.White.copy(alpha = if (isDark) 0.16f else 0.26f), Color.Transparent),
                                                    startY = 0f,
                                                    endY = h * 0.50f,
                                                ),
                                                size = Size(w, h * 0.50f),
                                                cornerRadius = corner,
                                            )
                                        }
                                        drawRoundRect(
                                            color = scheme.outlineVariant.copy(alpha = if (isDark) 0.50f else 0.65f),
                                            topLeft = Offset(hairlinePx / 2f, hairlinePx / 2f),
                                            size = Size(w - hairlinePx, h - hairlinePx),
                                            cornerRadius = corner,
                                            style = Stroke(width = hairlinePx),
                                        )
                                        // Embedded resting white grip bar at end
                                        val hw = handleW.toPx()
                                        val hh = h * 0.46f
                                        val hx = w - handleInset.toPx() - hw / 2f
                                        drawRoundRect(
                                            color = Color.White.copy(alpha = 0.92f),
                                            topLeft = Offset(hx - hw / 2f, (h - hh) / 2f),
                                            size = Size(hw, hh),
                                            cornerRadius = CornerRadius(hw / 2f, hw / 2f),
                                        )
                                    }
                                }
                            },
                            overlayContent = {
                                if (loupeProgress > 0.02f) {
                                    val loupeWPx = with(density) { loupeW.toPx() }
                                    val clampedX = (widthPx * activeFrac).coerceIn(loupeWPx / 2f, (widthPx - loupeWPx / 2f).coerceAtLeast(loupeWPx / 2f))
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                                        RunNoteGlassSurface(
                                            recipe = GlassRecipe.Loupe,
                                            shape = RunNoteTheme.androidShapes.full,
                                            tintAccent = tone,
                                            opticalStrength = loupeProgress,
                                            shadowElevation = RunNoteTheme.androidElevation.level2,
                                            cornerRadiusHint = loupeH * 0.5f,
                                            modifier = Modifier
                                                .offset { IntOffset((clampedX - loupeWPx / 2f).roundToInt(), 0) }
                                                .width(loupeW)
                                                .height(loupeH)
                                                .alpha(loupeProgress.coerceIn(0f, 1f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Canvas(modifier = Modifier.size(handleW, barTrackHeight * 0.56f)) {
                                                val r = size.width / 2f
                                                drawRoundRect(color = Color.White.copy(alpha = 0.96f), cornerRadius = CornerRadius(r, r))
                                            }
                                        }
                                    }
                                }
                            },
                        )
                    }

                    // Proportional km ruler ticks
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RunNoteTheme.androidSpacing.space5),
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(RunNoteTheme.androidSpacing.space2),
                        ) {
                            val w = size.width
                            val rulePx = ruleDp.toPx()
                            majorTicks.forEach { km ->
                                val x = ((km / totalKm) * w).toFloat().coerceIn(rulePx, w - rulePx)
                                drawLine(
                                    color = scheme.onSurface.copy(alpha = 0.65f),
                                    start = Offset(x, 0f),
                                    end = Offset(x, size.height),
                                    strokeWidth = rulePx,
                                )
                            }
                            drawLine(
                                color = scheme.primary,
                                start = Offset(w - rulePx, 0f),
                                end = Offset(w - rulePx, size.height),
                                strokeWidth = rulePx * 1.2f,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = RunNoteTheme.androidSpacing.space2),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "0 km",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = scheme.onSurfaceVariant,
                            )
                            Text(
                                text = "按住标尺拖动查看各公里",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${formatKm(activity.distanceM)} km",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = scheme.primary,
                            )
                        }
                    }
                }

                // Floating glass readout chip while scrubbing
                androidx.compose.animation.AnimatedVisibility(
                    visible = scrubbing,
                    enter = if (reduceMotion) fadeIn(snap()) else fadeIn() + scaleIn(initialScale = 0.92f),
                    exit = if (reduceMotion) fadeOut(snap()) else fadeOut() + scaleOut(targetScale = 0.92f),
                    modifier = Modifier
                        .offset {
                            IntOffset(readoutX.roundToInt(), (-readoutOffsetY).roundToInt())
                        }
                        .onSizeChanged {
                            readoutWidthPx = it.width
                            readoutHeightPx = it.height
                        },
                ) {
                    RunNoteGlassReadoutChip(modifier = Modifier.testTag("activity_treadmill_ruler_readout")) {
                        Text(
                            text = readoutLabel,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = scheme.onSurface,
                            maxLines = 1,
                        )
                    }
                }
            }

            RunNoteDivider()

            // Concise receipt metadata footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = avgSpeedKmh?.let { "均速 ${TreadmillMath.formatSpeedKmh(it)} km/h" } ?: "无配速",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceVariant,
                )
                if (!shoeName.isNullOrBlank()) {
                    Text(
                        text = shoeName,
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Text(
                    text = if (activity.recordingMethod == ManualActivityDraft.METHOD_TIMER) "计时校准" else "手动记录",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
