package com.tingchieh.runnote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.ui.companion.DashboardUiState
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.components.ActivityListRow
import com.tingchieh.runnote.ui.components.FeedbackTone
import com.tingchieh.runnote.ui.components.LedgerMetricRow
import com.tingchieh.runnote.ui.components.MonthlyTrendBarChart
import com.tingchieh.runnote.ui.components.PerforatedDivider
import com.tingchieh.runnote.ui.components.ReceiptSectionHeader
import com.tingchieh.runnote.ui.components.ReceiptSheetSurface
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteFeedbackState
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.RunNoteSurfaceLevel
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.components.YearStepper
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onPreviousYear: () -> Unit,
    onNextYear: () -> Unit,
    onRefresh: () -> Unit,
    onRetryYearSummary: () -> Unit,
    onRetryAllTimeSummary: () -> Unit,
    onRetryTrends: () -> Unit,
    onRetryRecentActivities: () -> Unit,
    onActivityClick: (String) -> Unit,
    onViewAllActivities: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenHealth: (() -> Unit)? = null,
    onOpenFootprints: (() -> Unit)? = null,
    scrollToTopTrigger: Int = 0,
) {
    val colors = RunNoteTheme.colors
    val scrollState = rememberScrollState()
    val reduceMotion = RunNoteTheme.reduceMotion
    var lastHandledScrollTrigger by remember { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            if (reduceMotion) scrollState.scrollTo(0) else scrollState.animateScrollTo(0)
        }
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .testTag("dashboard_screen"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    start = RunNoteTheme.layout.appPageMarginPhone,
                    top = RunNoteTheme.spacing.space4,
                    end = RunNoteTheme.layout.appPageMarginPhone,
                    bottom = runNoteScrollBottomPadding(),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
        ) {
            if (onOpenHealth != null) {
                RunNoteSecondaryButton(
                    text = "健康与身心 · 每日记录",
                    onClick = onOpenHealth,
                    modifier = Modifier
                        .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                        .testTag("dashboard_open_health"),
                )
            }
            if (onOpenFootprints != null) {
                RunNoteCard(
                    onClick = onOpenFootprints,
                    level = RunNoteSurfaceLevel.Low,
                    contentPadding = PaddingValues(RunNoteTheme.androidSpacing.space1),
                    modifier = Modifier
                        .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                        .testTag("today_footprint_card"),
                ) {
                    RunNoteListRow(
                        headline = "足迹地图",
                        supportingText = "轨迹叠加与热力分布",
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
            ReceiptSheetSurface(
                title = "数据汇总",
                meta = "ANNUAL RECEIPT · ${state.selectedYear}",
                modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
                headerAction = {
                    YearStepper(
                        year = state.selectedYear,
                        canDecrement = state.canDecrementYear,
                        canIncrement = state.canIncrementYear,
                        onDecrement = onPreviousYear,
                        onIncrement = onNextYear,
                        onReceiptCap = true,
                    )
                },
            ) {
                // 01 · TOTAL MILEAGE · 核销里程
                ReceiptSectionHeader(
                    eyebrow = "01 · TOTAL MILEAGE · 核销里程",
                    title = "${state.selectedYear} 年度距离",
                    showTopRule = false,
                )

                when (val yearSummary = state.yearSummary) {
                    Loadable.Loading -> RunNoteSkeletonBlock(
                        lineCount = 4,
                        modifier = Modifier.testTag("dashboard_summary_loading"),
                    )
                    is Loadable.Error -> RunNoteFeedbackState(
                        title = "年度汇总加载失败",
                        detail = yearSummary.message,
                        tone = FeedbackTone.Error,
                        actionLabel = "重试",
                        onAction = onRetryYearSummary,
                        modifier = Modifier.testTag("dashboard_summary_error"),
                    )
                    is Loadable.Content -> YearSummaryContent(
                        year = state.selectedYear,
                        summary = yearSummary.data,
                    )
                }

                // ALL-TIME cumulative well
                when (val allTime = state.allTimeSummary) {
                    Loadable.Loading -> RunNoteSkeletonBlock(lineCount = 2)
                    is Loadable.Error -> RunNoteFeedbackState(
                        title = "累计汇总加载失败",
                        detail = allTime.message,
                        tone = FeedbackTone.Error,
                        actionLabel = "重试",
                        onAction = onRetryAllTimeSummary,
                        modifier = Modifier.testTag("dashboard_alltime_error"),
                    )
                    is Loadable.Content -> AllTimeWell(summary = allTime.data)
                }

                PerforatedDivider()

                // 02 · MONTHLY TREND · 月度趋势
                ReceiptSectionHeader(
                    eyebrow = "02 · MONTHLY TREND · 月度趋势",
                    title = "${state.selectedYear} 年月度分布",
                    showTopRule = false,
                )

                when (val trends = state.monthlyTrends) {
                    Loadable.Loading -> RunNoteSkeletonBlock(
                        lineCount = 3,
                        modifier = Modifier.testTag("dashboard_trends_loading"),
                    )
                    is Loadable.Error -> RunNoteFeedbackState(
                        title = "月度趋势加载失败",
                        detail = trends.message,
                        tone = FeedbackTone.Error,
                        actionLabel = "重试",
                        onAction = onRetryTrends,
                        modifier = Modifier.testTag("dashboard_trends_error"),
                    )
                    is Loadable.Content -> {
                        if (trends.data.buckets.isEmpty()) {
                            RunNoteFeedbackState(
                                title = "暂无月度趋势数据",
                                tone = FeedbackTone.Empty,
                            )
                        } else {
                            MonthlyTrendBarChart(
                                buckets = trends.data.buckets,
                                year = state.selectedYear,
                            )
                        }
                    }
                }

                PerforatedDivider()

                // 03 · RECENT RUNS · 最近活动
                ReceiptSectionHeader(
                    eyebrow = "03 · RECENT RUNS · 最近活动",
                    title = "最近记录",
                    showTopRule = false,
                    actionLabel = "查看全部 →",
                    onAction = onViewAllActivities,
                )

                when (val recent = state.recentActivities) {
                    Loadable.Loading -> RunNoteSkeletonBlock(
                        lineCount = 3,
                        modifier = Modifier.testTag("dashboard_recent_loading"),
                    )
                    is Loadable.Error -> RunNoteFeedbackState(
                        title = "最近活动加载失败",
                        detail = recent.message,
                        tone = FeedbackTone.Error,
                        actionLabel = "重试",
                        onAction = onRetryRecentActivities,
                        modifier = Modifier.testTag("dashboard_recent_error"),
                    )
                    is Loadable.Content -> RecentActivitiesSection(
                        items = recent.data,
                        onActivityClick = onActivityClick,
                        onViewAllActivities = onViewAllActivities,
                    )
                }
            }
        }
    }
}

@Composable
private fun YearSummaryContent(
    year: Int,
    summary: SummaryData,
) {
    val colors = RunNoteTheme.colors
    val distanceVal = CompanionFormatters.formatDistanceValue(summary.distanceM)
    val durationVal = CompanionFormatters.formatDuration(summary.durationSumSeconds)
    val paceVal = CompanionFormatters.formatPaceValue(summary.avgPaceSecondsPerKm)
    val avgPerRunM = if (summary.activityCount > 0) summary.distanceM / summary.activityCount else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_summary_content"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3),
    ) {
        // Hero figure
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
            modifier = Modifier.semantics(mergeDescendants = true) {
                contentDescription = CompanionFormatters.talkBackMetric("$year 年度距离", distanceVal, "公里")
            },
        ) {
            Text(
                text = distanceVal,
                style = RunNoteTheme.typography.periodHero,
                color = colors.textDefault,
            )
            Text(
                text = "km",
                style = RunNoteTheme.typography.unitMono,
                color = colors.brandPrimary,
                modifier = Modifier.padding(bottom = RunNoteTheme.spacing.space2),
            )
        }

        if (summary.activityCount == 0) {
            RunNoteFeedbackState(
                title = "$year 年还没有跑步记录",
                tone = FeedbackTone.Empty,
                modifier = Modifier.testTag("dashboard_year_empty"),
            )
        } else {
            val marathonEq = CompanionFormatters.formatMarathonEquivalent(summary.distanceM)
            val avgPerRun = CompanionFormatters.formatDistanceKm(avgPerRunM)
            Text(
                text = "等效 $marathonEq 场全马 · 单次均距 $avgPerRun",
                style = RunNoteTheme.typography.label,
                color = colors.textMuted,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1)) {
            LedgerMetricRow(
                label = "运动次数",
                value = summary.activityCount.toString(),
                unit = "次",
            )
            LedgerMetricRow(
                label = "活动天数",
                value = summary.activityDays.toString(),
                unit = "天",
            )
            LedgerMetricRow(
                label = "已知总耗时",
                value = durationVal,
            )
            LedgerMetricRow(
                label = "可靠平均配速",
                value = paceVal,
                unit = "/km",
            )
        }

        // Partial duration / quality warning disclosures (docs/04-rest-api.md §4)
        if (summary.activityCount > 0 && summary.missingDurationCount > 0) {
            val coverage = CompanionFormatters.formatDurationCoverage(
                knownCount = summary.knownDurationCount,
                totalCount = summary.activityCount,
            )
            RunNoteStatusStrip(
                message = "部分记录缺少可靠时间：$coverage（耗时与配速仅统计已知子集）",
                tone = StatusStripTone.Warning,
                modifier = Modifier.testTag("dashboard_partial_duration_notice"),
            )
        } else if (summary.qualityWarningCount > 0) {
            RunNoteStatusStrip(
                message = "本年有 ${summary.qualityWarningCount} 条记录包含轨迹或时间质量提示",
                tone = StatusStripTone.Warning,
                modifier = Modifier.testTag("dashboard_quality_warning_notice"),
            )
        }
    }
}

