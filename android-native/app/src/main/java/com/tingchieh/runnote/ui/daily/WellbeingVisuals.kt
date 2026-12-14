package com.tingchieh.runnote.ui.daily

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingLimits
import com.tingchieh.runnote.wellbeing.WellbeingRating
import kotlin.math.PI
import kotlin.math.sin

/**
 * Human-readable Chinese state words for each 0–10 rating, replacing cold raw numbers on screen
 * while preserving full 0–10 numeric precision in storage and trends.
 */
internal fun WellbeingRating.feelingLabel(value: Int): String {
    val clamped = value.coerceIn(WellbeingLimits.RATING_MIN, WellbeingLimits.RATING_MAX)
    val band = when (clamped) {
        in 0..1 -> 0
        in 2..3 -> 1
        in 4..6 -> 2
        in 7..8 -> 3
        else -> 4
    }
    return when (this) {
        WellbeingRating.SLEEP_QUALITY -> when (band) {
            0 -> "很差"
            1 -> "偏浅"
            2 -> "一般"
            3 -> "踏实"
            else -> "酣睡"
        }
        WellbeingRating.MOOD -> when (band) {
            0 -> "低落"
            1 -> "偏低"
            2 -> "平稳"
            3 -> "愉快"
            else -> "很开心"
        }
        WellbeingRating.ANXIETY -> when (band) {
            0 -> "平静"
            1 -> "轻微"
            2 -> "有些紧绷"
            3 -> "明显焦虑"
            else -> "极度焦虑"
        }
        WellbeingRating.ENERGY -> when (band) {
            0 -> "耗尽"
            1 -> "疲惫"
            2 -> "尚可"
            3 -> "充沛"
            else -> "满格"
        }
        WellbeingRating.FOCUS -> when (band) {
            0 -> "涣散"
            1 -> "易走神"
            2 -> "一般"
            3 -> "专注"
            else -> "心流"
        }
        WellbeingRating.FUNCTIONING -> when (band) {
            0 -> "很吃力"
            1 -> "偏吃力"
            2 -> "基本应对"
            3 -> "从容"
            else -> "游刃有余"
        }
    }
}

/** Semantic Chinese wording for night wake-ups (`0..10`). */
internal fun wakeupsFeelingLabel(value: Int): String {
    val clamped = value.coerceIn(WellbeingLimits.WAKEUPS_MIN, WellbeingLimits.WAKEUPS_MAX)
    return when (clamped) {
        0 -> "整晚没醒"
        1 -> "醒来 1 次"
        2 -> "醒来 2 次"
        3 -> "醒来 3 次"
        else -> "频繁夜醒（${clamped} 次）"
    }
}

/** Short pill wording for the health tab summary card so two-column cells never wrap awkwardly. */
internal fun wakeupsSummaryLabel(value: Int): String {
    val clamped = value.coerceIn(WellbeingLimits.WAKEUPS_MIN, WellbeingLimits.WAKEUPS_MAX)
    return when (clamped) {
        0 -> "整晚没醒"
        else -> "$clamped 次"
    }
}

/**
 * Pure-Canvas live-morphing minimal vector glyph for each wellbeing metric. Smoothly interpolates
 * shape, fill, and energy continuously across 0..10 without using raw digits.
 */
@Composable
internal fun WellbeingRatingGlyph(
    rating: WellbeingRating,
    value: Int?,
    tone: Color,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = RunNoteTheme.reduceMotion
    val answered = value != null
    val rawFraction = if (value == null) {
        0.5f
    } else {
        (value.coerceIn(WellbeingLimits.RATING_MIN, WellbeingLimits.RATING_MAX).toFloat() /
            WellbeingLimits.RATING_MAX.toFloat()).coerceIn(0f, 1f)
    }
    val progress by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "wellbeing_glyph_${rating.wire}",
    )
    val activeAlpha by animateFloatAsState(
        targetValue = if (answered) 1f else 0.45f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "wellbeing_glyph_alpha_${rating.wire}",
    )

    Canvas(
        modifier = modifier.size(RunNoteTheme.androidSpacing.space5),
    ) {
        val ink = tone.copy(alpha = activeAlpha)
        val strokePx = size.minDimension * 0.085f
        when (rating) {
            WellbeingRating.SLEEP_QUALITY -> drawMoonGlyph(progress, answered, ink, strokePx)
            WellbeingRating.MOOD -> drawMoodGlyph(progress, answered, ink, strokePx)
            WellbeingRating.ANXIETY -> drawAnxietyGlyph(progress, answered, ink, strokePx)
            WellbeingRating.ENERGY -> drawEnergyGlyph(progress, answered, ink, strokePx)
            WellbeingRating.FOCUS -> drawFocusGlyph(progress, answered, ink, strokePx)
            WellbeingRating.FUNCTIONING -> drawFunctioningGlyph(progress, answered, ink, strokePx)
        }
    }
}

