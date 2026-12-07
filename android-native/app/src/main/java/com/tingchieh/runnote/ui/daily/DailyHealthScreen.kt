package com.tingchieh.runnote.ui.daily

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.ui.components.FeedbackTone
import com.tingchieh.runnote.ui.components.LedgerMetricRow
import com.tingchieh.runnote.ui.components.PerforatedDivider
import com.tingchieh.runnote.ui.components.ReceiptSheetSurface
import com.tingchieh.runnote.ui.components.RunNoteDisclosure
import com.tingchieh.runnote.ui.components.RunNoteFeedbackState
import com.tingchieh.runnote.ui.components.RunNoteIconAction
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.health.HealthRowState
import com.tingchieh.runnote.ui.health.HealthStatusContent
import com.tingchieh.runnote.ui.health.HealthUiState
import com.tingchieh.runnote.ui.health.MetricRows
import com.tingchieh.runnote.ui.health.formatReading
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingRating
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

const val DAILY_PRIVACY_SUMMARY =
    "Health Connect 数据只读、只在本机显示；身心记录只保存到你自己的账号，仅你可见，" +
        "不会进入分享、展示页、一起跑或 AI 助手。"

/** Every user action of the daily screen, so the screen itself stays a pure function of state. */
data class DailyHealthActions(
    val onPreviousDay: () -> Unit = {},
    val onNextDay: () -> Unit = {},
    val onRequestHealthPermissions: () -> Unit = {},
    val onManageHealthPermissions: () -> Unit = {},
    val onInstallHealthProvider: () -> Unit = {},
    val onRetryHealth: () -> Unit = {},
    val onRating: (WellbeingRating, Int?) -> Unit = { _, _ -> },
    val onSleepHours: (String) -> Unit = {},
    val onSleepWakeups: (Int?) -> Unit = {},
    val onNote: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onRequestDelete: () -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onCancelDelete: () -> Unit = {},
    val onOverwrite: () -> Unit = {},
    val onUseServerVersion: () -> Unit = {},
    val onRetryWellbeing: () -> Unit = {},
    val onRequestEnableUpload: () -> Unit = {},
    val onConfirmEnableUpload: () -> Unit = {},
    val onDisableUpload: () -> Unit = {},
    val onUpload: () -> Unit = {},
    val onRequestDeleteCloudDay: () -> Unit = {},
    val onConfirmDeleteCloudDay: () -> Unit = {},
    val onRequestDeleteAllCloud: () -> Unit = {},
    val onConfirmDeleteAllCloud: () -> Unit = {},
    val onDismissCloudConfirm: () -> Unit = {},
    val onRetryCloud: () -> Unit = {},
    /** Opens the medications screen for the selected day; null where it is not offered. */
    val onOpenMedications: (() -> Unit)? = null,
    /** Opens the wellbeing trends screen; null where it is not offered. */
    val onOpenTrends: (() -> Unit)? = null,
    /** Opens the wellbeing report & CSV export screen; null where it is not offered. */
    val onOpenReport: (() -> Unit)? = null,
)

/**
 * One local day: the Health Connect summary (read-only, in memory), the owner's wellbeing check-in
 * and the optional cloud copy of the day's health summary. One column on phones; on expanded widths
 * Health Connect and the cloud copy sit beside the check-in.
 */
@Composable
fun DailyHealthScreen(
    state: DailyUiState,
    health: HealthUiState,
    actions: DailyHealthActions,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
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
    // Right after a day change Health Connect may still hold the previous day: never show (or offer
    // to upload) those values under the newly selected date.
    val health = health.forDay(state.date)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .testTag("daily_health_screen"),
    ) {
        val expanded = maxWidth >= RunNoteTheme.dimens.windowWidthExpandedMin
        val margin = if (maxWidth >= RunNoteTheme.dimens.windowWidthMediumMin) {
            RunNoteTheme.layout.appPageMarginTablet
        } else {
            RunNoteTheme.layout.appPageMarginPhone
        }
        val maxContent = if (expanded) RunNoteTheme.layout.contentMaxWidth else RunNoteTheme.dimens.contentMaxWidthSingle
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    start = margin,
                    top = RunNoteTheme.spacing.space4,
                    end = margin,
                    bottom = runNoteScrollBottomPadding(),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
        ) {
            val column = Modifier.widthIn(max = maxContent).fillMaxWidth()
            DayNavigator(state = state, onPrevious = actions.onPreviousDay, onNext = actions.onNextDay, modifier = column)
            Text(
                text = DAILY_PRIVACY_SUMMARY,
                style = RunNoteTheme.typography.caption,
                color = colors.textMuted,
                modifier = column.testTag("daily_privacy"),
            )
            val sleepHint = (health as? HealthUiState.Ready)?.rows?.get(HealthMetric.SLEEP)
                ?.let { (it as? HealthRowState.Value)?.reading as? HealthReading.Sleep }
            if (expanded) {
                Row(
                    modifier = column,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
                    ) {
                        HealthConnectCard(health, actions, zone)
                        CloudHealthCard(state, health, actions)
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
                    ) {
                        WellbeingCard(state, sleepHint, actions)
                        actions.onOpenMedications?.let { MedicationsEntryCard(it) }
                        actions.onOpenTrends?.let { TrendsEntryCard(it) }
                        actions.onOpenReport?.let { ReportEntryCard(it) }
                    }
                }
            } else {
                Column(modifier = column, verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4)) {
                    HealthConnectCard(health, actions, zone)
                    WellbeingCard(state, sleepHint, actions)
                    actions.onOpenMedications?.let { MedicationsEntryCard(it) }
                    actions.onOpenTrends?.let { TrendsEntryCard(it) }
                    actions.onOpenReport?.let { ReportEntryCard(it) }
                    CloudHealthCard(state, health, actions)
                }
            }
        }
    }
}

