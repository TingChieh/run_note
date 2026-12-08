package com.tingchieh.runnote.ui.health

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.health.SleepStageMinutes
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteDisclosure
import com.tingchieh.runnote.ui.components.RunNoteEmptyState
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteIconAction
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import java.time.ZoneId

const val HEALTH_PRIVACY_LINE = "Health Connect 只读 · 仅本机"

/** The one action offered by a health state or notice. */
enum class HealthStateAction(val label: String) {
    REQUEST("继续授权"),
    REQUEST_MORE("授权更多指标"),
    SETTINGS("打开 Health Connect 设置"),
    INSTALL("安装或更新"),
    RECHECK("重新检查"),
    RETRY("重试"),
}

/** States that replace the day's metrics; null where there is nothing to act on. */
fun HealthUiState.stateAction(): HealthStateAction? = when (this) {
    HealthUiState.Checking, is HealthUiState.Ready -> null
    HealthUiState.Unsupported -> HealthStateAction.RECHECK
    HealthUiState.ProviderRequired -> HealthStateAction.INSTALL
    // After a refusal or a revocation the system may no longer show its sheet; settings always works.
    is HealthUiState.NeedsPermission ->
        if (prompt == PermissionPrompt.FIRST_USE) HealthStateAction.REQUEST else HealthStateAction.SETTINGS
    is HealthUiState.Error -> HealthStateAction.RETRY
}

/** Problems shown above a loaded day, each with its own single action. */
enum class HealthNotice(val action: HealthStateAction, val tag: String, val actionTag: String) {
    REVOKED(HealthStateAction.SETTINGS, "health_revoked", "health_manage_permission"),
    NOT_AUTHORIZED(HealthStateAction.REQUEST_MORE, "health_partial", "health_request_more"),
    READ_FAILED(HealthStateAction.RETRY, "health_read_failed", "health_retry"),
    NO_DATA(HealthStateAction.RECHECK, "health_no_data", "health_recheck"),
}

fun HealthUiState.Ready.notices(): List<HealthNotice> = buildList {
    val missing = rows.values.any { it is HealthRowState.NotAuthorized }
    if (permissionsRevoked) add(HealthNotice.REVOKED) else if (missing) add(HealthNotice.NOT_AUTHORIZED)
    if (rows.values.any { it is HealthRowState.Failed }) add(HealthNotice.READ_FAILED)
    if (hasNoData) add(HealthNotice.NO_DATA)
}

/** How the health sections hand control back; one callback per [HealthStateAction] target. */
class HealthContentActions(
    val onRequestPermissions: () -> Unit,
    val onManagePermissions: () -> Unit,
    val onInstallProvider: () -> Unit,
    val onRetry: () -> Unit,
) {
    fun run(action: HealthStateAction) = when (action) {
        HealthStateAction.REQUEST, HealthStateAction.REQUEST_MORE -> onRequestPermissions()
        HealthStateAction.SETTINGS -> onManagePermissions()
        HealthStateAction.INSTALL -> onInstallProvider()
        HealthStateAction.RECHECK, HealthStateAction.RETRY -> onRetry()
    }
}

val KEY_HEALTH_METRICS = listOf(
    HealthMetric.SLEEP,
    HealthMetric.RESTING_HEART_RATE,
    HealthMetric.HEART_RATE_VARIABILITY,
    HealthMetric.STEPS,
)

val HEALTH_METRIC_GROUPS: List<Pair<String, List<HealthMetric>>> = listOf(
    "睡眠与恢复" to listOf(
        HealthMetric.SLEEP,
        HealthMetric.RESTING_HEART_RATE,
        HealthMetric.HEART_RATE_VARIABILITY,
        HealthMetric.OXYGEN_SATURATION,
    ),
    "活动" to listOf(
        HealthMetric.STEPS,
        HealthMetric.DISTANCE,
        HealthMetric.ACTIVE_CALORIES,
        HealthMetric.HEART_RATE,
        HealthMetric.EXERCISE_SESSIONS,
    ),
    "身体" to listOf(HealthMetric.WEIGHT, HealthMetric.BODY_FAT, HealthMetric.VO2_MAX),
)