private fun DrawScope.drawMoonGlyph(progress: Float, answered: Boolean, ink: Color, strokePx: Float) {
    val w = size.width
    val h = size.height
    val cx = w * 0.46f
    val cy = h * 0.54f
    val r = size.minDimension * 0.34f
    val moonPath = Path().apply {
        // Outer crescent arc + inner bite
        addOval(Rect(cx - r, cy - r, cx + r, cy + r))
    }
    val cutOffset = r * (0.62f - 0.14f * progress)
    val cutPath = Path().apply {
        addOval(
            Rect(
                cx + cutOffset - r * 0.86f,
                cy - cutOffset - r * 0.86f,
                cx + cutOffset + r * 0.86f,
                cy - cutOffset + r * 0.86f,
            ),
        )
    }
    val crescent = Path().apply {
        op(moonPath, cutPath, androidx.compose.ui.graphics.PathOperation.Difference)
    }
    if (answered) {
        drawPath(crescent, color = ink.copy(alpha = (0.08f + 0.28f * progress) * ink.alpha))
    }
    drawPath(crescent, color = ink, style = Stroke(width = strokePx, join = StrokeJoin.Round))

    // Blooming stars at higher sleep quality
    if (answered && progress > 0.35f) {
        val star1Alpha = ((progress - 0.35f) / 0.35f).coerceIn(0f, 1f)
        drawCircle(
            color = ink.copy(alpha = star1Alpha * ink.alpha),
            radius = size.minDimension * (0.045f + 0.03f * star1Alpha),
            center = Offset(w * 0.72f, h * 0.28f),
        )
    }
    if (answered && progress > 0.65f) {
        val star2Alpha = ((progress - 0.65f) / 0.35f).coerceIn(0f, 1f)
        drawCircle(
            color = ink.copy(alpha = star2Alpha * 0.85f * ink.alpha),
            radius = size.minDimension * (0.03f + 0.02f * star2Alpha),
            center = Offset(w * 0.84f, h * 0.44f),
        )
    }
}

private fun DrawScope.drawMoodGlyph(progress: Float, answered: Boolean, ink: Color, strokePx: Float) {
    val w = size.width
    val h = size.height
    val r = size.minDimension * 0.40f
    val center = Offset(w / 2f, h / 2f)
    if (answered) {
        drawCircle(color = ink.copy(alpha = (0.06f + 0.18f * progress) * ink.alpha), radius = r, center = center)
    }
    drawCircle(color = ink, radius = r, center = center, style = Stroke(width = strokePx))

    // Eyes
    val eyeR = size.minDimension * 0.052f
    val eyeY = h * 0.42f
    drawCircle(color = ink, radius = eyeR, center = Offset(w * 0.37f, eyeY))
    drawCircle(color = ink, radius = eyeR, center = Offset(w * 0.63f, eyeY))

    // Continuous quadratic smile/frown arc
    val t = if (answered) (progress * 2f - 1f) else 0f // -1 frown .. 0 neutral .. +1 smile
    val anchorY = h * 0.60f - t * h * 0.035f
    val controlY = anchorY + t * h * 0.22f
    val mouth = Path().apply {
        moveTo(w * 0.33f, anchorY)
        quadraticTo(w * 0.50f, controlY, w * 0.67f, anchorY)
    }
    drawPath(mouth, color = ink, style = Stroke(width = strokePx, cap = StrokeCap.Round))
}

