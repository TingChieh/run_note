package com.tingchieh.runnote.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.map.BasemapStatus
import com.tingchieh.runnote.map.RunNoteFootprintMap
import com.tingchieh.runnote.ui.companion.FootprintScope
import com.tingchieh.runnote.ui.companion.FootprintsContentState
import com.tingchieh.runnote.ui.companion.FootprintsUiState
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.components.FeedbackTone
import com.tingchieh.runnote.ui.components.LedgerMetricRow
import com.tingchieh.runnote.ui.components.PerforatedDivider
import com.tingchieh.runnote.ui.components.ReceiptSectionHeader
import com.tingchieh.runnote.ui.components.ReceiptSheetSurface
import com.tingchieh.runnote.ui.components.RunNoteFeedbackState
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.components.UnderlineTabStrip
import com.tingchieh.runnote.ui.components.YearStepper
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FootprintsScreen(
    state: FootprintsUiState,
    onSelectMode: (FootprintMode) -> Unit,
    onSelectAllYears: () -> Unit,
    onSelectYear: (Int) -> Unit,
    onPreviousYear: () -> Unit,
    onNextYear: () -> Unit,
    onRefresh: () -> Unit,
    onRetryFootprints: () -> Unit,
    onRetryProvinces: () -> Unit,
    onOpenActivitiesTab: () -> Unit,
    onActivityClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    initialMapBasemapStatus: BasemapStatus = BasemapStatus.Loading,
) {
    val colors = RunNoteTheme.colors
    var notesExpanded by remember { mutableStateOf(false) }

    val scopeLabel = when (val scope = state.scope) {
        FootprintScope.All -> "全部年份"
        is FootprintScope.Year -> "${scope.year} 年"
    }
    val headerMeta = when (val content = state.content) {
        is FootprintsContentState.Content ->
            "$scopeLabel · ${content.collection.visibleActivityCount} / ${content.collection.activityCount} 条路线"
        FootprintsContentState.Loading -> "$scopeLabel · 加载中"
        is FootprintsContentState.PendingSnapshot -> "$scopeLabel · 快照生成中"
        is FootprintsContentState.Error -> "$scopeLabel · 加载失败"
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .testTag("footprints_screen"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = RunNoteTheme.layout.appPageMarginPhone,
                    top = RunNoteTheme.spacing.space4,
                    end = RunNoteTheme.layout.appPageMarginPhone,
                    bottom = runNoteScrollBottomPadding(),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
        ) {
            ReceiptSheetSurface(
                title = "个人足迹",
                meta = headerMeta,
                modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
            ) {
                // Mode switcher: 轨迹叠加 / 运动热力图
                UnderlineTabStrip(
                    tabs = listOf("轨迹叠加", "运动热力图"),
                    selectedIndex = if (state.mode == FootprintMode.TRACKS) 0 else 1,
                    onSelect = { idx ->
                        onSelectMode(if (idx == 0) FootprintMode.TRACKS else FootprintMode.HEATMAP)
                    },
                    modifier = Modifier.testTag("footprints_mode_tabs"),
                )

                // Scope selector: 全部 vs 按年
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ScopeChip(
                        label = "全部",
                        selected = state.scope is FootprintScope.All,
                        onClick = onSelectAllYears,
                        modifier = Modifier.testTag("footprints_scope_all"),
                    )
                    ScopeChip(
                        label = "按年",
                        selected = state.scope is FootprintScope.Year,
                        onClick = { onSelectYear(state.selectedYear) },
                        modifier = Modifier.testTag("footprints_scope_year"),
                    )
                    if (state.scope is FootprintScope.Year) {
                        YearStepper(
                            year = state.selectedYear,
                            canDecrement = state.selectedYear > 1900,
                            canIncrement = state.selectedYear < 2100,
                            onDecrement = onPreviousYear,
                            onIncrement = onNextYear,
                            onReceiptCap = false,
                        )
                    }
                }

                // Main map / content area
                when (val content = state.content) {
                    FootprintsContentState.Loading -> {
                        RunNoteSkeletonBlock(
                            lineCount = 5,
                            modifier = Modifier.testTag("footprints_loading"),
                        )
                    }
                    is FootprintsContentState.PendingSnapshot -> {
                        RunNoteFeedbackState(
                            title = "正在构建足迹快照",
                            detail = content.message,
                            tone = FeedbackTone.Info,
                            actionLabel = "刷新查看",
                            onAction = onRetryFootprints,
                            modifier = Modifier.testTag("footprints_pending"),
                        )
                    }
                    is FootprintsContentState.Error -> {
                        RunNoteFeedbackState(
                            title = "足迹加载失败",
                            detail = content.message,
                            tone = FeedbackTone.Error,
                            actionLabel = "重试",
                            onAction = onRetryFootprints,
                            modifier = Modifier.testTag("footprints_error"),
                        )
                    }
                    is FootprintsContentState.Content -> {
                        FootprintsReadyContent(
                            content = content,
                            onOpenActivitiesTab = onOpenActivitiesTab,
                            onActivityClick = onActivityClick,
                            initialMapBasemapStatus = initialMapBasemapStatus,
                        )
                    }
                }

                PerforatedDivider()

                // Independent Provinces Summary
                ReceiptSectionHeader(
                    eyebrow = "REGIONS · 足迹地区",
                    title = "已点亮省份",
                    showTopRule = false,
                )
                when (val provinces = state.provinces) {
                    Loadable.Loading -> RunNoteSkeletonBlock(lineCount = 2)
                    is Loadable.Error -> RunNoteFeedbackState(
                        title = "地区统计加载失败",
                        detail = provinces.message,
                        tone = FeedbackTone.Error,
                        actionLabel = "重试",
                        onAction = onRetryProvinces,
                        modifier = Modifier.testTag("footprints_provinces_error"),
                    )
                    is Loadable.Content -> ProvincesSummarySection(provinces.data)
                }

                // Expandable map & methodology disclosure
                TextButton(
                    onClick = { notesExpanded = !notesExpanded },
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = RunNoteTheme.touchTargets.minAndroid,
                            minHeight = RunNoteTheme.touchTargets.minAndroid,
                        )
                        .testTag("footprints_notes_toggle"),
                ) {
                    Text(
                        text = if (notesExpanded) "收起地图说明与统计口径" else "地图说明与统计口径",
                        style = RunNoteTheme.typography.labelSemibold,
                        color = colors.brandPrimary,
                    )
                }
                if (notesExpanded) {
                    Text(
                        text = "热力图基于 PostGIS 100 米固定投影网格按不同活动去重计数（非 GPS 点密度）。轨迹与热力数据仅在客户端本地渲染，不向第三方底图服务发送坐标。",
                        style = RunNoteTheme.typography.caption,
                        color = colors.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun FootprintsReadyContent(
    content: FootprintsContentState.Content,
    onOpenActivitiesTab: () -> Unit,
    onActivityClick: (String) -> Unit,
    initialMapBasemapStatus: BasemapStatus,
) {
    val colors = RunNoteTheme.colors
    val collection = content.collection

    val eyebrow = if (collection.mode == FootprintMode.TRACKS) {
        "ROUTE OVERLAY · 轨迹档案"
    } else {
        "HEATMAP · 100M 网格热力"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("footprints_content"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3),
    ) {
        Text(
            text = eyebrow,
            style = RunNoteTheme.typography.eyebrowMono,
            color = colors.brandPrimary,
        )
        Text(
            text = "全部 ${collection.activityCount} 条运动记录，地图显示 ${collection.visibleActivityCount} 条。",
            style = RunNoteTheme.typography.label,
            color = colors.textDefault,
        )

        val snapshotTime = CompanionFormatters.formatSnapshotTimestamp(content.generatedAt)
        if (snapshotTime != null) {
            Text(
                text = "更新于 $snapshotTime",
                style = RunNoteTheme.typography.caption,
                color = colors.textMuted,
            )
        }

        if (content.refreshing) {
            RunNoteStatusStrip(
                message = "后台正在刷新最新足迹快照，当前展示上一次结果。",
                tone = StatusStripTone.Warning,
            )
        } else if (content.refreshFailed) {
            RunNoteStatusStrip(
                message = "最近一次足迹快照刷新失败，当前展示上一次结果。",
                tone = StatusStripTone.Warning,
            )
        }

        if (collection.isEmpty) {
            RunNoteFeedbackState(
                title = "还没有可显示的足迹",
                detail = "导入带路线的运动记录后，足迹会自动生成。",
                tone = FeedbackTone.Empty,
                actionLabel = "查看跑步记录",
                onAction = onOpenActivitiesTab,
                modifier = Modifier.testTag("footprints_empty"),
            )
            return
        }

        if (collection.geometryOmitted) {
            RunNoteFeedbackState(
                title = "离线缓存只保存足迹统计",
                detail = "轨迹与热力网格不写入本机缓存，联网后刷新即可查看地图。",
                tone = FeedbackTone.Info,
                modifier = Modifier.testTag("footprints_metadata_only"),
            )
            return
        }

        RunNoteFootprintMap(
            collection = collection,
            initialBasemapStatus = initialMapBasemapStatus,
        )

        if (collection.mode == FootprintMode.HEATMAP) {
            HeatmapLegendRow(maxCount = collection.maxCount)
        } else {
            VisibleTracksPreviewList(
                collection = collection,
                onActivityClick = onActivityClick,
            )
        }

        if (collection.unsupportedSegmentCount > 0) {
            RunNoteStatusStrip(
                message = "有 ${collection.unsupportedSegmentCount} 段轨迹位于极区范围外，已跳过投影显示。",
                tone = StatusStripTone.Warning,
            )
        }
    }
}

@Composable
private fun HeatmapLegendRow(maxCount: Int) {
    val colors = RunNoteTheme.colors
    val stops = listOf(
        "1" to colors.mapHeat1,
        "2+" to colors.mapHeat2,
        "4+" to colors.mapHeat4,
        "8+" to colors.mapHeat8,
        "16+" to colors.mapHeat16,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RunNoteTheme.shapes.well)
            .background(colors.surfaceWell)
            .padding(RunNoteTheme.spacing.space3)
            .testTag("heatmap_legend"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
    ) {
        Text(
            text = "网格热度（按不同活动去重，最高 $maxCount 次）",
            style = RunNoteTheme.typography.caption,
            color = colors.textMuted,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            stops.forEach { (label, swatch) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
                ) {
                    Box(
                        modifier = Modifier
                            .size(RunNoteTheme.spacing.space3)
                            .clip(RunNoteTheme.shapes.sheet)
                            .background(swatch),
                    )
                    Text(
                        text = label,
                        style = RunNoteTheme.typography.caption,
                        color = colors.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun VisibleTracksPreviewList(
    collection: FootprintCollectionData,
    onActivityClick: (String) -> Unit,
) {
    val colors = RunNoteTheme.colors
    val uniqueActivities = remember(collection.tracks) {
        collection.tracks
            .filter { it.activityId.isNotBlank() }
            .distinctBy { it.activityId }
            .take(5)
    }
    if (uniqueActivities.isEmpty()) return

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
    ) {
        Text(
            text = "地图中的近期路线",
            style = RunNoteTheme.typography.labelSemibold,
            color = colors.textDefault,
        )
        uniqueActivities.forEachIndexed { idx, track ->
            if (idx > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(RunNoteTheme.borders.hairline)
                        .background(colors.borderDefault),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onActivityClick(track.activityId) }
                    .defaultMinSize(minHeight = RunNoteTheme.touchTargets.minAndroid)
                    .padding(vertical = RunNoteTheme.spacing.space2),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = track.title.ifBlank { "未命名路线" },
                    style = RunNoteTheme.typography.label,
                    color = colors.textDefault,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = track.activityDate,
                    style = RunNoteTheme.typography.metaMono,
                    color = colors.textMuted,
                )
            }
        }
    }
}

@Composable
private fun ProvincesSummarySection(summary: ProvinceSummaryData) {
    val colors = RunNoteTheme.colors
    if (summary.provinces.isEmpty()) {
        Text(
            text = "暂无已定位的省份足迹。",
            style = RunNoteTheme.typography.label,
            color = colors.textMuted,
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("footprints_provinces_list"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
    ) {
        Text(
            text = "共点亮 ${summary.provinces.size} / ${summary.total} 个省级区域（${summary.locatedActivityCount} 条已定位活动）",
            style = RunNoteTheme.typography.label,
            color = colors.textMuted,
        )
        summary.provinces.take(8).forEach { prov ->
            LedgerMetricRow(
                label = prov.name,
                value = prov.activityCount.toString(),
                unit = "次",
            )
        }
    }
}

@Composable
private fun ScopeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RunNoteTheme.colors
    val bg: Color = if (selected) colors.navActive else colors.surfaceDefault
    val fg: Color = if (selected) colors.navOnActive else colors.textMuted
    val border: Color = if (selected) colors.brandPrimary else colors.borderControl

    Box(
        modifier = modifier
            .clip(RunNoteTheme.shapes.controlEditorial)
            .background(bg)
            .border(BorderStroke(RunNoteTheme.borders.hairline, border), RunNoteTheme.shapes.controlEditorial)
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(
                minWidth = RunNoteTheme.touchTargets.minAndroid,
                minHeight = RunNoteTheme.touchTargets.minAndroid,
            )
            .padding(horizontal = RunNoteTheme.spacing.space4)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = if (selected) RunNoteTheme.typography.labelSemibold else RunNoteTheme.typography.label,
            color = fg,
        )
    }
}
