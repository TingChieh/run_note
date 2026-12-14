package com.tingchieh.runnote.ui.trends

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteEmptyState
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteGlassSegmentBar
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.RunNoteSegmentOption
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingTrendRange
import java.time.LocalDate

const val TRENDS_PRIVACY_SUMMARY = "只读取你自己的身心日记，仅你可见，不进入分享、展示页、一起跑或 AI 助手。"

// Each chart states its own direction; this only says how gaps are drawn.
private const val TRENDS_HINT = "没有记录的日子留空，不当作 0 分，也不插值补齐。"

data class WellbeingTrendsActions(
    val onSelectRange: (WellbeingTrendRange) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onSelectSideEffectDay: (LocalDate) -> Unit = {},
    val onRetrySideEffectDay: () -> Unit = {},
    val onOpenReport: (() -> Unit)? = null,
)

@Composable
fun WellbeingTrendsScreen(
    state: WellbeingTrendsUiState,
    actions: WellbeingTrendsActions,
    modifier: Modifier = Modifier,
) {
    val rangeOptions = WellbeingTrendRange.entries.map { range ->
        RunNoteSegmentOption(
            value = range,
            label = range.label,
            testTag = "trends_range_${range.days}",
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .testTag("wellbeing_trends_screen"),
    ) {
        val expanded = maxWidth >= RunNoteTheme.dimens.windowWidthExpandedMin
        val margin = if (maxWidth >= RunNoteTheme.dimens.windowWidthMediumMin) {
            RunNoteTheme.dimens.pageMarginMedium
        } else {
            RunNoteTheme.dimens.pageMarginCompact
        }
        val maxContent = if (expanded) {
            RunNoteTheme.layout.contentMaxWidth
        } else {
            RunNoteTheme.dimens.contentMaxWidthSingle
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = margin, vertical = RunNoteTheme.androidSpacing.space4),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
        ) {
            val column = Modifier.widthIn(max = maxContent).fillMaxWidth()

            // Early returns leave this body only, so the footer below always shows.
            Column(
                modifier = column,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
            ) {
                RunNoteGlassSegmentBar(
                    options = rangeOptions,
                    selectedValue = state.selectedRange,
                    onSelect = actions.onSelectRange,
                    modifier = column.testTag("trends_range_selector"),
                )

                state.trends?.let { trends ->
                    Column(modifier = column, verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1)) {
                        Text(
                            text = WellbeingChartSpec.formatTrendsSummary(trends),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("trends_summary"),
                        )
                        Text(
                            text = TRENDS_HINT,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("trends_hint"),
                        )
                    }
                }

                if (state.unavailableMessage != null) {
                    RunNoteEmptyState(
                        title = "趋势不可用",
                        description = state.unavailableMessage,
                        actionLabel = "重新检查",
                        onAction = actions.onRetry,
                        modifier = column.testTag("trends_unavailable"),
                    )
                    return@Column
                }

                if (state.trends == null && state.loading) {
                    RunNoteSkeletonBlock(
                        lineCount = 6,
                        modifier = column.testTag("trends_loading"),
                    )
                    return@Column
                }

                if (state.errorMessage != null) {
                    val title = if (state.offline) "暂时无法连接服务器" else "读取趋势失败"
                    if (state.trends == null) {
                        RunNoteErrorState(
                            title = title,
                            description = state.errorMessage,
                            actionLabel = "重试",
                            onAction = actions.onRetry,
                            modifier = column.testTag("trends_error"),
                        )
                        return@Column
                    } else {
                        RunNoteInlineBanner(
                            message = "$title：${state.errorMessage}",
                            tone = RunNoteBannerTone.Error,
                            actionLabel = "重试",
                            onAction = actions.onRetry,
                            modifier = column.testTag("trends_error"),
                        )
                    }
                }

                val trends = state.trends ?: return@Column

                val reduceMotion = RunNoteTheme.reduceMotion
                AnimatedVisibility(
                    visible = state.loading,
                    enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
                    exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
                ) {
                    Row(
                        modifier = column
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag("trends_refreshing"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
                            strokeWidth = RunNoteTheme.borders.rule,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "正在读取${state.selectedRange.label}趋势…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                val series = trends.series
                if (expanded) {
                    Column(
                        modifier = column,
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
                        ) {
                            WellbeingTrendChartCard(
                                kind = WellbeingTrendChartKind.MOOD,
                                series = series,
                                modifier = Modifier.weight(1f),
                            )
                            WellbeingTrendChartCard(
                                kind = WellbeingTrendChartKind.ANXIETY,
                                series = series,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
                        ) {
                            WellbeingTrendChartCard(
                                kind = WellbeingTrendChartKind.ENERGY_FOCUS,
                                series = series,
                                modifier = Modifier.weight(1f),
                            )
                            WellbeingTrendChartCard(
                                kind = WellbeingTrendChartKind.FUNCTIONING,
                                series = series,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
                        ) {
                            WellbeingTrendChartCard(
                                kind = WellbeingTrendChartKind.SLEEP,
                                series = series,
                                modifier = Modifier.weight(1f),
                            )
                            WellbeingSideEffectsCard(
                                series = series,
                                selectedDay = state.sideEffectDay,
                                loading = state.sideEffectLoading,
                                names = state.sideEffectNames,
                                errorMessage = state.sideEffectError,
                                onSelectDay = actions.onSelectSideEffectDay,
                                onRetry = actions.onRetrySideEffectDay,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = column,
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
                    ) {
                        WellbeingTrendChartCard(WellbeingTrendChartKind.MOOD, series)
                        WellbeingTrendChartCard(WellbeingTrendChartKind.ANXIETY, series)
                        WellbeingTrendChartCard(WellbeingTrendChartKind.ENERGY_FOCUS, series)
                        WellbeingTrendChartCard(WellbeingTrendChartKind.FUNCTIONING, series)
                        WellbeingTrendChartCard(WellbeingTrendChartKind.SLEEP, series)
                        WellbeingSideEffectsCard(
                            series = series,
                            selectedDay = state.sideEffectDay,
                            loading = state.sideEffectLoading,
                            names = state.sideEffectNames,
                            errorMessage = state.sideEffectError,
                            onSelectDay = actions.onSelectSideEffectDay,
                            onRetry = actions.onRetrySideEffectDay,
                        )
                    }
                }
            }
            TrendsFooter(actions.onOpenReport, column)
        }
    }
}

/** The report entry (where offered) and the privacy note, after the charts. */
@Composable
private fun TrendsFooter(onOpenReport: (() -> Unit)?, modifier: Modifier) {
    onOpenReport?.let { openReport ->
        RunNoteCard(contentPadding = PaddingValues(), modifier = modifier) {
            RunNoteListRow(
                headline = "总结",
                supportingText = "阶段总结 · 对比上一段 · 导出 CSV",
                onClick = openReport,
                trailingContent = {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rn_chevron_right),
                        contentDescription = null,
                        modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                    )
                },
                itemModifier = Modifier.testTag("trends_open_report"),
            )
        }
    }
    Text(
        text = TRENDS_PRIVACY_SUMMARY,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.testTag("trends_privacy"),
    )
}
