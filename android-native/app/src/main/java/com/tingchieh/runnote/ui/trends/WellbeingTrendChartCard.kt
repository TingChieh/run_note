package com.tingchieh.runnote.ui.trends

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.components.RunNoteDisclosure
import com.tingchieh.runnote.ui.components.RunNoteGlassReadoutChip
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs.readoutCrossfade
import com.tingchieh.runnote.ui.components.RunNoteTintedStatusPill
import com.tingchieh.runnote.ui.daily.feelingLabel
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.TrendDay
import com.tingchieh.runnote.wellbeing.WellbeingRating
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One trend card matching Web `WellbeingChart.svelte`: title, explicit direction line, Compose
 * Canvas chart with true gaps for missing days, TalkBack summary, and a collapsible per-day
 * data table.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WellbeingTrendChartCard(
    kind: WellbeingTrendChartKind,
    series: List<TrendDay>,
    modifier: Modifier = Modifier,
) {
    val fixed = RunNoteTheme.fixed
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = RunNoteTheme.reduceMotion
    val spec = remember(kind) { WellbeingChartSpec.meta(kind) }
    val recordedCount = remember(kind, series) { WellbeingChartSpec.recordedDays(kind, series) }
    val empty = recordedCount == 0
    val summary = remember(kind, series) { WellbeingChartSpec.chartSummary(kind, series) }
    var tableExpanded by remember(kind) { mutableStateOf(false) }
    var selectedIndex by remember(kind, series) { mutableIntStateOf(-1) }
    var lastValidIndex by remember(kind, series) { mutableIntStateOf(0) }
    if (selectedIndex in series.indices) {
        lastValidIndex = selectedIndex
    }
    val guideIndex by animateFloatAsState(
        targetValue = lastValidIndex.toFloat(),
        animationSpec = if (reduceMotion) snap() else tween(RunNoteTheme.motion.chartSelectionMs, easing = RunNoteMotionSpecs.standardEasing),
        label = "trends_guide_x_${kind.wire}",
    )
    val guideAlpha by animateFloatAsState(
        targetValue = if (selectedIndex in series.indices) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(RunNoteTheme.motion.chartSelectionMs),
        label = "trends_guide_alpha_${kind.wire}",
    )
    val chartReveal = remember(kind) { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(series.size, reduceMotion) {
        if (reduceMotion) {
            chartReveal.snapTo(1f)
        } else {
            chartReveal.snapTo(0f)
            chartReveal.animateTo(
                targetValue = 1f,
                animationSpec = RunNoteMotionSpecs.dataBarSpring(),
            )
        }
    }

    RunNoteCard(
        modifier = modifier
            .animateContentSize(
                animationSpec = if (reduceMotion) snap() else tween(RunNoteTheme.motion.destinationFadeMs, easing = RunNoteMotionSpecs.emphasizedDecelerate),
            )
            .testTag("trends_card_${kind.wire}"),
    ) {
        Text(
            text = spec.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = spec.direction,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("trends_direction_${kind.wire}"),
        )

        if (kind == WellbeingTrendChartKind.ENERGY_FOCUS && !empty) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                LegendLineItem(label = "精力", color = fixed.wellbeingEnergy, dashed = false)
                LegendLineItem(label = "注意力", color = fixed.wellbeingFocus, dashed = true)
            }
        } else if (kind == WellbeingTrendChartKind.SLEEP && !empty) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                LegendBarItem(label = "睡眠时长", color = fixed.wellbeingSleep.copy(alpha = 0.55f))
                LegendLineItem(label = "睡眠质量", color = fixed.wellbeingSleepQuality, dashed = true)
                LegendBarItem(label = "夜间醒来（向下）", color = fixed.wellbeingWakeups)
            }
        }

        if (empty) {
            Text(
                text = "${spec.emptyMessage}。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("trends_chart_${kind.wire}_empty"),
            )
        } else {
            val primaryTone = when (kind) {
                WellbeingTrendChartKind.MOOD -> fixed.wellbeingMood
                WellbeingTrendChartKind.ANXIETY -> fixed.wellbeingAnxiety
                WellbeingTrendChartKind.ENERGY_FOCUS -> fixed.wellbeingEnergy
                WellbeingTrendChartKind.FUNCTIONING -> fixed.wellbeingFunction
                WellbeingTrendChartKind.SLEEP -> fixed.wellbeingSleep
            }
            val selectedDay = series.getOrNull(selectedIndex)
            AnimatedVisibility(
                visible = selectedDay != null,
                enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion, RunNoteTheme.motion.chartSelectionMs),
                exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion, RunNoteTheme.motion.chartSelectionMs),
            ) {
                if (selectedDay != null) {
                    val feelingWord = when (kind) {
                        WellbeingTrendChartKind.MOOD -> selectedDay.rating(WellbeingRating.MOOD)?.let { WellbeingRating.MOOD.feelingLabel(it) }
                        WellbeingTrendChartKind.ANXIETY -> selectedDay.rating(WellbeingRating.ANXIETY)?.let { WellbeingRating.ANXIETY.feelingLabel(it) }
                        WellbeingTrendChartKind.FUNCTIONING -> selectedDay.rating(WellbeingRating.FUNCTIONING)?.let { WellbeingRating.FUNCTIONING.feelingLabel(it) }
                        else -> null
                    }
                    AnimatedContent(
                        targetState = WellbeingChartSpec.dayReadout(kind, selectedDay) to feelingWord,
                        transitionSpec = { readoutCrossfade(reduceMotion = reduceMotion) },
                        label = "trends_readout_${kind.wire}",
                    ) { (readout, feeling) ->
                        RunNoteGlassReadoutChip {
                            Box(
                                modifier = Modifier
                                    .size(RunNoteTheme.androidSpacing.space2)
                                    .background(primaryTone, RunNoteTheme.androidShapes.full),
                            )
                            Text(
                                text = readout,
                                style = tabularBody,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("trends_chart_${kind.wire}_readout"),
                            )
                            if (feeling != null) {
                                RunNoteTintedStatusPill(text = feeling, tone = primaryTone)
                            }
                        }
                    }
                }
            }

            val chartHeight = if (kind == WellbeingTrendChartKind.SLEEP) {
                RunNoteTheme.dimens.chartHeightCompact + RunNoteTheme.androidSpacing.space12
            } else {
                RunNoteTheme.dimens.chartHeightCompact
            }
            val textMeasurer = rememberTextMeasurer()
            val axisStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
            val wakeLabelStyle = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurface)
            val haptic = LocalHapticFeedback.current
            val viewConfig = LocalViewConfiguration.current
            val chartWell = RunNoteCardDefaults.wellColor()

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RunNoteTheme.androidShapes.medium)
                    .background(chartWell)
                    .padding(RunNoteTheme.androidSpacing.space3)
                    .semantics(mergeDescendants = true) { contentDescription = summary }
                    .testTag("trends_chart_${kind.wire}"),
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(chartHeight)
                        .clearAndSetSemantics {}
                        .pointerInput(series) {
                            if (series.isEmpty()) return@pointerInput
                            val leftPad = RunNoteTheme.androidSpacing.space6.toPx() + RunNoteTheme.androidSpacing.space1.toPx()
                            val rightPad = if (kind == WellbeingTrendChartKind.SLEEP) {
                                RunNoteTheme.androidSpacing.space6.toPx() + RunNoteTheme.androidSpacing.space1.toPx()
                            } else {
                                RunNoteTheme.androidSpacing.space2.toPx()
                            }
                            fun indexAt(x: Float): Int {
                                val plotWidth = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                                return if (kind == WellbeingTrendChartKind.SLEEP) {
                                    val slot = plotWidth / series.size
                                    ((x - leftPad) / slot).toInt().coerceIn(0, series.lastIndex)
                                } else if (series.size == 1) {
                                    0
                                } else {
                                    val step = plotWidth / (series.size - 1)
                                    ((x - leftPad) / step).roundToInt().coerceIn(0, series.lastIndex)
                                }
                            }
                            val slop = viewConfig.touchSlop * 0.55f
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = true)
                                val downX = down.position.x
                                val downY = down.position.y
                                var scrubbing = false
                                var lastIdx = -1
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (change.changedToUpIgnoreConsumed()) {
                                        change.consume()
                                        if (!scrubbing) {
                                            val idx = indexAt(change.position.x)
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            selectedIndex = if (selectedIndex == idx) -1 else idx
                                        }
                                        break
                                    }
                                    val dx = change.position.x - downX
                                    val dy = change.position.y - downY
                                    if (!scrubbing) {
                                        if (abs(dy) > viewConfig.touchSlop && abs(dy) > abs(dx) * 1.15f) break
                                        if (abs(dx) > slop && abs(dx) >= abs(dy)) {
                                            scrubbing = true
                                        }
                                    }
                                    if (scrubbing) {
                                        change.consume()
                                        val idx = indexAt(change.position.x)
                                        if (idx != lastIdx) {
                                            lastIdx = idx
                                            selectedIndex = idx
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                }
                            }
                        },
                ) {
                    val reveal = chartReveal.value.coerceIn(0f, 1f)
                    if (kind == WellbeingTrendChartKind.SLEEP) {
                        drawSleepChart(
                            series = series,
                            guideIndex = guideIndex,
                            guideAlpha = guideAlpha,
                            reveal = reveal,
                            textMeasurer = textMeasurer,
                            axisStyle = axisStyle,
                            wakeLabelStyle = wakeLabelStyle,
                            hoursColor = fixed.wellbeingSleep.copy(alpha = 0.50f),
                            hoursBorderColor = fixed.wellbeingSleep,
                            qualityColor = fixed.wellbeingSleepQuality,
                            wakeupsColor = fixed.wellbeingWakeups,
                            gridColor = scheme.outlineVariant.copy(alpha = 0.6f),
                            baselineColor = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                            guideColor = fixed.wellbeingSleep,
                            haloColor = chartWell,
                        )
                    } else {
                        drawRatingChart(
                            kind = kind,
                            series = series,
                            guideIndex = guideIndex,
                            guideAlpha = guideAlpha,
                            selectedIndex = selectedIndex,
                            reveal = reveal,
                            textMeasurer = textMeasurer,
                            axisStyle = axisStyle,
                            primaryColor = primaryTone,
                            secondaryColor = fixed.wellbeingFocus,
                            gridColor = scheme.outlineVariant.copy(alpha = 0.6f),
                            guideColor = primaryTone,
                            haloColor = chartWell,
                        )
                    }
                }
            }
        }

        RunNoteDisclosure(
            title = if (tableExpanded) "收起${spec.title}数据表" else "查看${spec.title}数据表",
            expanded = tableExpanded,
            onToggle = { tableExpanded = !tableExpanded },
            modifier = Modifier.testTag("trends_chart_${kind.wire}_table_toggle"),
        ) {
            TrendDataTable(
                spec = spec,
                series = series,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("trends_chart_${kind.wire}_table"),
            )
        }
    }
}

