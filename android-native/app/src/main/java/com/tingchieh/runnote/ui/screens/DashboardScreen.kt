package com.tingchieh.runnote.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.StreaksData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.ui.companion.DashboardUiState
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.companion.SevenDayBar
import com.tingchieh.runnote.ui.companion.TodayHealthState
import com.tingchieh.runnote.ui.companion.YearlyTotalSummary
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSkeleton
import com.tingchieh.runnote.ui.components.RunNoteSurfaceLevel
import com.tingchieh.runnote.ui.health.HealthRowState
import com.tingchieh.runnote.ui.health.formatReading
import com.tingchieh.runnote.ui.navigation.LocalRunNoteWindowWidthClass
import com.tingchieh.runnote.ui.navigation.RunNoteWindowWidthClass
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onRefresh: () -> Unit,
    onRetryWeekSummary: () -> Unit,
    onRetryWeeklyGoal: () -> Unit,
    onRetryStreaks: () -> Unit,
    onRetryCalendar: () -> Unit,
    onRetryRecentActivities: () -> Unit,
    onRetryFootprintProvinces: () -> Unit,
    onRetryHealth: () -> Unit,
    onSelectDayBar: (Int) -> Unit,
    onActivityClick: (String) -> Unit,
    onViewAllActivities: () -> Unit,
    modifier: Modifier = Modifier,
    onStartRun: (() -> Unit)? = null,
    onOpenHealth: (() -> Unit)? = null,
    onOpenFootprints: (() -> Unit)? = null,
    isOffline: Boolean = false,
    lastSyncLabel: String? = null,
    onDismissRefreshError: (Long) -> Unit = {},
    externalSnackbarManaged: Boolean = false,
    scrollToTopTrigger: Int = 0,
) {
    val scheme = MaterialTheme.colorScheme
    val widthClass = LocalRunNoteWindowWidthClass.current
    val scrollState = rememberScrollState()
    val reduceMotion = RunNoteTheme.reduceMotion
    var lastHandledScrollTrigger by remember { mutableIntStateOf(scrollToTopTrigger) }

    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            if (reduceMotion) scrollState.scrollTo(0) else scrollState.animateScrollTo(0)
        }
    }

    val localSnackbarHostState = remember { SnackbarHostState() }
    if (!externalSnackbarManaged) {
        LaunchedEffect(state.refreshErrorEvent) {
            val event = state.refreshErrorEvent ?: return@LaunchedEffect
            val result = localSnackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = "重试",
                duration = SnackbarDuration.Short,
            )
            onDismissRefreshError(event.id)
            if (result == SnackbarResult.ActionPerformed) {
                onRefresh()
            }
        }
    }

    val horizontalMargin = when (widthClass) {
        RunNoteWindowWidthClass.Compact -> RunNoteTheme.dimens.pageMarginCompact
        RunNoteWindowWidthClass.Medium -> RunNoteTheme.dimens.pageMarginMedium
        RunNoteWindowWidthClass.Expanded -> RunNoteTheme.dimens.pageMarginExpanded
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surface)
            .testTag("dashboard_screen"),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val isNarrowHighFontScale =
                maxWidth < RunNoteTheme.dimens.paneListWidth &&
                    density.fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE
            val isExpandedTwoColumn = widthClass == RunNoteWindowWidthClass.Expanded

            val latestRouteTitle = (state.recentActivities as? Loadable.Content)?.data
                ?.firstOrNull { it.hasRoute }
                ?.title

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(
                        start = horizontalMargin,
                        top = RunNoteTheme.androidSpacing.space3,
                        end = horizontalMargin,
                        bottom = runNoteScrollBottomPadding(),
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (isExpandedTwoColumn) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                    ) {
                        if (isOffline) {
                            OfflineNoticeBanner(lastSyncLabel = lastSyncLabel)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                            ) {
                                WeekSummaryCard(
                                    weekSummary = state.weekSummary,
                                    weeklyGoalKm = state.weeklyGoalKm,
                                    streaks = state.streaks,
                                    isNarrowHighFontScale = isNarrowHighFontScale,
                                    onRetryWeekSummary = onRetryWeekSummary,
                                    onRetryWeeklyGoal = onRetryWeeklyGoal,
                                    onRetryStreaks = onRetryStreaks,
                                    onStartRun = onStartRun,
                                )
                                SevenDayBarsCard(
                                    sevenDayBars = state.sevenDayBars,
                                    selectedBarIndex = state.selectedBarIndex,
                                    isNarrowHighFontScale = isNarrowHighFontScale,
                                    onSelectDayBar = onSelectDayBar,
                                    onRetryCalendar = onRetryCalendar,
                                )
                                YearlyTotalLine(yearlyTotal = state.yearlyTotal)
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                            ) {
                                TodayHealthSection(
                                    health = state.health,
                                    isNarrowHighFontScale = isNarrowHighFontScale,
                                    onOpenHealth = onOpenHealth,
                                    onRetryHealth = onRetryHealth,
                                )
                                RecentRunsSection(
                                    recentActivities = state.recentActivities,
                                    isNarrowHighFontScale = isNarrowHighFontScale,
                                    onActivityClick = onActivityClick,
                                    onViewAllActivities = onViewAllActivities,
                                    onRetryRecentActivities = onRetryRecentActivities,
                                )
                                TodayFootprintsSection(
                                    provinces = state.footprintProvinces,
                                    latestRouteTitle = latestRouteTitle,
                                    onOpenFootprints = onOpenFootprints,
                                    onRetryFootprintProvinces = onRetryFootprintProvinces,
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                    ) {
                        if (isOffline) {
                            OfflineNoticeBanner(lastSyncLabel = lastSyncLabel)
                        }

                        // 1. Week card (hero distance -> sub-metrics -> weekly goal -> streak)
                        WeekSummaryCard(
                            weekSummary = state.weekSummary,
                            weeklyGoalKm = state.weeklyGoalKm,
                            streaks = state.streaks,
                            isNarrowHighFontScale = isNarrowHighFontScale,
                            onRetryWeekSummary = onRetryWeekSummary,
                            onRetryWeeklyGoal = onRetryWeeklyGoal,
                            onRetryStreaks = onRetryStreaks,
                            onStartRun = onStartRun,
                        )

                        // 2. Last 7 days bar chart
                        SevenDayBarsCard(
                            sevenDayBars = state.sevenDayBars,
                            selectedBarIndex = state.selectedBarIndex,
                            isNarrowHighFontScale = isNarrowHighFontScale,
                            onSelectDayBar = onSelectDayBar,
                            onRetryCalendar = onRetryCalendar,
                        )

                        // 3. Today health card (foreground-only, no permission popup)
                        TodayHealthSection(
                            health = state.health,
                            isNarrowHighFontScale = isNarrowHighFontScale,
                            onOpenHealth = onOpenHealth,
                            onRetryHealth = onRetryHealth,
                        )

                        // 4. Recent 3 runs
                        RecentRunsSection(
                            recentActivities = state.recentActivities,
                            isNarrowHighFontScale = isNarrowHighFontScale,
                            onActivityClick = onActivityClick,
                            onViewAllActivities = onViewAllActivities,
                            onRetryRecentActivities = onRetryRecentActivities,
                        )

                        // 5. Footprints summary card (hidden when no data; no MapView on Today)
                        TodayFootprintsSection(
                            provinces = state.footprintProvinces,
                            latestRouteTitle = latestRouteTitle,
                            onOpenFootprints = onOpenFootprints,
                            onRetryFootprintProvinces = onRetryFootprintProvinces,
                        )

                        // 6. Yearly cumulative one-liner (derived from calendar)
                        YearlyTotalLine(yearlyTotal = state.yearlyTotal)
                    }
                }
            }

            if (!externalSnackbarManaged) {
                SnackbarHost(
                    hostState = localSnackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .testTag("today_snackbar_host"),
                )
            }
        }
    }
}

