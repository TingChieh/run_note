package com.tingchieh.runnote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.map.BasemapStatus
import com.tingchieh.runnote.map.RunNoteRouteMap
import com.tingchieh.runnote.ui.companion.ActivityDetailUiState
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.companion.RouteLoadState
import com.tingchieh.runnote.ui.components.FeedbackTone
import com.tingchieh.runnote.ui.components.LedgerMetricRow
import com.tingchieh.runnote.ui.components.MetricTripletRow
import com.tingchieh.runnote.ui.components.PerforatedDivider
import com.tingchieh.runnote.ui.components.ReceiptSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteFeedbackState
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.components.TripletMetricItem
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@Composable
fun ActivityDetailScreen(
    state: ActivityDetailUiState,
    onBack: () -> Unit,
    onRetryDetail: () -> Unit,
    onRetryRoute: () -> Unit,
    modifier: Modifier = Modifier,
    initialMapBasemapStatus: BasemapStatus = BasemapStatus.Loading,
    showTopBar: Boolean = true,
) {
    val colors = RunNoteTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .let { base -> if (showTopBar) base.windowInsetsPadding(WindowInsets.safeDrawing) else base }
            .testTag("activity_detail_screen"),
    ) {
        if (showTopBar) {
            // Standalone top navigation bar with >=48dp back target (shell provides TopAppBar when hosted).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(RunNoteTheme.layout.topNavigationHeight)
                    .padding(horizontal = RunNoteTheme.spacing.space2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = RunNoteTheme.touchTargets.minAndroid,
                            minHeight = RunNoteTheme.touchTargets.minAndroid,
                        )
                        .testTag("activity_detail_back_button"),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rn_chevron_left),
                        contentDescription = "返回",
                        tint = colors.textDefault,
                        modifier = Modifier.size(RunNoteTheme.iconSizes.nav),
                    )
                }
                Text(
                    text = "活动详情",
                    style = RunNoteTheme.typography.sectionTitle,
                    color = colors.textDefault,
                    modifier = Modifier.semantics { heading() },
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = RunNoteTheme.layout.appPageMarginPhone,
                    vertical = RunNoteTheme.spacing.space3,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
        ) {
            when (val activityState = state.activity) {
                Loadable.Loading -> {
                    Box(
                        modifier = Modifier
                            .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                            .fillMaxWidth()
                            .clip(RunNoteTheme.shapes.receiptSheet)
                            .background(colors.surfacePaper)
                            .border(RunNoteTheme.borders.hairline, colors.receiptEdge, RunNoteTheme.shapes.receiptSheet)
                            .padding(RunNoteTheme.spacing.receiptSheetPadMin)
                            .testTag("activity_detail_loading"),
                    ) {
                        RunNoteSkeletonBlock(lineCount = 6)
                    }
                }
                is Loadable.Error -> {
                    RunNoteFeedbackState(
                        title = "活动详情加载失败",
                        detail = activityState.message,
                        tone = FeedbackTone.Error,
                        actionLabel = "重试",
                        onAction = onRetryDetail,
                        modifier = Modifier
                            .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                            .testTag("activity_detail_error"),
                    )
                }
                is Loadable.Content -> {
                    ActivityDetailReceiptCard(
                        activity = activityState.data,
                        routeState = state.route,
                        onRetryRoute = onRetryRoute,
                        initialMapBasemapStatus = initialMapBasemapStatus,
                        modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivityDetailReceiptCard(
    activity: ActivityItem,
    routeState: RouteLoadState,
    onRetryRoute: () -> Unit,
    initialMapBasemapStatus: BasemapStatus,
    modifier: Modifier = Modifier,
) {
    val colors = RunNoteTheme.colors
    var privacyExpanded by remember { mutableStateOf(false) }
    var qualityExpanded by remember { mutableStateOf(false) }

    val dateWithWeekday = CompanionFormatters.formatDateWithWeekday(activity.activityDate)
    val timeRange = CompanionFormatters.formatTimeRange(
        startedAt = activity.startedAt,
        endedAt = activity.endedAt,
        timezoneId = activity.timezone,
    )
    val distanceVal = CompanionFormatters.formatDistanceValue(activity.distanceM)
    val durationVal = CompanionFormatters.formatDuration(activity.primaryDurationSeconds)
    val paceVal = CompanionFormatters.formatPaceValue(activity.avgPaceSecondsPerKm)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RunNoteTheme.shapes.receiptSheet)
            .background(colors.surfacePaper)
            .border(RunNoteTheme.borders.hairline, colors.receiptEdge, RunNoteTheme.shapes.receiptSheet)
            .testTag("activity_detail_content"),
    ) {
        // Yellow/dark receipt cap with date & time range
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.receiptCapBg)
                .padding(
                    horizontal = RunNoteTheme.spacing.receiptSheetPadMin,
                    vertical = RunNoteTheme.spacing.space3,
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = dateWithWeekday,
                style = RunNoteTheme.typography.metaMono,
                color = colors.receiptCapInk,
            )
            if (timeRange != null) {
                Text(
                    text = timeRange,
                    style = RunNoteTheme.typography.metaMono,
                    color = colors.receiptCapMuted,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(RunNoteTheme.borders.hairline)
                .background(colors.receiptCapBorder),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunNoteTheme.spacing.receiptSheetPadMin),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
        ) {
            // Track Map section
            when (routeState) {
                RouteLoadState.Idle, RouteLoadState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RunNoteTheme.layout.mapHeightAppDetail)
                            .clip(RunNoteTheme.shapes.sheet)
                            .background(colors.surfaceWell)
                            .padding(RunNoteTheme.spacing.space4)
                            .testTag("activity_route_loading"),
                        contentAlignment = Alignment.Center,
                    ) {
                        RunNoteSkeletonBlock(lineCount = 3)
                    }
                }
                RouteLoadState.NoRoute -> {
                    RunNoteFeedbackState(
                        title = "此活动无轨迹数据",
                        tone = FeedbackTone.Info,
                        modifier = Modifier.testTag("activity_route_empty"),
                    )
                }
                is RouteLoadState.Error -> {
                    RunNoteFeedbackState(
                        title = "轨迹加载失败",
                        detail = routeState.message,
                        tone = FeedbackTone.Error,
                        actionLabel = "重试轨迹",
                        onAction = onRetryRoute,
                        modifier = Modifier.testTag("activity_route_error"),
                    )
                }
                is RouteLoadState.Content -> {
                    RunNoteRouteMap(
                        route = routeState.route,
                        initialBasemapStatus = initialMapBasemapStatus,
                    )
                    TextButton(
                        onClick = { privacyExpanded = !privacyExpanded },
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = RunNoteTheme.touchTargets.minAndroid,
                                minHeight = RunNoteTheme.touchTargets.minAndroid,
                            )
                            .testTag("map_privacy_toggle"),
                    ) {
                        Text(
                            text = if (privacyExpanded) "收起地图与隐私说明" else "地图与隐私说明",
                            style = RunNoteTheme.typography.label,
                            color = colors.textMuted,
                        )
                    }
                    if (privacyExpanded) {
                        Text(
                            text = "底图仅向 OpenFreeMap 请求公开样式与视口瓦片；你的轨迹坐标始终留在本机渲染，不会发送至第三方地图服务。",
                            style = RunNoteTheme.typography.caption,
                            color = colors.textMuted,
                        )
                    }
                }
            }

            // RUN SUMMARY · 运动账目
            ReceiptSectionHeader(
                eyebrow = "RUN SUMMARY · 运动账目",
                title = activity.title,
                showTopRule = true,
            )

            // Meta line (timezone, category, tags)
            val metaLine = buildList {
                add(activity.timezone)
                if (activity.category.isNotBlank()) add(activity.category)
                if (activity.tags.isNotEmpty()) add(activity.tags.joinToString(" / "))
            }.joinToString(" · ")
            Text(
                text = metaLine,
                style = RunNoteTheme.typography.caption,
                color = colors.textMuted,
            )

            if (activity.temporalQuality != TemporalQuality.COMPLETE) {
                RunNoteStatusStrip(
                    message = "时间质量：${CompanionFormatters.qualityLabel(activity.temporalQuality)}",
                    tone = StatusStripTone.Warning,
                    modifier = Modifier.testTag("activity_temporal_quality_banner"),
                )
            }

            // Hero Distance
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
                modifier = Modifier.semantics(mergeDescendants = true) {
                    contentDescription = CompanionFormatters.talkBackMetric("距离", distanceVal, "公里")
                },
            ) {
                Text(
                    text = distanceVal,
                    style = RunNoteTheme.typography.figure,
                    color = colors.textDefault,
                )
                Text(
                    text = "km",
                    style = RunNoteTheme.typography.unitMono,
                    color = colors.brandPrimary,
                    modifier = Modifier.padding(bottom = RunNoteTheme.spacing.space2),
                )
            }

            // Triplet Metrics
            MetricTripletRow(
                items = listOf(
                    TripletMetricItem(label = "用时", value = durationVal),
                    TripletMetricItem(label = "平均配速", value = paceVal, unit = "/km"),
                    TripletMetricItem(
                        label = "平均心率",
                        value = activity.avgHeartRateBpm?.toString() ?: CompanionFormatters.MISSING_VALUE,
                        unit = "bpm",
                    ),
                ),
            )

            PerforatedDivider()

            // Detailed Ledger Rows
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1)) {
                LedgerMetricRow(
                    label = "日期",
                    value = dateWithWeekday,
                )
                LedgerMetricRow(
                    label = "经过时间",
                    value = CompanionFormatters.formatDuration(activity.elapsedSeconds),
                )
                if (activity.timerSeconds != null) {
                    LedgerMetricRow(
                        label = "运动计时",
                        value = CompanionFormatters.formatDuration(activity.timerSeconds),
                    )
                }
                if (activity.maxHeartRateBpm != null) {
                    LedgerMetricRow(
                        label = "最高心率",
                        value = activity.maxHeartRateBpm.toString(),
                        unit = "bpm",
                    )
                }
                if (activity.minHeartRateBpm != null) {
                    LedgerMetricRow(
                        label = "最低心率",
                        value = activity.minHeartRateBpm.toString(),
                        unit = "bpm",
                    )
                }
                if (activity.avgCadenceSpm != null) {
                    LedgerMetricRow(
                        label = "平均步频",
                        value = activity.avgCadenceSpm.toInt().toString(),
                        unit = "spm",
                    )
                }
                if (activity.caloriesKcal != null) {
                    LedgerMetricRow(
                        label = "消耗热量",
                        value = activity.caloriesKcal.toString(),
                        unit = "kcal",
                    )
                }
                if (activity.steps != null) {
                    LedgerMetricRow(
                        label = "步数",
                        value = activity.steps.toString(),
                        unit = "步",
                    )
                }
                LedgerMetricRow(
                    label = "可见性",
                    value = CompanionFormatters.visibilityLabel(activity.visibility),
                )
            }

            if (activity.notes.isNotBlank()) {
                PerforatedDivider()
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1)) {
                    Text(
                        text = "备注",
                        style = RunNoteTheme.typography.labelSemibold,
                        color = colors.textDefault,
                    )
                    Text(
                        text = activity.notes,
                        style = RunNoteTheme.typography.body,
                        color = colors.textDetail,
                    )
                }
            }

            if (activity.qualityWarnings.isNotEmpty()) {
                val joinedWarnings = activity.qualityWarnings
                    .map(CompanionFormatters::warningLabel)
                    .joinToString("；")
                RunNoteStatusStrip(
                    message = "质量提示：$joinedWarnings",
                    tone = StatusStripTone.Warning,
                    modifier = Modifier.testTag("activity_quality_warnings_banner"),
                )
            }

            if (activity.qualityDetails.isNotEmpty()) {
                TextButton(
                    onClick = { qualityExpanded = !qualityExpanded },
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = RunNoteTheme.touchTargets.minAndroid,
                            minHeight = RunNoteTheme.touchTargets.minAndroid,
                        )
                        .testTag("quality_details_toggle"),
                ) {
                    Text(
                        text = if (qualityExpanded) "收起数据质量明细" else "展开数据质量明细",
                        style = RunNoteTheme.typography.labelSemibold,
                        color = colors.brandPrimary,
                    )
                }
                if (qualityExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1)) {
                        activity.qualityDetails.forEach { (label, value) ->
                            LedgerMetricRow(label = label, value = value)
                        }
                    }
                }
            }
        }
    }
}
