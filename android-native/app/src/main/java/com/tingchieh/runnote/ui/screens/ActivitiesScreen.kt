package com.tingchieh.runnote.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.ui.activities.ActivitiesFilterSupport
import com.tingchieh.runnote.ui.activities.ActivitiesMonthFilter
import com.tingchieh.runnote.ui.companion.ActivitiesUiState
import com.tingchieh.runnote.ui.companion.MonthTotalSummary
import com.tingchieh.runnote.ui.companion.RefreshErrorEvent
import com.tingchieh.runnote.ui.components.ActivityListRow
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteEmptyState
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteFilterChip
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteSkeleton
import com.tingchieh.runnote.ui.navigation.LocalRunNoteWindowWidthClass
import com.tingchieh.runnote.ui.navigation.RunNoteWindowWidthClass
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import java.time.YearMonth

private data class MonthGroup(
    val key: String,
    val title: String,
    val items: List<ActivityItem>,
    val summaryText: String,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ActivitiesScreen(
    state: ActivitiesUiState,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onSelectCategory: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onActivityClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSelectMonth: (ActivitiesMonthFilter) -> Unit = {},
    onClearFilters: () -> Unit = {
        onSelectCategory(null)
        onSelectMonth(ActivitiesMonthFilter.All)
    },
    isOffline: Boolean = false,
    lastSyncLabel: String? = null,
    showFilterSheet: Boolean = false,
    onDismissFilterSheet: () -> Unit = {},
    onDismissRefreshError: (Long) -> Unit = {},
    externalSnackbarManaged: Boolean = false,
    scrollToTopTrigger: Int = 0,
) {
    val scheme = MaterialTheme.colorScheme
    val widthClass = LocalRunNoteWindowWidthClass.current
    val listState = rememberLazyListState()
    val reduceMotion = RunNoteTheme.reduceMotion

    var showMonthPicker by rememberSaveable { mutableStateOf(false) }

    var lastHandledScrollTrigger by remember { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            if (reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
        }
    }

    var lastFilterGeneration by remember { mutableIntStateOf(state.filterChangeGeneration) }
    LaunchedEffect(state.filterChangeGeneration) {
        if (state.filterChangeGeneration != lastFilterGeneration) {
            lastFilterGeneration = state.filterChangeGeneration
            listState.scrollToItem(0)
        }
    }

    val localSnackbarHostState = remember { SnackbarHostState() }
    val standaloneRefreshEvent = remember(state.refreshErrorEvent, state.refreshError) {
        state.refreshErrorEvent ?: state.refreshError?.let { RefreshErrorEvent(0L, "刷新失败") }
    }
    if (!externalSnackbarManaged) {
        LaunchedEffect(standaloneRefreshEvent) {
            val event = standaloneRefreshEvent ?: return@LaunchedEffect
            val result = localSnackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = "重试",
                duration = SnackbarDuration.Short,
            )
            if (event.id > 0L) {
                onDismissRefreshError(event.id)
            }
            if (result == SnackbarResult.ActionPerformed) {
                onRefresh()
            }
        }
    }

    val monthGroups = remember(state.items, state.selectedCategory, state.calendarMonthTotals) {
        buildMonthGroups(
            items = state.items,
            useCalendarTotals = state.selectedCategory == null,
            calendarMonthTotals = state.calendarMonthTotals,
        )
    }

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
            .testTag("activities_screen"),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val isCompactHighFontScale =
                widthClass == RunNoteWindowWidthClass.Compact &&
                    density.fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE

            val dividerStartInset = if (isCompactHighFontScale) {
                horizontalMargin
            } else {
                horizontalMargin + RunNoteTheme.dimens.activityRowLeading + RunNoteTheme.androidSpacing.space3
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = runNoteScrollBottomPadding()),
            ) {
                if (isOffline) {
                    item(key = "offline_banner") {
                        CenteredRecordsSlot {
                            RecordsOfflineBanner(
                                lastSyncLabel = lastSyncLabel,
                                modifier = Modifier.padding(
                                    start = horizontalMargin,
                                    top = RunNoteTheme.androidSpacing.space2,
                                    end = horizontalMargin,
                                ),
                            )
                        }
                    }
                }

                item(key = "filters_section") {
                    CenteredRecordsSlot {
                        RecordsFilterSection(
                            state = state,
                            horizontalMargin = horizontalMargin,
                            onSelectCategory = onSelectCategory,
                            onSelectMonth = onSelectMonth,
                            onOpenMonthPicker = { showMonthPicker = true },
                            onClearFilters = onClearFilters,
                        )
                    }
                }

                when {
                    state.isInitialLoading -> {
                        item(key = "loading_skeleton") {
                            CenteredRecordsSlot {
                                RecordsLoadingSkeleton(
                                    horizontalMargin = horizontalMargin,
                                    modifier = Modifier.testTag("activities_loading"),
                                )
                            }
                        }
                    }
                    state.errorMessage != null -> {
                        item(key = "error_state") {
                            CenteredRecordsSlot {
                                RunNoteErrorState(
                                    title = "记录加载失败",
                                    description = state.errorMessage,
                                    actionLabel = "重试",
                                    onAction = onRetry,
                                    modifier = Modifier
                                        .padding(horizontal = horizontalMargin)
                                        .testTag("activities_error"),
                                )
                            }
                        }
                    }
                    state.isEmpty -> {
                        item(key = "empty_state") {
                            CenteredRecordsSlot {
                                RecordsEmptyView(
                                    state = state,
                                    onRetry = onRetry,
                                    onClearFilters = onClearFilters,
                                    modifier = Modifier
                                        .padding(horizontal = horizontalMargin)
                                        .testTag("activities_empty"),
                                )
                            }
                        }
                    }
                    else -> {
                        monthGroups.forEach { group ->
                            stickyHeader(key = "month_${group.key}") {
                                StickyMonthHeader(
                                    key = group.key,
                                    title = group.title,
                                    summaryText = group.summaryText,
                                    stacked = isCompactHighFontScale,
                                    horizontalMargin = horizontalMargin,
                                )
                            }

                            itemsIndexed(
                                items = group.items,
                                key = { _, activity -> "act_${activity.id}" },
                            ) { idx, activity ->
                                CenteredRecordsSlot {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        if (idx > 0) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(
                                                    start = dividerStartInset,
                                                    end = horizontalMargin,
                                                ),
                                                thickness = RunNoteTheme.borders.hairline,
                                                color = scheme.outlineVariant,
                                            )
                                        }
                                        ActivityListRow(
                                            activity = activity,
                                            onClick = { onActivityClick(activity.id) },
                                            stacked = isCompactHighFontScale,
                                            horizontalPadding = horizontalMargin,
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "pagination_footer") {
                            CenteredRecordsSlot {
                                PaginationFooter(
                                    isLoadingMore = state.isLoadingMore,
                                    hasMore = state.hasMore,
                                    loadMoreError = state.loadMoreError,
                                    total = state.total,
                                    hasExactTotal = state.hasExactTotal,
                                    loadedCount = state.items.size,
                                    horizontalMargin = horizontalMargin,
                                    onLoadMore = onLoadMore,
                                )
                            }
                        }
                    }
                }
            }

            if (!externalSnackbarManaged) {
                SnackbarHost(
                    hostState = localSnackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = RunNoteTheme.androidSpacing.space3)
                        .testTag("activities_snackbar_host"),
                )
            }
        }
    }

    if (showFilterSheet) {
        ActivitiesFilterBottomSheet(
            state = state,
            onSelectCategory = onSelectCategory,
            onSelectMonth = onSelectMonth,
            onOpenMonthPicker = {
                onDismissFilterSheet()
                showMonthPicker = true
            },
            onClearFilters = onClearFilters,
            onDismiss = onDismissFilterSheet,
        )
    }

    if (showMonthPicker) {
        MonthPickerBottomSheet(
            referenceMonth = state.referenceMonth,
            currentSelection = ActivitiesFilterSupport.resolveYearMonth(
                filter = state.selectedMonth,
                referenceMonth = state.referenceMonth,
            ),
            hasMonthFilter = state.selectedMonth !is ActivitiesMonthFilter.All,
            onPickMonth = { picked ->
                showMonthPicker = false
                onSelectMonth(ActivitiesMonthFilter.Picked(picked))
            },
            onClearMonth = {
                showMonthPicker = false
                onSelectMonth(ActivitiesMonthFilter.All)
            },
            onDismiss = { showMonthPicker = false },
        )
    }
}