@Composable
private fun AllTimeWell(summary: SummaryData) {
    val colors = RunNoteTheme.colors
    val totalKm = CompanionFormatters.formatDistanceKm(summary.distanceM)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RunNoteTheme.shapes.well)
            .background(colors.surfaceWell)
            .border(RunNoteTheme.borders.hairline, colors.borderDefault, RunNoteTheme.shapes.well)
            .padding(RunNoteTheme.spacing.space3)
            .testTag("dashboard_alltime_well"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "ALL-TIME",
                style = RunNoteTheme.typography.eyebrowMono,
                color = colors.brandPrimary,
            )
            Text(
                text = "累计 $totalKm",
                style = RunNoteTheme.typography.labelSemibold,
                color = colors.textDefault,
            )
        }
        Text(
            text = "${summary.activityCount} 次活动 · ${summary.activityDays} 个活动日",
            style = RunNoteTheme.typography.label,
            color = colors.textMuted,
        )
    }
}

@Composable
private fun RecentActivitiesSection(
    items: List<ActivityItem>,
    onActivityClick: (String) -> Unit,
    onViewAllActivities: () -> Unit,
) {
    val colors = RunNoteTheme.colors
    if (items.isEmpty()) {
        RunNoteFeedbackState(
            title = "还没有跑步记录",
            detail = "在网页端导入 GPX / TCX 后可在此查看。",
            tone = FeedbackTone.Empty,
            actionLabel = "前往记录页",
            onAction = onViewAllActivities,
            modifier = Modifier.testTag("dashboard_recent_empty"),
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_recent_list"),
    ) {
        items.forEachIndexed { idx, activity ->
            if (idx > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(RunNoteTheme.borders.hairline)
                        .background(colors.borderDefault),
                )
            }
            ActivityListRow(
                activity = activity,
                onClick = { onActivityClick(activity.id) },
            )
        }
    }
}