@Composable
private fun LegendLineItem(label: String, color: Color, dashed: Boolean) {
    val strokePx = RunNoteTheme.borders.rule
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        Canvas(
            modifier = Modifier
                .width(RunNoteTheme.androidSpacing.space4)
                .height(RunNoteTheme.androidSpacing.space2)
                .clearAndSetSemantics {},
        ) {
            val y = size.height / 2f
            drawLine(
                color = color,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = strokePx.toPx(),
                cap = StrokeCap.Round,
                pathEffect = if (dashed) {
                    PathEffect.dashPathEffect(
                        floatArrayOf(RunNoteTheme.androidSpacing.space1.toPx(), RunNoteTheme.borders.rule.toPx()),
                        0f,
                    )
                } else {
                    null
                },
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LegendBarItem(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        Box(
            modifier = Modifier
                .size(width = RunNoteTheme.androidSpacing.space3, height = RunNoteTheme.androidSpacing.space2)
                .clip(RunNoteTheme.androidShapes.extraSmall)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TrendDataTable(
    spec: ChartMetaSpec,
    series: List<TrendDay>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = RunNoteTheme.androidSpacing.space1),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            Text(
                text = "日期",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1.3f),
            )
            spec.columns.forEach { col ->
                Text(
                    text = col.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        series.forEach { day ->
            HorizontalDivider(thickness = RunNoteTheme.borders.hairline, color = MaterialTheme.colorScheme.outlineVariant)
            val rowValues = spec.columns.map { col -> col.label to col.format(day) }
            val spokenRow = buildString {
                append(WellbeingChartSpec.fullDateLabel(day.date))
                rowValues.forEach { (label, value) ->
                    append("，")
                    append(label)
                    append(" ")
                    append(if (value == CompanionFormatters.MISSING_VALUE) "没有记录" else value)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = RunNoteTheme.androidSpacing.space1)
                    .semantics(mergeDescendants = true) { contentDescription = spokenRow },
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = WellbeingChartSpec.shortDate(day.date),
                    style = tabularBody,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1.3f),
                )
                rowValues.forEach { (_, value) ->
                    Text(
                        text = value,
                        style = tabularBody,
                        color = if (value == CompanionFormatters.MISSING_VALUE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawRatingChart(
    kind: WellbeingTrendChartKind,
    series: List<TrendDay>,
    guideIndex: Float,
    guideAlpha: Float,
    selectedIndex: Int,
    reveal: Float,
    textMeasurer: TextMeasurer,
    axisStyle: TextStyle,
    primaryColor: Color,
    secondaryColor: Color,
    gridColor: Color,
    guideColor: Color,
    haloColor: Color,
) {
    val labelPadLeft = RunNoteTheme.androidSpacing.space6.toPx() + RunNoteTheme.androidSpacing.space1.toPx()
    val padRight = RunNoteTheme.androidSpacing.space2.toPx()
    val padTop = RunNoteTheme.androidSpacing.space2.toPx()
    val xAxisReserve = RunNoteTheme.androidSpacing.space6.toPx()
    val plotLeft = labelPadLeft
    val plotRight = (size.width - padRight).coerceAtLeast(plotLeft + 1f)
    val plotTop = padTop
    val plotBottom = (size.height - xAxisReserve).coerceAtLeast(plotTop + 1f)
    val plotWidth = plotRight - plotLeft
    val plotHeight = plotBottom - plotTop
    val hairlinePx = RunNoteTheme.borders.hairline.toPx()

    fun yFor(value: Int): Float = plotBottom - (value / 10f) * plotHeight

    // Horizontal gridlines & Y ticks: 0, 5, 10
    listOf(0, 5, 10).forEach { tick ->
        val y = yFor(tick)
        drawLine(
            color = gridColor,
            start = Offset(plotLeft, y),
            end = Offset(plotRight, y),
            strokeWidth = hairlinePx,
        )
        val measured = textMeasurer.measure(tick.toString(), style = axisStyle, maxLines = 1, softWrap = false)
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(
                x = (plotLeft - RunNoteTheme.androidSpacing.space2.toPx() - measured.size.width).coerceAtLeast(0f),
                y = (y - measured.size.height / 2f).coerceIn(0f, plotBottom - measured.size.height / 2f),
            ),
        )
    }

    fun xForFloat(index: Float): Float =
        if (series.size <= 1) plotLeft + plotWidth / 2f else plotLeft + index * plotWidth / (series.size - 1)

    fun xFor(index: Int): Float = xForFloat(index.toFloat())

    if (guideAlpha > 0.01f && series.isNotEmpty()) {
        val sx = xForFloat(guideIndex.coerceIn(0f, series.lastIndex.toFloat()))
        val dash = RunNoteTheme.androidSpacing.space1.toPx()
        drawLine(
            color = guideColor.copy(alpha = 0.60f * guideAlpha),
            start = Offset(sx, plotTop),
            end = Offset(sx, plotBottom),
            strokeWidth = hairlinePx * 1.4f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash), 0f),
        )
    }

    drawXAxisDateLabels(
        series = series,
        xForIndex = ::xFor,
        plotLeft = plotLeft,
        plotRight = plotRight,
        topY = plotBottom + RunNoteTheme.androidSpacing.space1.toPx(),
        textMeasurer = textMeasurer,
        axisStyle = axisStyle,
    )

    val lineStrokePx = RunNoteTheme.borders.rule.toPx() * 1.5f
    val pointRadiusPx = RunNoteTheme.androidSpacing.space1.toPx() * 1.25f
    val haloRadiusPx = pointRadiusPx + RunNoteTheme.borders.rule.toPx()

    if (kind == WellbeingTrendChartKind.ENERGY_FOCUS) {
        drawSeriesLine(
            values = series.map { it.rating(WellbeingRating.ENERGY)?.toFloat() },
            xForIndex = ::xFor,
            yForValue = { plotBottom - ((it * reveal) / 10f) * plotHeight },
            color = primaryColor,
            haloColor = haloColor,
            strokePx = lineStrokePx,
            pointRadiusPx = pointRadiusPx,
            haloRadiusPx = haloRadiusPx,
            dashed = false,
            diamond = false,
        )
        drawSeriesLine(
            values = series.map { it.rating(WellbeingRating.FOCUS)?.toFloat() },
            xForIndex = ::xFor,
            yForValue = { plotBottom - ((it * reveal) / 10f) * plotHeight },
            color = secondaryColor,
            haloColor = haloColor,
            strokePx = lineStrokePx,
            pointRadiusPx = pointRadiusPx,
            haloRadiusPx = haloRadiusPx,
            dashed = true,
            diamond = true,
        )
    } else {
        val ratingKey = when (kind) {
            WellbeingTrendChartKind.MOOD -> WellbeingRating.MOOD
            WellbeingTrendChartKind.ANXIETY -> WellbeingRating.ANXIETY
            WellbeingTrendChartKind.FUNCTIONING -> WellbeingRating.FUNCTIONING
            else -> WellbeingRating.MOOD
        }
        val values = series.map { it.rating(ratingKey)?.toFloat() }
        // Soft area gradient under strictly contiguous recorded runs (missing days stay true gaps).
        var runStart = -1
        fun flushArea(startIdx: Int, endIdx: Int) {
            if (endIdx <= startIdx) return
            val areaPath = Path().apply {
                val firstY = plotBottom - ((values[startIdx]!! * reveal) / 10f) * plotHeight
                moveTo(xFor(startIdx), plotBottom)
                lineTo(xFor(startIdx), firstY)
                for (j in (startIdx + 1)..endIdx) {
                    val py = plotBottom - ((values[j]!! * reveal) / 10f) * plotHeight
                    lineTo(xFor(j), py)
                }
                lineTo(xFor(endIdx), plotBottom)
                close()
            }
            drawPath(
                path = areaPath,
                brush = Brush.verticalGradient(
                    colors = listOf(primaryColor.copy(alpha = 0.18f * reveal), Color.Transparent),
                    startY = plotTop,
                    endY = plotBottom,
                ),
            )
        }
        values.forEachIndexed { i, v ->
            if (v != null) {
                if (runStart < 0) runStart = i
            } else if (runStart >= 0) {
                flushArea(runStart, i - 1)
                runStart = -1
            }
        }
        if (runStart >= 0) flushArea(runStart, values.lastIndex)

        drawSeriesLine(
            values = values,
            xForIndex = ::xFor,
            yForValue = { plotBottom - ((it * reveal) / 10f) * plotHeight },
            color = primaryColor,
            haloColor = haloColor,
            strokePx = lineStrokePx,
            pointRadiusPx = pointRadiusPx,
            haloRadiusPx = haloRadiusPx,
            dashed = false,
            diamond = false,
        )
        // Glowing active scrubber bead on the selected day
        if (guideAlpha > 0.05f && selectedIndex in values.indices) {
            values[selectedIndex]?.let { selVal ->
                val activeCenter = Offset(xFor(selectedIndex), plotBottom - ((selVal * reveal) / 10f) * plotHeight)
                drawCircle(
                    color = primaryColor.copy(alpha = 0.22f * guideAlpha),
                    radius = haloRadiusPx * 1.9f,
                    center = activeCenter,
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.95f * guideAlpha),
                    radius = pointRadiusPx * 1.15f,
                    center = activeCenter,
                )
                drawCircle(
                    color = primaryColor.copy(alpha = guideAlpha),
                    radius = pointRadiusPx * 1.15f,
                    center = activeCenter,
                    style = Stroke(width = lineStrokePx * 0.9f),
                )
            }
        }
    }
}

private fun DrawScope.drawSleepChart(
    series: List<TrendDay>,
    guideIndex: Float,
    guideAlpha: Float,
    reveal: Float,
    textMeasurer: TextMeasurer,
    axisStyle: TextStyle,
    wakeLabelStyle: TextStyle,
    hoursColor: Color,
    hoursBorderColor: Color,
    qualityColor: Color,
    wakeupsColor: Color,
    gridColor: Color,
    baselineColor: Color,
    guideColor: Color,
    haloColor: Color,
) {
    val labelPadLeft = RunNoteTheme.androidSpacing.space6.toPx() + RunNoteTheme.androidSpacing.space1.toPx()
    val labelPadRight = RunNoteTheme.androidSpacing.space6.toPx() + RunNoteTheme.androidSpacing.space1.toPx()
    val padTop = RunNoteTheme.androidSpacing.space2.toPx()
    val xAxisReserve = RunNoteTheme.androidSpacing.space6.toPx()
    val plotLeft = labelPadLeft
    val plotRight = (size.width - labelPadRight).coerceAtLeast(plotLeft + 1f)
    val plotTop = padTop
    val plotBottom = (size.height - xAxisReserve).coerceAtLeast(plotTop + 1f)
    val plotWidth = plotRight - plotLeft
    val totalHeight = plotBottom - plotTop
    val hairlinePx = RunNoteTheme.borders.hairline.toPx()

    // Upper 2/3 above baseline (hours & quality); lower 1/3 below baseline (wakeups downward).
    val baselineY = plotTop + totalHeight * (2f / 3f)
    val aboveHeight = (baselineY - plotTop).coerceAtLeast(1f)
    val belowHeight = (plotBottom - baselineY).coerceAtLeast(1f)

    val hoursTop = WellbeingChartSpec.sleepAxisTopHours(series)
    val wakeTop = WellbeingChartSpec.sleepWakeupsTop(series)
    val perWakePx = belowHeight / (wakeTop + 1.5f)

    // Above-baseline gridlines & left ticks (0, hoursTop/2, hoursTop)
    listOf(0, hoursTop / 2, hoursTop).forEach { hourTick ->
        val y = baselineY - (hourTick.toFloat() / hoursTop) * aboveHeight
        drawLine(
            color = if (hourTick == 0) baselineColor else gridColor,
            start = Offset(plotLeft, y),
            end = Offset(plotRight, y),
            strokeWidth = if (hourTick == 0) RunNoteTheme.borders.hairline.toPx() * 1.5f else hairlinePx,
        )
        val measured = textMeasurer.measure(hourTick.toString(), style = axisStyle, maxLines = 1, softWrap = false)
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(
                x = (plotLeft - RunNoteTheme.androidSpacing.space2.toPx() - measured.size.width).coerceAtLeast(0f),
                y = (y - measured.size.height / 2f).coerceIn(0f, plotBottom - measured.size.height / 2f),
            ),
        )
    }

    // Right ticks for sleep quality (5, 10)
    listOf(5, 10).forEach { qTick ->
        val y = baselineY - (qTick / 10f) * aboveHeight
        val measured = textMeasurer.measure(qTick.toString(), style = axisStyle, maxLines = 1, softWrap = false)
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(
                x = (plotRight + RunNoteTheme.androidSpacing.space2.toPx()).coerceAtMost(size.width - measured.size.width),
                y = (y - measured.size.height / 2f).coerceIn(0f, plotBottom - measured.size.height / 2f),
            ),
        )
    }

    // Reference line at 4 wakeups below baseline
    val ref4Y = baselineY + 4f * perWakePx
    drawLine(
        color = gridColor,
        start = Offset(plotLeft, ref4Y),
        end = Offset(plotRight, ref4Y),
        strokeWidth = hairlinePx,
    )
    val ref4Label = textMeasurer.measure("4", style = axisStyle, maxLines = 1, softWrap = false)
    drawText(
        textLayoutResult = ref4Label,
        topLeft = Offset(
            x = (plotLeft - RunNoteTheme.androidSpacing.space2.toPx() - ref4Label.size.width).coerceAtLeast(0f),
            y = (ref4Y - ref4Label.size.height / 2f).coerceIn(baselineY, plotBottom - ref4Label.size.height),
        ),
    )

    val count = series.size.coerceAtLeast(1)
    val slotWidth = plotWidth / count
    val barWidth = (slotWidth * 0.56f).coerceAtMost(RunNoteTheme.androidSpacing.space4.toPx() + RunNoteTheme.borders.rule.toPx())
    val cornerRadius = CornerRadius(RunNoteTheme.androidSpacing.space1.toPx(), RunNoteTheme.androidSpacing.space1.toPx())

    fun xCenterFloat(index: Float): Float = plotLeft + (index + 0.5f) * slotWidth

    fun xCenter(index: Int): Float = xCenterFloat(index.toFloat())

    if (guideAlpha > 0.01f && series.isNotEmpty()) {
        val sx = xCenterFloat(guideIndex.coerceIn(0f, series.lastIndex.toFloat()))
        drawLine(
            color = guideColor.copy(alpha = guideColor.alpha * guideAlpha),
            start = Offset(sx, plotTop),
            end = Offset(sx, plotBottom),
            strokeWidth = hairlinePx,
        )
    }

    drawXAxisDateLabels(
        series = series,
        xForIndex = ::xCenter,
        plotLeft = plotLeft,
        plotRight = plotRight,
        topY = plotBottom + RunNoteTheme.androidSpacing.space1.toPx(),
        textMeasurer = textMeasurer,
        axisStyle = axisStyle,
    )

    var lastWakeLabelRight = Float.NEGATIVE_INFINITY
    series.forEachIndexed { idx, day ->
        val cx = xCenter(idx)
        val left = cx - barWidth / 2f

        day.sleepHours?.let { hours ->
            val h = hours.toFloat().coerceIn(0f, hoursTop.toFloat())
            val barH = (h / hoursTop) * aboveHeight * reveal
            if (barH > 0f) {
                drawRoundRect(
                    color = hoursColor,
                    topLeft = Offset(left, baselineY - barH),
                    size = Size(barWidth, barH),
                    cornerRadius = cornerRadius,
                )
            } else {
                drawLine(
                    color = hoursBorderColor,
                    start = Offset(left, baselineY),
                    end = Offset(left + barWidth, baselineY),
                    strokeWidth = RunNoteTheme.borders.rule.toPx(),
                )
            }
        }

        day.sleepWakeups?.let { wakeups ->
            val barH = wakeups * perWakePx * reveal
            if (barH > 0f) {
                drawRoundRect(
                    color = wakeupsColor,
                    topLeft = Offset(left, baselineY),
                    size = Size(barWidth, barH),
                    cornerRadius = cornerRadius,
                )
            }
            val labelText = wakeups.toString()
            val measured = textMeasurer.measure(labelText, style = wakeLabelStyle, maxLines = 1, softWrap = false)
            val labelLeft = cx - measured.size.width / 2f
            val labelTop = (baselineY + barH + RunNoteTheme.borders.hairline.toPx())
                .coerceAtMost(plotBottom - measured.size.height)
            if (labelLeft >= lastWakeLabelRight + RunNoteTheme.borders.hairline.toPx()) {
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(labelLeft.coerceIn(plotLeft, plotRight - measured.size.width), labelTop),
                )
                lastWakeLabelRight = labelLeft + measured.size.width
            }
        }
    }

    drawSeriesLine(
        values = series.map { it.rating(WellbeingRating.SLEEP_QUALITY)?.toFloat() },
        xForIndex = ::xCenter,
        yForValue = { baselineY - (it / 10f) * aboveHeight },
        color = qualityColor,
        haloColor = haloColor,
        strokePx = RunNoteTheme.borders.rule.toPx() * 1.25f,
        pointRadiusPx = RunNoteTheme.androidSpacing.space1.toPx() * 0.9f,
        haloRadiusPx = RunNoteTheme.androidSpacing.space1.toPx() * 1.3f,
        dashed = true,
        diamond = false,
    )
}

/**
 * Connects strictly adjacent recorded days with straight segments; any missing (`null`) day leaves
 * an open gap and never connects across or falls back to zero.
 */
private fun DrawScope.drawSeriesLine(
    values: List<Float?>,
    xForIndex: (Int) -> Float,
    yForValue: (Float) -> Float,
    color: Color,
    haloColor: Color,
    strokePx: Float,
    pointRadiusPx: Float,
    haloRadiusPx: Float,
    dashed: Boolean,
    diamond: Boolean,
) {
    val dashEffect = if (dashed) {
        PathEffect.dashPathEffect(
            floatArrayOf(RunNoteTheme.androidSpacing.space2.toPx(), RunNoteTheme.androidSpacing.space1.toPx()),
            0f,
        )
    } else {
        null
    }
    for (i in 0 until values.size - 1) {
        val current = values[i] ?: continue
        val next = values[i + 1] ?: continue
        drawLine(
            color = color,
            start = Offset(xForIndex(i), yForValue(current)),
            end = Offset(xForIndex(i + 1), yForValue(next)),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
            pathEffect = dashEffect,
        )
    }

    val borderStroke = Stroke(width = RunNoteTheme.borders.rule.toPx(), join = StrokeJoin.Round)
    values.forEachIndexed { idx, value ->
        if (value == null) return@forEachIndexed
        val center = Offset(xForIndex(idx), yForValue(value))
        if (diamond) {
            val r = pointRadiusPx * 1.15f
            val path = Path().apply {
                moveTo(center.x, center.y - r)
                lineTo(center.x + r, center.y)
                lineTo(center.x, center.y + r)
                lineTo(center.x - r, center.y)
                close()
            }
            drawPath(path = path, color = haloColor, style = borderStroke)
            drawPath(path = path, color = color)
        } else {
            drawCircle(color = haloColor, radius = haloRadiusPx, center = center)
            drawCircle(color = color, radius = pointRadiusPx, center = center)
        }
    }
}

private fun DrawScope.drawXAxisDateLabels(
    series: List<TrendDay>,
    xForIndex: (Int) -> Float,
    plotLeft: Float,
    plotRight: Float,
    topY: Float,
    textMeasurer: TextMeasurer,
    axisStyle: TextStyle,
) {
    if (series.isEmpty()) return
    val minGap = RunNoteTheme.androidSpacing.space1.toPx()
    val measured = series.map { day ->
        textMeasurer.measure(
            WellbeingChartSpec.shortDate(day.date),
            style = axisStyle,
            maxLines = 1,
            softWrap = false,
        )
    }
    val maxWidth = measured.maxOf { it.size.width }.toFloat()
    val stepPx = if (series.size <= 1) plotRight - plotLeft else (xForIndex(1) - xForIndex(0)).coerceAtLeast(1f)
    val lastIdx = series.lastIndex
    val lastLayout = measured[lastIdx]
    val lastLeft = (xForIndex(lastIdx) - lastLayout.size.width / 2f).coerceIn(plotLeft, plotRight - lastLayout.size.width)
    val firstLeft = (xForIndex(0) - measured[0].size.width / 2f).coerceIn(plotLeft, plotRight - measured[0].size.width)
    val firstRight = firstLeft + measured[0].size.width
    val stride = (1..series.size).firstOrNull { s ->
        val nextLeft = if (s < lastIdx) {
            (xForIndex(s) - measured[s].size.width / 2f).coerceIn(plotLeft, plotRight - measured[s].size.width)
        } else {
            lastLeft
        }
        firstRight + minGap <= nextLeft && s * stepPx >= maxWidth + minGap
    } ?: series.size

    var lastDrawnRight = Float.NEGATIVE_INFINITY
    var idx = 0
    while (idx < lastIdx) {
        val layout = measured[idx]
        val left = (xForIndex(idx) - layout.size.width / 2f).coerceIn(plotLeft, plotRight - layout.size.width)
        val right = left + layout.size.width
        if (left >= lastDrawnRight + minGap && right + minGap <= lastLeft) {
            drawText(textLayoutResult = layout, topLeft = Offset(left, topY))
            lastDrawnRight = right
        }
        idx += stride
    }
    drawText(textLayoutResult = lastLayout, topLeft = Offset(lastLeft, topY))
}

/** Dates and values in readouts and tables: body size with tabular figures, not monospace. */
private val tabularBody: TextStyle
    @Composable get() = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
