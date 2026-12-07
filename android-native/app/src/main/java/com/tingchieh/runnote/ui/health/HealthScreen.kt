package com.tingchieh.runnote.ui.health

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.ui.components.FeedbackTone
import com.tingchieh.runnote.ui.components.LedgerMetricRow
import com.tingchieh.runnote.ui.components.PerforatedDivider
import com.tingchieh.runnote.ui.components.ReceiptSheetSurface
import com.tingchieh.runnote.ui.components.RunNoteFeedbackState
import com.tingchieh.runnote.ui.components.RunNotePrimaryButton
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import java.time.ZoneId

const val HEALTH_PRIVACY_SUMMARY =
    "只读：数据仅在本机读取并显示，不写回 Health Connect、不写入运动记录、不离线保存，也不发给任何第三方。" +
        "只有你在“云端健康汇总”中主动开启并点上传时，才会把当天的汇总数值上传到你自己的 RunNote 服务器。"

@Composable
fun HealthScreen(
    state: HealthUiState,
    onBack: () -> Unit,
    onRequestPermissions: () -> Unit,
    onManagePermissions: () -> Unit,
    onInstallProvider: () -> Unit,
    onRetry: () -> Unit,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
    showBackButton: Boolean = true,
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
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .verticalScroll(scrollState)
            .padding(
                start = RunNoteTheme.layout.appPageMarginPhone,
                top = RunNoteTheme.spacing.space4,
                end = RunNoteTheme.layout.appPageMarginPhone,
                bottom = runNoteScrollBottomPadding(),
            )
            .testTag("health_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
    ) {
        val column = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
        if (showBackButton) {
            RunNoteSecondaryButton(
                text = "返回",
                onClick = onBack,
                modifier = column.testTag("health_back"),
            )
        }
        ReceiptSheetSurface(
            title = "健康与恢复",
            meta = "HEALTH CONNECT · 本机只读",
            modifier = column,
        ) {
            Text(
                text = HEALTH_PRIVACY_SUMMARY,
                style = RunNoteTheme.typography.caption,
                color = colors.textMuted,
                modifier = Modifier.testTag("health_privacy"),
            )
            HealthStatusContent(
                state = state,
                onRequestPermissions = onRequestPermissions,
                onManagePermissions = onManagePermissions,
                onInstallProvider = onInstallProvider,
                onRetry = onRetry,
            ) { ready ->
                ReadyContent(
                    state = ready,
                    zone = zone,
                    onRequestPermissions = onRequestPermissions,
                    onManagePermissions = onManagePermissions,
                    onRetry = onRetry,
                    onPreviousDay = onPreviousDay,
                    onNextDay = onNextDay,
                )
            }
        }
    }
}

/**
 * Everything but the loaded day: checking, unsupported, provider missing, read error and the
 * permission explainer. [ready] draws the day once Health Connect answered.
 */
@Composable
internal fun ColumnScope.HealthStatusContent(
    state: HealthUiState,
    onRequestPermissions: () -> Unit,
    onManagePermissions: () -> Unit,
    onInstallProvider: () -> Unit,
    onRetry: () -> Unit,
    ready: @Composable ColumnScope.(HealthUiState.Ready) -> Unit,
) {
    when (state) {
        HealthUiState.Checking -> RunNoteSkeletonBlock(
            lineCount = 4,
            modifier = Modifier.testTag("health_loading"),
        )
        HealthUiState.Unsupported -> RunNoteFeedbackState(
            title = "此设备不支持 Health Connect",
            detail = "其余 RunNote 功能不受影响。",
            tone = FeedbackTone.Info,
            modifier = Modifier.testTag("health_unsupported"),
        )
        HealthUiState.ProviderRequired -> RunNoteFeedbackState(
            title = "需要安装或更新 Health Connect",
            detail = "此系统版本通过独立应用提供 Health Connect。完成后返回本页即可。",
            tone = FeedbackTone.Info,
            actionLabel = "安装或更新",
            onAction = onInstallProvider,
            modifier = Modifier.testTag("health_provider_required"),
        )
        is HealthUiState.Error -> RunNoteFeedbackState(
            title = "健康数据读取失败",
            detail = state.message,
            tone = FeedbackTone.Error,
            actionLabel = "重试",
            onAction = onRetry,
            modifier = Modifier.testTag("health_error"),
        )
        is HealthUiState.NeedsPermission -> PermissionExplainer(
            prompt = state.prompt,
            onRequestPermissions = onRequestPermissions,
            onManagePermissions = onManagePermissions,
        )
        is HealthUiState.Ready -> ready(state)
    }
}

