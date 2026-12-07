package com.tingchieh.runnote.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.ui.companion.ActivitiesUiState
import com.tingchieh.runnote.ui.components.ActivityListRow
import com.tingchieh.runnote.ui.components.FeedbackTone
import com.tingchieh.runnote.ui.components.RunNoteFeedbackState
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme

private sealed interface ActivityListEntry {
    data class MonthHeader(
        val key: String,
        val title: String,
        val count: Int,
        val distanceM: Double,
    ) : ActivityListEntry

    data class RowItem(
        val activity: ActivityItem,
        val showDivider: Boolean,
    ) : ActivityListEntry
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivitiesScreen(
    state: ActivitiesUiState,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onSelectCategory: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onActivityClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    scrollToTopTrigger: Int = 0,
) {
    val colors = RunNoteTheme.colors
    val listState = rememberLazyListState()
    val reduceMotion = RunNoteTheme.reduceMotion
    var lastHandledScrollTrigger by remember { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            if (reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
        }
    }

    val entries = remember(state.items) { buildMonthGroupedEntries(state.items) }

    val shouldLoadMore by remember(state.hasMore, state.isLoadingMore, state.loadMoreError) {
        derivedStateOf {
            if (!state.hasMore || state.isLoadingMore || state.loadMoreError != null) return@derivedStateOf false
            val layoutInfo = listState.layoutInfo
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            layoutInfo.totalItemsCount > 0 && lastVisible >= layoutInfo.totalItemsCount - 3
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            onLoadMore()
        }
    }

    val headerMeta = buildString {
        append("${state.total} 次")
        if (!state.selectedCategory.isNullOrBlank()) {
            append(" · ${state.selectedCategory}")
        }
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .testTag("activities_screen"),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = RunNoteTheme.layout.appPageMarginPhone,
                top = RunNoteTheme.spacing.space4,
                end = RunNoteTheme.layout.appPageMarginPhone,
                bottom = runNoteScrollBottomPadding(),
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3),
        ) {
            item(key = "header") {
                Column(
                    modifier = Modifier
                        .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                        .fillMaxWidth()
                        .clip(RunNoteTheme.shapes.receiptSheet)
                        .background(colors.receiptCapBg)
                        .border(
                            width = RunNoteTheme.borders.hairline,
                            color = colors.receiptCapBorder,
                            shape = RunNoteTheme.shapes.receiptSheet,
                        )
                        .padding(
                            horizontal = RunNoteTheme.spacing.receiptSheetPadMin,
                            vertical = RunNoteTheme.spacing.headerPadMin,
                        ),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
                ) {
                    Text(
                        text = "跑步记录",
                        style = RunNoteTheme.typography.pageTitle,
                        color = colors.receiptCapInk,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = headerMeta,
                        style = RunNoteTheme.typography.metaMono,
                        color = colors.receiptCapMuted,
                    )
                }
            }

            if (state.categories.isNotEmpty()) {
                item(key = "category_filters") {
                    CategoryFilterRow(
                        categories = state.categories,
                        selectedCategory = state.selectedCategory,
                        onSelectCategory = onSelectCategory,
                        modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
                    )
                }
            }

            when {
                state.isInitialLoading -> {
                    item(key = "loading_skeleton") {
                        Box(
                            modifier = Modifier
                                .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                                .fillMaxWidth()
                                .clip(RunNoteTheme.shapes.receiptSheet)
                                .background(colors.surfacePaper)
                                .border(RunNoteTheme.borders.hairline, colors.receiptEdge, RunNoteTheme.shapes.receiptSheet)
                                .padding(RunNoteTheme.spacing.receiptSheetPadMin)
                                .testTag("activities_loading"),
                        ) {
                            RunNoteSkeletonBlock(lineCount = 6)
                        }
                    }
                }
                state.errorMessage != null -> {
                    item(key = "error_state") {
                        RunNoteFeedbackState(
                            title = "活动列表加载失败",
                            detail = state.errorMessage,
                            tone = FeedbackTone.Error,
                            actionLabel = "重试",
                            onAction = onRetry,
                            modifier = Modifier
                                .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                                .testTag("activities_error"),
                        )
                    }
                }
                state.isEmpty -> {
                    item(key = "empty_state") {
                        val emptyTitle = if (state.selectedCategory != null) {
                            "该分类下还没有跑步记录"
                        } else {
                            "还没有跑步记录"
                        }
                        val actionLabel = if (state.selectedCategory != null) "查看全部记录" else "重新加载"
                        val action = if (state.selectedCategory != null) {
                            { onSelectCategory(null) }
                        } else {
                            onRetry
                        }
                        RunNoteFeedbackState(
                            title = emptyTitle,
                            detail = if (state.selectedCategory == null) "在网页端导入 GPX / TCX 后可在此浏览。" else null,
                            tone = FeedbackTone.Empty,
                            actionLabel = actionLabel,
                            onAction = action,
                            modifier = Modifier
                                .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                                .testTag("activities_empty"),
                        )
                    }
                }
                else -> {
                    if (state.refreshError != null) {
                        item(key = "refresh_error") {
                            RunNoteFeedbackState(
                                title = "刷新失败",
                                detail = state.refreshError,
                                tone = FeedbackTone.Error,
                                actionLabel = "重试刷新",
                                onAction = onRefresh,
                                modifier = Modifier
                                    .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                                    .testTag("activities_refresh_error"),
                            )
                        }
                    }

                    itemsIndexed(
                        items = entries,
                        key = { _, entry ->
                            when (entry) {
                                is ActivityListEntry.MonthHeader -> "month_${entry.key}"
                                is ActivityListEntry.RowItem -> "act_${entry.activity.id}"
                            }
                        },
                    ) { _, entry ->
                        Box(
                            modifier = Modifier
                                .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                                .fillMaxWidth(),
                        ) {
                            when (entry) {
                                is ActivityListEntry.MonthHeader -> MonthGroupHeader(entry)
                                is ActivityListEntry.RowItem -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(colors.surfacePaper)
                                            .padding(horizontal = RunNoteTheme.spacing.space4),
                                    ) {
                                        if (entry.showDivider) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(RunNoteTheme.borders.hairline)
                                                    .background(colors.borderDefault),
                                            )
                                        }
                                        ActivityListRow(
                                            activity = entry.activity,
                                            onClick = { onActivityClick(entry.activity.id) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "pagination_footer") {
                        PaginationFooter(
                            isLoadingMore = state.isLoadingMore,
                            hasMore = state.hasMore,
                            loadMoreError = state.loadMoreError,
                            total = state.total,
                            loadedCount = state.items.size,
                            onLoadMore = onLoadMore,
                            modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryFilterRow(
    categories: List<String>,
    selectedCategory: String?,
    onSelectCategory: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("activities_category_row"),
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
    ) {
        FilterChipButton(
            label = "全部",
            selected = selectedCategory == null,
            onClick = { onSelectCategory(null) },
            modifier = Modifier.testTag("category_chip_all"),
        )
        categories.forEach { category ->
            FilterChipButton(
                label = category,
                selected = selectedCategory == category,
                onClick = { onSelectCategory(category) },
                modifier = Modifier.testTag("category_chip_$category"),
            )
        }
    }
}

@Composable
private fun FilterChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RunNoteTheme.colors
    val bg = if (selected) colors.navActive else colors.surfacePaper
    val fg = if (selected) colors.navOnActive else colors.textMuted
    val border = if (selected) colors.brandPrimary else colors.borderControl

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

@Composable
private fun MonthGroupHeader(header: ActivityListEntry.MonthHeader) {
    val colors = RunNoteTheme.colors
    val dist = CompanionFormatters.formatDistanceKm(header.distanceM)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfacePaper)
            .padding(
                start = RunNoteTheme.spacing.space4,
                end = RunNoteTheme.spacing.space4,
                top = RunNoteTheme.spacing.space4,
                bottom = RunNoteTheme.spacing.space2,
            ),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(RunNoteTheme.borders.rule)
                .background(colors.borderRule),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = header.title,
                style = RunNoteTheme.typography.sectionTitle,
                color = colors.textDefault,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "${header.count} 次 · $dist",
                style = RunNoteTheme.typography.metaMono,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
private fun PaginationFooter(
    isLoadingMore: Boolean,
    hasMore: Boolean,
    loadMoreError: String?,
    total: Int,
    loadedCount: Int,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RunNoteTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = RunNoteTheme.spacing.space3),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
    ) {
        when {
            isLoadingMore -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("activities_loading_more"),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
                        strokeWidth = RunNoteTheme.borders.rule,
                        color = colors.brandPrimary,
                    )
                    Text(
                        text = "正在加载更多记录…",
                        style = RunNoteTheme.typography.label,
                        color = colors.textMuted,
                    )
                }
            }
            loadMoreError != null -> {
                RunNoteFeedbackState(
                    title = "加载更多失败",
                    detail = loadMoreError,
                    tone = FeedbackTone.Error,
                    actionLabel = "重试加载",
                    onAction = onLoadMore,
                    modifier = Modifier.testTag("activities_load_more_error"),
                )
            }
            hasMore -> {
                RunNoteSecondaryButton(
                    text = "加载更多（已显示 $loadedCount / $total）",
                    onClick = onLoadMore,
                    modifier = Modifier.testTag("activities_load_more_button"),
                )
            }
            else -> {
                Text(
                    text = "跑步档案 · 已显示全部 $total 次",
                    style = RunNoteTheme.typography.caption,
                    color = colors.textMuted,
                    modifier = Modifier.testTag("activities_all_loaded"),
                )
            }
        }
    }
}

private fun buildMonthGroupedEntries(items: List<ActivityItem>): List<ActivityListEntry> {
    if (items.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String, MutableList<ActivityItem>>()
    for (item in items) {
        val key = CompanionFormatters.monthKey(item.activityDate)
        grouped.getOrPut(key) { mutableListOf() }.add(item)
    }
    val out = ArrayList<ActivityListEntry>(items.size + grouped.size)
    for ((key, monthItems) in grouped) {
        out.add(
            ActivityListEntry.MonthHeader(
                key = key,
                title = CompanionFormatters.formatMonthHeader(key),
                count = monthItems.size,
                distanceM = monthItems.sumOf { it.distanceM },
            ),
        )
        monthItems.forEachIndexed { idx, activity ->
            out.add(ActivityListEntry.RowItem(activity = activity, showDivider = idx > 0))
        }
    }
    return out
}