@Composable
private fun CenteredRecordsSlot(
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle)
                .fillMaxWidth(),
        ) {
            content()
        }
    }
}

@Composable
private fun RecordsOfflineBanner(
    lastSyncLabel: String?,
    modifier: Modifier = Modifier,
) {
    val message = if (lastSyncLabel.isNullOrBlank()) {
        "离线 · 显示本机缓存"
    } else {
        "离线 · 上次同步：$lastSyncLabel"
    }
    RunNoteInlineBanner(
        message = message,
        tone = RunNoteBannerTone.Warning,
        modifier = modifier.testTag("activities_offline_banner"),
    )
}

@Composable
private fun RecordsFilterSection(
    state: ActivitiesUiState,
    horizontalMargin: Dp,
    onSelectCategory: (String?) -> Unit,
    onSelectMonth: (ActivitiesMonthFilter) -> Unit,
    onOpenMonthPicker: () -> Unit,
    onClearFilters: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = RunNoteTheme.androidSpacing.space2,
                bottom = RunNoteTheme.androidSpacing.space2,
            )
            .testTag("activities_filter_section"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        // Category chips row (shown when categories exist or a category is active)
        val displayedCategories = remember(state.categories, state.selectedCategory) {
            displayedCategoriesFor(state.categories, state.selectedCategory)
        }
        if (displayedCategories.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = horizontalMargin)
                    .testTag("activities_category_row"),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                RunNoteFilterChip(
                    label = "全部",
                    selected = state.selectedCategory == null,
                    onClick = { onSelectCategory(null) },
                    modifier = Modifier.testTag("category_chip_all"),
                )
                displayedCategories.forEach { category ->
                    RunNoteFilterChip(
                        label = category,
                        selected = state.selectedCategory == category,
                        onClick = { onSelectCategory(category) },
                        modifier = Modifier.testTag("category_chip_$category"),
                    )
                }
            }
        }

        // Month chips row: 全部 / 本月 / 上月 / 选择月份
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = horizontalMargin)
                .testTag("activities_month_row"),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            RunNoteFilterChip(
                label = "全部",
                selected = state.selectedMonth is ActivitiesMonthFilter.All,
                onClick = { onSelectMonth(ActivitiesMonthFilter.All) },
                modifier = Modifier.testTag("month_chip_all"),
            )
            RunNoteFilterChip(
                label = "本月",
                selected = state.selectedMonth is ActivitiesMonthFilter.CurrentMonth,
                onClick = { onSelectMonth(ActivitiesMonthFilter.CurrentMonth) },
                modifier = Modifier.testTag("month_chip_current"),
            )
            RunNoteFilterChip(
                label = "上月",
                selected = state.selectedMonth is ActivitiesMonthFilter.LastMonth,
                onClick = { onSelectMonth(ActivitiesMonthFilter.LastMonth) },
                modifier = Modifier.testTag("month_chip_last"),
            )
            RunNoteFilterChip(
                label = ActivitiesFilterSupport.formatPickedChipLabel(state.selectedMonth),
                selected = state.selectedMonth is ActivitiesMonthFilter.Picked,
                onClick = onOpenMonthPicker,
                modifier = Modifier.testTag("month_chip_pick"),
            )
        }

        // Result count + clear action
        if (!state.isInitialLoading && state.errorMessage == null) {
            val countText = buildResultCountText(state)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalMargin),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = countText,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("activities_result_count"),
                )
                if (state.hasActiveFilter) {
                    RunNoteButton(
                        text = "清除筛选",
                        onClick = onClearFilters,
                        emphasis = RunNoteButtonEmphasis.Text,
                        modifier = Modifier.testTag("activities_clear_filters"),
                    )
                }
            }
        }
    }
}