/** The way into the day's doses, the medicine list and stock (item 272 phase 2A). */
@Composable
private fun MedicationsEntryCard(onOpen: () -> Unit) {
    ReceiptSheetSurface(
        title = "用药",
        meta = "服药记录 · 药物 · 库存",
        modifier = Modifier.testTag("daily_medications_card"),
    ) {
        RunNoteSecondaryButton(
            text = "打开用药记录",
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth().testTag("daily_open_medications"),
        )
    }
}

/** The way into the 7 / 14 / 30-day wellbeing trends and side-effect summary (item 272 phase 3A). */
@Composable
private fun TrendsEntryCard(onOpen: () -> Unit) {
    ReceiptSheetSurface(
        title = "趋势",
        meta = "近 7 / 14 / 30 天 · 身心与睡眠 · 副作用",
        modifier = Modifier.testTag("daily_trends_card"),
    ) {
        RunNoteSecondaryButton(
            text = "查看趋势",
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth().testTag("daily_open_trends"),
        )
    }
}

/** The way into the wellbeing summary report & CSV export (item 272 phase 3B). */
@Composable
private fun ReportEntryCard(onOpen: () -> Unit) {
    ReceiptSheetSurface(
        title = "总结",
        meta = "阶段总结 · 对比上一段 · 导出 CSV",
        modifier = Modifier.testTag("daily_report_card"),
    ) {
        RunNoteSecondaryButton(
            text = "查看总结",
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth().testTag("daily_open_report"),
        )
    }
}

/** [this] for [date]: a summary of any other day reads as still loading. */
internal fun HealthUiState.forDay(date: LocalDate): HealthUiState =
    if (this is HealthUiState.Ready && this.date != date) {
        copy(date = date, rows = rows.mapValues { HealthRowState.Loading }, permissionsRevoked = false)
    } else {
        this
    }

private val DATE_LABEL = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)

fun dailyDateLabel(date: LocalDate, today: LocalDate): String {
    val base = DATE_LABEL.format(date)
    return when (date) {
        today -> "$base · 今天"
        today.minusDays(1) -> "$base · 昨天"
        else -> base
    }
}

@Composable
private fun DayNavigator(state: DailyUiState, onPrevious: () -> Unit, onNext: () -> Unit, modifier: Modifier) {
    val colors = RunNoteTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
    ) {
        RunNoteIconAction(
            iconRes = R.drawable.ic_rn_chevron_left,
            contentDescription = "前一天",
            onClick = onPrevious,
            enabled = state.canGoPrevious,
            modifier = Modifier.testTag("daily_previous_day"),
        )
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = dailyDateLabel(state.date, state.today),
                style = RunNoteTheme.typography.sectionTitle,
                color = colors.textDefault,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .testTag("daily_date")
                    .semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
            )
            Text(
                text = "可查看最近 ${state.earliest.until(state.today).days + 1} 天",
                style = RunNoteTheme.typography.caption,
                color = colors.textMuted,
            )
        }
        RunNoteIconAction(
            iconRes = R.drawable.ic_rn_chevron_right,
            contentDescription = "后一天",
            onClick = onNext,
            enabled = state.canGoNext,
            modifier = Modifier.testTag("daily_next_day"),
        )
    }
}

/** Key recovery numbers first; the full twelve-metric ledger stays one tap away. */
private val SUMMARY_METRICS = listOf(
    HealthMetric.SLEEP,
    HealthMetric.RESTING_HEART_RATE,
    HealthMetric.HEART_RATE_VARIABILITY,
    HealthMetric.STEPS,
)