@Composable
private fun PermissionExplainer(
    prompt: PermissionPrompt,
    onRequestPermissions: () -> Unit,
    onManagePermissions: () -> Unit,
) {
    val colors = RunNoteTheme.colors
    when (prompt) {
        PermissionPrompt.FIRST_USE -> Unit
        PermissionPrompt.DENIED -> RunNoteStatusStrip(
            message = "尚未授权任何健康数据。若系统不再弹出授权框，请在 Health Connect 设置中开启。",
            tone = StatusStripTone.Warning,
            modifier = Modifier.testTag("health_denied"),
        )
        PermissionPrompt.REVOKED -> RunNoteStatusStrip(
            message = "健康数据授权已撤销，之前显示的内容已清除。",
            tone = StatusStripTone.Warning,
            modifier = Modifier.testTag("health_revoked"),
        )
    }
    Text(
        text = "授权后可按日查看：" + HealthMetric.entries.joinToString("、") { it.label } +
            "。可以只授权其中一部分，并随时撤销。不读取运动路线，不在后台读取。",
        style = RunNoteTheme.typography.label,
        color = colors.textDefault,
        modifier = Modifier.testTag("health_permission_explainer"),
    )
    RunNotePrimaryButton(
        text = "继续授权",
        onClick = onRequestPermissions,
        modifier = Modifier.testTag("health_request_permission"),
    )
    if (prompt != PermissionPrompt.FIRST_USE) {
        RunNoteSecondaryButton(
            text = "打开 Health Connect 设置",
            onClick = onManagePermissions,
            modifier = Modifier.testTag("health_manage_permission"),
        )
    }
}

@Composable
private fun ReadyContent(
    state: HealthUiState.Ready,
    zone: ZoneId,
    onRequestPermissions: () -> Unit,
    onManagePermissions: () -> Unit,
    onRetry: () -> Unit,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
) {
    val colors = RunNoteTheme.colors
    if (state.permissionsRevoked) {
        RunNoteStatusStrip(
            message = "部分健康数据授权已撤销，对应内容已清除。",
            tone = StatusStripTone.Warning,
            modifier = Modifier.testTag("health_revoked"),
        )
    }
    Text(
        text = state.date.toString(),
        style = RunNoteTheme.typography.sectionTitle,
        color = colors.textDefault,
        modifier = Modifier.testTag("health_date"),
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3),
    ) {
        RunNoteSecondaryButton(
            text = "前一天",
            onClick = onPreviousDay,
            enabled = state.canGoPrevious,
            modifier = Modifier.weight(1f).testTag("health_previous_day"),
        )
        RunNoteSecondaryButton(
            text = "后一天",
            onClick = onNextDay,
            enabled = state.canGoNext,
            modifier = Modifier.weight(1f).testTag("health_next_day"),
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
    PerforatedDivider()
    Column(modifier = Modifier.fillMaxWidth()) {
        HealthMetric.entries.forEach { metric ->
            MetricRows(metric, state.rows[metric] ?: HealthRowState.NotAuthorized, zone)
        }
    }
    if (state.rows.values.any { it is HealthRowState.Failed }) {
        RunNoteSecondaryButton(
            text = "重试读取",
            onClick = onRetry,
            modifier = Modifier.testTag("health_retry"),
        )
    }
    if (state.rows.values.any { it is HealthRowState.NotAuthorized }) {
        RunNoteSecondaryButton(
            text = "授权更多指标",
            onClick = onRequestPermissions,
            modifier = Modifier.testTag("health_request_more"),
        )
    }
    RunNoteSecondaryButton(
        text = "在 Health Connect 中管理授权",
        onClick = onManagePermissions,
        modifier = Modifier.testTag("health_manage_permission"),
    )
}

@Composable
internal fun MetricRows(metric: HealthMetric, row: HealthRowState, zone: ZoneId) {
    val tag = Modifier.testTag("health_metric_${metric.id}")
    when (row) {
        is HealthRowState.Value -> {
            val text = formatReading(row.reading, zone)
            LedgerMetricRow(label = metric.label, value = text.value, modifier = tag)
            text.details.forEach { (label, value) ->
                LedgerMetricRow(
                    label = "· $label",
                    value = value,
                    modifier = Modifier.padding(start = RunNoteTheme.spacing.space3),
                )
            }
        }
        HealthRowState.Loading -> LedgerMetricRow(label = metric.label, value = "读取中", modifier = tag)
        HealthRowState.NoData -> LedgerMetricRow(
            label = metric.label,
            value = CompanionFormatters.MISSING_VALUE,
            modifier = tag,
        )
        HealthRowState.NotAuthorized -> LedgerMetricRow(label = metric.label, value = "未授权", modifier = tag)
        HealthRowState.Failed -> LedgerMetricRow(label = metric.label, value = "读取失败", modifier = tag)
    }
}