fun healthMetricUnit(metric: HealthMetric): String = when (metric) {
    HealthMetric.STEPS -> "步"
    HealthMetric.DISTANCE -> "km"
    HealthMetric.ACTIVE_CALORIES -> "kcal"
    HealthMetric.HEART_RATE, HealthMetric.RESTING_HEART_RATE -> "bpm"
    HealthMetric.SLEEP -> "小时/分"
    HealthMetric.EXERCISE_SESSIONS -> "条"
    HealthMetric.HEART_RATE_VARIABILITY -> "ms"
    HealthMetric.OXYGEN_SATURATION, HealthMetric.BODY_FAT -> "%"
    HealthMetric.VO2_MAX -> "ml/kg/min"
    HealthMetric.WEIGHT -> "kg"
}

fun healthMissingExplanation(row: HealthRowState): String? = when (row) {
    is HealthRowState.Value -> null
    HealthRowState.Loading -> "读取中"
    HealthRowState.NoData -> "当天无记录"
    HealthRowState.NotAuthorized -> "未授权"
    HealthRowState.Failed -> "读取失败"
}

/** Above this font scale two metric columns would squeeze values, so the grid becomes one column. */
private const val SINGLE_COLUMN_FONT_SCALE = 1.3f

/** Full-width tiles: their detail lines do not fit half a phone. */
private val WIDE_METRICS = setOf(HealthMetric.SLEEP, HealthMetric.EXERCISE_SESSIONS)

/** Previous / next day and a jump back to today; days outside the readable window are disabled. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HealthDateBar(
    label: String,
    caption: String,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    isToday: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    tagPrefix: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            RunNoteIconAction(
                iconRes = R.drawable.ic_rn_chevron_left,
                contentDescription = "前一天",
                onClick = onPrevious,
                enabled = canGoPrevious,
                modifier = Modifier.testTag("${tagPrefix}_previous_day"),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .testTag("${tagPrefix}_date")
                    .semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
            )
            RunNoteIconAction(
                iconRes = R.drawable.ic_rn_chevron_right,
                contentDescription = "后一天",
                onClick = onNext,
                enabled = canGoNext,
                modifier = Modifier.testTag("${tagPrefix}_next_day"),
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = caption, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            RunNoteButton(
                text = "今天",
                onClick = onToday,
                emphasis = RunNoteButtonEmphasis.Text,
                enabled = !isToday,
                modifier = Modifier.testTag("${tagPrefix}_today"),
            )
        }
    }
}

@Composable
fun HealthPrivacyLine(text: String, onInfo: () -> Unit, tag: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).testTag(tag),
        )
        RunNoteIconAction(
            iconRes = R.drawable.ic_rn_info,
            contentDescription = "隐私与权限说明",
            onClick = onInfo,
            modifier = Modifier.testTag("health_privacy_info"),
        )
    }
}

/** The long form of the privacy line: what is read, where it goes and how to change access. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthPrivacySheet(onDismiss: () -> Unit, wellbeingNote: String? = null) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = RunNoteTheme.androidSpacing.space6,
                    vertical = RunNoteTheme.androidSpacing.space4,
                )
                .testTag("health_privacy_sheet"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            RunNoteSectionHeader(title = "隐私与权限说明")
            SheetText(HEALTH_PRIVACY_SUMMARY)
            SheetText(HEALTH_PERMISSION_EXPLAINER)
            wellbeingNote?.let { SheetText(it) }
            RunNoteButton(
                text = "知道了",
                onClick = onDismiss,
                emphasis = RunNoteButtonEmphasis.Tonal,
                fullWidth = true,
                modifier = Modifier.testTag("health_privacy_close"),
            )
        }
    }
}

@Composable
private fun SheetText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
}

val HEALTH_PERMISSION_EXPLAINER: String
    get() = "授权后可按日查看：" + HealthMetric.entries.joinToString("、") { it.label } +
        "。可以只授权其中一部分，并随时撤销。不读取运动路线，不在后台读取。"

/**
 * The on-device Health Connect part of a day: whichever state applies, or the metrics — four key
 * ones first, all twelve behind a disclosure. [keyTagPrefix] names the collapsed tiles' test tags.
 */
