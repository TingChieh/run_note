package com.tingchieh.runnote.ui.report

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.components.RunNoteDisclosure
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.trends.WellbeingChartSpec
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DoseChangeKind
import com.tingchieh.runnote.wellbeing.MedicationText
import com.tingchieh.runnote.wellbeing.ReportDoseChange
import com.tingchieh.runnote.wellbeing.ReportMedicationStat
import com.tingchieh.runnote.wellbeing.ReportNote
import com.tingchieh.runnote.wellbeing.ReportRatingStat
import com.tingchieh.runnote.wellbeing.ReportSymptomEvent
import com.tingchieh.runnote.wellbeing.SymptomStat
import com.tingchieh.runnote.wellbeing.TrendDay
import com.tingchieh.runnote.wellbeing.WellbeingCsvKind
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingReport
import com.tingchieh.runnote.wellbeing.WellbeingReportMath
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

private const val MISSING = CompanionFormatters.MISSING_VALUE
private const val UNLINKED_LABEL = "未关联到某种药"
private const val COLLAPSED_NOTES_LIMIT = 4
private val REPORT_DATE_TIME = DateTimeFormatter.ofPattern("M/d HH:mm", Locale.ROOT)

@Composable
internal fun ReportOverviewSection(
    report: WellbeingReport,
    previous: WellbeingReport?,
    expanded: Boolean,
    modifier: Modifier = Modifier,
) {
    val fixed = RunNoteTheme.fixed
    val effectDays = remember(report.symptomEvents) {
        report.symptomEvents.mapTo(HashSet()) { it.symptom.entryDate }.size
    }
    val prevEffectDays = remember(previous) {
        previous?.symptomEvents?.mapTo(HashSet()) { it.symptom.entryDate }?.size
    }
    val topSymptom = remember(report.symptoms) {
        report.symptoms.sortedWith(
            compareByDescending<SymptomStat> { it.days }
                .thenByDescending { it.count }
                .thenBy { it.symptom },
        ).firstOrNull()
    }

    val daysDelta = WellbeingReportMath.deltaInt(report.coverage.daysWithEntry, previous?.coverage?.daysWithEntry)
    val dosesDelta = WellbeingReportMath.deltaInt(report.doses.size, previous?.doses?.size)
    val effectsDelta = WellbeingReportMath.deltaInt(report.symptomEvents.size, previous?.symptomEvents?.size)

    val daysCard: @Composable (Modifier) -> Unit = { cardModifier ->
        OverviewTileCard(
            title = "记录了几天",
            figure = report.coverage.daysWithEntry.toString(),
            unit = "/ ${report.coverage.daysInRange} 天",
            deltaText = WellbeingReportMath.deltaText(daysDelta),
            deltaSpoken = WellbeingReportMath.deltaSpoken(daysDelta, unit = " 天"),
            accentColor = fixed.wellbeingNote,
            progressFraction = (report.coverage.daysWithEntry.toFloat() / report.coverage.daysInRange.coerceAtLeast(1)).coerceIn(0f, 1f),
            subtext = "没有状态记录的日子不代表情况好或不好。",
            modifier = cardModifier.testTag("report_stat_days"),
        )
    }
    val dosesCard: @Composable (Modifier) -> Unit = { cardModifier ->
        val medDetail = if (report.medications.isEmpty()) {
            "这段时间没有服药记录。"
        } else {
            "${report.medications.size} 种药：${report.medications.joinToString("、") { "${it.name} ${it.doseCount} 次" }}"
        }
        OverviewTileCard(
            title = "服药",
            figure = report.doses.size.toString(),
            unit = "次",
            deltaText = WellbeingReportMath.deltaText(dosesDelta),
            deltaSpoken = WellbeingReportMath.deltaSpoken(dosesDelta, unit = " 次", moreLess = true),
            accentColor = fixed.wellbeingDose,
            progressFraction = null,
            subtext = medDetail,
            modifier = cardModifier.testTag("report_stat_doses"),
        )
    }
    val effectsCard: @Composable (Modifier) -> Unit = { cardModifier ->
        val sub = buildString {
            if (topSymptom != null) {
                append("最常出现：${topSymptom.symptom}（${topSymptom.days} 天）")
            } else {
                append("这段时间没有记录副作用。")
            }
            if (prevEffectDays != null) {
                append(" · 上一段 $prevEffectDays 天")
            }
        }
        OverviewTileCard(
            title = "副作用",
            figure = report.symptomEvents.size.toString(),
            unit = "条 · $effectDays 天",
            deltaText = WellbeingReportMath.deltaText(effectsDelta),
            deltaSpoken = WellbeingReportMath.deltaSpoken(effectsDelta, unit = " 条", moreLess = true),
            accentColor = fixed.wellbeingEffect,
            progressFraction = null,
            subtext = sub,
            modifier = cardModifier.testTag("report_stat_effects"),
        )
    }

    if (expanded) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max)
                .testTag("report_overview"),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
        ) {
            daysCard(Modifier.weight(1f).fillMaxHeight())
            dosesCard(Modifier.weight(1f).fillMaxHeight())
            effectsCard(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth().testTag("report_overview"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            daysCard(Modifier.fillMaxWidth())
            dosesCard(Modifier.fillMaxWidth())
            effectsCard(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun OverviewTileCard(
    title: String,
    figure: String,
    unit: String,
    deltaText: String,
    deltaSpoken: String,
    accentColor: Color,
    progressFraction: Float?,
    subtext: String,
    modifier: Modifier = Modifier,
) {
    RunNoteCard(
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            Box(
                modifier = Modifier
                    .size(RunNoteTheme.androidSpacing.space3)
                    .clip(RunNoteTheme.androidShapes.full)
                    .background(accentColor),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            CompositionLocalProvider(LocalDensity provides cappedMetricDensity()) {
                Text(
                    text = figure,
                    style = RunNoteTheme.androidTypography.metricLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            Text(
                text = unit,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).alignByBaseline(),
            )
            if (deltaText.isNotEmpty()) {
                DeltaPill(text = deltaText, spoken = deltaSpoken)
            }
        }
        if (progressFraction != null) {
            TrackBar(
                fillColor = accentColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainer,
                startFraction = 0f,
                widthFraction = progressFraction,
            )
        }
        Text(
            text = subtext,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun ReportMeasuresSection(
    report: WellbeingReport,
    previous: WellbeingReport?,
    expanded: Boolean,
    modifier: Modifier = Modifier,
) {
    val ratingMeasures = remember {
        WellbeingRating.entries.filter { it != WellbeingRating.SLEEP_QUALITY }
    }

    if (expanded) {
        val pairs = ratingMeasures.chunked(2)
        Column(
            modifier = modifier.fillMaxWidth().testTag("report_measures"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
            ) {
                RatingMeasureCard(
                    rating = pairs[0][0],
                    stat = report.ratingStat(pairs[0][0]),
                    previous = previous?.ratingStat(pairs[0][0]),
                    series = report.series,
                    modifier = Modifier.weight(1f),
                )
                RatingMeasureCard(
                    rating = pairs[0][1],
                    stat = report.ratingStat(pairs[0][1]),
                    previous = previous?.ratingStat(pairs[0][1]),
                    series = report.series,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
            ) {
                RatingMeasureCard(
                    rating = pairs[1][0],
                    stat = report.ratingStat(pairs[1][0]),
                    previous = previous?.ratingStat(pairs[1][0]),
                    series = report.series,
                    modifier = Modifier.weight(1f),
                )
                RatingMeasureCard(
                    rating = pairs[1][1],
                    stat = report.ratingStat(pairs[1][1]),
                    previous = previous?.ratingStat(pairs[1][1]),
                    series = report.series,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
            ) {
                RatingMeasureCard(
                    rating = pairs[2][0],
                    stat = report.ratingStat(pairs[2][0]),
                    previous = previous?.ratingStat(pairs[2][0]),
                    series = report.series,
                    modifier = Modifier.weight(1f),
                )
                SleepSummaryCard(
                    report = report,
                    previous = previous,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth().testTag("report_measures"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            ratingMeasures.forEach { rating ->
                RatingMeasureCard(
                    rating = rating,
                    stat = report.ratingStat(rating),
                    previous = previous?.ratingStat(rating),
                    series = report.series,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            SleepSummaryCard(
                report = report,
                previous = previous,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun RatingMeasureCard(
    rating: WellbeingRating,
    stat: ReportRatingStat?,
    previous: ReportRatingStat?,
    series: List<TrendDay>,
    modifier: Modifier = Modifier,
) {
    val fixed = RunNoteTheme.fixed
    val tone = when (rating) {
        WellbeingRating.MOOD -> fixed.wellbeingMood
        WellbeingRating.ANXIETY -> fixed.wellbeingAnxiety
        WellbeingRating.ENERGY -> fixed.wellbeingEnergy
        WellbeingRating.FOCUS -> fixed.wellbeingFocus
        WellbeingRating.FUNCTIONING -> fixed.wellbeingFunction
        WellbeingRating.SLEEP_QUALITY -> fixed.wellbeingSleepQuality
    }
    val direction = WellbeingReportMath.directionLabel(rating)
    val delta = WellbeingReportMath.deltaDouble(stat?.mean, previous?.mean)
    val deltaText = WellbeingReportMath.deltaText(delta)
    val deltaSpoken = WellbeingReportMath.deltaSpoken(delta)

    RunNoteCard(
        modifier = modifier.testTag("report_measure_${rating.wire}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                Box(
                    modifier = Modifier
                        .size(RunNoteTheme.androidSpacing.space3)
                        .clip(RunNoteTheme.androidShapes.full)
                        .background(tone),
                )
                Text(
                    text = rating.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Text(
                text = direction,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("report_measure_${rating.wire}_direction"),
            )
        }

        if (stat != null && stat.answeredDays > 0 && stat.mean != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                CompositionLocalProvider(LocalDensity provides cappedMetricDensity()) {
                    Text(
                        text = WellbeingReportMath.formatDecimal(stat.mean),
                        style = RunNoteTheme.androidTypography.metricLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
                Text(
                    text = "/ 10 平均",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).alignByBaseline(),
                )
                if (deltaText.isNotEmpty()) {
                    DeltaPill(text = deltaText, spoken = deltaSpoken)
                }
            }

            SparklineStrip(
                values = series.map { it.rating(rating)?.toFloat() },
                maxValue = 10f,
                lineColor = tone,
                haloColor = RunNoteCardDefaults.containerColor(),
                spokenSummary = "${rating.label}折线图，共 ${stat.answeredDays} 天有记录，平均 ${WellbeingReportMath.formatDecimal(stat.mean)} 分，$direction",
                modifier = Modifier.testTag("report_spark_${rating.wire}"),
            )

            RangeBar(
                minFraction = (stat.min ?: 0) / 10f,
                maxFraction = (stat.max ?: 0) / 10f,
                meanFraction = (stat.mean.toFloat() / 10f).coerceIn(0f, 1f),
                toneColor = tone,
                trackColor = MaterialTheme.colorScheme.surfaceContainer,
            )

            Text(
                text = "${stat.answeredDays} 天有记录 · 最低 ${stat.min} · 最高 ${stat.max} · 首次 ${stat.first} · 最近 ${stat.last}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = MISSING,
                style = RunNoteTheme.androidTypography.metricLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { contentDescription = "${rating.label}：没有记录" },
            )
            Text(
                text = "这段时间没有${rating.label}记录。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SleepSummaryCard(
    report: WellbeingReport,
    previous: WellbeingReport?,
    modifier: Modifier = Modifier,
) {
    val fixed = RunNoteTheme.fixed
    val sleep = report.sleep
    val qualityStat = report.ratingStat(WellbeingRating.SLEEP_QUALITY)
    val prevQualityStat = previous?.ratingStat(WellbeingRating.SLEEP_QUALITY)
    val hasAny = sleep.answeredDays > 0 || sleep.qualityAnsweredDays > 0 || sleep.wakeupsAnsweredDays > 0

    val hoursDelta = WellbeingReportMath.deltaDouble(sleep.meanHours, previous?.sleep?.meanHours)
    val qualityDelta = WellbeingReportMath.deltaDouble(sleep.meanQuality, prevQualityStat?.mean ?: previous?.sleep?.meanQuality)
    val wakeDelta = WellbeingReportMath.deltaDouble(sleep.meanWakeups, previous?.sleep?.meanWakeups)

    val wakeValues = remember(report.series) { report.series.mapNotNull { it.sleepWakeups } }
    val maxWakeups = wakeValues.maxOrNull() ?: 0
    val clearNights = wakeValues.count { it == 0 }

    RunNoteCard(
        modifier = modifier.testTag("report_measure_sleep"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                Box(
                    modifier = Modifier
                        .size(RunNoteTheme.androidSpacing.space3)
                        .clip(RunNoteTheme.androidShapes.full)
                        .background(fixed.wellbeingSleep),
                )
                Text(
                    text = "睡眠",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Text(
                text = "时长 / 质量 / 夜间醒来",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!hasAny) {
            Text(
                text = MISSING,
                style = RunNoteTheme.androidTypography.metricLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { contentDescription = "睡眠：没有记录" },
            )
            Text(
                text = "这段时间没有睡眠记录。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            // 1. Sleep duration
            Column(
                modifier = Modifier.fillMaxWidth().testTag("report_sleep_hours"),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    Text(
                        text = "平均睡眠时长",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (hoursDelta != null) {
                        DeltaPill(
                            text = WellbeingReportMath.deltaText(hoursDelta),
                            spoken = WellbeingReportMath.deltaSpoken(hoursDelta, unit = " 小时"),
                        )
                    }
                }
                if (sleep.meanHours != null && sleep.answeredDays > 0) {
                    CompositionLocalProvider(LocalDensity provides cappedMetricDensity()) {
                        Text(
                            text = WellbeingChartSpec.formatSleepHours(BigDecimal.valueOf(sleep.meanHours)),
                            style = RunNoteTheme.androidTypography.metricMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    RangeBar(
                        minFraction = ((sleep.minHours ?: 0.0) / 14.0).toFloat().coerceIn(0f, 1f),
                        maxFraction = ((sleep.maxHours ?: 0.0) / 14.0).toFloat().coerceIn(0f, 1f),
                        meanFraction = (sleep.meanHours / 14.0).toFloat().coerceIn(0f, 1f),
                        toneColor = fixed.wellbeingSleep,
                        trackColor = MaterialTheme.colorScheme.surfaceContainer,
                    )
                    Text(
                        text = "${sleep.answeredDays} 晚有记录 · 最短 ${WellbeingReportMath.formatDecimal(sleep.minHours ?: 0.0)} · 最长 ${WellbeingReportMath.formatDecimal(sleep.maxHours ?: 0.0)} 小时",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(text = MISSING, style = RunNoteTheme.androidTypography.metricMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = "没有睡眠时长记录", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            RunNoteDivider()

            // 2. Sleep quality (shown with sleep)
            Column(
                modifier = Modifier.fillMaxWidth().testTag("report_sleep_quality"),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    Text(
                        text = "睡眠质量（越高越好）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (qualityDelta != null) {
                        DeltaPill(
                            text = WellbeingReportMath.deltaText(qualityDelta),
                            spoken = WellbeingReportMath.deltaSpoken(qualityDelta),
                        )
                    }
                }
                if (sleep.meanQuality != null && sleep.qualityAnsweredDays > 0 && qualityStat != null) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                    ) {
                        CompositionLocalProvider(LocalDensity provides cappedMetricDensity()) {
                            Text(
                                text = WellbeingReportMath.formatDecimal(sleep.meanQuality),
                                style = RunNoteTheme.androidTypography.metricMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.alignByBaseline(),
                            )
                        }
                        Text(
                            text = "/ 10 平均",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                    RangeBar(
                        minFraction = (qualityStat.min ?: 0) / 10f,
                        maxFraction = (qualityStat.max ?: 0) / 10f,
                        meanFraction = (sleep.meanQuality.toFloat() / 10f).coerceIn(0f, 1f),
                        toneColor = fixed.wellbeingSleepQuality,
                        trackColor = MaterialTheme.colorScheme.surfaceContainer,
                    )
                    Text(
                        text = "${sleep.qualityAnsweredDays} 晚有记录 · 最低 ${qualityStat.min} · 最高 ${qualityStat.max} · 首次 ${qualityStat.first} · 最近 ${qualityStat.last}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(text = MISSING, style = RunNoteTheme.androidTypography.metricMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = "没有睡眠质量记录", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            RunNoteDivider()

            // 3. Night wakeups
            Column(
                modifier = Modifier.fillMaxWidth().testTag("report_sleep_wakeups"),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    Text(
                        text = "平均每晚醒来（越少越连续）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (wakeDelta != null) {
                        DeltaPill(
                            text = WellbeingReportMath.deltaText(wakeDelta),
                            spoken = WellbeingReportMath.deltaSpoken(wakeDelta, unit = " 次"),
                        )
                    }
                }
                if (sleep.meanWakeups != null && sleep.wakeupsAnsweredDays > 0) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                    ) {
                        CompositionLocalProvider(LocalDensity provides cappedMetricDensity()) {
                            Text(
                                text = WellbeingReportMath.formatDecimal(sleep.meanWakeups),
                                style = RunNoteTheme.androidTypography.metricMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.alignByBaseline(),
                            )
                        }
                        Text(
                            text = "次",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                    Text(
                        text = "${sleep.wakeupsAnsweredDays} 晚有记录 · 最多一晚 $maxWakeups 次 · $clearNights 晚整晚没醒",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(text = MISSING, style = RunNoteTheme.androidTypography.metricMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = "没有夜间醒来记录", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun ReportDailyDataTableCard(
    series: List<TrendDay>,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(series) { mutableStateOf(false) }

    RunNoteCard(
        modifier = modifier.testTag("report_daily_table_card"),
    ) {
        RunNoteDisclosure(
            title = if (expanded) "收起逐日数据表" else "查看逐日数据表（${series.size} 天）",
            expanded = expanded,
            onToggle = { expanded = !expanded },
            modifier = Modifier.testTag("report_daily_table_toggle"),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().testTag("report_daily_table"),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = RunNoteTheme.androidSpacing.space1),
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    Text("日期", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1.2f))
                    Text("开心", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                    Text("焦虑", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                    Text("睡眠", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
                    Text("服药", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                    Text("症状", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                }
                series.forEach { day ->
                    HorizontalDivider(thickness = RunNoteTheme.borders.hairline, color = MaterialTheme.colorScheme.outlineVariant)
                    val mood = day.rating(WellbeingRating.MOOD)?.toString() ?: MISSING
                    val anxiety = day.rating(WellbeingRating.ANXIETY)?.toString() ?: MISSING
                    val sleep = day.sleepHours?.let { WellbeingChartSpec.formatSleepHoursShort(it) } ?: MISSING
                    val doses = if (day.doseCount > 0) day.doseCount.toString() else MISSING
                    val symptoms = if (day.symptomCount > 0) day.symptomCount.toString() else MISSING
                    val spoken = buildString {
                        append(WellbeingChartSpec.fullDateLabel(day.date))
                        append("，开心 ")
                        append(if (mood == MISSING) "没有记录" else mood)
                        append("，焦虑 ")
                        append(if (anxiety == MISSING) "没有记录" else anxiety)
                        append("，睡眠 ")
                        append(if (day.sleepHours == null) "没有记录" else WellbeingChartSpec.formatSleepHours(day.sleepHours))
                        append("，服药 ")
                        append(if (day.doseCount > 0) "${day.doseCount} 次" else "0 次")
                        append("，副作用 ")
                        append(if (day.symptomCount > 0) "${day.symptomCount} 条" else "0 条")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = RunNoteTheme.androidSpacing.space1)
                            .semantics(mergeDescendants = true) { contentDescription = spoken },
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(WellbeingChartSpec.shortDate(day.date), style = tabularBody, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1.2f))
                        Text(mood, style = tabularBody, color = if (mood == MISSING) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                        Text(anxiety, style = tabularBody, color = if (anxiety == MISSING) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                        Text(sleep, style = tabularBody, color = if (sleep == MISSING) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
                        Text(doses, style = tabularBody, color = if (doses == MISSING) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                        Text(symptoms, style = tabularBody, color = if (symptoms == MISSING) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportMedicationsCard(
    report: WellbeingReport,
    previous: WellbeingReport?,
    modifier: Modifier = Modifier,
) {
    val fixed = RunNoteTheme.fixed
    val zone = remember(report.timezone) {
        runCatching { ZoneId.of(report.timezone) }.getOrElse { ZoneId.systemDefault() }
    }
    val doseCountsByMedDay = remember(report.doses) {
        report.doses.groupBy { it.medicationName }.mapValues { (_, list) ->
            list.groupingBy { it.entryDate }.eachCount()
        }
    }

    RunNoteCard(
        modifier = modifier.testTag("report_medications_card"),
    ) {
        Text(
            text = "服药",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        if (report.medications.isEmpty()) {
            Text(
                text = "这段时间没有服药记录。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            report.medications.forEachIndexed { index, med ->
                if (index > 0) RunNoteDivider()
                val earlierCount = previous?.let { prev ->
                    prev.medications.firstOrNull { it.name == med.name }?.doseCount ?: 0
                }
                val delta = WellbeingReportMath.deltaInt(med.doseCount, earlierCount)
                val perDay = doseCountsByMedDay[med.name].orEmpty()
                val changedDates = remember(med.timeline) {
                    med.timeline.filter { it.kind == DoseChangeKind.CHANGED }.mapTo(HashSet()) { it.date }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_medication_${med.name}"),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(RunNoteTheme.androidSpacing.space3)
                                .clip(RunNoteTheme.androidShapes.full)
                                .background(fixed.wellbeingDose),
                        )
                        Text(
                            text = med.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (delta != null) {
                            DeltaPill(
                                text = WellbeingReportMath.deltaText(delta),
                                spoken = WellbeingReportMath.deltaSpoken(delta, unit = " 次", moreLess = true),
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    ) {
                        CompositionLocalProvider(LocalDensity provides cappedMetricDensity()) {
                            Text(
                                text = "${med.doseCount}",
                                style = RunNoteTheme.androidTypography.metricMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.alignByBaseline(),
                            )
                        }
                        Text(
                            text = buildString {
                                append("次")
                                if (med.totalPills > 0.0) {
                                    append(" · 共 ${WellbeingReportMath.formatDecimal(med.totalPills, 2)} 颗")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                    ) {
                        SmallPillTag("常规 ${med.scheduledCount}", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                        SmallPillTag("按需 ${med.asNeededCount}", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    Text(
                        text = "首次 ${formatReportDateTime(med.firstTakenAt, zone)} · 最近 ${formatReportDateTime(med.lastTakenAt, zone)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    MedicationActivityStrip(
                        series = report.series,
                        takenPerDay = perDay,
                        changedDates = changedDates,
                        accentColor = fixed.wellbeingDose,
                        mutedColor = MaterialTheme.colorScheme.outlineVariant,
                        spokenSummary = "${med.name}：${perDay.size} 天有服药，共 ${med.doseCount} 次",
                    )

                    MedicationTimelineList(med = med, zone = zone)
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                LegendDotItem("这天服药了", fixed.wellbeingDose, ring = false)
                LegendDotItem("这天没服药", MaterialTheme.colorScheme.outlineVariant, ring = false)
                LegendDotItem("剂量与上一次不同", fixed.wellbeingDose, ring = true)
            }
        }
    }
}

@Composable
private fun MedicationTimelineList(med: ReportMedicationStat, zone: ZoneId) {
    val fixed = RunNoteTheme.fixed
    val changes = remember(med.timeline) {
        med.timeline.mapIndexed { idx, item ->
            val desc = formatDoseChangeAmount(item)
            val prevDesc = if (idx == 0) null else formatDoseChangeAmount(med.timeline[idx - 1])
            Triple(item, prevDesc, desc)
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        RunNoteDivider()
        if (changes.size <= 1) {
            val firstText = changes.firstOrNull()?.third
            Text(
                text = if (firstText != null) "剂量没有变化：每次 $firstText" else "剂量没有变化",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = "剂量变化记录",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            changes.forEach { (item, prevDesc, currentDesc) ->
                val whenText = formatReportDateTime(item.takenAt, zone)
                val changed = item.kind == DoseChangeKind.CHANGED
                val lineText = if (item.kind == DoseChangeKind.FIRST_IN_RANGE || prevDesc == null) {
                    "$whenText · 起始 $currentDesc"
                } else {
                    "$whenText · $prevDesc → $currentDesc"
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    if (changed) {
                        Box(
                            modifier = Modifier
                                .size(RunNoteTheme.androidSpacing.space2)
                                .clip(RunNoteTheme.androidShapes.full)
                                .background(fixed.wellbeingDose),
                        )
                    }
                    Text(
                        text = lineText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = if (changed) FontWeight.SemiBold else FontWeight.Normal,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportSymptomsCard(
    report: WellbeingReport,
    modifier: Modifier = Modifier,
) {
    val fixed = RunNoteTheme.fixed
    val ranked = remember(report.symptoms) {
        report.symptoms.sortedWith(
            compareByDescending<SymptomStat> { it.days }
                .thenByDescending { it.count }
                .thenBy { it.symptom },
        )
    }
    val widest = remember(ranked) { max(1, ranked.maxOfOrNull { it.days } ?: 1) }
    val doseMedNames = remember(report.doses) {
        report.doses.associate { it.id to it.medicationName }
    }
    val eventsBySymptom = remember(report.symptomEvents) {
        report.symptomEvents.groupBy { it.symptom.symptom }
    }

    RunNoteCard(
        modifier = modifier.testTag("report_symptoms_card"),
    ) {
        Text(
            text = "副作用",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )

        if (ranked.isEmpty() && report.symptomEvents.isEmpty()) {
            Text(
                text = "这段时间没有记录副作用。没有记录不等于没有症状。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            ranked.forEachIndexed { index, stat ->
                if (index > 0) RunNoteDivider()
                val symptomEvents = eventsBySymptom[stat.symptom].orEmpty()
                val medicineCounts = linkedMedicationCounts(symptomEvents, doseMedNames)
                val precedingList = symptomEvents.mapNotNull { ev ->
                    ev.precedingDose?.let { ev to it }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_symptom_${stat.symptom}"),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stat.symptom,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${stat.days} 天 · ${stat.count} 次",
                            style = tabularBody,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    TrackBar(
                        fillColor = fixed.wellbeingEffect,
                        trackColor = MaterialTheme.colorScheme.surfaceContainer,
                        startFraction = 0f,
                        widthFraction = (stat.days.toFloat() / widest.toFloat()).coerceIn(0.05f, 1f),
                    )

                    val avgText = stat.avgSeverity?.let { "${WellbeingReportMath.formatDecimal(it)}/10" } ?: MISSING
                    val maxText = stat.maxSeverity?.let { "$it/10" } ?: MISSING
                    Text(
                        text = "平均严重度 $avgText · 最高 $maxText · 影响正常生活 ${stat.affectsDailyLifeCount} 次",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (medicineCounts.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                        ) {
                            medicineCounts.forEach { (medName, count) ->
                                val chipTone = if (medName == UNLINKED_LABEL) MaterialTheme.colorScheme.onSurfaceVariant else fixed.wellbeingDose
                                SmallPillTag(
                                    text = "$medName ×$count",
                                    backgroundColor = chipTone.copy(alpha = 0.12f),
                                    borderColor = chipTone.copy(alpha = 0.45f),
                                    textColor = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    precedingList.forEach { (event, preceding) ->
                        Text(
                            text = "${WellbeingChartSpec.shortDate(event.symptom.entryDate)} · 此前最近服药：${preceding.medicationName}（${formatGapMinutes(preceding.minutesBefore)}）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Text(
                text = "药名与此前最近服药仅表示记录的时间先后（24 小时内），不代表该药物导致了该症状；没有记录不等于没有症状。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("report_symptom_caveat"),
            )
        }
    }
}

@Composable
internal fun ReportNotesCard(
    notes: List<ReportNote>,
    modifier: Modifier = Modifier,
) {
    val sorted = remember(notes) { notes.sortedByDescending { it.date } }
    var showAll by remember(notes) { mutableStateOf(false) }
    val expandedDates = remember(notes) { mutableStateMapOf<LocalDate, Boolean>() }
    val overflowingDates = remember(notes) { mutableStateMapOf<LocalDate, Boolean>() }
    val visible = if (showAll) sorted else sorted.take(COLLAPSED_NOTES_LIMIT)

    RunNoteCard(
        modifier = modifier.testTag("report_notes_card"),
    ) {
        Text(
            text = "备注",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        if (sorted.isEmpty()) {
            Text(
                text = "这段时间没有备注。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            visible.forEachIndexed { idx, item ->
                if (idx > 0) RunNoteDivider()
                val isExpanded = expandedDates[item.date] == true
                val canExpand = overflowingDates[item.date] == true || isExpanded
                Column(
                    modifier = Modifier.fillMaxWidth().testTag("report_note_${item.date}"),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    Text(
                        text = WellbeingChartSpec.fullDateLabel(item.date),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = item.note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { layoutResult ->
                            if (!isExpanded) {
                                overflowingDates[item.date] = layoutResult.hasVisualOverflow
                            }
                        },
                    )
                    if (canExpand) {
                        TextButton(
                            onClick = { expandedDates[item.date] = !isExpanded },
                            modifier = Modifier
                                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                .testTag("report_note_toggle_${item.date}"),
                        ) {
                            Text(
                                text = if (isExpanded) "收起" else "展开",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            if (sorted.size > COLLAPSED_NOTES_LIMIT) {
                RunNoteButton(
                    text = if (showAll) "只看最近 $COLLAPSED_NOTES_LIMIT 条" else "显示全部 ${sorted.size} 条备注",
                    onClick = { showAll = !showAll },
                    emphasis = RunNoteButtonEmphasis.Outlined,
                    fullWidth = true,
                    modifier = Modifier.testTag("report_notes_show_all"),
                )
            }
        }
    }
}

@Composable
internal fun ReportExportCard(
    report: WellbeingReport,
    exportingKind: WellbeingCsvKind?,
    exportStatusMessage: String?,
    exportError: String?,
    failedExportKind: WellbeingCsvKind?,
    expanded: Boolean,
    onExport: (WellbeingCsvKind) -> Unit,
    onRetryExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val kinds = WellbeingCsvKind.entries

    RunNoteCard(
        modifier = modifier.testTag("report_export_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "导出 CSV",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "${report.start} 至 ${report.end}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (expanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
            ) {
                kinds.forEach { kind ->
                    ExportActionSlot(
                        kind = kind,
                        exportingKind = exportingKind,
                        onExport = onExport,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
            ) {
                kinds.forEach { kind ->
                    ExportActionSlot(
                        kind = kind,
                        exportingKind = exportingKind,
                        onExport = onExport,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Text(
            text = "导出的文件包含你的个人健康记录，请只保存到可信位置，分享前确认接收对象。以“=”“+”“-”“@”开头的文本会加前置单引号，防止表格软件将其当作公式执行。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        exportStatusMessage?.let { status ->
            RunNoteInlineBanner(
                message = status,
                tone = RunNoteBannerTone.Success,
                modifier = Modifier.testTag("report_export_status"),
            )
        }

        exportError?.let { err ->
            RunNoteInlineBanner(
                message = "导出失败：$err",
                tone = RunNoteBannerTone.Error,
                actionLabel = failedExportKind?.let { "重试导出${it.label}" },
                onAction = failedExportKind?.let { { onRetryExport() } },
                modifier = Modifier.testTag("report_export_error"),
            )
        }
    }
}

@Composable
private fun ExportActionSlot(
    kind: WellbeingCsvKind,
    exportingKind: WellbeingCsvKind?,
    onExport: (WellbeingCsvKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isThisExporting = exportingKind == kind
    val anyExporting = exportingKind != null
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        RunNoteButton(
            text = if (isThisExporting) "导出中…" else kind.buttonLabel,
            onClick = { onExport(kind) },
            emphasis = RunNoteButtonEmphasis.Outlined,
            enabled = !anyExporting,
            loading = isThisExporting,
            fullWidth = true,
            modifier = Modifier
                .semantics {
                    contentDescription = "${kind.buttonLabel}：${kind.description}"
                }
                .testTag("report_export_${kind.wire}"),
        )
        Text(
            text = kind.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// region Small shared primitives

@Composable
private fun DeltaPill(text: String, spoken: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .clip(RunNoteTheme.androidShapes.full)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(RunNoteTheme.borders.hairline, MaterialTheme.colorScheme.outlineVariant, RunNoteTheme.androidShapes.full)
            .padding(horizontal = RunNoteTheme.androidSpacing.space2, vertical = RunNoteTheme.androidSpacing.space1)
            .semantics {
                if (spoken.isNotEmpty()) contentDescription = spoken
            },
    )
}

@Composable
private fun SmallPillTag(
    text: String,
    backgroundColor: Color,
    borderColor: Color,
    textColor: Color,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = textColor,
        modifier = Modifier
            .clip(RunNoteTheme.androidShapes.full)
            .background(backgroundColor)
            .border(RunNoteTheme.borders.hairline, borderColor, RunNoteTheme.androidShapes.full)
            .padding(horizontal = RunNoteTheme.androidSpacing.space2, vertical = RunNoteTheme.androidSpacing.space1),
    )
}

@Composable
private fun TrackBar(
    fillColor: Color,
    trackColor: Color,
    startFraction: Float,
    widthFraction: Float,
) {
    val clampedStart = startFraction.coerceIn(0f, 1f)
    val clampedWidth = widthFraction.coerceIn(0f, 1f - clampedStart)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(RunNoteTheme.androidSpacing.space2)
            .clearAndSetSemantics {},
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = trackColor, cornerRadius = radius)
        if (clampedWidth > 0f) {
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(size.width * clampedStart, 0f),
                size = Size(size.width * clampedWidth, size.height),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun RangeBar(
    minFraction: Float,
    maxFraction: Float,
    meanFraction: Float,
    toneColor: Color,
    trackColor: Color,
) {
    val start = minFraction.coerceIn(0f, 1f)
    val end = maxFraction.coerceIn(start, 1f)
    val mean = meanFraction.coerceIn(0f, 1f)
    val tickWidth = RunNoteTheme.borders.rule
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(RunNoteTheme.androidSpacing.space3)
            .clearAndSetSemantics {},
    ) {
        val barHeight = size.height * 0.55f
        val barTop = (size.height - barHeight) / 2f
        val radius = CornerRadius(barHeight / 2f, barHeight / 2f)
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, barTop),
            size = Size(size.width, barHeight),
            cornerRadius = radius,
        )
        val spanWidth = ((end - start) * size.width).coerceAtLeast(barHeight)
        val spanLeft = (start * size.width).coerceAtMost((size.width - spanWidth).coerceAtLeast(0f))
        drawRoundRect(
            color = toneColor.copy(alpha = 0.45f),
            topLeft = Offset(spanLeft, barTop),
            size = Size(spanWidth, barHeight),
            cornerRadius = radius,
        )
        val tickPx = tickWidth.toPx() * 1.5f
        val tickX = (mean * size.width - tickPx / 2f).coerceIn(0f, (size.width - tickPx).coerceAtLeast(0f))
        drawRoundRect(
            color = toneColor,
            topLeft = Offset(tickX, 0f),
            size = Size(tickPx, size.height),
            cornerRadius = CornerRadius(tickPx / 2f, tickPx / 2f),
        )
    }
}

@Composable
private fun SparklineStrip(
    values: List<Float?>,
    maxValue: Float,
    lineColor: Color,
    haloColor: Color,
    spokenSummary: String,
    modifier: Modifier = Modifier,
) {
    val strokePx = RunNoteTheme.borders.rule
    val dotRadius = RunNoteTheme.androidSpacing.space1
    val pad = RunNoteTheme.androidSpacing.space1
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(RunNoteTheme.androidSpacing.space8)
            .semantics { contentDescription = spokenSummary },
    ) {
        val padPx = pad.toPx()
        val plotW = (size.width - padPx * 2f).coerceAtLeast(1f)
        val plotH = (size.height - padPx * 2f).coerceAtLeast(1f)
        val count = values.size
        fun xAt(i: Int): Float = if (count <= 1) size.width / 2f else padPx + (i.toFloat() / (count - 1)) * plotW
        fun yAt(v: Float): Float = size.height - padPx - (v.coerceIn(0f, maxValue) / maxValue) * plotH

        val lineWidth = strokePx.toPx() * 1.25f
        for (i in 0 until count - 1) {
            val cur = values[i] ?: continue
            val next = values[i + 1] ?: continue
            drawLine(
                color = lineColor,
                start = Offset(xAt(i), yAt(cur)),
                end = Offset(xAt(i + 1), yAt(next)),
                strokeWidth = lineWidth,
                cap = StrokeCap.Round,
            )
        }
        val r = dotRadius.toPx()
        val haloR = r + strokePx.toPx() * 0.7f
        values.forEachIndexed { idx, value ->
            if (value == null) return@forEachIndexed
            val center = Offset(xAt(idx), yAt(value))
            drawCircle(color = haloColor, radius = haloR, center = center)
            drawCircle(color = lineColor, radius = r, center = center)
        }
    }
}

@Composable
private fun MedicationActivityStrip(
    series: List<TrendDay>,
    takenPerDay: Map<LocalDate, Int>,
    changedDates: Set<LocalDate>,
    accentColor: Color,
    mutedColor: Color,
    spokenSummary: String,
) {
    val strokePx = RunNoteTheme.borders.rule
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(RunNoteTheme.androidSpacing.space4)
            .semantics { contentDescription = spokenSummary },
    ) {
        if (series.isEmpty()) return@Canvas
        val slot = size.width / series.size
        val centerY = size.height / 2f
        val useDots = series.size <= 31
        if (useDots) {
            val litR = (minOf(slot * 0.34f, size.height * 0.38f)).coerceAtLeast(strokePx.toPx())
            val offR = (litR * 0.38f).coerceAtLeast(strokePx.toPx() * 0.6f)
            series.forEachIndexed { idx, day ->
                val cx = (idx + 0.5f) * slot
                val lit = (takenPerDay[day.date] ?: 0) > 0
                val changed = day.date in changedDates
                if (lit) {
                    if (changed) {
                        drawCircle(
                            color = accentColor,
                            radius = (litR + strokePx.toPx()).coerceAtMost(size.height / 2f),
                            center = Offset(cx, centerY),
                            style = Stroke(width = strokePx.toPx() * 0.75f),
                        )
                    }
                    drawCircle(color = accentColor, radius = litR * 0.8f, center = Offset(cx, centerY))
                } else {
                    drawCircle(color = mutedColor, radius = offR, center = Offset(cx, centerY))
                }
            }
        } else {
            val barW = (slot * 0.72f).coerceAtLeast(strokePx.toPx() * 0.5f)
            series.forEachIndexed { idx, day ->
                val left = idx * slot + (slot - barW) / 2f
                val lit = (takenPerDay[day.date] ?: 0) > 0
                val barH = if (lit) size.height else size.height * 0.25f
                drawRect(
                    color = if (lit) accentColor else mutedColor,
                    topLeft = Offset(left, size.height - barH),
                    size = Size(barW, barH),
                )
            }
        }
    }
}

@Composable
private fun LegendDotItem(label: String, color: Color, ring: Boolean) {
    val strokePx = RunNoteTheme.borders.hairline
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        Canvas(
            modifier = Modifier
                .size(RunNoteTheme.androidSpacing.space3)
                .clearAndSetSemantics {},
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            if (ring) {
                drawCircle(
                    color = color,
                    radius = size.minDimension / 2f - strokePx.toPx() / 2f,
                    center = center,
                    style = Stroke(width = strokePx.toPx()),
                )
                drawCircle(color = color, radius = size.minDimension * 0.28f, center = center)
            } else {
                drawCircle(color = color, radius = size.minDimension * 0.35f, center = center)
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// endregion

// region Formatting & aggregation helpers

private fun formatReportDateTime(instant: OffsetDateTime, zone: ZoneId): String =
    REPORT_DATE_TIME.format(instant.atZoneSameInstant(zone))

private fun formatDoseChangeAmount(change: ReportDoseChange): String {
    val amount = if (change.doseAmount != null && !change.doseUnit.isNullOrEmpty()) {
        "${WellbeingReportMath.formatDecimal(change.doseAmount, 3)} ${change.doseUnit}"
    } else {
        ""
    }
    return if (change.pills != null) {
        val pills = "${WellbeingReportMath.formatDecimal(change.pills, 2)} 颗"
        if (amount.isNotEmpty()) "$pills（$amount）" else pills
    } else {
        amount.ifEmpty { MISSING }
    }
}

private fun formatGapMinutes(minutes: Int): String = when {
    minutes < 60 -> "$minutes 分钟前"
    minutes % 60 == 0 -> "${minutes / 60} 小时前"
    else -> "${minutes / 60} 小时 ${minutes % 60} 分钟前"
}

private fun linkedMedicationCounts(
    events: List<ReportSymptomEvent>,
    doseMedNames: Map<String, String>,
): List<Pair<String, Int>> {
    if (events.isEmpty()) return emptyList()
    val counts = LinkedHashMap<String, Int>()
    events.forEach { event ->
        val name = event.symptom.doseId?.let { doseMedNames[it] } ?: UNLINKED_LABEL
        counts[name] = (counts[name] ?: 0) + 1
    }
    return counts.entries
        .sortedWith(
            compareBy<Map.Entry<String, Int>> { if (it.key == UNLINKED_LABEL) 1 else 0 }
                .thenByDescending { it.value }
                .thenBy { it.key },
        )
        .map { it.key to it.value }
}

// endregion

/** Dates and values in readouts and tables: body size with tabular figures, not monospace. */
private val tabularBody: TextStyle
    @Composable get() = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")

@Composable
private fun cappedMetricDensity(): Density {
    val density = LocalDensity.current
    return Density(
        density = density.density,
        fontScale = density.fontScale.coerceAtMost(RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE),
    )
}
