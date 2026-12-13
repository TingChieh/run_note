package com.tingchieh.runnote.ui.trends

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteSurfaceLevel
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.TrendDay
import java.time.LocalDate

private val WEEKDAY_HEADERS = listOf("一", "二", "三", "四", "五", "六", "日")

/**
 * Side-effect summary card matching Web `WellbeingSideEffects.svelte`: shows the days in range
 * (highlighting days with `symptom_count > 0`) and lists the unique recorded side-effect names
 * loaded from `GET /days/{date}` for the selected day.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WellbeingSideEffectsCard(
    series: List<TrendDay>,
    selectedDay: LocalDate?,
    loading: Boolean,
    names: List<String>?,
    errorMessage: String?,
    onSelectDay: (LocalDate) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fixed = RunNoteTheme.fixed
    val reduceMotion = RunNoteTheme.reduceMotion
    val withWeekdays = series.size > 7
    val endDate = series.lastOrNull()?.date

    val rows = remember(series, withWeekdays) {
        if (!withWeekdays) {
            listOf(series.map<TrendDay, TrendDay?> { it })
        } else {
            val lead = series.firstOrNull()?.let { WellbeingChartSpec.mondayBasedLeadSlots(it.date) } ?: 0
            val cells: List<TrendDay?> = List(lead) { null } + series
            cells.chunked(7).map { row ->
                if (row.size < 7) row + List(7 - row.size) { null } else row
            }
        }
    }

    RunNoteCard(
        level = RunNoteSurfaceLevel.Low,
        modifier = modifier.testTag("trends_side_effects_card"),
    ) {
        Text(
            text = "副作用",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = "近 ${series.size} 天，选一天查看那天的副作用",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("trends_side_effects_calendar"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            if (withWeekdays) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    WEEKDAY_HEADERS.forEach { dayName ->
                        Text(
                            text = dayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clearAndSetSemantics {},
                        )
                    }
                }
            }

            rows.forEach { weekRow ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    weekRow.forEach { day ->
                        if (day == null) {
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            SideEffectDayCell(
                                day = day,
                                isSelected = day.date == selectedDay,
                                effectColor = fixed.wellbeingEffect,
                                onSelect = { onSelectDay(day.date) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        RunNoteDivider()

        val activeDay = selectedDay ?: endDate
        if (activeDay != null) {
            val detailKey = Triple(activeDay, loading, names to errorMessage)
            AnimatedContent(
                targetState = detailKey,
                transitionSpec = {
                    if (reduceMotion) {
                        ContentTransform(
                            targetContentEnter = fadeIn(tween(0)),
                            initialContentExit = fadeOut(tween(0)),
                        )
                    } else {
                        fadeIn(tween(RunNoteTheme.motion.chartSelectionMs)) togetherWith
                            fadeOut(tween(RunNoteTheme.motion.chartSelectionMs))
                    }
                },
                label = "side_effect_day_panel",
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("trends_side_effects_panel"),
            ) { (day, isLoading, result) ->
                val (dayNames, dayError) = result
                val relative = endDate?.let { WellbeingChartSpec.relativeDayLabel(day, it) }.orEmpty()
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${day.monthValue} 月 ${day.dayOfMonth} 日",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("trends_side_effects_selected_date"),
                        )
                        Text(
                            text = "周${WellbeingChartSpec.weekdayChar(day.dayOfWeek)} · $relative",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    when {
                        dayError != null -> {
                            Text(
                                text = dayError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = RunNoteTheme.fixed.error,
                                modifier = Modifier.testTag("trends_side_effects_error"),
                            )
                            RunNoteButton(
                                text = "重试",
                                onClick = onRetry,
                                emphasis = RunNoteButtonEmphasis.Outlined,
                                modifier = Modifier.testTag("trends_side_effects_retry"),
                            )
                        }
                        isLoading && dayNames == null -> {
                            Text(
                                text = "正在读取…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("trends_side_effects_loading"),
                            )
                        }
                        !dayNames.isNullOrEmpty() -> {
                            val spokenNames = "已记录副作用：${dayNames.joinToString("、")}"
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics(mergeDescendants = true) { contentDescription = spokenNames }
                                    .testTag("trends_side_effects_list"),
                                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                            ) {
                                dayNames.forEach { name ->
                                    SideEffectChip(name = name, dotColor = fixed.wellbeingEffect)
                                }
                            }
                        }
                        dayNames != null -> {
                            Column(
                                modifier = Modifier.testTag("trends_side_effects_empty"),
                                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                            ) {
                                Text(
                                    text = "没有记录副作用",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "没有记录不等于没有症状。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SideEffectDayCell(
    day: TrendDay,
    isSelected: Boolean,
    effectColor: androidx.compose.ui.graphics.Color,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val marked = day.symptomCount > 0
    val spoken = buildString {
        append("${day.date.monthValue} 月 ${day.date.dayOfMonth} 日，周${WellbeingChartSpec.weekdayChar(day.date.dayOfWeek)}，")
        if (marked) append("有 ${day.symptomCount} 条副作用记录") else append("没有副作用记录")
        if (isSelected) append("，已选中")
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
            .clip(RunNoteTheme.androidShapes.small)
            .clickable(role = Role.Button, onClick = onSelect)
            .semantics {
                selected = isSelected
                contentDescription = spoken
            }
            .testTag("trends_effect_day_${day.date}"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = RunNoteTheme.dimens.touchMin)
                .fillMaxWidth(0.84f)
                .aspectRatio(1f),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .clearAndSetSemantics {},
            ) {
                val strokePx = if (marked) RunNoteTheme.borders.rule.toPx() else RunNoteTheme.borders.hairline.toPx()
                val radius = (size.minDimension / 2f - strokePx).coerceAtLeast(1f)
                val center = Offset(size.width / 2f, size.height / 2f)
                if (isSelected) {
                    drawCircle(
                        color = scheme.primary,
                        radius = radius * 0.78f,
                        center = center,
                    )
                }
                drawCircle(
                    color = when {
                        marked -> effectColor
                        isSelected -> scheme.primary
                        else -> scheme.outlineVariant
                    },
                    radius = radius,
                    center = center,
                    style = Stroke(width = strokePx),
                )
                if (marked) {
                    drawCircle(
                        color = if (isSelected) scheme.onPrimary else effectColor,
                        radius = RunNoteTheme.borders.rule.toPx(),
                        center = Offset(center.x, center.y + radius * 0.58f),
                    )
                }
            }
            Text(
                text = day.date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (isSelected || marked) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (isSelected) scheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

@Composable
private fun SideEffectChip(
    name: String,
    dotColor: androidx.compose.ui.graphics.Color,
) {
    Row(
        modifier = Modifier
            .border(RunNoteTheme.borders.hairline, dotColor.copy(alpha = 0.45f), RunNoteTheme.androidShapes.full)
            .background(dotColor.copy(alpha = 0.14f), RunNoteTheme.androidShapes.full)
            .padding(horizontal = RunNoteTheme.androidSpacing.space3, vertical = RunNoteTheme.androidSpacing.space1)
            .testTag("trends_side_effect_chip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        Box(
            modifier = Modifier
                .size(RunNoteTheme.androidSpacing.space2)
                .clip(RunNoteTheme.androidShapes.full)
                .background(dotColor),
        )
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