internal fun buildResultCountText(state: ActivitiesUiState): String {
    val countPart = if (state.hasExactTotal && state.total >= state.items.size) {
        "共 ${state.total} 次"
    } else {
        "已加载 ${state.items.size} 次"
    }
    val parts = buildList {
        add(countPart)
        state.selectedCategory?.takeIf { it.isNotBlank() }?.let { add(it) }
        ActivitiesFilterSupport.formatMonthSummaryLabel(state.selectedMonth, state.referenceMonth)
            ?.let { add(it) }
    }
    return parts.joinToString(" · ")
}

@Composable
private fun StickyMonthHeader(
    key: String,
    title: String,
    summaryText: String,
    stacked: Boolean,
    horizontalMargin: Dp,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.surface,
        tonalElevation = RunNoteTheme.androidElevation.level0,
        shadowElevation = RunNoteTheme.androidElevation.level0,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("month_header_$key"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            CenteredRecordsSlot {
                if (stacked) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = horizontalMargin,
                                vertical = RunNoteTheme.androidSpacing.space2,
                            ),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.primary,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = horizontalMargin,
                                vertical = RunNoteTheme.androidSpacing.space2,
                            ),
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { heading() },
                        )
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
            HorizontalDivider(
                thickness = RunNoteTheme.borders.hairline,
                color = scheme.outlineVariant,
            )
        }
    }
}

