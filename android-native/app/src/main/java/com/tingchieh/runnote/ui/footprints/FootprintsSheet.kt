package com.tingchieh.runnote.ui.footprints

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.ui.companion.FootprintScope
import com.tingchieh.runnote.ui.companion.FootprintsContentState
import com.tingchieh.runnote.ui.companion.FootprintsUiState
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.components.RunNoteDisclosure
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteKeyValueRow
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs.readoutCrossfade
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.theme.RunNoteTheme

private const val RECENT_ROUTE_LIMIT = 5

private fun scopeLabel(scope: FootprintScope): String = when (scope) {
    FootprintScope.All -> "全部年份"
    is FootprintScope.Year -> "${scope.year} 年"
}

/** Peek content: route count, lit provinces and snapshot time. Tapping toggles the sheet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FootprintsSheetSummary(
    state: FootprintsUiState,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = state.content as? FootprintsContentState.Content
    val routes = content?.collection?.visibleActivityCount?.toString()
    val provinces = (state.provinces as? Loadable.Content)?.data?.provinces?.size?.toString()
    val updated = CompanionFormatters.formatSnapshotTimestamp(content?.generatedAt)

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                role = Role.Button,
                onClickLabel = if (expanded) "收起足迹详情" else "展开足迹详情",
                onClick = onToggle,
            )
            .semantics(mergeDescendants = true) {
                stateDescription = if (expanded) "已展开" else "已收起"
            }
            .padding(
                start = RunNoteTheme.androidSpacing.space4,
                end = RunNoteTheme.androidSpacing.space4,
                bottom = RunNoteTheme.androidSpacing.space3,
            )
            .testTag("footprints_sheet_summary"),
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space6),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        SummaryFigure("路线", routes, "footprints_route_count")
        SummaryFigure("已点亮省份", provinces, "footprints_province_count")
        SummaryFigure("更新时间", updated, "footprints_updated_at", emphasised = false)
    }
}

@Composable
private fun SummaryFigure(
    label: String,
    value: String?,
    tag: String,
    emphasised: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = RunNoteTheme.reduceMotion
    Surface(
        shape = RunNoteTheme.androidShapes.medium,
        color = RunNoteCardDefaults.wellColor(),
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = RunNoteTheme.androidSpacing.space3,
                vertical = RunNoteTheme.androidSpacing.space2,
            ),
        ) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            AnimatedContent(
                targetState = value,
                transitionSpec = { readoutCrossfade(reduceMotion = reduceMotion) },
                label = "footprints_summary_$tag",
            ) { display ->
                Text(
                    text = display ?: "—",
                    style = if (emphasised) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                    modifier = Modifier
                        .semantics { if (display == null) contentDescription = "${label}暂无数据" }
                        .testTag(tag),
                )
            }
        }
    }
}

/** Expanded content, scrolled by the caller. */
@Composable
internal fun FootprintsSheetDetails(
    state: FootprintsUiState,
    isOffline: Boolean,
    lastSyncLabel: String?,
    notesExpanded: Boolean,
    onToggleNotes: () -> Unit,
    onRefresh: () -> Unit,
    onRetryProvinces: () -> Unit,
    onActivityClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val content = state.content as? FootprintsContentState.Content

    val gap = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)
    // List rows bring their own side padding, so the sections around them are padded one by one.
    val inset = Modifier.fillMaxWidth().padding(horizontal = RunNoteTheme.androidSpacing.space4)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = gap) {
        Column(modifier = inset, verticalArrangement = gap) {
            RunNoteDivider()
            RunNoteSectionHeader(title = "统计口径", compact = true)
            Column(
                modifier = Modifier.testTag("footprints_basis"),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Text(
                    text = "范围：${scopeLabel(state.scope)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
                content?.collection?.let { collection ->
                    Text(
                        text = "全部 ${collection.activityCount} 条运动记录，地图显示 ${collection.visibleActivityCount} 条。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface,
                    )
                    val reduceMotion = RunNoteTheme.reduceMotion
                    AnimatedVisibility(
                        visible = collection.mode == FootprintMode.HEATMAP && !collection.geometryOmitted && !collection.isEmpty,
                        enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
                        exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
                    ) {
                        HeatmapLegend(maxCount = collection.maxCount)
                    }
                }
            }

        }

        content?.collection?.let { RecentRoutes(it, onActivityClick) }

        Column(modifier = inset, verticalArrangement = gap) {
            RunNoteDivider()
            RunNoteSectionHeader(title = "已点亮省份", compact = true)
            when (val provinces = state.provinces) {
                Loadable.Loading -> RunNoteSkeletonBlock(lineCount = 2)
                is Loadable.Error -> Column(modifier = Modifier.testTag("footprints_provinces_error")) {
                    Text(
                        text = "地区统计加载失败：${provinces.message}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = RunNoteTheme.fixed.error,
                    )
                    RunNoteButton(text = "重试", onClick = onRetryProvinces, emphasis = RunNoteButtonEmphasis.Text)
                }
                is Loadable.Content -> Provinces(provinces.data)
            }

            RunNoteDivider()
            RunNoteSectionHeader(title = "数据状态", compact = true)
            Column(modifier = Modifier.testTag("footprints_data_status")) {
                dataStatusLines(state, isOffline, lastSyncLabel).forEach { line ->
                    Text(text = line, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                RunNoteButton(text = "刷新足迹", onClick = onRefresh, emphasis = RunNoteButtonEmphasis.Text)
            }

            RunNoteDisclosure(
                title = "地图说明与统计口径",
                expanded = notesExpanded,
                onToggle = onToggleNotes,
                modifier = Modifier.testTag("footprints_notes_toggle"),
            ) {
                Text(
                    text = "热力图基于 PostGIS 100 米固定投影网格按不同活动去重计数（非 GPS 点密度）。轨迹与热力数据仅在客户端本地渲染，不向第三方底图服务发送坐标。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun dataStatusLines(state: FootprintsUiState, isOffline: Boolean, lastSyncLabel: String?): List<String> =
    buildList {
        if (isOffline) add(if (lastSyncLabel == null) "当前离线。" else "当前离线，上次同步：$lastSyncLabel。")
        when (val content = state.content) {
            FootprintsContentState.Loading -> add("正在加载足迹。")
            is FootprintsContentState.PendingSnapshot -> add("全部足迹快照生成中。")
            is FootprintsContentState.Error -> add("足迹加载失败。")
            is FootprintsContentState.Content -> {
                if (content.collection.geometryOmitted) add("正在显示本机缓存的统计，缓存不含轨迹。")
                val time = CompanionFormatters.formatSnapshotTimestamp(content.generatedAt)
                when {
                    content.refreshing -> add("后台正在刷新最新足迹快照，当前展示上一次结果。")
                    content.refreshFailed -> add("最近一次足迹快照刷新失败，当前展示上一次结果。")
                    time != null -> add("快照更新于 $time。")
                    state.scope is FootprintScope.Year -> add("按年足迹不使用快照。")
                }
            }
        }
    }

@Composable
private fun RecentRoutes(
    collection: FootprintCollectionData,
    onActivityClick: (String) -> Unit,
) {
    // The server returns tracks newest first.
    val routes = remember(collection.tracks) {
        collection.tracks
            .filter { it.activityId.isNotBlank() }
            .distinctBy { it.activityId }
            .take(RECENT_ROUTE_LIMIT)
    }
    if (routes.isEmpty()) return

    Column(modifier = Modifier.testTag("footprints_recent_routes")) {
        val side = Modifier.padding(horizontal = RunNoteTheme.androidSpacing.space4)
        RunNoteDivider(modifier = side)
        RunNoteSectionHeader(
            title = "近期路线",
            compact = true,
            modifier = side.padding(top = RunNoteTheme.androidSpacing.space3),
        )
        routes.forEach { route ->
            RunNoteListRow(
                headline = route.title.ifBlank { "未命名路线" },
                supportingText = route.activityDate,
                onClick = { onActivityClick(route.activityId) },
                itemModifier = Modifier.testTag("footprints_route_${route.activityId}"),
            )
        }
    }
}

@Composable
private fun Provinces(summary: ProvinceSummaryData) {
    val scheme = MaterialTheme.colorScheme
    if (summary.provinces.isEmpty()) {
        Text(
            text = "暂无已定位的省份足迹。",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
        return
    }
    Column(modifier = Modifier.testTag("footprints_provinces_list")) {
        Text(
            text = "共点亮 ${summary.provinces.size} / ${summary.total} 个省级区域（${summary.locatedActivityCount} 条已定位活动）",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
        summary.provinces.forEach { province ->
            RunNoteKeyValueRow(label = province.name, value = province.activityCount.toString(), unit = "次")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeatmapLegend(maxCount: Int) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val stops = listOf(
        "1" to fixed.mapHeat1,
        "2+" to fixed.mapHeat2,
        "4+" to fixed.mapHeat4,
        "8+" to fixed.mapHeat8,
        "16+" to fixed.mapHeat16,
    )
    Column(
        modifier = Modifier.fillMaxWidth().testTag("heatmap_legend"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        Text(
            text = "网格热度（按不同活动去重，最高 $maxCount 次）",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
            stops.forEach { (label, swatch) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    Box(
                        modifier = Modifier
                            .size(RunNoteTheme.androidSpacing.space3)
                            .clip(RunNoteTheme.androidShapes.small)
                            .background(swatch),
                    )
                    Text(text = label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurface)
                }
            }
        }
    }
}