@Composable
private fun OfflineNoticeBanner(lastSyncLabel: String?) {
    val detail = lastSyncLabel?.takeIf { it.isNotBlank() } ?: "尚未完成同步"
    RunNoteInlineBanner(
        message = "离线 · 上次同步：$detail",
        tone = RunNoteBannerTone.Warning,
        modifier = Modifier.testTag("today_offline_banner"),
    )
}

@Composable
private fun WeekSummaryCard(
    weekSummary: Loadable<SummaryData>,
    weeklyGoalKm: Loadable<Double?>,
    streaks: Loadable<StreaksData>,
    isNarrowHighFontScale: Boolean,
    onRetryWeekSummary: () -> Unit,
    onRetryWeeklyGoal: () -> Unit,
    onRetryStreaks: () -> Unit,
    onStartRun: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val density = LocalDensity.current
    val cappedMetricDensity = Density(
        density = density.density,
        fontScale = density.fontScale.coerceAtMost(RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE),
    )

    RunNoteCard(
        level = RunNoteSurfaceLevel.Low,
        contentPadding = PaddingValues(
            horizontal = RunNoteTheme.androidSpacing.space4,
            vertical = RunNoteTheme.androidSpacing.space3,
        ),
        modifier = Modifier.testTag("today_week_card"),
    ) {
        // Card header: 本周 + streak label
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "本周",
                style = MaterialTheme.typography.titleSmall,
                color = scheme.primary,
                modifier = Modifier.semantics { heading() },
            )
            when (streaks) {
                is Loadable.Content -> {
                    val streakText = when {
                        streaks.data.currentWeeks > 0 -> "连续 ${streaks.data.currentWeeks} 周"
                        streaks.data.currentDays > 0 -> "连续 ${streaks.data.currentDays} 天"
                        else -> null
                    }
                    if (streakText != null) {
                        Surface(
                            shape = RunNoteTheme.androidShapes.small,
                            color = scheme.secondaryContainer,
                            contentColor = scheme.onSecondaryContainer,
                            modifier = Modifier.testTag("today_streak_badge"),
                        ) {
                            Text(
                                text = streakText,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(
                                    horizontal = RunNoteTheme.androidSpacing.space2,
                                    vertical = RunNoteTheme.androidSpacing.space1,
                                ),
                            )
                        }
                    }
                }
                Loadable.Loading, is Loadable.Error -> Unit
            }
        }

        when (weekSummary) {
            Loadable.Loading -> {
                RunNoteSkeleton(
                    lineCount = 3,
                    delayMs = 0,
                    contentDescription = "正在加载本周统计",
                    modifier = Modifier.testTag("dashboard_summary_loading"),
                )
            }
            is Loadable.Error -> {
                RunNoteInlineBanner(
                    message = "本周汇总加载失败：${weekSummary.message}",
                    tone = RunNoteBannerTone.Error,
                    actionLabel = "重试",
                    onAction = onRetryWeekSummary,
                    modifier = Modifier.testTag("dashboard_summary_error"),
                )
            }
            is Loadable.Content -> {
                val summary = weekSummary.data
                val distanceVal = CompanionFormatters.formatDistanceValue(summary.distanceM)
                val durationVal = CompanionFormatters.formatDuration(summary.durationSumSeconds)
                val paceVal = CompanionFormatters.formatPaceValue(summary.avgPaceSecondsPerKm)
                val heroStyle = if (isNarrowHighFontScale) {
                    RunNoteTheme.androidTypography.metricLarge
                } else {
                    RunNoteTheme.androidTypography.metricHero
                }

                // Hero distance
                CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics(mergeDescendants = true) {
                                contentDescription = CompanionFormatters.talkBackMetric("本周距离", distanceVal, "公里")
                            }
                            .testTag("today_week_distance"),
                    ) {
                        Text(
                            text = distanceVal,
                            style = heroStyle,
                            color = scheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = "km",
                            style = RunNoteTheme.androidTypography.unitHero,
                            color = scheme.primary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(bottom = RunNoteTheme.androidSpacing.space1),
                        )
                    }
                }

                if (summary.activityCount == 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("today_week_empty"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "本周还没有跑步",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (onStartRun != null) {
                            Spacer(modifier = Modifier.width(RunNoteTheme.androidSpacing.space2))
                            RunNoteButton(
                                text = "开跑",
                                onClick = onStartRun,
                                emphasis = RunNoteButtonEmphasis.Tonal,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                    .testTag("today_empty_start_run"),
                            )
                        }
                    }
                } else {
                    WeekSubMetrics(
                        countText = "${summary.activityCount} 次",
                        durationText = durationVal,
                        paceText = paceVal,
                        stacked = isNarrowHighFontScale,
                        cappedMetricDensity = cappedMetricDensity,
                    )

                    if (summary.missingDurationCount > 0) {
                        val coverage = CompanionFormatters.formatDurationCoverage(
                            knownCount = summary.knownDurationCount,
                            totalCount = summary.activityCount,
                        )
                        RunNoteInlineBanner(
                            message = "部分记录缺少可靠时间：$coverage",
                            tone = RunNoteBannerTone.Warning,
                            modifier = Modifier.testTag("dashboard_partial_duration_notice"),
                        )
                    }
                }

                // Weekly goal progress
                WeeklyGoalBlock(
                    weeklyGoalKm = weeklyGoalKm,
                    currentDistanceM = summary.distanceM,
                    fixedDataPrimary = fixed.dataPrimary,
                    onRetryWeeklyGoal = onRetryWeeklyGoal,
                )
            }
        }

        if (streaks is Loadable.Error) {
            RunNoteInlineBanner(
                message = "连续记录加载失败",
                tone = RunNoteBannerTone.Error,
                actionLabel = "重试",
                onAction = onRetryStreaks,
                modifier = Modifier.testTag("today_streaks_error"),
            )
        }
    }
}