@Composable
private fun RecordsLoadingSkeleton(
    horizontalMargin: Dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = horizontalMargin,
                vertical = RunNoteTheme.androidSpacing.space3,
            ),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
    ) {
        repeat(5) { idx ->
            if (idx > 0) {
                RunNoteDivider()
            }
            RunNoteSkeleton(
                lineCount = 2,
                delayMs = 0,
                contentDescription = "正在加载跑步记录",
            )
        }
    }
}

@Composable
private fun RecordsEmptyView(
    state: ActivitiesUiState,
    onRetry: () -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val category = state.selectedCategory
    val monthLabel = ActivitiesFilterSupport.formatMonthSummaryLabel(
        state.selectedMonth,
        state.referenceMonth,
    )
    val title: String
    val description: String?
    val actionLabel: String
    val action: () -> Unit

    when {
        category != null && monthLabel != null -> {
            title = "${monthLabel}的「$category」还没有跑步记录"
            description = "清除筛选条件后可查看全部记录。"
            actionLabel = "清除筛选"
            action = onClearFilters
        }
        category != null -> {
            title = "「$category」分类下还没有跑步记录"
            description = "切换其他分类或查看全部记录。"
            actionLabel = "查看全部记录"
            action = onClearFilters
        }
        monthLabel != null -> {
            title = "${monthLabel}还没有跑步记录"
            description = "切换其他月份或查看全部记录。"
            actionLabel = "查看全部记录"
            action = onClearFilters
        }
        else -> {
            title = "还没有跑步记录"
            description = "在 Web 导入 GPX/TCX 或开始记录后可在此查看。"
            actionLabel = "重新加载"
            action = onRetry
        }
    }

    RunNoteEmptyState(
        title = title,
        description = description,
        iconRes = R.drawable.ic_rn_calendar_list,
        actionLabel = actionLabel,
        onAction = action,
        modifier = modifier,
    )
}

