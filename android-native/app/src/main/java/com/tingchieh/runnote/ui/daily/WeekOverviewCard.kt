package com.tingchieh.runnote.ui.daily

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.TrendDay
import com.tingchieh.runnote.wellbeing.WellbeingLimits
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingTrendRange
import com.tingchieh.runnote.wellbeing.WellbeingTrends
import java.util.Locale
import kotlin.math.roundToInt

/** Bars are scaled to at least this many hours so one short night does not fill the strip. */
private const val SLEEP_BAR_FLOOR_HOURS = 10f

private data class OverviewRow(
    val key: String,
    val label: String,
    val rating: WellbeingRating?,
    val averageValue: Int?,
    val average: String?,
    val spokenAverage: String?,
    val values: List<Float?>,
    val maxValue: Float,
    val color: Color,
)

/**
 * View-first overview of the last seven days of check-ins: recorded days plus the average and a
 * per-day mini bar strip for sleep, mood, anxiety and energy. Tapping opens the trends screen.
 */
@Composable
internal fun WeekOverviewCard(
    state: WeekOverviewState,
    onOpenTrends: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = RunNoteTheme.reduceMotion
    AnimatedVisibility(
        visible = state !is WeekOverviewState.Hidden,
        enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
        exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
        modifier = modifier,
    ) {
        when (state) {
            WeekOverviewState.Hidden -> Unit
            WeekOverviewState.Loading -> RunNoteCard(
                modifier = Modifier
                    .animateContentSize(
                        animationSpec = if (reduceMotion) snap() else tween(RunNoteTheme.motion.destinationFadeMs),
                    )
                    .testTag("daily_overview_card"),
            ) {
                OverviewHeader(days = WellbeingTrendRange.SEVEN.days, recordedText = null, clickable = false)
                RunNoteSkeletonBlock(lineCount = 3, modifier = Modifier.testTag("daily_overview_loading"))
            }
            is WeekOverviewState.Ready -> ReadyOverview(state.trends, onOpenTrends, Modifier)
        }
    }
}

@Composable
private fun ReadyOverview(trends: WellbeingTrends, onOpenTrends: (() -> Unit)?, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val rows = overviewRows(trends.series)
    RunNoteCard(
        onClick = onOpenTrends,
        contentPadding = PaddingValues(
            horizontal = RunNoteTheme.androidSpacing.space4,
            vertical = RunNoteTheme.androidSpacing.space3,
        ),
        modifier = modifier
            .semantics { if (onOpenTrends != null) contentDescription = "近 ${trends.days} 天身心概况，打开趋势" }
            .testTag("daily_overview_card"),
    ) {
        OverviewHeader(days = trends.days, recordedText = "记录 ${trends.recordedDays}/${trends.days} 天", clickable = onOpenTrends != null)
        if (trends.recordedDays == 0) {
            Text(
                text = "近 ${trends.days} 天还没有身心记录",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.testTag("daily_overview_empty"),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                rows.forEach { OverviewMetricRow(it, trends.days) }
            }
        }
    }
}

@Composable
private fun OverviewHeader(days: Int, recordedText: String?, clickable: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        Text(
            text = "近 $days 天",
            style = MaterialTheme.typography.titleSmall,
            color = scheme.primary,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (recordedText != null) {
            Text(
                text = recordedText,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.testTag("daily_overview_recorded"),
            )
        }
        if (clickable) {
            Icon(
                painter = painterResource(id = R.drawable.ic_rn_chevron_right),
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(RunNoteTheme.iconSizes.control),
            )
        }
    }
}

@Composable
private fun overviewRows(series: List<TrendDay>): List<OverviewRow> {
    val fixed = RunNoteTheme.fixed
    val sleep = series.map { day -> day.sleepHours?.toFloat() }
    val sleepAverage = sleep.filterNotNull().takeIf { it.isNotEmpty() }?.average()
    val sleepRow = OverviewRow(
        key = "sleep",
        label = "睡眠",
        rating = null,
        averageValue = null,
        average = sleepAverage?.let { durationLabel((it * 60).roundToInt()) },
        spokenAverage = sleepAverage?.let { durationLabel((it * 60).roundToInt()) },
        values = sleep,
        maxValue = maxOf(SLEEP_BAR_FLOOR_HOURS, sleep.filterNotNull().maxOrNull() ?: 0f),
        color = fixed.wellbeingSleep,
    )
    val ratingRows = listOf(
        Triple(WellbeingRating.MOOD, "开心", fixed.wellbeingMood),
        Triple(WellbeingRating.ANXIETY, "焦虑", fixed.wellbeingAnxiety),
        Triple(WellbeingRating.ENERGY, "精力", fixed.wellbeingEnergy),
    ).map { (rating, label, color) ->
        val values = series.map { day -> day.rating(rating)?.toFloat() }
        val average = values.filterNotNull().takeIf { it.isNotEmpty() }?.average()
        val rounded = average?.roundToInt()
        OverviewRow(
            key = rating.wire,
            label = label,
            rating = rating,
            averageValue = rounded,
            average = rounded?.let { rating.feelingLabel(it) },
            spokenAverage = average?.let { String.format(Locale.US, "%.1f 分", it) },
            values = values,
            maxValue = WellbeingLimits.RATING_MAX.toFloat(),
            color = color,
        )
    }
    return listOf(sleepRow) + ratingRows
}

