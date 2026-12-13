package com.tingchieh.runnote.ui.daily

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidRadius
import com.tingchieh.runnote.ui.theme.generated.RunNoteMotion
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingRating
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

// Geometry of the round sliders, shared with the Web journal (wellbeing-dial-math.ts): a 270°
// ring in a 100×100 box that starts at the lower left, runs clockwise over the top and ends at
// the lower right, leaving the opening at the bottom.
private const val VIEW = 100f
private const val START_DEG = 135f
private const val SWEEP_DEG = 270f
private const val RATING_RADIUS = 38f
private const val RATING_STROKE = 9f
private const val RATING_KNOB = 7.5f
private const val SLEEP_OUTER = 41f
private const val SLEEP_INNER = 25f
private const val SLEEP_OUTER_STROKE = 10f
private const val SLEEP_INNER_STROKE = 5.5f
private const val SLEEP_OUTER_KNOB = 7.3f
private const val SLEEP_INNER_KNOB = 4.9f
private const val KNOB_STROKE = 3.5f

/** Touches nearer the centre than this (share of the width) are the number, not the ring. */
private const val CENTER_HOLE = 0.2f

/** Touches beyond this (share of the width) are the tile's corners, left free for scrolling. */
private const val OUTER_EDGE = 0.56f

/** Sleep: a touch further out than this (in view units) turns hours, nearer turns minutes. */
private const val SLEEP_RING_SPLIT = 32f
private const val SLEEP_CENTER = 19f

/** Hours the sleep ring turns through; a longer stored night widens it (same as the Web). */
internal const val SLEEP_RING_HOURS = 14

/** Colour mixes of the Web widget (`color-mix` of the tone into the card face). */
private const val TRACK_MIX = 0.24f
private const val INNER_TRACK_MIX = 0.16f
private const val INNER_PROGRESS_MIX = 0.55f
private const val BADGE_WASH = 0.12f
private const val DISABLED_ALPHA = 0.55f

@DrawableRes
internal fun WellbeingRating.iconRes(): Int = when (this) {
    WellbeingRating.MOOD -> R.drawable.ic_rn_well_mood
    WellbeingRating.ANXIETY -> R.drawable.ic_rn_well_anxiety
    WellbeingRating.ENERGY -> R.drawable.ic_rn_well_energy
    WellbeingRating.FOCUS -> R.drawable.ic_rn_well_focus
    WellbeingRating.FUNCTIONING -> R.drawable.ic_rn_well_functioning
    WellbeingRating.SLEEP_QUALITY -> R.drawable.ic_rn_well_sleep_quality
}

/**
 * The frame of one journal widget, after the Web `WellbeingTile`: an ink rule on top, hairline
 * sides, a rounded foot and no fill of its own; a printed ring in the measure's colour around its
 * glyph, the name, and a × that returns the answer to "未填写" once there is one.
 */
@Composable
internal fun WellbeingTile(
    tone: Color,
    @DrawableRes iconRes: Int,
    title: String,
    clearLabel: String?,
    clearTag: String,
    enabled: Boolean,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val rule = RunNoteTheme.borders.rule
    val hairline = RunNoteTheme.borders.hairline
    Column(
        modifier = modifier
            .tileFrame(rule = rule, hairline = hairline, ink = scheme.onSurface, edge = scheme.outlineVariant, radius = RunNoteAndroidRadius.medium)
            .padding(
                start = RunNoteTheme.androidSpacing.space3,
                end = RunNoteTheme.androidSpacing.space3,
                top = RunNoteTheme.androidSpacing.space3,
                bottom = RunNoteTheme.androidSpacing.space3,
            ),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            Box(
                modifier = Modifier
                    .size(RunNoteTheme.androidSpacing.space8)
                    .background(lerp(RunNoteCardDefaults.containerColor(), tone, BADGE_WASH), RunNoteTheme.androidShapes.full)
                    .border(rule, tone, RunNoteTheme.androidShapes.full),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = scheme.onSurface,
                    modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (clearLabel != null) {
                TileClearButton(label = clearLabel, enabled = enabled, onClear = onClear, tag = clearTag)
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

/**
 * The tile's ×: a small printed circle (as on the Web) so the name keeps its line in a
 * half-width tile. Compose extends its hit area to the 48dp minimum touch target.
 */
@Composable
private fun TileClearButton(label: String, enabled: Boolean, onClear: () -> Unit, tag: String) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .testTag(tag)
            .size(RunNoteTheme.androidSpacing.space8)
            .clip(RunNoteTheme.androidShapes.full)
            .background(RunNoteCardDefaults.containerColor())
            .border(RunNoteTheme.borders.hairline, scheme.outlineVariant, RunNoteTheme.androidShapes.full)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClear)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_rn_close),
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
        )
    }
}