@Composable
private fun PaginationFooter(
    isLoadingMore: Boolean,
    hasMore: Boolean,
    loadMoreError: String?,
    total: Int,
    hasExactTotal: Boolean,
    loadedCount: Int,
    horizontalMargin: Dp,
    onLoadMore: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = horizontalMargin,
                vertical = RunNoteTheme.androidSpacing.space4,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        when {
            isLoadingMore -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("activities_loading_more"),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
                        strokeWidth = RunNoteTheme.borders.rule,
                        color = scheme.primary,
                    )
                    Text(
                        text = "正在加载更多…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            loadMoreError != null -> {
                RunNoteInlineBanner(
                    message = "加载更多失败：$loadMoreError",
                    tone = RunNoteBannerTone.Error,
                    actionLabel = "重试",
                    onAction = onLoadMore,
                    modifier = Modifier.testTag("activities_load_more_error"),
                )
            }
            hasMore -> {
                RunNoteButton(
                    text = "加载更多",
                    onClick = onLoadMore,
                    emphasis = RunNoteButtonEmphasis.Tonal,
                    modifier = Modifier.testTag("activities_load_more_button"),
                )
            }
            else -> {
                val summary = if (hasExactTotal && total >= loadedCount) {
                    "已全部加载 · 共 $total 次"
                } else {
                    "已全部加载 · 已加载 $loadedCount 次"
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.testTag("activities_all_loaded"),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActivitiesFilterBottomSheet(
    state: ActivitiesUiState,
    onSelectCategory: (String?) -> Unit,
    onSelectMonth: (ActivitiesMonthFilter) -> Unit,
    onOpenMonthPicker: () -> Unit,
    onClearFilters: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RunNoteTheme.androidShapes.bottomSheetTop,
        containerColor = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
        modifier = Modifier.testTag("activities_filter_sheet"),
    ) {
        ActivitiesFilterSheetContent(
            state = state,
            onSelectCategory = onSelectCategory,
            onSelectMonth = onSelectMonth,
            onOpenMonthPicker = onOpenMonthPicker,
            onClearFilters = onClearFilters,
            onDismiss = onDismiss,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActivitiesFilterSheetContent(
    state: ActivitiesUiState,
    onSelectCategory: (String?) -> Unit,
    onSelectMonth: (ActivitiesMonthFilter) -> Unit,
    onOpenMonthPicker: () -> Unit,
    onClearFilters: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val displayedCategories = remember(state.categories, state.selectedCategory) {
        displayedCategoriesFor(state.categories, state.selectedCategory)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = RunNoteTheme.androidSpacing.space6,
                end = RunNoteTheme.androidSpacing.space6,
                bottom = RunNoteTheme.androidSpacing.space6,
            ),
    ) {
        // Pinned sheet header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = RunNoteTheme.androidSpacing.space3),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "筛选记录",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            if (state.hasActiveFilter) {
                RunNoteButton(
                    text = "重置",
                    onClick = onClearFilters,
                    emphasis = RunNoteButtonEmphasis.Text,
                    modifier = Modifier.testTag("filter_sheet_reset"),
                )
            }
        }

        // Vertically scrollable filter body so short viewports, many categories, and 200% font never clip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .testTag("filter_sheet_scroll_body"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
        ) {
            // Month filter group
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                Text(
                    text = "月份",
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.primary,
                    modifier = Modifier.semantics { heading() },
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    RunNoteFilterChip(
                        label = "全部",
                        selected = state.selectedMonth is ActivitiesMonthFilter.All,
                        onClick = { onSelectMonth(ActivitiesMonthFilter.All) },
                        modifier = Modifier.testTag("filter_sheet_month_all"),
                    )
                    RunNoteFilterChip(
                        label = "本月",
                        selected = state.selectedMonth is ActivitiesMonthFilter.CurrentMonth,
                        onClick = { onSelectMonth(ActivitiesMonthFilter.CurrentMonth) },
                        modifier = Modifier.testTag("filter_sheet_month_current"),
                    )
                    RunNoteFilterChip(
                        label = "上月",
                        selected = state.selectedMonth is ActivitiesMonthFilter.LastMonth,
                        onClick = { onSelectMonth(ActivitiesMonthFilter.LastMonth) },
                        modifier = Modifier.testTag("filter_sheet_month_last"),
                    )
                    RunNoteFilterChip(
                        label = ActivitiesFilterSupport.formatPickedChipLabel(state.selectedMonth),
                        selected = state.selectedMonth is ActivitiesMonthFilter.Picked,
                        onClick = onOpenMonthPicker,
                        modifier = Modifier.testTag("filter_sheet_month_pick"),
                    )
                }
            }

            // Category filter group
            if (displayedCategories.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    Text(
                        text = "分类",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.primary,
                        modifier = Modifier.semantics { heading() },
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    ) {
                        RunNoteFilterChip(
                            label = "全部",
                            selected = state.selectedCategory == null,
                            onClick = { onSelectCategory(null) },
                            modifier = Modifier.testTag("filter_sheet_category_all"),
                        )
                        displayedCategories.forEach { category ->
                            RunNoteFilterChip(
                                label = category,
                                selected = state.selectedCategory == category,
                                onClick = { onSelectCategory(category) },
                                modifier = Modifier.testTag("filter_sheet_category_$category"),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space2))
        }

        // Pinned footer action
        HorizontalDivider(
            thickness = RunNoteTheme.borders.hairline,
            color = scheme.outlineVariant,
        )
        Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space3))
        RunNoteButton(
            text = "完成",
            onClick = onDismiss,
            emphasis = RunNoteButtonEmphasis.Filled,
            fullWidth = true,
            modifier = Modifier.testTag("filter_sheet_done"),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MonthPickerBottomSheet(
    referenceMonth: YearMonth,
    currentSelection: YearMonth?,
    hasMonthFilter: Boolean,
    onPickMonth: (YearMonth) -> Unit,
    onClearMonth: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RunNoteTheme.androidShapes.bottomSheetTop,
        containerColor = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
        modifier = Modifier.testTag("month_picker_sheet"),
    ) {
        MonthPickerSheetContent(
            referenceMonth = referenceMonth,
            currentSelection = currentSelection,
            hasMonthFilter = hasMonthFilter,
            onPickMonth = onPickMonth,
            onClearMonth = onClearMonth,
        )
    }
}

@Composable
internal fun MonthPickerSheetContent(
    referenceMonth: YearMonth,
    currentSelection: YearMonth?,
    hasMonthFilter: Boolean,
    onPickMonth: (YearMonth) -> Unit,
    onClearMonth: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val columns = if (density.fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE) 3 else 4
    val rows = 12 / columns
    var pickerYear by rememberSaveable {
        mutableIntStateOf(
            (currentSelection?.year ?: referenceMonth.year)
                .coerceIn(ActivitiesFilterSupport.MIN_YEAR, ActivitiesFilterSupport.MAX_YEAR),
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = RunNoteTheme.androidSpacing.space6,
                end = RunNoteTheme.androidSpacing.space6,
                bottom = RunNoteTheme.androidSpacing.space6,
            ),
    ) {
        // Pinned header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = RunNoteTheme.androidSpacing.space3),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "选择月份",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            if (hasMonthFilter) {
                RunNoteButton(
                    text = "清除",
                    onClick = onClearMonth,
                    emphasis = RunNoteButtonEmphasis.Text,
                    modifier = Modifier.testTag("month_picker_clear"),
                )
            }
        }

        // Scrollable year stepper + months grid
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .testTag("month_picker_scroll_body"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
        ) {
            // Year stepper
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { pickerYear = (pickerYear - 1).coerceAtLeast(ActivitiesFilterSupport.MIN_YEAR) },
                    enabled = pickerYear > ActivitiesFilterSupport.MIN_YEAR,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = RunNoteTheme.dimens.touchMin,
                            minHeight = RunNoteTheme.dimens.touchMin,
                        )
                        .testTag("month_picker_prev_year"),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rn_chevron_left),
                        contentDescription = "上一年",
                        modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                    )
                }
                Text(
                    text = "$pickerYear 年",
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                    modifier = Modifier.testTag("month_picker_year"),
                )
                IconButton(
                    onClick = { pickerYear = (pickerYear + 1).coerceAtMost(ActivitiesFilterSupport.MAX_YEAR) },
                    enabled = pickerYear < ActivitiesFilterSupport.MAX_YEAR,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = RunNoteTheme.dimens.touchMin,
                            minHeight = RunNoteTheme.dimens.touchMin,
                        )
                        .testTag("month_picker_next_year"),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rn_chevron_right),
                        contentDescription = "下一年",
                        modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                    )
                }
            }

            // Months grid (3x4 standard, 4x3 at high font scale)
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                for (rowIdx in 0 until rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    ) {
                        for (colIdx in 0 until columns) {
                            val month = rowIdx * columns + colIdx + 1
                            val candidate = YearMonth.of(pickerYear, month)
                            val isSelected = currentSelection == candidate
                            Surface(
                                selected = isSelected,
                                onClick = { onPickMonth(candidate) },
                                shape = RunNoteTheme.androidShapes.medium,
                                color = if (isSelected) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                                contentColor = if (isSelected) scheme.onSecondaryContainer else scheme.onSurface,
                                tonalElevation = RunNoteTheme.androidElevation.level0,
                                shadowElevation = RunNoteTheme.androidElevation.level0,
                                border = if (isSelected) {
                                    BorderStroke(RunNoteTheme.borders.hairline, scheme.primary)
                                } else {
                                    null
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                    .semantics {
                                        role = Role.Button
                                        selected = isSelected
                                    }
                                    .testTag("month_picker_month_$month"),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = RunNoteTheme.androidSpacing.space2),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "${month}月",
                                        style = if (isSelected) {
                                            MaterialTheme.typography.titleSmall
                                        } else {
                                            MaterialTheme.typography.labelLarge
                                        },
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space1))
        }
    }
}