@Composable
private fun OverviewMetricRow(row: OverviewRow, days: Int) {
    val scheme = MaterialTheme.colorScheme
    val answered = row.values.count { it != null }
    val stacked = LocalDensity.current.fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE
    val rowModifier = Modifier
        .fillMaxWidth()
        .testTag("daily_overview_${row.key}")
        .clearAndSetSemantics {
            contentDescription = if (row.spokenAverage != null) {
                "${row.label}：近 $days 天平均 ${row.spokenAverage}，$answered 天有记录"
            } else {
                "${row.label}：近 $days 天暂无记录"
            }
        }
    val labelAndValue: @Composable (Modifier) -> Unit = { blockModifier ->
        val isDark = RunNoteTheme.isDark
        val pillBg = row.color.copy(alpha = if (isDark) 0.20f else 0.13f)
        val pillInk = lerp(row.color, scheme.onSurface, if (isDark) 0.20f else 0.34f)
        Row(
            modifier = blockModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            if (row.rating != null) {
                WellbeingRatingGlyph(
                    rating = row.rating,
                    value = row.averageValue,
                    tone = row.color,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(RunNoteTheme.androidSpacing.space2)
                        .background(row.color, RunNoteTheme.androidShapes.full),
                )
            }
            Text(
                text = row.label,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (row.average != null) {
                Box(
                    modifier = Modifier
                        .background(pillBg, RunNoteTheme.androidShapes.full)
                        .padding(
                            horizontal = RunNoteTheme.androidSpacing.space2,
                            vertical = RunNoteTheme.borders.rule,
                        ),
                ) {
                    Text(
                        text = row.average,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = pillInk,
                        maxLines = if (stacked) Int.MAX_VALUE else 1,
                        overflow = if (stacked) TextOverflow.Clip else TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    text = "—",
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }

    if (stacked) {
        Column(
            modifier = rowModifier,
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            labelAndValue(Modifier.fillMaxWidth())
            MiniBars(values = row.values, maxValue = row.maxValue, color = row.color)
        }
    } else {
        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            labelAndValue(Modifier.weight(1f))
            MiniBars(values = row.values, maxValue = row.maxValue, color = row.color)
        }
    }
}

/** One bar per day, oldest to newest; unanswered days are a short neutral tick, never zero. */
@Composable
private fun MiniBars(values: List<Float?>, maxValue: Float, color: Color) {
    val missing = MaterialTheme.colorScheme.outlineVariant
    val tick = RunNoteTheme.borders.rule
    val reduceMotion = RunNoteTheme.reduceMotion
    var revealed by remember { mutableStateOf(reduceMotion) }
    LaunchedEffect(Unit) { revealed = true }
    val growth by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else RunNoteMotionSpecs.dataBarSpring(),
        label = "week_overview_mini_bars",
    )
    Canvas(
        modifier = Modifier.size(
            width = RunNoteTheme.androidSpacing.space3 * values.size.coerceAtLeast(1),
            height = RunNoteTheme.androidSpacing.space5,
        ),
    ) {
        if (values.isEmpty()) return@Canvas
        val slot = size.width / values.size
        val barWidth = slot * 0.66f
        val tickPx = tick.toPx()
        val radius = CornerRadius(barWidth * 0.42f, barWidth * 0.42f)
        values.forEachIndexed { index, value ->
            val left = index * slot + (slot - barWidth) / 2f
            val targetHeight = if (value == null || maxValue <= 0f) {
                tickPx
            } else {
                (value / maxValue).coerceIn(0f, 1f) * size.height
            }.coerceAtLeast(tickPx * 1.4f)
            val height = if (value == null) {
                tickPx * 1.2f
            } else {
                (tickPx * 1.2f + (targetHeight - tickPx * 1.2f) * growth).coerceAtLeast(tickPx * 1.2f)
            }
            if (value == null) {
                drawRoundRect(
                    color = missing,
                    topLeft = Offset(left, size.height - height),
                    size = Size(barWidth, height),
                    cornerRadius = radius,
                )
            } else {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(color, color.copy(alpha = 0.58f)),
                        startY = size.height - height,
                        endY = size.height,
                    ),
                    topLeft = Offset(left, size.height - height),
                    size = Size(barWidth, height),
                    cornerRadius = radius,
                )
            }
        }
    }
}