private fun DrawScope.drawAnxietyGlyph(progress: Float, answered: Boolean, ink: Color, strokePx: Float) {
    val w = size.width
    val h = size.height
    val left = w * 0.12f
    val right = w * 0.88f
    val midY = h * 0.50f
    val span = right - left
    val intensity = if (answered) progress else 0.25f
    val amplitude = h * (0.03f + 0.24f * intensity)
    val cycles = 0.8f + 2.7f * intensity
    val steps = 28
    val wave = Path().apply {
        for (i in 0..steps) {
            val frac = i.toFloat() / steps
            val x = left + span * frac
            val envelope = sin(frac * PI).toFloat().coerceAtLeast(0f)
            val y = midY - sin(frac * cycles * 2.0 * PI).toFloat() * amplitude * (0.35f + 0.65f * envelope)
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
    }
    drawPath(
        path = wave,
        color = ink,
        style = Stroke(width = strokePx * 1.05f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawEnergyGlyph(progress: Float, answered: Boolean, ink: Color, strokePx: Float) {
    val w = size.width
    val h = size.height
    val barWidth = w * 0.17f
    val gap = w * 0.10f
    val totalWidth = barWidth * 3 + gap * 2
    val startX = (w - totalWidth) / 2f
    val bottomY = h * 0.84f
    val heights = listOf(h * 0.28f, h * 0.46f, h * 0.64f)
    val corner = CornerRadius(barWidth * 0.38f, barWidth * 0.38f)

    heights.forEachIndexed { idx, barH ->
        val x = startX + idx * (barWidth + gap)
        val topY = bottomY - barH
        val barSize = Size(barWidth, barH)
        // Each bar fills progressively across its third of 0..1
        val fillFrac = if (!answered) {
            0f
        } else {
            ((progress * 3f) - idx).coerceIn(0f, 1f)
        }
        drawRoundRect(
            color = ink.copy(alpha = 0.38f * ink.alpha),
            topLeft = Offset(x, topY),
            size = barSize,
            cornerRadius = corner,
            style = Stroke(width = strokePx * 0.85f),
        )
        if (fillFrac > 0.02f) {
            val filledH = barH * fillFrac
            drawRoundRect(
                color = ink,
                topLeft = Offset(x, bottomY - filledH),
                size = Size(barWidth, filledH),
                cornerRadius = corner,
            )
        }
    }
}

private fun DrawScope.drawFocusGlyph(progress: Float, answered: Boolean, ink: Color, strokePx: Float) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val maxR = size.minDimension * 0.40f
    val focus = if (answered) progress else 0.35f
    val outerR = maxR * (1.0f - 0.14f * focus)
    val dashEffect = if (focus < 0.45f) {
        PathEffect.dashPathEffect(floatArrayOf(size.minDimension * 0.14f, size.minDimension * 0.12f), 0f)
    } else {
        null
    }
    drawCircle(
        color = ink.copy(alpha = (0.45f + 0.55f * focus) * ink.alpha),
        radius = outerR,
        center = center,
        style = Stroke(width = strokePx, pathEffect = dashEffect),
    )
    if (focus > 0.25f) {
        val midAlpha = ((focus - 0.25f) / 0.35f).coerceIn(0f, 1f)
        val midR = maxR * (0.62f - 0.08f * focus)
        if (answered && focus > 0.65f) {
            drawCircle(
                color = ink.copy(alpha = 0.20f * ((focus - 0.65f) / 0.35f) * ink.alpha),
                radius = midR,
                center = center,
            )
        }
        drawCircle(
            color = ink.copy(alpha = midAlpha * ink.alpha),
            radius = midR,
            center = center,
            style = Stroke(width = strokePx * 0.9f),
        )
    }
    drawCircle(
        color = ink,
        radius = size.minDimension * (0.075f + 0.045f * focus),
        center = center,
    )
}

private fun DrawScope.drawFunctioningGlyph(progress: Float, answered: Boolean, ink: Color, strokePx: Float) {
    val w = size.width
    val h = size.height
    val pivot = Offset(w * 0.50f, h * 0.50f)
    val steady = if (answered) progress else 0.5f
    val tiltDeg = -(1f - steady) * 24f

    // Stand & base
    drawLine(
        color = ink.copy(alpha = 0.65f * ink.alpha),
        start = pivot,
        end = Offset(w * 0.50f, h * 0.80f),
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
    )
    val baseHalf = w * (0.10f + 0.12f * steady)
    drawLine(
        color = ink.copy(alpha = (0.45f + 0.55f * steady) * ink.alpha),
        start = Offset(w * 0.50f - baseHalf, h * 0.80f),
        end = Offset(w * 0.50f + baseHalf, h * 0.80f),
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
    )

    // Tilting balance beam
    rotate(degrees = tiltDeg, pivot = pivot) {
        drawLine(
            color = ink,
            start = Offset(w * 0.16f, pivot.y),
            end = Offset(w * 0.84f, pivot.y),
            strokeWidth = strokePx * 1.1f,
            cap = StrokeCap.Round,
        )
    }
    drawCircle(
        color = ink,
        radius = size.minDimension * (0.075f + 0.03f * steady),
        center = pivot,
    )
}