@Composable
fun HealthContent(
    state: HealthUiState,
    actions: HealthContentActions,
    zone: ZoneId,
    keyTagPrefix: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
    ) {
        val action = state.stateAction()
        val onAction: () -> Unit = { action?.let(actions::run) }
        when (state) {
            HealthUiState.Checking -> RunNoteSkeletonBlock(lineCount = 4, modifier = Modifier.testTag("health_loading"))
            HealthUiState.Unsupported -> RunNoteEmptyState(
                title = "此设备不支持 Health Connect",
                description = "其余 RunNote 功能不受影响。",
                actionLabel = action?.label,
                onAction = onAction,
                modifier = Modifier.testTag("health_unsupported"),
            )
            HealthUiState.ProviderRequired -> RunNoteEmptyState(
                title = "需要安装或更新 Health Connect",
                description = "此系统版本通过独立应用提供 Health Connect。完成后返回本页即可。",
                actionLabel = action?.label,
                onAction = onAction,
                modifier = Modifier.testTag("health_provider_required"),
            )
            is HealthUiState.Error -> RunNoteErrorState(
                title = "健康数据读取失败",
                description = state.message,
                actionLabel = action?.label,
                onAction = onAction,
                modifier = Modifier.testTag("health_error"),
            )
            is HealthUiState.NeedsPermission -> PermissionExplainer(state.prompt, requireNotNull(action), onAction)
            is HealthUiState.Ready -> ReadyMetrics(state, actions, zone, keyTagPrefix)
        }
    }
}

@Composable
private fun PermissionExplainer(prompt: PermissionPrompt, action: HealthStateAction, onAction: () -> Unit) {
    when (prompt) {
        PermissionPrompt.FIRST_USE -> Unit
        PermissionPrompt.DENIED -> RunNoteInlineBanner(
            message = "尚未授权任何健康数据。请在 Health Connect 设置中开启。",
            tone = RunNoteBannerTone.Warning,
            modifier = Modifier.testTag("health_denied"),
        )
        PermissionPrompt.REVOKED -> RunNoteInlineBanner(
            message = "健康数据授权已撤销，之前显示的内容已清除。",
            tone = RunNoteBannerTone.Warning,
            modifier = Modifier.testTag("health_revoked"),
        )
    }
    Text(
        text = HEALTH_PERMISSION_EXPLAINER,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("health_permission_explainer"),
    )
    RunNoteButton(
        text = action.label,
        onClick = onAction,
        fullWidth = true,
        modifier = Modifier.testTag(
            if (action == HealthStateAction.REQUEST) "health_request_permission" else "health_manage_permission",
        ),
    )
}

@Composable
private fun ReadyMetrics(
    state: HealthUiState.Ready,
    actions: HealthContentActions,
    zone: ZoneId,
    keyTagPrefix: String,
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    // A revocation or an empty day explains the whole section, so it leads; partial problems follow
    // the key metrics to keep those on the first screen.
    val (leading, following) = state.notices().partition { it == HealthNotice.REVOKED || it == HealthNotice.NO_DATA }
    leading.forEach { notice -> Notice(notice, state, actions) }
    fun row(metric: HealthMetric) = state.rows[metric] ?: HealthRowState.NotAuthorized
    if (!showAll) {
        MetricGrid(KEY_HEALTH_METRICS, ::row, zone, keyTagPrefix)
    }
    following.forEach { notice -> Notice(notice, state, actions) }
    RunNoteDisclosure(
        title = if (showAll) "收起全部指标" else "查看全部 ${HealthMetric.entries.size} 项指标",
        expanded = showAll,
        onToggle = { showAll = !showAll },
        modifier = Modifier.testTag("${keyTagPrefix}_show_all"),
    ) {
        HEALTH_METRIC_GROUPS.forEach { (title, metrics) ->
            RunNoteSectionHeader(title = title, compact = true)
            MetricGrid(metrics, ::row, zone, "health_metric")
        }
    }
}

