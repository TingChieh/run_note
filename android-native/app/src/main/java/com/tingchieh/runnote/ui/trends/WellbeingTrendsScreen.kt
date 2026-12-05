package com.tingchieh.runnote.ui.trends

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.ui.components.FeedbackTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteFeedbackState
import com.tingchieh.runnote.ui.components.RunNoteSegmentOption
import com.tingchieh.runnote.ui.components.RunNoteSegmentedSelector
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingTrendRange
import java.time.LocalDate

const val TRENDS_PRIVACY_SUMMARY =
    "趋势分析只读取你自己的身心日记，仅你可见，不进入分享、展示页、一起跑或 AI 助手。"

private const val TRENDS_HINT =
    "折线按日期连接实际记录；某天没有记录就是空白，不会被当成 0 分，也不会被插值补齐。注意每张图的方向：有的越高越严重，有的越高越好。"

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
    val colors = RunNoteTheme.colors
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
            .background(colors.surfaceBackground)
            .testTag("wellbeing_trends_screen"),
    ) {
        val expanded = maxWidth >= RunNoteTheme.dimens.windowWidthExpandedMin
        val margin = if (maxWidth >= RunNoteTheme.dimens.windowWidthMediumMin) {
            RunNoteTheme.layout.appPageMarginTablet
        } else {
            RunNoteTheme.layout.appPageMarginPhone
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
                .padding(horizontal = margin, vertical = RunNoteTheme.spacing.space4),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
        ) {
            val column = Modifier.widthIn(max = maxContent).fillMaxWidth()

            Text(
                text = TRENDS_PRIVACY_SUMMARY,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
                modifier = column.testTag("trends_privacy"),
            )

            RunNoteSegmentedSelector(
                options = rangeOptions,
                selectedValue = state.selectedRange,
                onSelect = actions.onSelectRange,
                modifier = column.testTag("trends_range_selector"),
            )

            actions.onOpenReport?.let { openReport ->
                RunNoteButton(
                    text = "查看总结与导出 CSV",
                    onClick = openReport,
                    emphasis = RunNoteButtonEmphasis.Tonal,
                    fullWidth = true,
                    modifier = column.testTag("trends_open_report"),
                )
            }

            Text(
                text = TRENDS_HINT,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
                modifier = column.testTag("trends_hint"),
            )

            state.trends?.let { trends ->
                Text(
                    text = WellbeingChartSpec.formatTrendsSummary(trends),
                    style = RunNoteTheme.typography.labelSemibold,
                    color = colors.textDefault,
                    modifier = column.testTag("trends_summary"),
                )
            }

            if (state.unavailableMessage != null) {
                RunNoteFeedbackState(
                    title = "趋势不可用",
                    detail = state.unavailableMessage,
                    tone = FeedbackTone.Info,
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
                RunNoteFeedbackState(
                    title = if (state.offline) "暂时无法连接服务器" else "读取趋势失败",
                    detail = state.errorMessage,
                    tone = FeedbackTone.Error,
                    actionLabel = "重试",
                    onAction = actions.onRetry,
                    modifier = column.testTag("trends_error"),
                )
                if (state.trends == null) return@Column
            }

            val trends = state.trends ?: return@Column

            if (state.loading) {
                Row(
                    modifier = column
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag("trends_refreshing"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
                        strokeWidth = RunNoteTheme.borders.rule,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "正在读取${state.selectedRange.label}趋势…",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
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
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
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
    }
}