private fun displayedCategoriesFor(
    categories: List<String>,
    selectedCategory: String?,
): List<String> {
    val active = selectedCategory?.takeIf { it.isNotBlank() }
    return if (active != null && active !in categories) {
        categories + active
    } else {
        categories
    }
}

private fun buildMonthGroups(
    items: List<ActivityItem>,
    useCalendarTotals: Boolean,
    calendarMonthTotals: Map<String, MonthTotalSummary>,
): List<MonthGroup> {
    if (items.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String, MutableList<ActivityItem>>()
    for (item in items) {
        val key = CompanionFormatters.monthKey(item.activityDate)
        grouped.getOrPut(key) { mutableListOf() }.add(item)
    }
    return grouped.map { (key, monthItems) ->
        val calendarSummary = if (useCalendarTotals) calendarMonthTotals[key] else null
        val summaryText = if (calendarSummary != null) {
            "${calendarSummary.count} 次 · ${CompanionFormatters.formatDistanceKm(calendarSummary.distanceM)}"
        } else {
            val loadedDist = monthItems.sumOf { it.distanceM }
            "已加载 ${monthItems.size} 次 · ${CompanionFormatters.formatDistanceKm(loadedDist)}"
        }
        MonthGroup(
            key = key,
            title = CompanionFormatters.formatMonthHeader(key),
            items = monthItems,
            summaryText = summaryText,
        )
    }
}
