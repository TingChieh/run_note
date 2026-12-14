package com.tingchieh.runnote.ui.report

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteEmptyState
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteFilterChip
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingCsvKind
import com.tingchieh.runnote.wellbeing.WellbeingReportRangeMode

const val REPORT_PRIVACY_SUMMARY =
    "总结只汇总你自己的身心记录，仅你可见，不进入分享页、一起跑或 AI 助手；导出文件由你主动分享保存。"

private const val REPORT_CAVEAT =
    "本报告仅整理你实际记录的内容，不构成医学诊断，也不提供用药或剂量调整建议。没有记录不代表情况良好或不佳。"

data class WellbeingReportActions(
    val onSelectMode: (WellbeingReportRangeMode) -> Unit = {},
    val onCustomStartChange: (String) -> Unit = {},
    val onCustomEndChange: (String) -> Unit = {},
    val onApplyCustomRange: () -> Unit = {},
    val onRegenerate: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onExportCsv: (WellbeingCsvKind) -> Unit = {},
    val onRetryExport: () -> Unit = {},
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WellbeingReportScreen(
    state: WellbeingReportUiState,
    actions: WellbeingReportActions,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .testTag("wellbeing_report_screen"),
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

            Column(
                modifier = column.testTag("report_controls_card"),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
            ) {
                // Four periods do not fit one segmented row on a phone; chips wrap instead of stacking.
                FlowRow(
                    modifier = Modifier.fillMaxWidth().testTag("report_range_selector"),
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    WellbeingReportRangeMode.entries.forEach { mode ->
                        RunNoteFilterChip(
                            label = mode.label,
                            selected = mode == state.selectedMode,
                            onClick = { actions.onSelectMode(mode) },
                            modifier = Modifier.testTag("report_range_${mode.days?.toString() ?: "custom"}"),
                        )
                    }
                }

                val reduceMotion = RunNoteTheme.reduceMotion
                AnimatedVisibility(
                    visible = state.selectedMode == WellbeingReportRangeMode.CUSTOM,
                    enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
                    exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                    ) {
                        if (expanded) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                            ) {
                                CustomDateInput(
                                    value = state.customStartText,
                                    label = "开始日期",
                                    errorText = state.customStartError,
                                    enabled = !state.loading,
                                    onValueChange = actions.onCustomStartChange,
                                    imeAction = ImeAction.Next,
                                    modifier = Modifier.weight(1f).testTag("report_custom_start"),
                                )
                                CustomDateInput(
                                    value = state.customEndText,
                                    label = "结束日期",
                                    errorText = state.customEndError,
                                    enabled = !state.loading,
                                    onValueChange = actions.onCustomEndChange,
                                    imeAction = ImeAction.Done,
                                    onDone = actions.onApplyCustomRange,
                                    modifier = Modifier.weight(1f).testTag("report_custom_end"),
                                )
                            }
                        } else {
                            CustomDateInput(
                                value = state.customStartText,
                                label = "开始日期",
                                errorText = state.customStartError,
                                enabled = !state.loading,
                                onValueChange = actions.onCustomStartChange,
                                imeAction = ImeAction.Next,
                                modifier = Modifier.fillMaxWidth().testTag("report_custom_start"),
                            )
                            CustomDateInput(
                                value = state.customEndText,
                                label = "结束日期",
                                errorText = state.customEndError,
                                enabled = !state.loading,
                                onValueChange = actions.onCustomEndChange,
                                imeAction = ImeAction.Done,
                                onDone = actions.onApplyCustomRange,
                                modifier = Modifier.fillMaxWidth().testTag("report_custom_end"),
                            )
                        }

                        state.customRangeError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = RunNoteTheme.fixed.error,
                                modifier = Modifier
                                    .semantics { liveRegion = LiveRegionMode.Polite }
                                    .testTag("report_custom_range_error"),
                            )
                        }

                        RunNoteButton(
                            text = if (state.loading) "生成中…" else "查看",
                            onClick = actions.onApplyCustomRange,
                            emphasis = RunNoteButtonEmphasis.Filled,
                            enabled = !state.loading,
                            loading = state.loading,
                            fullWidth = true,
                            modifier = Modifier.testTag("report_custom_apply"),
                        )
                    }
                }

            }

            if (state.unavailableMessage != null) {
                RunNoteEmptyState(
                    title = "总结不可用",
                    description = state.unavailableMessage,
                    actionLabel = "重新检查",
                    onAction = actions.onRetry,
                    modifier = column.testTag("report_unavailable"),
                )
                return@Column
            }

            if (state.report == null && state.loading) {
                RunNoteSkeletonBlock(
                    lineCount = 6,
                    modifier = column.testTag("report_loading"),
                )
                return@Column
            }

            if (state.errorMessage != null) {
                val title = if (state.offline) "暂时无法连接服务器" else "生成总结失败"
                val detail = buildString {
                    if (state.failedRangeLabel != null && state.report != null) {
                        append("无法读取 ${state.failedRangeLabel}：${state.errorMessage}。")
                        append("当前仍显示 ${state.report.start} 至 ${state.report.end}。")
                    } else {
                        append(state.errorMessage)
                    }
                }
                if (state.report == null) {
                    RunNoteErrorState(
                        title = title,
                        description = detail,
                        actionLabel = "重试",
                        onAction = actions.onRetry,
                        modifier = column.testTag("report_error"),
                    )
                    return@Column
                } else {
                    RunNoteInlineBanner(
                        message = "$title：$detail",
                        tone = RunNoteBannerTone.Error,
                        actionLabel = "重试",
                        onAction = actions.onRetry,
                        modifier = column.testTag("report_error"),
                    )
                }
            }

            val report = state.report ?: return@Column

            if (state.loading) {
                Row(
                    modifier = column
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag("report_refreshing"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
                        strokeWidth = RunNoteTheme.borders.rule,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "正在生成 ${state.requestedStart} 至 ${state.requestedEnd} 的总结…（当前显示 ${report.start} 至 ${report.end}）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(
                modifier = column.testTag("report_summary"),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    Text(
                        text = "${report.start} 至 ${report.end}（共 ${report.coverage.daysInRange} 天，${report.timezone}）· 生成于 ${report.generatedOn}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    RegenerateButton(state.loading, actions.onRegenerate)
                }
                val comparisonText = if (state.previousReport != null) {
                    "涨跌箭头与紧邻的前 ${report.coverage.daysInRange} 天（${state.previousReport.start} 至 ${state.previousReport.end}）相比。"
                } else {
                    "暂无前一段对比数据，以下仅展示当前范围数值。"
                }
                Text(
                    text = "${report.coverage.daysWithEntry} 天填写了状态，${report.coverage.daysWithoutEntry} 天未填写。$comparisonText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ReportOverviewSection(
                report = report,
                previous = state.previousReport,
                expanded = expanded,
                modifier = column,
            )

            ReportMeasuresSection(
                report = report,
                previous = state.previousReport,
                expanded = expanded,
                modifier = column,
            )

            ReportDailyDataTableCard(
                series = report.series,
                modifier = column,
            )

            ReportMedicationsCard(
                report = report,
                previous = state.previousReport,
                modifier = column,
            )

            if (expanded) {
                Row(
                    modifier = column,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
                ) {
                    ReportSymptomsCard(
                        report = report,
                        modifier = Modifier.weight(1.2f),
                    )
                    ReportNotesCard(
                        notes = report.notes,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                ReportSymptomsCard(report = report, modifier = column)
                ReportNotesCard(notes = report.notes, modifier = column)
            }

            ReportExportCard(
                report = report,
                exportingKind = state.exportingKind,
                exportStatusMessage = state.exportStatusMessage,
                exportError = state.exportError,
                failedExportKind = state.failedExportKind,
                expanded = expanded,
                onExport = actions.onExportCsv,
                onRetryExport = actions.onRetryExport,
                modifier = column,
            )
            ReportFooter(column)
        }
    }
}

@Composable
private fun RegenerateButton(loading: Boolean, onRegenerate: () -> Unit) {
    RunNoteButton(
        text = if (loading) "生成中…" else "重新生成",
        onClick = onRegenerate,
        emphasis = RunNoteButtonEmphasis.Text,
        enabled = !loading,
        modifier = Modifier.testTag("report_regenerate"),
    )
}

/** What the report is and is not, and who can see it; after the content it describes. */
@Composable
private fun ReportFooter(modifier: Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
        Text(
            text = REPORT_CAVEAT,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("report_caveat_disclaimer"),
        )
        Text(
            text = REPORT_PRIVACY_SUMMARY,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("report_privacy"),
        )
    }
}

@Composable
private fun CustomDateInput(
    value: String,
    label: String,
    errorText: String?,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    imeAction: ImeAction,
    modifier: Modifier = Modifier,
    onDone: (() -> Unit)? = null,
) {
    RunNoteTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        placeholder = "YYYY-MM-DD",
        supportingText = "格式 YYYY-MM-DD，不超过今天且最多 366 天",
        errorText = errorText,
        enabled = enabled,
        keyboardType = KeyboardType.Ascii,
        imeAction = imeAction,
        autoCorrectEnabled = false,
        onDone = onDone,
        modifier = modifier,
    )
}