@Composable
private fun HealthConnectCard(health: HealthUiState, actions: DailyHealthActions, zone: ZoneId) {
    ReceiptSheetSurface(
        title = "睡眠与恢复",
        meta = "HEALTH CONNECT · 本机只读",
        modifier = Modifier.testTag("daily_hc_card"),
    ) {
        HealthStatusContent(
            state = health,
            onRequestPermissions = actions.onRequestHealthPermissions,
            onManagePermissions = actions.onManageHealthPermissions,
            onInstallProvider = actions.onInstallHealthProvider,
            onRetry = actions.onRetryHealth,
        ) { ready -> HealthSummary(ready, actions, zone) }
    }
}

@Composable
private fun ColumnScope.HealthSummary(state: HealthUiState.Ready, actions: DailyHealthActions, zone: ZoneId) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    if (state.permissionsRevoked) {
        RunNoteStatusStrip(
            message = "部分健康数据授权已撤销，对应内容已清除。",
            tone = StatusStripTone.Warning,
            modifier = Modifier.testTag("health_revoked"),
        )
    }
    if (state.hasNoData) {
        RunNoteFeedbackState(
            title = "这一天没有可显示的健康数据",
            detail = "已授权的指标当天没有记录。请确认来源应用已同步到 Health Connect。",
            tone = FeedbackTone.Empty,
            modifier = Modifier.testTag("health_no_data"),
        )
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        SUMMARY_METRICS.forEach { metric ->
            SummaryRow(metric, state.rows[metric] ?: HealthRowState.NotAuthorized, zone)
        }
    }
    RunNoteDisclosure(
        title = if (showAll) "收起全部指标" else "查看全部 ${HealthMetric.entries.size} 项指标",
        expanded = showAll,
        onToggle = { showAll = !showAll },
        modifier = Modifier.testTag("daily_hc_show_all"),
    ) {
        PerforatedDivider()
        HealthMetric.entries.forEach { metric ->
            MetricRows(metric, state.rows[metric] ?: HealthRowState.NotAuthorized, zone)
        }
    }
    if (state.rows.values.any { it is HealthRowState.Failed }) {
        RunNoteSecondaryButton(text = "重试读取", onClick = actions.onRetryHealth, modifier = Modifier.testTag("health_retry"))
    }
    if (state.rows.values.any { it is HealthRowState.NotAuthorized }) {
        RunNoteSecondaryButton(
            text = "授权更多指标",
            onClick = actions.onRequestHealthPermissions,
            modifier = Modifier.testTag("health_request_more"),
        )
    }
    RunNoteSecondaryButton(
        text = "在 Health Connect 中管理授权",
        onClick = actions.onManageHealthPermissions,
        modifier = Modifier.testTag("health_manage_permission"),
    )
}

@Composable
private fun SummaryRow(metric: HealthMetric, row: HealthRowState, zone: ZoneId) {
    val tag = Modifier.testTag("daily_hc_${metric.id}")
    when (row) {
        is HealthRowState.Value -> {
            val text = formatReading(row.reading, zone)
            LedgerMetricRow(label = metric.label, value = text.value, modifier = tag)
            if (metric == HealthMetric.SLEEP) {
                text.details.forEach { (label, value) ->
                    LedgerMetricRow(label = "· $label", value = value, modifier = Modifier.padding(start = RunNoteTheme.spacing.space3))
                }
            }
        }
        HealthRowState.Loading -> LedgerMetricRow(label = metric.label, value = "读取中", modifier = tag)
        HealthRowState.NoData -> LedgerMetricRow(label = metric.label, value = CompanionFormatters.MISSING_VALUE, modifier = tag)
        HealthRowState.NotAuthorized -> LedgerMetricRow(label = metric.label, value = "未授权", modifier = tag)
        HealthRowState.Failed -> LedgerMetricRow(label = metric.label, value = "读取失败", modifier = tag)
    }
}

/** A two-button confirmation in the app's dialog style (see the server switch dialog). */
@Composable
internal fun DailyConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    danger: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    tag: String,
) {
    val colors = RunNoteTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = RunNoteTheme.typography.cardTitle) },
        text = { Text(text, style = RunNoteTheme.typography.body, modifier = Modifier.testTag("${tag}_text")) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("${tag}_confirm")) {
                Text(
                    confirmLabel,
                    style = RunNoteTheme.typography.labelSemibold,
                    color = if (danger) colors.statusError else colors.brandPrimary,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("${tag}_cancel")) {
                Text("取消", style = RunNoteTheme.typography.labelSemibold, color = colors.textDefault)
            }
        },
        containerColor = colors.surfacePaper,
        modifier = Modifier.testTag(tag),
    )
}