@Composable
private fun WeekSubMetrics(
    countText: String,
    durationText: String,
    paceText: String,
    stacked: Boolean,
    cappedMetricDensity: Density,
) {
    val scheme = MaterialTheme.colorScheme
    val paceUnit = if (paceText == CompanionFormatters.MISSING_VALUE) "" else "/km"

    if (stacked) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("today_week_submetrics"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            WeekMetricInlineLine("次数", countText, "", cappedMetricDensity)
            WeekMetricInlineLine("总用时", durationText, "", cappedMetricDensity)
            WeekMetricInlineLine("平均配速", paceText, paceUnit, cappedMetricDensity)
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("today_week_submetrics"),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            WeekMetricColumn("次数", countText, "", cappedMetricDensity, Modifier.weight(1f))
            WeekMetricColumn("总用时", durationText, "", cappedMetricDensity, Modifier.weight(1f))
            WeekMetricColumn(
                label = "平均配速",
                value = paceText,
                unit = paceUnit,
                cappedMetricDensity = cappedMetricDensity,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun WeekMetricColumn(
    label: String,
    value: String,
    unit: String,
    cappedMetricDensity: Density,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val spoken = CompanionFormatters.talkBackMetric(label, value, unit)
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                Text(
                    text = value,
                    style = RunNoteTheme.androidTypography.metricSmall,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (unit.isNotBlank()) {
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun WeekMetricInlineLine(
    label: String,
    value: String,
    unit: String,
    cappedMetricDensity: Density,
) {
    val scheme = MaterialTheme.colorScheme
    val spoken = CompanionFormatters.talkBackMetric(label, value, unit)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                Text(
                    text = value,
                    style = RunNoteTheme.androidTypography.metricSmall,
                    color = scheme.onSurface,
                    maxLines = 1,
                )
            }
            if (unit.isNotBlank()) {
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WeeklyGoalBlock(
    weeklyGoalKm: Loadable<Double?>,
    currentDistanceM: Double,
    fixedDataPrimary: androidx.compose.ui.graphics.Color,
    onRetryWeeklyGoal: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    when (weeklyGoalKm) {
        Loadable.Loading -> {
            RunNoteSkeleton(
                lineCount = 1,
                delayMs = 0,
                contentDescription = "正在加载周目标",
                modifier = Modifier.testTag("today_goal_loading"),
            )
        }
        is Loadable.Error -> {
            RunNoteInlineBanner(
                message = "周目标加载失败",
                tone = RunNoteBannerTone.Error,
                actionLabel = "重试",
                onAction = onRetryWeeklyGoal,
                modifier = Modifier.testTag("today_goal_error"),
            )
        }
        is Loadable.Content -> {
            val targetKm = weeklyGoalKm.data
            if (targetKm == null || targetKm <= 0.0) {
                // Goals are set from the account tab; this card is not clickable, so show no CTA here.
                Text(
                    text = "尚未设置周目标",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("today_goal_unset"),
                )
            } else {
                val currentKm = (currentDistanceM / 1000.0).coerceAtLeast(0.0)
                val progress = (currentKm / targetKm).toFloat().coerceIn(0f, 1f)
                val remainingKm = (targetKm - currentKm).coerceAtLeast(0.0)
                val targetStr = CompanionFormatters.formatKilometresValue(targetKm)
                val remainingStr = CompanionFormatters.formatKilometresValue(remainingKm)
                val goalLabel = if (remainingKm > 0.05) {
                    "目标 $targetStr km · 还差 $remainingStr km"
                } else {
                    "目标 $targetStr km · 已达成"
                }
                val spoken = if (remainingKm > 0.05) {
                    "周目标进度：目标 $targetStr 公里，还差 $remainingStr 公里"
                } else {
                    "周目标进度：目标 $targetStr 公里，已达成"
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {
                            contentDescription = spoken
                            progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                        }
                        .testTag("today_week_goal"),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RunNoteTheme.androidSpacing.space2)
                            .clip(RunNoteTheme.androidShapes.full)
                            .background(scheme.surfaceContainerHighest)
                            .testTag("today_goal_progress"),
                    ) {
                        if (progress > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress)
                                    .fillMaxHeight()
                                    .clip(RunNoteTheme.androidShapes.full)
                                    .background(fixedDataPrimary),
                            )
                        }
                    }
                    Text(
                        text = goalLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SevenDayBarsCard(
    sevenDayBars: Loadable<List<SevenDayBar>>,
    selectedBarIndex: Int?,
    isNarrowHighFontScale: Boolean,
    onSelectDayBar: (Int) -> Unit,
    onRetryCalendar: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val isDark = RunNoteTheme.isDark

    RunNoteCard(
        level = RunNoteSurfaceLevel.Low,
        contentPadding = PaddingValues(
            horizontal = RunNoteTheme.androidSpacing.space4,
            vertical = RunNoteTheme.androidSpacing.space3,
        ),
        modifier = Modifier.testTag("today_7day_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "最近 7 天",
                style = MaterialTheme.typography.titleSmall,
                color = scheme.primary,
                modifier = Modifier.semantics { heading() },
            )
            // Fixed yellow legend badge with text label so color is never the sole cue.
            Surface(
                shape = RunNoteTheme.androidShapes.small,
                color = fixed.dataHighlightContainer,
                contentColor = fixed.onDataHighlightContainer,
                modifier = Modifier.testTag("today_7day_today_legend"),
            ) {
                Text(
                    text = "今天",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(
                        horizontal = RunNoteTheme.androidSpacing.space2,
                        vertical = RunNoteTheme.androidSpacing.space1,
                    ),
                )
            }
        }

        when (sevenDayBars) {
            Loadable.Loading -> {
                RunNoteSkeleton(
                    lineCount = 2,
                    delayMs = 0,
                    contentDescription = "正在加载最近 7 天数据",
                    modifier = Modifier.testTag("today_7day_loading"),
                )
            }
            is Loadable.Error -> {
                RunNoteInlineBanner(
                    message = "最近 7 天数据加载失败：${sevenDayBars.message}",
                    tone = RunNoteBannerTone.Error,
                    actionLabel = "重试",
                    onAction = onRetryCalendar,
                    modifier = Modifier.testTag("today_7day_error"),
                )
            }
            is Loadable.Content -> {
                val bars = sevenDayBars.data
                val totalDistanceM = remember(bars) { bars.sumOf { it.distanceM } }
                val activeDays = remember(bars) { bars.count { it.activityCount > 0 || it.distanceM > 0.0 } }
                val maxDistanceM = remember(bars) { bars.maxOfOrNull { it.distanceM } ?: 0.0 }
                val selectedBar = selectedBarIndex?.let { bars.getOrNull(it) }

                val readoutText = if (selectedBar != null) {
                    val dateLabel = CompanionFormatters.formatTodaySubtitle(selectedBar.date)
                    val todayPrefix = if (selectedBar.isToday) "今天 · " else ""
                    if (selectedBar.distanceM > 0.0 || selectedBar.activityCount > 0) {
                        val dist = CompanionFormatters.formatDistanceKm(selectedBar.distanceM)
                        "$todayPrefix$dateLabel · $dist · ${selectedBar.activityCount} 次"
                    } else {
                        "$todayPrefix$dateLabel · 暂无跑步"
                    }
                } else if (totalDistanceM > 0.0) {
                    "近 7 天共 ${CompanionFormatters.formatDistanceKm(totalDistanceM)} · 活跃 $activeDays 天"
                } else {
                    "近 7 天暂无跑步记录"
                }

                val summarySpoken = if (selectedBar != null) {
                    readoutText
                } else if (totalDistanceM > 0.0) {
                    "最近 7 天共 ${CompanionFormatters.formatDistanceValue(totalDistanceM)} 公里，活跃 $activeDays 天"
                } else {
                    "最近 7 天暂无跑步记录"
                }

                Text(
                    text = readoutText,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = summarySpoken
                        }
                        .testTag("today_7day_summary"),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("today_7day_bars_row"),
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    bars.forEachIndexed { idx, bar ->
                        val isSelected = selectedBarIndex == idx
                        val hasRun = bar.distanceM > 0.0
                        val barColor = when {
                            bar.isToday && hasRun -> fixed.dataHighlight
                            bar.isToday -> fixed.dataHighlightContainer
                            hasRun -> fixed.chartSeries
                            else -> fixed.chartCalendar0
                        }
                        val barFraction = if (hasRun && maxDistanceM > 0.0) {
                            (bar.distanceM / maxDistanceM).toFloat().coerceIn(0.14f, 1f)
                        } else {
                            0f
                        }
                        val dayLabel = if (bar.isToday) {
                            if (isNarrowHighFontScale) "今" else "今天"
                        } else {
                            CompanionFormatters.formatWeekdayShortZh(bar.date)
                        }
                        val spokenDate = CompanionFormatters.formatTodaySubtitle(bar.date)
                        val spokenBar = buildString {
                            if (bar.isToday) append("今天，")
                            append(spokenDate)
                            append("，")
                            if (hasRun || bar.activityCount > 0) {
                                append("距离 ${CompanionFormatters.formatDistanceValue(bar.distanceM)} 公里，${bar.activityCount} 次")
                            } else {
                                append("暂无跑步")
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RunNoteTheme.androidShapes.small)
                                .clickable(role = Role.Button) { onSelectDayBar(idx) }
                                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                .padding(vertical = RunNoteTheme.androidSpacing.space1)
                                .semantics(mergeDescendants = true) {
                                    selected = isSelected
                                    contentDescription = spokenBar
                                }
                                .testTag("today_7day_bar_$idx"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(RunNoteTheme.dimens.touchMin),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                val barModifier = Modifier
                                    .fillMaxWidth(0.68f)
                                    .let { base ->
                                        if (hasRun) {
                                            base.fillMaxHeight(barFraction)
                                        } else {
                                            base.height(RunNoteTheme.androidSpacing.space1)
                                        }
                                    }
                                    .clip(RunNoteTheme.androidShapes.extraSmall)
                                    .background(barColor)
                                    .let { base ->
                                        when {
                                            isSelected -> base.border(
                                                BorderStroke(RunNoteTheme.borders.rule, scheme.onSurface),
                                                RunNoteTheme.androidShapes.extraSmall,
                                            )
                                            bar.isToday && !isDark -> base.border(
                                                BorderStroke(RunNoteTheme.borders.hairline, fixed.onDataHighlightContainer),
                                                RunNoteTheme.androidShapes.extraSmall,
                                            )
                                            else -> base
                                        }
                                    }
                                Box(modifier = barModifier)
                            }
                            Text(
                                text = dayLabel,
                                style = if (bar.isToday || isSelected) {
                                    MaterialTheme.typography.labelSmall
                                } else {
                                    MaterialTheme.typography.bodySmall
                                },
                                color = if (bar.isToday || isSelected) {
                                    scheme.onSurface
                                } else {
                                    scheme.onSurfaceVariant
                                },
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayHealthSection(
    health: TodayHealthState,
    isNarrowHighFontScale: Boolean,
    onOpenHealth: (() -> Unit)?,
    onRetryHealth: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    when (health) {
        TodayHealthState.Hidden -> Unit
        TodayHealthState.Loading -> {
            RunNoteCard(
                level = RunNoteSurfaceLevel.Low,
                modifier = Modifier.testTag("today_health_card"),
            ) {
                Text(
                    text = "今天健康",
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.primary,
                    modifier = Modifier.semantics { heading() },
                )
                RunNoteSkeleton(
                    lineCount = 2,
                    delayMs = 0,
                    contentDescription = "正在读取今日健康数据",
                    modifier = Modifier.testTag("today_health_loading"),
                )
            }
        }
        TodayHealthState.NeedsConnect -> {
            RunNoteCard(
                level = RunNoteSurfaceLevel.Low,
                onClick = onOpenHealth,
                contentPadding = PaddingValues(RunNoteTheme.androidSpacing.space1),
                modifier = Modifier.testTag("dashboard_open_health"),
            ) {
                RunNoteListRow(
                    headline = "连接 Health Connect 查看睡眠与恢复",
                    supportingText = "Health Connect 只读 · 仅本机",
                    leadingIconRes = R.drawable.ic_rn_health,
                    trailingContent = {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_rn_chevron_right),
                            contentDescription = null,
                            modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                        )
                    },
                )
            }
        }
        is TodayHealthState.Error -> {
            RunNoteCard(
                level = RunNoteSurfaceLevel.Low,
                modifier = Modifier.testTag("today_health_card"),
            ) {
                Text(
                    text = "今天健康",
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.primary,
                    modifier = Modifier.semantics { heading() },
                )
                RunNoteInlineBanner(
                    message = health.message,
                    tone = RunNoteBannerTone.Error,
                    actionLabel = "重试",
                    onAction = onRetryHealth,
                    modifier = Modifier.testTag("today_health_error"),
                )
            }
        }
        is TodayHealthState.Ready -> {
            RunNoteCard(
                level = RunNoteSurfaceLevel.Low,
                onClick = onOpenHealth,
                contentPadding = PaddingValues(
                    horizontal = RunNoteTheme.androidSpacing.space4,
                    vertical = RunNoteTheme.androidSpacing.space3,
                ),
                modifier = Modifier.testTag("dashboard_open_health"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "今天健康",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.primary,
                        modifier = Modifier.semantics { heading() },
                    )
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rn_chevron_right),
                        contentDescription = "打开健康页",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                    )
                }

                val metrics = listOf(
                    "睡眠" to health.rows[HealthMetric.SLEEP],
                    "静息心率" to health.rows[HealthMetric.RESTING_HEART_RATE],
                    "HRV" to health.rows[HealthMetric.HEART_RATE_VARIABILITY],
                    "步数" to health.rows[HealthMetric.STEPS],
                )

                if (isNarrowHighFontScale) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("today_health_metrics"),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    ) {
                        metrics.forEach { (label, rowState) ->
                            TodayHealthMetricCell(
                                label = label,
                                rowState = rowState,
                                zone = health.zone,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("today_health_metrics"),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                        ) {
                            TodayHealthMetricCell(
                                label = metrics[0].first,
                                rowState = metrics[0].second,
                                zone = health.zone,
                                modifier = Modifier.weight(1f),
                            )
                            TodayHealthMetricCell(
                                label = metrics[1].first,
                                rowState = metrics[1].second,
                                zone = health.zone,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                        ) {
                            TodayHealthMetricCell(
                                label = metrics[2].first,
                                rowState = metrics[2].second,
                                zone = health.zone,
                                modifier = Modifier.weight(1f),
                            )
                            TodayHealthMetricCell(
                                label = metrics[3].first,
                                rowState = metrics[3].second,
                                zone = health.zone,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                Text(
                    text = "Health Connect 只读 · 仅本机",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.testTag("today_health_privacy"),
                )
            }
        }
    }
}

@Composable
private fun TodayHealthMetricCell(
    label: String,
    rowState: HealthRowState?,
    zone: ZoneId,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val displayText = when (rowState) {
        is HealthRowState.Value -> formatReading(rowState.reading, zone).value
        HealthRowState.Loading -> "…"
        HealthRowState.NotAuthorized -> "未授权"
        HealthRowState.Failed -> "读取失败"
        HealthRowState.NoData, null -> CompanionFormatters.MISSING_VALUE
    }
    val spokenValue = when (rowState) {
        is HealthRowState.Value -> displayText
        HealthRowState.Loading -> "正在读取"
        HealthRowState.NotAuthorized -> "未授权"
        HealthRowState.Failed -> "读取失败"
        HealthRowState.NoData, null -> "暂无数据"
    }

    Column(
        modifier = modifier.clearAndSetSemantics {
            contentDescription = "$label：$spokenValue"
        },
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = displayText,
            style = MaterialTheme.typography.titleMedium,
            color = if (rowState is HealthRowState.Value) scheme.onSurface else scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RecentRunsSection(
    recentActivities: Loadable<List<ActivityItem>>,
    isNarrowHighFontScale: Boolean,
    onActivityClick: (String) -> Unit,
    onViewAllActivities: () -> Unit,
    onRetryRecentActivities: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_recent_section"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        RunNoteSectionHeader(
            title = "最近跑步",
            compact = true,
            actionLabel = "全部记录 →",
            onAction = onViewAllActivities,
        )

        when (recentActivities) {
            Loadable.Loading -> {
                RunNoteCard(level = RunNoteSurfaceLevel.Low) {
                    RunNoteSkeleton(
                        lineCount = 3,
                        delayMs = 0,
                        contentDescription = "正在加载最近跑步",
                        modifier = Modifier.testTag("dashboard_recent_loading"),
                    )
                }
            }
            is Loadable.Error -> {
                RunNoteInlineBanner(
                    message = "最近跑步加载失败：${recentActivities.message}",
                    tone = RunNoteBannerTone.Error,
                    actionLabel = "重试",
                    onAction = onRetryRecentActivities,
                    modifier = Modifier.testTag("dashboard_recent_error"),
                )
            }
            is Loadable.Content -> {
                val items = recentActivities.data
                if (items.isEmpty()) {
                    RunNoteCard(
                        level = RunNoteSurfaceLevel.Low,
                        modifier = Modifier.testTag("dashboard_recent_empty"),
                    ) {
                        Text(
                            text = "在 Web 导入 GPX/TCX 后可在此查看",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                } else {
                    RunNoteCard(
                        level = RunNoteSurfaceLevel.Low,
                        contentPadding = PaddingValues(),
                        modifier = Modifier.testTag("dashboard_recent_list"),
                    ) {
                        items.forEachIndexed { idx, activity ->
                            if (idx > 0) {
                                RunNoteDivider()
                            }
                            TodayActivityRow(
                                activity = activity,
                                stacked = isNarrowHighFontScale,
                                onClick = { onActivityClick(activity.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayActivityRow(
    activity: ActivityItem,
    stacked: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val density = LocalDensity.current
    val cappedMetricDensity = Density(
        density = density.density,
        fontScale = density.fontScale.coerceAtMost(RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE),
    )
    val monthDay = CompanionFormatters.formatMonthDay(activity.activityDate)
    val weekday = CompanionFormatters.formatWeekdayZh(activity.activityDate)
    val distanceVal = CompanionFormatters.formatDistanceValue(activity.distanceM)
    val durationVal = CompanionFormatters.formatDuration(activity.primaryDurationSeconds)
    val paceVal = CompanionFormatters.formatPace(activity.avgPaceSecondsPerKm)
    val hasQualityWarning = activity.temporalQuality != TemporalQuality.COMPLETE || activity.qualityWarnings.isNotEmpty()

    val spokenRow = buildString {
        append(activity.activityDate)
        if (weekday.isNotEmpty()) append(" $weekday")
        append("，")
        append(activity.title)
        append("，")
        append(CompanionFormatters.talkBackMetric("距离", distanceVal, "公里"))
        append("，")
        append(CompanionFormatters.talkBackMetric("用时", durationVal))
        append("，")
        append(CompanionFormatters.talkBackMetric("配速", CompanionFormatters.formatPaceValue(activity.avgPaceSecondsPerKm), "每公里"))
        if (hasQualityWarning) append("，含数据质量提示")
    }

    val metaParts = buildList {
        add(if (weekday.isNotEmpty()) "$monthDay $weekday" else monthDay)
        if (activity.category.isNotBlank()) add(activity.category)
        if (durationVal != CompanionFormatters.MISSING_VALUE) add(durationVal)
        if (paceVal != CompanionFormatters.MISSING_VALUE) add(paceVal)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = RunNoteTheme.dimens.listItemHeight2)
            .padding(
                horizontal = RunNoteTheme.androidSpacing.space4,
                vertical = RunNoteTheme.androidSpacing.space3,
            )
            .semantics(mergeDescendants = true) { contentDescription = spokenRow }
            .testTag("activity_row_${activity.id}"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        if (stacked) {
            Text(
                text = activity.title,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    Text(
                        text = distanceVal,
                        style = RunNoteTheme.androidTypography.metricSmall,
                        color = scheme.onSurface,
                        maxLines = 1,
                    )
                    if (distanceVal != CompanionFormatters.MISSING_VALUE) {
                        Text(
                            text = "km",
                            style = RunNoteTheme.androidTypography.unit,
                            color = scheme.primary,
                        )
                    }
                }
            }
            Text(
                text = metaParts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                    ) {
                        Text(
                            text = activity.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (activity.hasRoute) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_rn_route),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
                            )
                        }
                        if (hasQualityWarning) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_rn_warning),
                                contentDescription = null,
                                tint = fixed.warning,
                                modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
                            )
                        }
                    }
                    Text(
                        text = metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                        Text(
                            text = distanceVal,
                            style = RunNoteTheme.androidTypography.metricSmall,
                            color = scheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (distanceVal != CompanionFormatters.MISSING_VALUE) {
                        Text(
                            text = "km",
                            style = RunNoteTheme.androidTypography.unit,
                            color = scheme.primary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayFootprintsSection(
    provinces: Loadable<ProvinceSummaryData>,
    latestRouteTitle: String?,
    onOpenFootprints: (() -> Unit)?,
    onRetryFootprintProvinces: () -> Unit,
) {
    if (onOpenFootprints == null) return
    when (provinces) {
        Loadable.Loading -> Unit
        is Loadable.Error -> {
            RunNoteInlineBanner(
                message = "足迹统计加载失败",
                tone = RunNoteBannerTone.Error,
                actionLabel = "重试",
                onAction = onRetryFootprintProvinces,
                modifier = Modifier.testTag("today_footprint_error"),
            )
        }
        is Loadable.Content -> {
            val data = provinces.data
            val litCount = data.provinces.size
            // Hide completely when there is no footprint / route data.
            if (litCount == 0 && data.locatedActivityCount == 0 && latestRouteTitle.isNullOrBlank()) {
                return
            }
            val summaryText = when {
                litCount > 0 && !latestRouteTitle.isNullOrBlank() ->
                    "已点亮 $litCount 个省区 · 最近：$latestRouteTitle"
                litCount > 0 ->
                    "已点亮 $litCount 个省区"
                !latestRouteTitle.isNullOrBlank() ->
                    "最近路线：$latestRouteTitle"
                else ->
                    "共 ${data.locatedActivityCount} 条定位路线"
            }
            RunNoteCard(
                onClick = onOpenFootprints,
                level = RunNoteSurfaceLevel.Low,
                contentPadding = PaddingValues(RunNoteTheme.androidSpacing.space1),
                modifier = Modifier.testTag("today_footprint_card"),
            ) {
                RunNoteListRow(
                    headline = "足迹",
                    supportingText = summaryText,
                    leadingIconRes = R.drawable.ic_rn_map,
                    trailingContent = {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_rn_chevron_right),
                            contentDescription = null,
                            modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun YearlyTotalLine(yearlyTotal: Loadable<YearlyTotalSummary>) {
    val summary = (yearlyTotal as? Loadable.Content)?.data ?: return
    val distText = CompanionFormatters.formatDistanceKm(summary.distanceM)
    val spoken = "${summary.year} 年累计 ${CompanionFormatters.formatDistanceValue(summary.distanceM)} 公里，${summary.activityCount} 次"
    Text(
        text = "${summary.year} · $distText · ${summary.activityCount} 次",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = RunNoteTheme.androidSpacing.space1,
                vertical = RunNoteTheme.androidSpacing.space1,
            )
            .semantics { contentDescription = spoken }
            .testTag("today_yearly_total"),
    )
}
