package com.tingchieh.runnote.ui.daily

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

private const val EMPTY_DOT_ALPHA_LIGHT = 0.36f
private const val EMPTY_DOT_ALPHA_DARK = 0.42f
private const val UNFILLED_DOT_ALPHA_LIGHT = 0.24f
private const val UNFILLED_DOT_ALPHA_DARK = 0.28f
private const val HOLD_ENGAGE_MS = 95L
private const val TAP_BLOOM_MS = 210L

internal const val NOT_ANSWERED_TEXT = "未填写"
private const val EMPTY_TRACK_HINT = "轻点或滑动记录"

/**
 * Thick tactile liquid-pill slider (`40dp` recessed well inside a `48dp` true touch target) in the
 * measure's colour. At rest, answered sliders keep a clean rounded liquid fill with an embedded
 * white grip bar; pressing down (`ACTION_DOWN`), tapping, holding, or dragging immediately blooms
 * an elevated crystal Liquid Glass Loupe with optical magnification and velocity stretch, then
 * settles cleanly back to the grip bar on release while vertical swipes still scroll the sheet.
 */
@Composable
internal fun WellbeingSlider(
    label: String,
    value: Int?,
    min: Int,
    max: Int,
    middle: Int,
    stateText: (Int) -> String,
    tone: Color,
    enabled: Boolean,
    onValue: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = RunNoteTheme.isDark
    val face = RunNoteCardDefaults.containerColor()
    val well = RunNoteCardDefaults.wellColor()
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val reduceMotion = RunNoteTheme.reduceMotion
    val glassActive = RunNoteTheme.glassTier.isGlassActive
    val glassTokens = RunNoteTheme.glass
    val disabledAlpha = RunNoteTheme.opacity.disabled
    val haptic = LocalHapticFeedback.current
    val span = (max - min).coerceAtLeast(1)
    val fraction = if (value == null) 0f else ((value - min).toFloat() / span).coerceIn(0f, 1f)

    var pressing by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var tapBloomToken by remember { mutableLongStateOf(0L) }
    var tapBlooming by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(fraction) }
    var dragSpeedRatio by remember { mutableFloatStateOf(0f) }
    var dragDirection by remember { mutableFloatStateOf(0f) }
    var lastDragMoveMs by remember { mutableLongStateOf(0L) }
    var previousValue by remember { mutableStateOf(value) }
    val snapTransition = reduceMotion || previousValue == null || value == null
    val lastPicked = remember { mutableStateOf(value) }
    SideEffect {
        previousValue = value
        lastPicked.value = value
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
            delay(TAP_BLOOM_MS)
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

    val targetFraction = if (dragging && !reduceMotion) dragFraction else fraction
    val shown by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = when {
            snapTransition -> snap()
            dragging -> spring(dampingRatio = 0.85f, stiffness = 1400f)
            else -> spring(dampingRatio = 0.68f, stiffness = 460f)
        },
        label = "slider",
    )

    // Bloom immediately on finger touch-down, hold, tap, or horizontal drag (0 = clean resting grip bar, 1 = lifted Loupe).
    val bloomActive = (pressing || dragging || tapBlooming) && glassActive && !reduceMotion && value != null
    val lensProgress by animateFloatAsState(
        targetValue = if (bloomActive) 1f else 0f,
        animationSpec = if (reduceMotion || !glassActive) {
            snap()
        } else if (bloomActive) {
            // Smooth liquid surface-tension swell with gentle overshoot (never clips inside 48dp box).
            spring(
                dampingRatio = 0.74f,
                stiffness = 460f,
            )
        } else {
            // Silk-smooth surface-tension retraction back into the crisp grip bar.
            spring(
                dampingRatio = 0.84f,
                stiffness = 340f,
            )
        },
        label = "slider_glass_lens",
    )
    val trackBreath by animateFloatAsState(
        targetValue = if ((pressing || dragging) && !reduceMotion && value != null) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "slider_track_breath",
    )
    val stretchFraction by animateFloatAsState(
        targetValue = if (dragging && glassActive && !reduceMotion) dragSpeedRatio else 0f,
        animationSpec = if (reduceMotion || !glassActive) snap() else spring(dampingRatio = 0.54f, stiffness = 420f),
        label = "slider_glass_stretch",
    )
    val shimmerShift by animateFloatAsState(
        targetValue = if (dragging && glassActive && !reduceMotion) dragDirection else 0f,
        animationSpec = if (reduceMotion || !glassActive) snap() else spring(dampingRatio = 0.72f, stiffness = 340f),
        label = "slider_glass_shimmer",
    )
    val emptyHintAlpha by animateFloatAsState(
        targetValue = if (value == null) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 480f),
        label = "slider_empty_hint_alpha",
    )

    val latestOnValue by rememberUpdatedState(onValue)
    val touchHeightDp = RunNoteTheme.dimens.touchMin // 48dp true touch target
    val verticalInsetDp = RunNoteTheme.androidSpacing.space1 // 4dp top/bottom -> 40dp visual pill well
    val cornerRadiusDp = RunNoteTheme.androidSpacing.space3 // 12dp Editorial Bento radius
    val handleWidthDp = RunNoteTheme.androidSpacing.space1 // 4dp grip bar
    val handleInsetDp = RunNoteTheme.androidSpacing.space2 // 8dp edge inset
    val hairlineDp = RunNoteTheme.borders.hairline
    val ruleDp = RunNoteTheme.borders.rule
    val maxStretchDp = RunNoteTheme.dimens.glassSliderMaxStretch

    fun pick(x: Float, width: Int, inset: Float) {
        val usable = (width - 2 * inset).coerceAtLeast(1f)
        val rawFrac = ((x - inset) / usable).coerceIn(0f, 1f)
        val next = (min + (rawFrac * span).roundToInt()).coerceIn(min, max)
        val snappedFrac = ((next - min).toFloat() / span).coerceIn(0f, 1f)
        // Subtle magnetic detent toward integer stops while preserving fluid 120fps droplet glide.
        dragFraction = rawFrac * 0.78f + snappedFrac * 0.22f
        if (next != lastPicked.value) {
            lastPicked.value = next
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            latestOnValue(next)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            // 48dp true touch target enclosing the 40dp liquid track and room for the lifted Loupe.
            .height(touchHeightDp)
            .alpha(if (enabled) 1f else disabledAlpha)
            .clearAndSetSemantics {
                contentDescription = label
                stateDescription = value?.let(stateText) ?: NOT_ANSWERED_TEXT
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = (value ?: middle).toFloat(),
                    range = min.toFloat()..max.toFloat(),
                    steps = span - 1,
                )
                if (enabled) {
                    setProgress { target ->
                        val next = target.roundToInt().coerceIn(min, max)
                        if (next == value) return@setProgress false
                        onValue(next)
                        true
                    }
                } else {
                    disabled()
                }
            }
            .pointerInput(enabled, min, max) {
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
                    var remainingMs = HOLD_ENGAGE_MS

                    try {
                        // Phase 1: Disambiguate tap / press-and-hold / horizontal drag / vertical scroll.
                        // Pressing immediately blooms the glass Loupe if already answered; holding still
                        // for HOLD_ENGAGE_MS commits the touched position so the live Loupe opens right
                        // under the finger even before moving sideways.
                        while (!engaged && !cancelledToScroll) {
                            val event = withTimeoutOrNull(remainingMs) {
                                awaitPointerEvent(PointerEventPass.Main)
                            }
                            if (event == null) {
                                // Finger held still past threshold: engage live scrubbing right under finger.
                                engaged = true
                                dragging = true
                                pick(lastX, size.width, inset)
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            remainingMs = (HOLD_ENGAGE_MS - (change.uptimeMillis - downTime)).coerceAtLeast(1L)
                            if (change.isConsumed) {
                                cancelledToScroll = true
                                break
                            }
                            if (change.changedToUpIgnoreConsumed()) {
                                // Clean tap! Commit tapped position and trigger momentary glass bloom.
                                change.consume()
                                pick(change.position.x, size.width, inset)
                                tapBloomToken += 1L
                                break
                            }
                            val dx = change.position.x - downPos.x
                            val dy = change.position.y - downPos.y
                            lastX = change.position.x
                            if (abs(dy) > slop && abs(dy) > abs(dx) * 1.15f) {
                                // Vertical scroll intent: release glass lift cleanly so the sheet scrolls.
                                cancelledToScroll = true
                                break
                            }
                            if (abs(dx) >= horizontalPickupSlop && abs(dx) >= abs(dy)) {
                                // Snappy horizontal pickup: claim gesture and scrub immediately.
                                change.consume()
                                engaged = true
                                dragging = true
                                pick(change.position.x, size.width, inset)
                                break
                            }
                        }

                        // Phase 2: Continuous 120fps horizontal scrubbing while finger stays down.
                        if (engaged && !cancelledToScroll) {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (change.changedToUpIgnoreConsumed()) {
                                    change.consume()
                                    break
                                }
                                val dragAmount = change.position.x - lastX
                                lastX = change.position.x
                                change.consume()
                                val ratio = (abs(dragAmount) / stretchNorm).coerceIn(0f, 1f)
                                dragSpeedRatio = dragSpeedRatio * 0.45f + ratio * 0.55f
                                dragDirection = (dragAmount / stretchNorm).coerceIn(-1f, 1f)
                                lastDragMoveMs = change.uptimeMillis
                                pick(change.position.x, size.width, inset)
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
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            // 38dp resting track (5dp top/bottom inside 48dp touch box) gently breathes to 40dp on press,
            // guaranteeing generous headroom so the lifted Loupe + shadow are never flat-clipped.
            val hairlinePx = hairlineDp.toPx()
            val rulePx = ruleDp.toPx()
            val vPad = verticalInsetDp.toPx() + hairlinePx * (1f - trackBreath)
            val h = (size.height - vPad * 2f).coerceAtLeast(1f)
            val top = vPad
            val cornerPx = cornerRadiusDp.toPx().coerceAtMost(h / 2f)
            val corner = CornerRadius(cornerPx, cornerPx)
            val handleW = handleWidthDp.toPx()
            val handleInset = handleInsetDp.toPx()
            val handleH = h * 0.46f
            val y = top + h / 2f

            val trackTopLeft = Offset(0f, top)
            val trackSize = Size(w, h)
            val trackRect = Rect(trackTopLeft, trackSize)
            val trackPath = Path().apply {
                addRoundRect(RoundRect(trackRect, corner))
            }

            // 1. Recessed rounded well background
            drawRoundRect(
                color = well,
                topLeft = trackTopLeft,
                size = trackSize,
                cornerRadius = corner,
            )

            // 2. Subtle border: dashed when empty to signal "tap/drag here", solid hairline when answered
            if (value == null) {
                val dashLen = handleInset * 0.65f
                drawRoundRect(
                    color = lerp(outlineVariant, tone, if (isDark) 0.22f else 0.26f),
                    topLeft = Offset(hairlinePx / 2f, top + hairlinePx / 2f),
                    size = Size(w - hairlinePx, h - hairlinePx),
                    cornerRadius = corner,
                    style = Stroke(
                        width = hairlinePx,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashLen, dashLen * 0.75f), 0f),
                    ),
                )
            } else {
                drawRoundRect(
                    color = outlineVariant.copy(alpha = if (isDark) 0.55f else 0.72f),
                    topLeft = Offset(hairlinePx / 2f, top + hairlinePx / 2f),
                    size = Size(w - hairlinePx, h - hairlinePx),
                    cornerRadius = corner,
                    style = Stroke(width = hairlinePx),
                )
            }

            // 3. Soft 5-point scale dots inside the recessed well
            val dotInset = h * 0.40f
            val dotSpan = (w - dotInset * 2f).coerceAtLeast(1f)
            val dotRadius = rulePx * 0.95f
            val minStubWidth = handleInset * 2f + handleW * 2.2f
            val fillRight = if (value == null) {
                0f
            } else {
                minStubWidth + (w - minStubWidth).coerceAtLeast(0f) * shown
            }
            val dotColor = if (value == null) {
                tone.copy(alpha = if (isDark) EMPTY_DOT_ALPHA_DARK else EMPTY_DOT_ALPHA_LIGHT)
            } else {
                lerp(onSurfaceVariant, tone, 0.35f).copy(
                    alpha = if (isDark) UNFILLED_DOT_ALPHA_DARK else UNFILLED_DOT_ALPHA_LIGHT,
                )
            }
            listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { stop ->
                val stopX = dotInset + dotSpan * stop
                val blockedByHint = value == null && stop in 0.20f..0.80f
                val coveredByFill = value != null && stopX <= fillRight + dotRadius * 2.5f
                if (!blockedByHint && !coveredByFill) {
                    drawCircle(color = dotColor, radius = dotRadius, center = Offset(stopX, y))
                }
            }

            // 4. Liquid filled pill bar + permanent crystal Liquid Glass capsule (blooms on touch/drag)
            if (value != null) {
                val fillStartColor = lerp(well, tone, if (isDark) 0.46f else 0.38f)
                val fillBrush = Brush.horizontalGradient(
                    colors = listOf(fillStartColor, tone),
                    startX = 0f,
                    endX = fillRight.coerceAtLeast(1f),
                )
                clipPath(trackPath) {
                    drawRoundRect(
                        brush = fillBrush,
                        topLeft = trackTopLeft,
                        size = Size(fillRight.coerceAtLeast(minStubWidth), h),
                        cornerRadius = corner,
                    )
                    // Subtle top inner sheen on the filled liquid bar
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.16f else 0.25f),
                                Color.Transparent,
                            ),
                            startY = top,
                            endY = top + h * 0.50f,
                        ),
                        topLeft = trackTopLeft,
                        size = Size(fillRight.coerceAtLeast(minStubWidth), h * 0.50f),
                        cornerRadius = corner,
                    )
                }

                // Continuous morph from the single resting white grip bar into the elevated Liquid Glass Loupe:
                // zero sideways jump, zero double-bar ghosting, and smooth alpha fade on every glass layer.
                val restHandleX = (fillRight - handleInset - handleW / 2f).coerceIn(handleInset, w - handleInset)
                val p = lensProgress.coerceAtLeast(0f)
                val pClamped = p.coerceIn(0f, 1f)
                // Smooth quadratic-out alpha ramp so the glass body & rim materialize organically (never pop on).
                val glassAlpha = (pClamped * pClamped * (3f - 2f * pClamped)).coerceIn(0f, 1f)
                val stretchPx = maxStretchDp.toPx() * stretchFraction * pClamped

                val liftW = h * 1.32f + stretchPx
                val liftH = (size.height - rulePx * 2f).coerceAtMost(h * 1.12f) * (1f - 0.10f * stretchFraction * pClamped)
                val startW = handleW * 2.2f
                val startH = handleH * 1.05f
                val loupeW = (startW + (liftW - startW) * p).coerceAtLeast(startW)
                val loupeH = (startH + (liftH - startH) * p).coerceIn(startH, size.height - rulePx * 1.5f)
                val halfW = loupeW / 2f
                val halfH = loupeH / 2f

                val liftedCx = fillRight.coerceIn(halfW * 0.78f, (w - halfW * 0.78f).coerceAtLeast(halfW * 0.78f))
                val cx = restHandleX + (liftedCx - restHandleX) * pClamped

                if (glassActive && p > 0.005f) {
                    val topLeft = Offset(cx - halfW, y - halfH)
                    val loupeSize = Size(loupeW, loupeH)
                    val loupeCorner = CornerRadius(halfH, halfH)
                    val loupePath = Path().apply {
                        addRoundRect(RoundRect(Rect(topLeft, loupeSize), loupeCorner))
                    }
                    val glintShiftX = loupeW * 0.24f * shimmerShift

                    // 1. Soft ambient drop shadow scaling smoothly with glassAlpha
                    drawRoundRect(
                        color = Color.Black.copy(alpha = (if (isDark) 0.30f else 0.16f) * glassAlpha),
                        topLeft = Offset(topLeft.x, topLeft.y + rulePx * 1.1f * pClamped),
                        size = loupeSize,
                        cornerRadius = loupeCorner,
                    )

                    // 2. Crystal glass body
                    val lensAlpha = if (isDark) glassTokens.lensSurfaceAlphaDark else glassTokens.lensSurfaceAlphaLight
                    drawRoundRect(
                        color = face.copy(alpha = (0.28f + lensAlpha * 0.44f) * glassAlpha),
                        topLeft = topLeft,
                        size = loupeSize,
                        cornerRadius = loupeCorner,
                    )

                    // 3. Optical refraction & subtle magnification of the liquid fill boundary inside the lens
                    clipPath(loupePath) {
                        val magH = h * (1f + 0.12f * pClamped)
                        val magTop = y - magH / 2f
                        drawRect(
                            color = well.copy(alpha = 0.78f * glassAlpha),
                            topLeft = Offset(topLeft.x, magTop),
                            size = Size(loupeW, magH),
                        )
                        val magnifiedFillRight = cx + (fillRight - cx) * (1f + 0.26f * pClamped)
                        if (magnifiedFillRight > topLeft.x) {
                            drawRect(
                                brush = fillBrush,
                                topLeft = Offset(topLeft.x, magTop),
                                size = Size((magnifiedFillRight - topLeft.x).coerceAtLeast(0f), magH),
                                alpha = glassAlpha,
                            )
                        }
                        // Soft internal dome glow along the top curve of the droplet
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = (if (isDark) 0.22f else 0.40f) * glassAlpha),
                                    Color.Transparent,
                                ),
                                startY = topLeft.y,
                                endY = topLeft.y + loupeH * 0.45f,
                            ),
                            topLeft = topLeft,
                            size = Size(loupeW, loupeH * 0.45f),
                            cornerRadius = loupeCorner,
                        )
                    }

                    // 4. -120° double-rim specular sheen (fades smoothly with glassAlpha)
                    val specularPeak = if (isDark) {
                        glassTokens.specularPeakAlphaDark * 1.65f
                    } else {
                        glassTokens.specularPeakAlphaLight * 2.25f
                    }
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (specularPeak * glassAlpha).coerceAtMost(0.84f)),
                                Color.Transparent,
                                Color.Transparent,
                                Color.White.copy(alpha = (specularPeak * 0.44f * glassAlpha).coerceAtMost(0.44f)),
                            ),
                            start = Offset(topLeft.x + glintShiftX, topLeft.y),
                            end = Offset(topLeft.x + loupeW + glintShiftX, topLeft.y + loupeH),
                        ),
                        topLeft = topLeft,
                        size = loupeSize,
                        cornerRadius = loupeCorner,
                    )

                    // 5. Luminous Fresnel glass rim — fades smoothly in & out with glassAlpha (never snaps!)
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                lerp(tone, Color.White, 0.80f).copy(alpha = 0.94f * glassAlpha),
                                tone.copy(alpha = 0.68f * glassAlpha),
                                lerp(tone, Color.White, 0.50f).copy(alpha = 0.82f * glassAlpha),
                            ),
                            start = Offset(topLeft.x + glintShiftX, topLeft.y),
                            end = Offset(topLeft.x + loupeW + glintShiftX, topLeft.y + loupeH),
                        ),
                        topLeft = topLeft,
                        size = loupeSize,
                        cornerRadius = loupeCorner,
                        style = Stroke(width = hairlinePx * (1.1f + 0.65f * pClamped)),
                    )
                }

                // Single continuous vertical grip bar smoothly morphing from rest into the Loupe's optical core
                val coreW = handleW * (1f + 0.18f * pClamped)
                val coreH = handleH * (1f + 0.16f * pClamped)
                val coreCorner = CornerRadius(coreW / 2f, coreW / 2f)
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.14f + 0.04f * glassAlpha),
                    topLeft = Offset(cx - coreW / 2f, y - coreH / 2f + hairlinePx),
                    size = Size(coreW, coreH),
                    cornerRadius = coreCorner,
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.92f + 0.05f * glassAlpha),
                    topLeft = Offset(cx - coreW / 2f, y - coreH / 2f),
                    size = Size(coreW, coreH),
                    cornerRadius = coreCorner,
                )
            }
        }

        // Subtle inviting prompt inside unanswered track (hidden from TalkBack so stateDescription isn't repeated)
        if (emptyHintAlpha > 0.02f) {
            Text(
                text = EMPTY_TRACK_HINT,
                style = MaterialTheme.typography.bodySmall,
                color = onSurfaceVariant.copy(alpha = 0.75f * emptyHintAlpha),
                maxLines = 1,
                modifier = Modifier.semantics { hideFromAccessibility() },
            )
        }
    }
}