@Composable
private fun Notice(notice: HealthNotice, state: HealthUiState.Ready, actions: HealthContentActions) {
    fun count(match: HealthRowState) = state.rows.values.count { it == match }
    val (message, tone) = when (notice) {
        HealthNotice.REVOKED -> "部分健康数据授权已撤销，对应内容已清除。" to RunNoteBannerTone.Warning
        HealthNotice.NOT_AUTHORIZED -> "${count(HealthRowState.NotAuthorized)} 项指标未授权。" to RunNoteBannerTone.Info
        HealthNotice.READ_FAILED -> "${count(HealthRowState.Failed)} 项指标读取失败。" to RunNoteBannerTone.Error
        HealthNotice.NO_DATA -> "这一天没有可显示的健康数据。请确认来源应用已同步到 Health Connect。" to RunNoteBannerTone.Info
    }
    Column {
        RunNoteInlineBanner(message = message, tone = tone, modifier = Modifier.testTag(notice.tag))
        RunNoteButton(
            text = if (notice == HealthNotice.NO_DATA) "重新读取" else notice.action.label,
            onClick = { actions.run(notice.action) },
            emphasis = RunNoteButtonEmphasis.Text,
            modifier = Modifier.testTag(notice.actionTag),
        )
    }
}

@Composable
private fun MetricGrid(
    metrics: List<HealthMetric>,
    row: (HealthMetric) -> HealthRowState,
    zone: ZoneId,
    tagPrefix: String,
) {
    val columns = if (LocalDensity.current.fontScale >= SINGLE_COLUMN_FONT_SCALE) 1 else 2
    // Wide tiles take a line of their own; the rest pair up in their given order.
    val lines = mutableListOf<MutableList<HealthMetric>>()
    metrics.forEach { metric ->
        val last = lines.lastOrNull()
        if (metric !in WIDE_METRICS && last != null && last.size < columns && last.none { it in WIDE_METRICS }) {
            last += metric
        } else {
            lines += mutableListOf(metric)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
        lines.forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4)) {
                line.forEach { metric ->
                    MetricTile(metric, row(metric), zone, Modifier.weight(1f).testTag("${tagPrefix}_${metric.id}"))
                }
                if (line.size < columns && line.first() !in WIDE_METRICS) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MetricTile(metric: HealthMetric, row: HealthRowState, zone: ZoneId, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val reading = (row as? HealthRowState.Value)?.reading
    val text = reading?.let { formatReading(it, zone) }
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        Text(text = metric.label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        Text(
            text = text?.value ?: CompanionFormatters.MISSING_VALUE,
            style = RunNoteTheme.androidTypography.metricSmall,
            color = scheme.onSurface,
            // The explanation below says why; a spoken dash adds nothing.
            modifier = if (text == null) Modifier.clearAndSetSemantics {} else Modifier,
        )
        healthMissingExplanation(row)?.let {
            Text(
                text = "$it · 单位 ${healthMetricUnit(metric)}",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        if (reading is HealthReading.Sleep) {
            val stages = reading.summary.stages
            // Stage minutes are drawn as the bar below instead of as two more text lines.
            text?.details.orEmpty().take(SLEEP_TIME_LINES).forEach { (label, value) -> DetailLine(label, value) }
            if (stages != null) SleepStageBar(stages) else DetailLine("分期", "来源未提供")
        } else {
            text?.details.orEmpty().forEach { (label, value) -> DetailLine(label, value) }
        }
    }
}

/** [formatReading] lists bedtime–wake and time in bed before any stage line. */
private const val SLEEP_TIME_LINES = 2

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailLine(label: String, value: String) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SleepStageBar(stages: SleepStageMinutes) {
    val fixed = RunNoteTheme.fixed
    val segments: List<Triple<String, Long, Color>> = listOf(
        Triple("深睡", stages.deep, fixed.sleepDeep),
        Triple("浅睡", stages.light, fixed.sleepLight),
        Triple("REM", stages.rem, fixed.sleepRem),
        Triple("清醒", stages.awake, fixed.sleepAwake),
    ).filter { it.second > 0 }
    if (segments.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(RunNoteTheme.androidSpacing.space3)
            .clip(RunNoteTheme.androidShapes.full)
            .testTag("health_sleep_stage_bar"),
    ) {
        segments.forEach { (_, minutes, color) ->
            Box(Modifier.weight(minutes.toFloat()).fillMaxHeight().background(color))
        }
    }
    // The legend names and times every segment, so colour is never the only signal.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
        segments.forEach { (label, minutes, color) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Box(Modifier.size(RunNoteTheme.androidSpacing.space2).clip(RunNoteTheme.androidShapes.full).background(color))
                Text(
                    text = "$label ${stageDuration(minutes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun stageDuration(minutes: Long): String =
    if (minutes >= 60) "${minutes / 60} 小时 ${minutes % 60} 分" else "$minutes 分"