/** Ink rule across the top, hairline sides and a rounded foot, drawn rather than clipped. */
private fun Modifier.tileFrame(rule: Dp, hairline: Dp, ink: Color, edge: Color, radius: Dp): Modifier = drawBehind {
    val line = hairline.toPx()
    val half = line / 2f
    val r = (radius.toPx() - half).coerceAtLeast(0f)
    val left = half
    val right = size.width - half
    val bottom = size.height - half
    drawPath(
        Path().apply {
            moveTo(left, 0f)
            lineTo(left, bottom - r)
            arcTo(Rect(left, bottom - 2 * r, left + 2 * r, bottom), 180f, -90f, false)
            lineTo(right - r, bottom)
            arcTo(Rect(right - 2 * r, bottom - 2 * r, right, bottom), 90f, -90f, false)
            lineTo(right, 0f)
        },
        color = edge,
        style = Stroke(width = line),
    )
    val top = rule.toPx()
    drawRect(color = ink, topLeft = Offset.Zero, size = Size(size.width, top))
}

/** The low and high ends of a scale, under its dial. */
@Composable
internal fun DialEnds(low: String, high: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        val style = MaterialTheme.typography.bodySmall
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Text(text = low, style = style, color = color, modifier = Modifier.weight(1f))
        Text(text = high, style = style, color = color, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/**
 * A round 0–[max] slider (the Web `WellbeingDial`): drag or tap on the ring to set it; the
 * number sits in the middle. `null` is "未填写": the ring is empty and the first accessibility
 * step starts from [middle]. Only the ring takes touches, so the corners still scroll the sheet.
 */
@Composable
internal fun WellbeingRatingDial(
    label: String,
    value: Int?,
    min: Int,
    max: Int,
    middle: Int,
    unit: String,
    tone: Color,
    enabled: Boolean,
    onValue: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val face = RunNoteCardDefaults.containerColor()
    val span = (max - min).coerceAtLeast(1)
    val fraction = if (value == null) 0f else ((value - min).toFloat() / span).coerceIn(0f, 1f)
    var dragging by remember { mutableStateOf(false) }
    val shown by animateFloatAsState(
        targetValue = fraction,
        animationSpec = if (dragging) snap() else tween(RunNoteMotion.chartSelectionMs),
        label = "dial",
    )
    val latestValue by rememberUpdatedState(value)
    val latestOnValue by rememberUpdatedState(onValue)

    Box(
        modifier = modifier
            .widthIn(max = RunNoteTheme.dimens.chartHeightCompact)
            .fillMaxWidth()
            .aspectRatio(1f)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clearAndSetSemantics {
                contentDescription = label
                stateDescription = value?.let { "$it$unit" } ?: NOT_ANSWERED_TEXT
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = (value ?: middle).toFloat(),
                    range = min.toFloat()..max.toFloat(),
                    steps = span - 1,
                )
                if (enabled) {
                    setProgress { target ->
                        val next = target.roundToInt().coerceIn(min, max)
                        if (next != value) onValue(next)
                        true
                    }
                } else {
                    disabled()
                }
            }
            .pointerInput(enabled, min, max) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat()
                    val offset = down.position - Offset(w / 2f, size.height / 2f)
                    val distance = hypot(offset.x, offset.y) / w
                    if (distance < CENTER_HOLE || distance > OUTER_EDGE) return@awaitEachGesture
                    dragging = true
                    fun apply(change: PointerInputChange) {
                        change.consume()
                        val d = change.position - Offset(w / 2f, size.height / 2f)
                        val previous = latestValue?.let { (it - min).toFloat() / span } ?: 0.5f
                        val next = valueAt(fractionAt(d.x, d.y, previous), min, max)
                        if (next != latestValue) latestOnValue(next)
                    }
                    apply(down)
                    trackPointer(down.id, ::apply)
                    dragging = false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = size.width / VIEW
            drawRing(RATING_RADIUS, RATING_STROKE, s, lerp(face, tone, TRACK_MIX), 1f)
            if (value != null && shown > 0.001f) drawRing(RATING_RADIUS, RATING_STROKE, s, tone, shown)
            drawKnob(RATING_RADIUS, RATING_KNOB, s, shown, face, tone)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = value?.toString() ?: "—",
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = if (value != null) FontWeight.Bold else FontWeight.Normal,
                color = if (value != null) tone else scheme.onSurface,
            )
            if (value != null && unit.isNotEmpty()) {
                Text(text = unit, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Sleep duration on one double ring (the Web `WellbeingSleep`): the thick outer ring turns the
 * hours, the thin inner ring the minutes, to the minute. Tapping the time in the middle opens the
 * precise picker ([onPick]).
 */
@Composable
internal fun WellbeingSleepDial(
    minutes: Int?,
    tone: Color,
    enabled: Boolean,
    onMinutes: (Int) -> Unit,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val face = RunNoteCardDefaults.containerColor()
    val hours = minutes?.div(60)
    val mins = minutes?.rem(60)
    val hourMax = maxOf(SLEEP_RING_HOURS, hours ?: 0)
    var turning by remember { mutableStateOf<Boolean?>(null) } // true = hours, false = minutes
    val hourShown by animateFloatAsState(
        targetValue = (hours ?: 0).toFloat() / hourMax,
        animationSpec = if (turning != null) snap() else tween(RunNoteMotion.chartSelectionMs),
        label = "sleepHours",
    )
    val minuteShown by animateFloatAsState(
        targetValue = (mins ?: 0).toFloat() / 59f,
        animationSpec = if (turning != null) snap() else tween(RunNoteMotion.chartSelectionMs),
        label = "sleepMinutes",
    )
    val latestMinutes by rememberUpdatedState(minutes)
    val latestOnMinutes by rememberUpdatedState(onMinutes)
    val latestOnPick by rememberUpdatedState(onPick)
    val stepMinutes = 5

    Box(
        modifier = modifier
            .widthIn(max = RunNoteTheme.dimens.chartHeightCompact)
            .fillMaxWidth()
            .aspectRatio(1f)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clearAndSetSemantics {
                contentDescription = "睡眠时长"
                stateDescription = minutes?.let(::durationLabel) ?: NOT_ANSWERED_TEXT
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = (minutes ?: DEFAULT_SLEEP_MINUTES).toFloat(),
                    range = 0f..(hourMax * 60).toFloat(),
                    steps = hourMax * 60 / stepMinutes - 1,
                )
                if (enabled) {
                    setProgress { target ->
                        val next = target.roundToInt().coerceIn(0, hourMax * 60)
                        if (next != minutes) onMinutes(next)
                        true
                    }
                    onClick(label = "精确选择") {
                        onPick()
                        true
                    }
                } else {
                    disabled()
                }
            }
            .pointerInput(enabled, hourMax) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat()
                    val center = Offset(w / 2f, size.height / 2f)
                    val start = down.position - center
                    val distance = hypot(start.x, start.y) / w * VIEW
                    if (distance > OUTER_EDGE * VIEW) return@awaitEachGesture
                    if (distance < SLEEP_CENTER) {
                        // The time in the middle: a tap (no drag) opens the precise picker.
                        down.consume()
                        val up = trackPointer(down.id) { it.consume() }
                        if (up) latestOnPick()
                        return@awaitEachGesture
                    }
                    val hoursRing = distance > SLEEP_RING_SPLIT
                    turning = hoursRing
                    fun apply(change: PointerInputChange) {
                        change.consume()
                        val d = change.position - center
                        val current = latestMinutes
                        val h = current?.div(60) ?: 0
                        val m = current?.rem(60) ?: 0
                        val next = if (hoursRing) {
                            valueAt(fractionAt(d.x, d.y, h.toFloat() / hourMax), 0, hourMax) * 60 + m
                        } else {
                            h * 60 + valueAt(fractionAt(d.x, d.y, m / 59f), 0, 59)
                        }
                        if (next != current) latestOnMinutes(next)
                    }
                    apply(down)
                    trackPointer(down.id, ::apply)
                    turning = null
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = size.width / VIEW
            val innerTone = lerp(face, tone, INNER_PROGRESS_MIX)
            drawRing(SLEEP_OUTER, SLEEP_OUTER_STROKE, s, lerp(face, tone, TRACK_MIX), 1f)
            drawRing(SLEEP_INNER, SLEEP_INNER_STROKE, s, lerp(face, tone, INNER_TRACK_MIX), 1f)
            if (minutes != null && hourShown > 0.001f) drawRing(SLEEP_OUTER, SLEEP_OUTER_STROKE, s, tone, hourShown)
            if (minutes != null && minuteShown > 0.001f) drawRing(SLEEP_INNER, SLEEP_INNER_STROKE, s, innerTone, minuteShown)
            drawKnob(SLEEP_OUTER, SLEEP_OUTER_KNOB, s, hourShown, face, tone)
            drawKnob(SLEEP_INNER, SLEEP_INNER_KNOB, s, minuteShown, face, innerTone)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (hours != null && mins != null) "$hours:${mins.toString().padStart(2, '0')}" else "—",
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = if (minutes != null) FontWeight.Bold else FontWeight.Normal,
                color = if (minutes != null) tone else scheme.onSurface,
                maxLines = 1,
            )
            if (minutes != null) {
                Text(text = "时 : 分", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

internal const val NOT_ANSWERED_TEXT = "未填写"
internal const val DEFAULT_SLEEP_MINUTES = 7 * 60

/**
 * Follows one pointer until it lifts (returns true) or the gesture is cancelled (false),
 * handing each move to [onMove].
 */
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.trackPointer(
    id: androidx.compose.ui.input.pointer.PointerId,
    onMove: (PointerInputChange) -> Unit,
): Boolean {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == id } ?: return false
        if (!change.pressed) {
            change.consume()
            return true
        }
        if (change.positionChanged()) onMove(change)
    }
}

private fun PointerInputChange.positionChanged(): Boolean = position != previousPosition

/** How far round the ring a point is; the opening at the bottom snaps to the nearer end. */
internal fun fractionAt(dx: Float, dy: Float, previous: Float): Float {
    val degrees = atan2(dy, dx) * 180f / PI.toFloat()
    val rel = ((degrees - START_DEG + 720f) % 360f)
    return if (rel > SWEEP_DEG) (if (previous >= 0.5f) 1f else 0f) else rel / SWEEP_DEG
}

internal fun valueAt(fraction: Float, min: Int, max: Int): Int =
    (min + (fraction * (max - min)).roundToInt()).coerceIn(min, max)

private fun DrawScope.drawRing(radius: Float, stroke: Float, s: Float, color: Color, fraction: Float) {
    drawArc(
        color = color,
        startAngle = START_DEG,
        sweepAngle = SWEEP_DEG * fraction,
        useCenter = false,
        topLeft = Offset((VIEW / 2 - radius) * s, (VIEW / 2 - radius) * s),
        size = Size(2 * radius * s, 2 * radius * s),
        style = Stroke(width = stroke * s, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawKnob(radius: Float, knob: Float, s: Float, fraction: Float, face: Color, tone: Color) {
    val angle = (START_DEG + SWEEP_DEG * fraction) * PI.toFloat() / 180f
    val center = Offset((VIEW / 2 + radius * cos(angle)) * s, (VIEW / 2 + radius * sin(angle)) * s)
    drawCircle(color = face, radius = knob * s, center = center)
    drawCircle(color = tone, radius = knob * s, center = center, style = Stroke(width = KNOB_STROKE * s))
}
