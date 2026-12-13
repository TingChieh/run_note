package com.tingchieh.runnote.ui.daily

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.tingchieh.runnote.R
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteEmptyState
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteFilterChip
import com.tingchieh.runnote.ui.components.RunNoteIconAction
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSheetDefaults
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingField
import com.tingchieh.runnote.wellbeing.WellbeingForm
import com.tingchieh.runnote.wellbeing.WellbeingLimits
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingValidation
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

private const val NOT_ANSWERED = "未填写"

internal data class HealthSleepSuggestion(
    val sleepHoursText: String?,
    val sleepMinutes: Int?,
    val quality: Int?,
    val wakeups: Int?,
) {
    fun matches(form: WellbeingForm): Boolean {
        val hoursMatch = sleepMinutes == null || WellbeingValidation.sleepMinutes(form.sleepHours) == sleepMinutes
        val qualityMatch = quality == null || form.rating(WellbeingRating.SLEEP_QUALITY) == quality
        val wakeupsMatch = wakeups == null || form.sleepWakeups == wakeups
        return hoursMatch && qualityMatch && wakeupsMatch
    }

    fun summaryText(): String = buildList {
        sleepMinutes?.let { add(durationLabel(it)) }
        quality?.let { add("参考质量 $it/${WellbeingLimits.RATING_MAX}") }
        wakeups?.let { add("夜醒 $it 次") }
    }.joinToString(" · ")
}

internal fun healthSleepSuggestion(sleep: HealthReading.Sleep): HealthSleepSuggestion? {
    val summary = sleep.summary
    val asleepMin = summary.asleepMinutes
        .takeIf { it > 0L }
        ?.coerceAtMost(WellbeingLimits.SLEEP_HOURS_MAX.toLong() * 60L)
        ?.toInt()
    val hoursText = asleepMin?.let { WellbeingValidation.sleepHoursText(it) }
    val quality = summary.estimatedQuality?.coerceIn(WellbeingLimits.RATING_MIN, WellbeingLimits.RATING_MAX)
    val wakeups = summary.nightWakeups?.coerceIn(WellbeingLimits.WAKEUPS_MIN, WellbeingLimits.WAKEUPS_MAX)
    if (hoursText == null && quality == null && wakeups == null) return null
    return HealthSleepSuggestion(hoursText, asleepMin, quality, wakeups)
}

/** The editor sheet's two in-place steps; the sleep wheel never stacks a second sheet. */
enum class WellbeingSheetStep { FORM, SLEEP_DURATION }

/**
 * View-first check-in card: a status chip, any draft/offline/conflict banner, a compact matrix of
 * the answers given so far and one button that opens [WellbeingEditorSheet].
 */
@Composable
internal fun WellbeingSection(state: DailyUiState, sleepHint: HealthReading.Sleep?, actions: DailyHealthActions) {
    val section = state.wellbeing
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    val editing = section as? WellbeingSectionState.Editing
    RunNoteCard(modifier = Modifier.testTag("daily_wellbeing_card")) {
        WellbeingCardHeader(
            title = if (state.isToday) "今日身心" else "这一天的身心",
            status = editing?.let(::wellbeingStatusLabel),
        )
        when (section) {
            WellbeingSectionState.Loading ->
                RunNoteSkeletonBlock(lineCount = 3, modifier = Modifier.testTag("wellbeing_loading"))
            is WellbeingSectionState.Unavailable -> RunNoteEmptyState(
                title = "身心记录不可用",
                description = section.message,
                actionLabel = "重新检查",
                onAction = actions.onRetryWellbeing,
                modifier = Modifier.testTag("wellbeing_unavailable"),
            )
            is WellbeingSectionState.LoadFailed -> RunNoteErrorState(
                title = if (section.offline) "暂时无法连接服务器" else "读取这一天的记录失败",
                description = section.message,
                actionLabel = "重试",
                onAction = actions.onRetryWellbeing,
                modifier = Modifier.testTag("wellbeing_load_failed"),
            )
            is WellbeingSectionState.Editing -> WellbeingSummary(
                state = section,
                isToday = state.isToday,
                sleepHint = sleepHint,
                onOpenEditor = { editorOpen = true },
                onApplySleepAndOpen = { suggestion ->
                    actions.onApplyHealthSleep(suggestion.sleepHoursText, suggestion.quality, suggestion.wakeups)
                    editorOpen = true
                },
            )
        }
    }
    if (editorOpen && editing != null) {
        WellbeingEditorSheet(
            state = editing,
            isToday = state.isToday,
            dateLabel = dailyDateLabel(state.date, state.today),
            sleepHint = sleepHint,
            actions = actions,
            onClose = { editorOpen = false },
        )
    }
    if (editing?.confirmingDelete == true) {
        DailyConfirmDialog(
            title = "删除这一天的身心记录？",
            text = "将从你的账号中删除 ${dailyDateLabel(state.date, state.today)} 的评分、睡眠与备注。此操作无法撤销。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = actions.onConfirmDelete,
            onDismiss = actions.onCancelDelete,
            tag = "wellbeing_delete_dialog",
        )
    }
}

private enum class StatusTone { Quiet, Warning, Error }

private data class WellbeingStatusLabel(val text: String, val tone: StatusTone)

private fun wellbeingStatusLabel(state: WellbeingSectionState.Editing): WellbeingStatusLabel = when (val status = state.status) {
    WellbeingStatus.Synced, WellbeingStatus.JustSaved ->
        WellbeingStatusLabel(if (state.saved != null) "已保存" else "未记录", StatusTone.Quiet)
    WellbeingStatus.Unsaved ->
        WellbeingStatusLabel(if (state.offline) "离线草稿" else "有草稿", StatusTone.Warning)
    WellbeingStatus.Saving -> WellbeingStatusLabel("正在保存…", StatusTone.Quiet)
    WellbeingStatus.Deleting -> WellbeingStatusLabel("正在删除…", StatusTone.Quiet)
    WellbeingStatus.JustDeleted -> WellbeingStatusLabel("已删除", StatusTone.Quiet)
    is WellbeingStatus.Queued -> WellbeingStatusLabel("待同步", StatusTone.Warning)
    is WellbeingStatus.Conflict -> WellbeingStatusLabel("冲突待处理", StatusTone.Error)
    is WellbeingStatus.Error -> WellbeingStatusLabel("保存失败", StatusTone.Error)
}

@Composable
private fun WellbeingCardHeader(title: String, status: WellbeingStatusLabel?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (status != null) StatusChip(status, Modifier.testTag("wellbeing_status"))
    }
}

@Composable
private fun StatusChip(status: WellbeingStatusLabel, modifier: Modifier = Modifier) {
    val fixed = RunNoteTheme.fixed
    val (container, content) = when (status.tone) {
        StatusTone.Quiet -> RunNoteCardDefaults.wellColor() to MaterialTheme.colorScheme.onSurfaceVariant
        StatusTone.Warning -> fixed.warningContainer to fixed.onWarningContainer
        StatusTone.Error -> fixed.errorContainer to fixed.onErrorContainer
    }
    Surface(
        shape = RunNoteTheme.androidShapes.small,
        color = container,
        contentColor = content,
        modifier = modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            text = status.text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(
                horizontal = RunNoteTheme.androidSpacing.space2,
                vertical = RunNoteTheme.androidSpacing.space1,
            ),
        )
    }
}

/** Banners that must never hide behind the closed editor: offline, restored draft, retry, conflict. */
@Composable
private fun WellbeingAlerts(state: WellbeingSectionState.Editing, tagPrefix: String) {
    if (state.offline) {
        RunNoteInlineBanner(
            message = "离线：显示的是本机草稿，联网后再保存。",
            tone = RunNoteBannerTone.Warning,
            modifier = Modifier.testTag("${tagPrefix}_offline"),
        )
    } else if (state.restoredDraft && state.status == WellbeingStatus.Unsaved) {
        RunNoteInlineBanner(
            message = "已恢复上次未保存的内容，确认后点保存。",
            tone = RunNoteBannerTone.Warning,
            modifier = Modifier.testTag("${tagPrefix}_restored"),
        )
    }
    val (message, tone) = when (val status = state.status) {
        is WellbeingStatus.Queued -> status.message to RunNoteBannerTone.Warning
        is WellbeingStatus.Error -> status.message to RunNoteBannerTone.Error
        is WellbeingStatus.Conflict -> status.message to RunNoteBannerTone.Error
        else -> return
    }
    RunNoteInlineBanner(message = message, tone = tone, modifier = Modifier.testTag("${tagPrefix}_alert"))
}

private data class WellbeingSummaryItem(val key: String, val label: String, val value: String, val color: Color)

@Composable
private fun summaryItems(form: WellbeingForm): List<WellbeingSummaryItem> {
    val fixed = RunNoteTheme.fixed
    val max = WellbeingLimits.RATING_MAX
    return buildList {
        WellbeingValidation.sleepMinutes(form.sleepHours)?.let {
            add(WellbeingSummaryItem("sleep_hours", "睡眠", durationLabel(it), fixed.wellbeingSleep))
        }
        form.rating(WellbeingRating.SLEEP_QUALITY)?.let {
            add(WellbeingSummaryItem("sleep_quality", "睡眠质量", "$it/$max", fixed.wellbeingSleepQuality))
        }
        form.sleepWakeups?.let { add(WellbeingSummaryItem("sleep_wakeups", "夜醒", "$it 次", fixed.wellbeingWakeups)) }
        WellbeingRating.entries.filter { it != WellbeingRating.SLEEP_QUALITY }.forEach { rating ->
            form.rating(rating)?.let { add(WellbeingSummaryItem(rating.wire, rating.label, "$it/$max", ratingColor(rating))) }
        }
    }
}

@Composable
@ReadOnlyComposable
private fun ratingColor(rating: WellbeingRating): Color {
    val fixed = RunNoteTheme.fixed
    return when (rating) {
        WellbeingRating.MOOD -> fixed.wellbeingMood
        WellbeingRating.ANXIETY -> fixed.wellbeingAnxiety
        WellbeingRating.ENERGY -> fixed.wellbeingEnergy
        WellbeingRating.FOCUS -> fixed.wellbeingFocus
        WellbeingRating.FUNCTIONING -> fixed.wellbeingFunction
        WellbeingRating.SLEEP_QUALITY -> fixed.wellbeingSleepQuality
    }
}

@Composable
private fun WellbeingSummary(
    state: WellbeingSectionState.Editing,
    isToday: Boolean,
    sleepHint: HealthReading.Sleep?,
    onOpenEditor: () -> Unit,
    onApplySleepAndOpen: (HealthSleepSuggestion) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    WellbeingAlerts(state, tagPrefix = "wellbeing")
    val items = summaryItems(state.form)
    val note = state.form.note.trim()
    if (items.isEmpty() && note.isEmpty()) {
        Text(
            text = if (isToday) "今天还没有记录状态" else "这一天还没有记录状态",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.testTag("wellbeing_summary_empty"),
        )
        val suggestion = sleepHint?.let(::healthSleepSuggestion)?.takeIf { !it.matches(state.form) }
        if (suggestion != null) {
            Surface(
                shape = RunNoteTheme.androidShapes.small,
                color = RunNoteCardDefaults.wellColor(),
                contentColor = scheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wellbeing_summary_sleep_hint"),
            ) {
                Column(
                    modifier = Modifier.padding(RunNoteTheme.androidSpacing.space3),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    Text(
                        text = "已读取 Health Connect 睡眠：${suggestion.summaryText()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    RunNoteButton(
                        text = "一键填入睡眠",
                        onClick = { onApplySleepAndOpen(suggestion) },
                        emphasis = RunNoteButtonEmphasis.Tonal,
                        enabled = !state.busy,
                        modifier = Modifier.testTag("wellbeing_summary_sleep_apply"),
                    )
                }
            }
        }
    } else {
        SummaryMatrix(items)
        if (note.isNotEmpty()) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("wellbeing_summary_note"),
            )
        }
    }
    val (label, emphasis) = when {
        state.status is WellbeingStatus.Conflict -> "处理冲突" to RunNoteButtonEmphasis.Filled
        state.dirty -> "继续编辑草稿" to RunNoteButtonEmphasis.Filled
        state.saved != null -> (if (isToday) "编辑今日身心" else "编辑这一天") to RunNoteButtonEmphasis.Outlined
        else -> (if (isToday) "记录今日身心" else "记录这一天") to RunNoteButtonEmphasis.Filled
    }
    RunNoteButton(
        text = label,
        onClick = onOpenEditor,
        emphasis = emphasis,
        fullWidth = true,
        modifier = Modifier.testTag("wellbeing_open_editor"),
    )
}

/** Answered items only, two per row (one per row at large font scales); unanswered are omitted. */
@Composable
private fun SummaryMatrix(items: List<WellbeingSummaryItem>) {
    if (items.isEmpty()) return
    val columns = if (LocalDensity.current.fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE) 1 else 2
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wellbeing_summary"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        items.chunked(columns).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
            ) {
                rowItems.forEach { item -> SummaryCell(item, Modifier.weight(1f)) }
                repeat(columns - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SummaryCell(item: WellbeingSummaryItem, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .testTag("wellbeing_summary_${item.key}")
            .clearAndSetSemantics { contentDescription = "${item.label}：${item.value}" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        Box(
            modifier = Modifier
                .size(RunNoteTheme.androidSpacing.space2)
                .background(item.color, RunNoteTheme.androidShapes.full),
        )
        Text(
            text = item.label,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = item.value,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = scheme.onSurface,
            maxLines = 1,
        )
    }
}

/**
 * Full-height quick check-in sheet. One sheet, two steps: the form, and the sleep-duration wheel
 * shown in place (system back returns to the form instead of closing the sheet). Closing keeps
 * the local draft; a confirmed save closes it automatically.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WellbeingEditorSheet(
    state: WellbeingSectionState.Editing,
    isToday: Boolean,
    dateLabel: String,
    sleepHint: HealthReading.Sleep?,
    actions: DailyHealthActions,
    onClose: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(WellbeingSheetStep.FORM) }
    var awaitingSaveClose by remember { mutableStateOf(false) }
    val latestOnClose by rememberUpdatedState(onClose)
    val dismiss: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion { latestOnClose() }
    }

    LaunchedEffect(state.status, state.dirty) {
        if (!awaitingSaveClose) return@LaunchedEffect
        when (state.status) {
            WellbeingStatus.JustSaved, WellbeingStatus.Synced -> if (!state.dirty) {
                awaitingSaveClose = false
                dismiss()
            }
            is WellbeingStatus.Error, is WellbeingStatus.Conflict, is WellbeingStatus.Queued -> awaitingSaveClose = false
            else -> Unit
        }
    }

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
        shape = RunNoteSheetDefaults.shape,
        containerColor = RunNoteSheetDefaults.containerColor(),
        contentColor = RunNoteSheetDefaults.contentColor(),
    ) {
        // Registered inside the sheet so it lands on the sheet dialog's own back dispatcher, ahead
        // of the dialog's dismiss callback: back from the wheel returns to the form.
        BackHandler(enabled = step == WellbeingSheetStep.SLEEP_DURATION) { step = WellbeingSheetStep.FORM }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .testTag("wellbeing_editor_sheet"),
        ) {
            when (step) {
                WellbeingSheetStep.FORM -> {
                    EditorHeader(
                        title = if (isToday) "今日身心" else "这一天的身心",
                        dateLabel = dateLabel,
                        status = wellbeingStatusLabel(state),
                        onClose = dismiss,
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(
                                start = RunNoteTheme.androidSpacing.space5,
                                end = RunNoteTheme.androidSpacing.space5,
                                bottom = RunNoteTheme.androidSpacing.space6,
                            ),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                    ) {
                        WellbeingFormFields(
                            state = state,
                            isToday = isToday,
                            sleepHint = sleepHint,
                            actions = actions,
                            onPickSleep = { step = WellbeingSheetStep.SLEEP_DURATION },
                            onSave = {
                                awaitingSaveClose = true
                                actions.onSave()
                            },
                        )
                    }
                }
                WellbeingSheetStep.SLEEP_DURATION -> {
                    val minutes = WellbeingValidation.sleepMinutes(state.form.sleepHours)
                    SleepDurationPickerContent(
                        initialMinutes = minutes,
                        onBack = { step = WellbeingSheetStep.FORM },
                        onConfirm = { picked ->
                            step = WellbeingSheetStep.FORM
                            if (picked != minutes) actions.onSleepHours(WellbeingValidation.sleepHoursText(picked))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorHeader(title: String, dateLabel: String, status: WellbeingStatusLabel, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = RunNoteTheme.androidSpacing.space5,
                end = RunNoteTheme.androidSpacing.space2,
                bottom = RunNoteTheme.androidSpacing.space2,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        // At large font scales the chip drops under the date so the date never wraps mid-word.
        val stackChip = LocalDensity.current.fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = dateLabel,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            if (stackChip) StatusChip(status, Modifier.testTag("wellbeing_editor_status"))
        }
        if (!stackChip) StatusChip(status, Modifier.testTag("wellbeing_editor_status"))
        RunNoteIconAction(
            iconRes = R.drawable.ic_rn_close,
            contentDescription = "关闭",
            onClick = onClose,
            modifier = Modifier.testTag("wellbeing_editor_close"),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WellbeingFormFields(
    state: WellbeingSectionState.Editing,
    isToday: Boolean,
    sleepHint: HealthReading.Sleep?,
    actions: DailyHealthActions,
    onPickSleep: () -> Unit,
    onSave: () -> Unit,
) {
    val enabled = !state.busy
    state.notYet?.let { message ->
        RunNoteInlineBanner(
            message = message,
            tone = RunNoteBannerTone.Warning,
            modifier = Modifier.testTag("wellbeing_not_yet"),
        )
    }
    WellbeingAlerts(state, tagPrefix = "wellbeing_editor")

    // Health Connect one-tap sleep fill (never saves on its own).
    sleepHint?.let { hint ->
        healthSleepSuggestion(hint)?.let { suggestion ->
            HealthSleepFillStrip(
                suggestion = suggestion,
                form = state.form,
                enabled = enabled,
                onApply = {
                    actions.onApplyHealthSleep(
                        suggestion.sleepHoursText,
                        suggestion.quality,
                        suggestion.wakeups,
                    )
                },
            )
        }
    }

    // Group 1: Sleep (duration, night wakeups, quality).
    RunNoteSectionHeader(title = "睡眠", compact = true)
    SleepDurationRow(
        text = state.form.sleepHours,
        error = state.fieldErrors[WellbeingField.SLEEP_HOURS],
        enabled = enabled,
        onPick = onPickSleep,
        onChange = actions.onSleepHours,
    )
    RunNoteDivider()
    WakeupsRow(
        value = state.form.sleepWakeups,
        error = state.fieldErrors[WellbeingField.SLEEP_WAKEUPS],
        enabled = enabled,
        onChange = actions.onSleepWakeups,
    )
    RunNoteDivider()
    RatingStepperRow(
        rating = WellbeingRating.SLEEP_QUALITY,
        value = state.form.rating(WellbeingRating.SLEEP_QUALITY),
        enabled = enabled,
        onChange = { actions.onRating(WellbeingRating.SLEEP_QUALITY, it) },
    )

    // Group 2: Subjective daily mood & energy ratings.
    RunNoteSectionHeader(title = "身心状态", compact = true)
    state.fieldErrors[WellbeingField.RATINGS]?.let { FieldError(it) }
    val moodRatings = WellbeingRating.entries.filter { it != WellbeingRating.SLEEP_QUALITY }
    moodRatings.forEachIndexed { index, rating ->
        RatingStepperRow(
            rating = rating,
            value = state.form.rating(rating),
            enabled = enabled,
            onChange = { actions.onRating(rating, it) },
        )
        if (index < moodRatings.lastIndex) {
            RunNoteDivider()
        }
    }

    // Group 3: Note.
    RunNoteSectionHeader(title = "当日备注", compact = true)
    val noteLength = WellbeingValidation.noteLength(state.form.note.trim())
    RunNoteTextField(
        value = state.form.note,
        onValueChange = actions.onNote,
        label = "当日备注",
        placeholder = "写点什么……",
        supportingText = if (noteLength > 0 || state.fieldErrors[WellbeingField.NOTE] != null) {
            "$noteLength / ${WellbeingLimits.NOTE_MAX}"
        } else {
            null
        },
        errorText = state.fieldErrors[WellbeingField.NOTE],
        singleLine = false,
        maxLines = 6,
        enabled = enabled,
        modifier = Modifier.testTag("wellbeing_note"),
    )

    ActiveStatusBanner(state)
    val conflict = state.status as? WellbeingStatus.Conflict
    if (conflict != null) {
        RunNoteInlineBanner(
            message = "可以载入云端版本（放弃本机修改），或用当前内容覆盖云端版本。",
            tone = RunNoteBannerTone.Error,
            modifier = Modifier.testTag("wellbeing_conflict"),
        )
        RunNoteButton(
            text = "载入云端版本",
            onClick = actions.onUseServerVersion,
            emphasis = RunNoteButtonEmphasis.Outlined,
            enabled = enabled,
            fullWidth = true,
            modifier = Modifier.testTag("wellbeing_use_server"),
        )
        RunNoteButton(
            text = "用我的版本覆盖",
            onClick = actions.onOverwrite,
            emphasis = RunNoteButtonEmphasis.Outlined,
            enabled = enabled,
            danger = true,
            fullWidth = true,
            modifier = Modifier.testTag("wellbeing_overwrite"),
        )
    } else {
        val canSave = state.dirty || state.status is WellbeingStatus.Queued || state.status is WellbeingStatus.Error
        RunNoteButton(
            text = if (isToday) "保存今日状态" else "保存这一天",
            onClick = onSave,
            enabled = enabled && canSave && state.notYet == null,
            loading = state.status == WellbeingStatus.Saving,
            fullWidth = true,
            modifier = Modifier.testTag("wellbeing_save"),
        )
    }
    if (state.dirty || state.saved != null) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            if (state.dirty) {
                RunNoteButton(
                    text = "放弃修改",
                    onClick = actions.onDiscard,
                    emphasis = RunNoteButtonEmphasis.Text,
                    enabled = enabled,
                    modifier = Modifier.testTag("wellbeing_discard"),
                )
            }
            if (state.saved != null) {
                RunNoteButton(
                    text = "删除这一天",
                    onClick = actions.onRequestDelete,
                    emphasis = RunNoteButtonEmphasis.Text,
                    enabled = enabled,
                    danger = true,
                    modifier = Modifier.testTag("wellbeing_delete"),
                )
            }
        }
    }
}

@Composable
private fun HealthSleepFillStrip(
    suggestion: HealthSleepSuggestion,
    form: WellbeingForm,
    enabled: Boolean,
    onApply: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val applied = suggestion.matches(form)
    val hasAnySleepAnswer = form.sleepHours.isNotBlank() ||
        form.rating(WellbeingRating.SLEEP_QUALITY) != null ||
        form.sleepWakeups != null
    val summaryLine = buildString {
        append(suggestion.summaryText())
        if (suggestion.wakeups == null) append(" · 无分期，夜醒请手填")
    }
    val stacked = LocalDensity.current.fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE

    Surface(
        shape = RunNoteTheme.androidShapes.small,
        color = RunNoteCardDefaults.wellColor(),
        contentColor = scheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wellbeing_sleep_hint"),
    ) {
        val textBlock: @Composable (Modifier) -> Unit = { blockModifier ->
            Column(
                modifier = blockModifier,
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Text(
                    text = if (applied) "已按 Health Connect 填入" else "从 Health Connect 填入睡眠",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (applied) scheme.primary else scheme.onSurface,
                )
                Text(
                    text = summaryLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        val actionBlock: @Composable () -> Unit = {
            if (!applied) {
                RunNoteButton(
                    text = if (hasAnySleepAnswer) "更新" else "一键填入",
                    onClick = onApply,
                    emphasis = RunNoteButtonEmphasis.Tonal,
                    enabled = enabled,
                    modifier = Modifier.testTag("wellbeing_sleep_apply"),
                )
            }
        }
        if (stacked) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(RunNoteTheme.androidSpacing.space3),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                textBlock(Modifier.fillMaxWidth())
                actionBlock()
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(RunNoteTheme.androidSpacing.space3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                textBlock(Modifier.weight(1f))
                actionBlock()
            }
        }
    }
}

@Composable
private fun ActiveStatusBanner(state: WellbeingSectionState.Editing) {
    val (message, tone) = when (state.status) {
        WellbeingStatus.Unsaved -> "有未保存的修改（已暂存在本机）" to RunNoteBannerTone.Warning
        WellbeingStatus.JustSaved -> "已保存" to RunNoteBannerTone.Success
        WellbeingStatus.JustDeleted -> "已删除这一天的记录" to RunNoteBannerTone.Success
        else -> return
    }
    RunNoteInlineBanner(message = message, tone = tone, modifier = Modifier.testTag("wellbeing_editor_banner"))
}

@Composable
private fun FieldError(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = RunNoteTheme.fixed.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** A blank rating starts at the scale midpoint, so any score is at most five taps away. */
private const val RATING_START = (WellbeingLimits.RATING_MIN + WellbeingLimits.RATING_MAX) / 2

/** 0–10 rating as a `− 7 +` stepper with its scale anchors as a caption. */
@Composable
private fun RatingStepperRow(
    rating: WellbeingRating,
    value: Int?,
    enabled: Boolean,
    onChange: (Int?) -> Unit,
) {
    StepperRow(
        tag = "wellbeing_rating_${rating.wire}",
        label = rating.label,
        caption = "${WellbeingLimits.RATING_MIN} ${rating.low} · ${WellbeingLimits.RATING_MAX} ${rating.high}",
        dotColor = ratingColor(rating),
        valueText = value?.toString() ?: NOT_ANSWERED,
        hasValue = value != null,
        canDecrease = enabled && value != WellbeingLimits.RATING_MIN,
        canIncrease = enabled && value != WellbeingLimits.RATING_MAX,
        enabled = enabled,
        onDecrease = { onChange(value?.minus(1) ?: RATING_START) },
        onIncrease = { onChange(value?.plus(1) ?: RATING_START) },
        onClear = { onChange(null) },
        error = null,
    )
}

/** Night wake-ups: blank, then 0 ("none") or more. */
@Composable
private fun WakeupsRow(
    value: Int?,
    error: String?,
    enabled: Boolean,
    onChange: (Int?) -> Unit,
) {
    StepperRow(
        tag = "wellbeing_sleep_wakeups",
        label = "夜间醒来",
        caption = null,
        dotColor = null,
        valueText = value?.let { "$it 次" } ?: NOT_ANSWERED,
        hasValue = value != null,
        canDecrease = enabled && value != WellbeingLimits.WAKEUPS_MIN,
        canIncrease = enabled && value != WellbeingLimits.WAKEUPS_MAX,
        enabled = enabled,
        onDecrease = { onChange(value?.minus(1) ?: WellbeingLimits.WAKEUPS_MIN) },
        onIncrease = { onChange(value?.plus(1) ?: 1) },
        onClear = { onChange(null) },
        error = error,
    )
}

/**
 * One check-in row: optional dot, label and scale caption on the left, then a × clear (once
 * answered) and the `− value +` pill pinned to the right edge so pills line up across rows.
 * At large font scales the controls wrap under the label.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepperRow(
    tag: String,
    label: String,
    caption: String?,
    dotColor: Color?,
    valueText: String,
    hasValue: Boolean,
    canDecrease: Boolean,
    canIncrease: Boolean,
    enabled: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onClear: () -> Unit,
    error: String?,
) {
    val scheme = MaterialTheme.colorScheme
    val stacked = LocalDensity.current.fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE
    // Caption lines up with the label text, past the 8dp dot and its 8dp gap.
    val captionModifier = if (dotColor != null) Modifier.padding(start = RunNoteTheme.androidSpacing.space4) else Modifier

    val labelBlock: @Composable (Modifier) -> Unit = { blockModifier ->
        Column(modifier = blockModifier, verticalArrangement = Arrangement.spacedBy(RunNoteTheme.borders.rule)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                if (dotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(RunNoteTheme.androidSpacing.space2)
                            .background(dotColor, RunNoteTheme.androidShapes.full),
                    )
                }
                Text(text = label, style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
            }
            caption?.let { CaptionText(it, captionModifier) }
        }
    }
    val clearButton: @Composable () -> Unit = {
        if (hasValue) ClearAction(label = label, enabled = enabled, onClear = onClear, tag = "${tag}_clear")
    }
    val pill: @Composable () -> Unit = {
        Surface(
            shape = RunNoteTheme.androidShapes.full,
            color = RunNoteCardDefaults.wellColor(),
            contentColor = scheme.onSurface,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RunNoteIconAction(
                    iconRes = R.drawable.ic_rn_minus,
                    contentDescription = "减少$label",
                    onClick = onDecrease,
                    enabled = canDecrease,
                    tint = scheme.onSurface,
                    modifier = Modifier.testTag("${tag}_minus"),
                )
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = if (hasValue) scheme.primary else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .defaultMinSize(minWidth = RunNoteTheme.androidSpacing.space10)
                        .testTag("${tag}_value"),
                )
                RunNoteIconAction(
                    iconRes = R.drawable.ic_rn_plus,
                    contentDescription = "增加$label",
                    onClick = onIncrease,
                    enabled = canIncrease,
                    tint = scheme.onSurface,
                    modifier = Modifier.testTag("${tag}_plus"),
                )
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag(tag),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        if (stacked) {
            labelBlock(Modifier.fillMaxWidth())
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                pill()
                clearButton()
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                labelBlock(Modifier.weight(1f))
                clearButton()
                pill()
            }
        }
        error?.let { FieldError(it) }
    }
}

/** Compact × clear action shared by every check-in row (48dp touch, 40dp visible). */
@Composable
private fun ClearAction(label: String, enabled: Boolean, onClear: () -> Unit, tag: String) {
    RunNoteIconAction(
        iconRes = R.drawable.ic_rn_close,
        contentDescription = "清除$label",
        onClick = onClear,
        enabled = enabled,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag(tag),
    )
}

@Composable
private fun CaptionText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** Single tappable row for sleep duration; [onPick] switches the editor to its sleep step. */
@Composable
private fun SleepDurationRow(
    text: String,
    error: String?,
    enabled: Boolean,
    onPick: () -> Unit,
    onChange: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tag = "wellbeing_sleep_hours"
    val label = "睡眠时长"
    val minutes = WellbeingValidation.sleepMinutes(text)
    val shown = when {
        minutes != null -> durationLabel(minutes)
        text.isBlank() -> NOT_ANSWERED
        else -> "请重新选择"
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag(tag),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RunNoteTheme.androidShapes.small)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onPick)
                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                    .padding(vertical = RunNoteTheme.androidSpacing.space2)
                    .testTag("${tag}_pick")
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = shown,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = if (minutes != null) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.testTag("${tag}_value"),
                )
                Icon(
                    painter = painterResource(id = R.drawable.ic_rn_chevron_right),
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                )
            }
            if (text.isNotBlank()) ClearAction(label = label, enabled = enabled, onClear = { onChange("") }, tag = "${tag}_clear")
        }
        error?.let { FieldError(it) }
    }
}

private const val MINUTE_STEP = 5
private const val DEFAULT_SLEEP_HOURS = 7
private val SLEEP_PRESET_MINUTES = listOf(300, 360, 390, 420, 450, 480, 510, 540, 600)
private val HOUR_WHEEL_VALUES = (0..WellbeingLimits.SLEEP_HOURS_MAX.toInt()).toList()
private val MINUTE_WHEEL_VALUES = (0 until 60 step MINUTE_STEP).toList()

/**
 * Sleep-duration step of the editor sheet: back row, one-tap common presets, side-by-side snap
 * wheels for hours (0–24) and minutes (5-min steps), and symmetrical fine-adjust buttons.
 */
@Composable
private fun SleepDurationPickerContent(initialMinutes: Int?, onBack: () -> Unit, onConfirm: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val maxHours = WellbeingLimits.SLEEP_HOURS_MAX.toInt()
    var hours by rememberSaveable { mutableIntStateOf(initialMinutes?.div(60) ?: DEFAULT_SLEEP_HOURS) }
    var minutes by rememberSaveable { mutableIntStateOf(initialMinutes?.rem(60) ?: 0) }
    val totalMinutes = hours * 60 + minutes
    val nearestMinuteIndex = ((minutes + MINUTE_STEP / 2) / MINUTE_STEP).coerceIn(0, MINUTE_WHEEL_VALUES.lastIndex)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = RunNoteTheme.androidSpacing.space2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            RunNoteIconAction(
                iconRes = R.drawable.ic_rn_chevron_left,
                contentDescription = "返回",
                onClick = onBack,
                modifier = Modifier.testTag("sleep_picker_back"),
            )
            Text(
                text = "选择睡眠时长",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = RunNoteTheme.androidSpacing.space5,
                    top = RunNoteTheme.androidSpacing.space1,
                    end = RunNoteTheme.androidSpacing.space5,
                    bottom = RunNoteTheme.androidSpacing.space6,
                )
                .testTag("sleep_picker"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
        ) {

            // Centered tabular readout of the selected duration.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = "$hours 小时",
                    style = RunNoteTheme.androidTypography.metricLarge,
                    color = scheme.primary,
                    modifier = Modifier.testTag("sleep_picker_hours_value"),
                )
                Text(
                    text = " ",
                    style = RunNoteTheme.androidTypography.metricLarge,
                )
                Text(
                    text = "$minutes 分",
                    style = RunNoteTheme.androidTypography.metricLarge,
                    color = scheme.primary,
                    modifier = Modifier.testTag("sleep_picker_minutes_value"),
                )
            }

            // One-tap common durations.
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                items(SLEEP_PRESET_MINUTES) { preset ->
                    val label = if (preset % 60 == 0) "${preset / 60} 小时" else "${preset / 60}.5 小时"
                    RunNoteFilterChip(
                        label = label,
                        selected = totalMinutes == preset,
                        onClick = {
                            hours = preset / 60
                            minutes = preset % 60
                        },
                        modifier = Modifier
                            .testTag("sleep_preset_$preset")
                            .semantics { contentDescription = durationLabel(preset) },
                    )
                }
            }

            // Dual snap wheels inside one aligned tonal container.
            Surface(
                shape = RunNoteTheme.androidShapes.medium,
                color = RunNoteCardDefaults.wellColor(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = RunNoteTheme.androidSpacing.space3,
                            vertical = RunNoteTheme.androidSpacing.space3,
                        ),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "小时",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "分钟",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    val wheelRowHeight = RunNoteTheme.dimens.touchMin
                    Box(
                        modifier = Modifier.fillMaxWidth().height(wheelRowHeight * 3),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(wheelRowHeight)
                                .clip(RunNoteTheme.androidShapes.medium)
                                .background(scheme.secondaryContainer.copy(alpha = 0.7f)),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DurationWheelColumn(
                                values = HOUR_WHEEL_VALUES,
                                selectedIndex = hours.coerceIn(0, HOUR_WHEEL_VALUES.lastIndex),
                                enabled = true,
                                format = { "$it" },
                                onSelectIndex = { idx ->
                                    hours = HOUR_WHEEL_VALUES[idx]
                                    if (hours == maxHours) minutes = 0
                                },
                                modifier = Modifier.weight(1f).testTag("sleep_picker_hours_wheel"),
                            )
                            Text(
                                text = ":",
                                style = RunNoteTheme.androidTypography.metricMedium,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(RunNoteTheme.androidSpacing.space4),
                            )
                            DurationWheelColumn(
                                values = MINUTE_WHEEL_VALUES,
                                selectedIndex = nearestMinuteIndex,
                                enabled = hours < maxHours,
                                format = { it.toString().padStart(2, '0') },
                                onSelectIndex = { idx -> minutes = MINUTE_WHEEL_VALUES[idx] },
                                modifier = Modifier.weight(1f).testTag("sleep_picker_minutes_wheel"),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RunNoteIconAction(
                                iconRes = R.drawable.ic_rn_minus,
                                contentDescription = "减少小时",
                                onClick = { if (hours > 0) hours -= 1 },
                                enabled = hours > 0,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.testTag("sleep_picker_hours_minus"),
                            )
                            RunNoteIconAction(
                                iconRes = R.drawable.ic_rn_plus,
                                contentDescription = "增加小时",
                                onClick = {
                                    if (hours < maxHours) {
                                        hours += 1
                                        if (hours == maxHours) minutes = 0
                                    }
                                },
                                enabled = hours < maxHours,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.testTag("sleep_picker_hours_plus"),
                            )
                        }
                        Box(modifier = Modifier.width(RunNoteTheme.androidSpacing.space4))
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RunNoteIconAction(
                                iconRes = R.drawable.ic_rn_minus,
                                contentDescription = "减少分钟",
                                onClick = {
                                    if (minutes > 0) {
                                        minutes = (minutes - 1) / MINUTE_STEP * MINUTE_STEP
                                    }
                                },
                                enabled = minutes > 0,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.testTag("sleep_picker_minutes_minus"),
                            )
                            RunNoteIconAction(
                                iconRes = R.drawable.ic_rn_plus,
                                contentDescription = "增加分钟",
                                onClick = {
                                    if (hours < maxHours && minutes < 60 - MINUTE_STEP) {
                                        minutes = (minutes / MINUTE_STEP + 1) * MINUTE_STEP
                                    }
                                },
                                enabled = hours < maxHours && minutes < 60 - MINUTE_STEP,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.testTag("sleep_picker_minutes_plus"),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
            ) {
                RunNoteButton(
                    text = "取消",
                    onClick = onBack,
                    emphasis = RunNoteButtonEmphasis.Outlined,
                    modifier = Modifier.weight(1f).testTag("sleep_picker_cancel"),
                )
                RunNoteButton(
                    text = "确定",
                    onClick = { onConfirm(totalMinutes) },
                    modifier = Modifier.weight(1.6f).testTag("sleep_picker_confirm"),
                )
            }
        }
    }
}

@Composable
private fun DurationWheelColumn(
    values: List<Int>,
    selectedIndex: Int,
    enabled: Boolean,
    format: (Int) -> String,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = RunNoteTheme.reduceMotion
    val itemHeight = RunNoteTheme.dimens.touchMin
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex.coerceIn(0, values.lastIndex))
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState, snapPosition = SnapPosition.Center)
    val scope = rememberCoroutineScope()
    val latestSelected by rememberUpdatedState(selectedIndex)
    val latestOnSelect by rememberUpdatedState(onSelectIndex)

    LaunchedEffect(listState, enabled) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .filter { !it }
            .drop(1)
            .collect {
                if (!enabled) return@collect
                val centered = centeredItemIndex(listState)
                if (centered != null && centered in values.indices && centered != latestSelected) {
                    latestOnSelect(centered)
                }
            }
    }

    LaunchedEffect(selectedIndex) {
        val target = selectedIndex.coerceIn(0, values.lastIndex)
        if (!listState.isScrollInProgress && centeredItemIndex(listState) != target) {
            if (reduceMotion) {
                listState.scrollToItem(target)
            } else {
                listState.animateScrollToItem(target)
            }
        }
    }

    LazyColumn(
        state = listState,
        flingBehavior = flingBehavior,
        userScrollEnabled = enabled,
        contentPadding = PaddingValues(vertical = itemHeight),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.height(itemHeight * 3).alpha(if (enabled) 1f else 0.38f),
    ) {
        itemsIndexed(values) { index, value ->
            val isSelected = index == selectedIndex
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .clickable(enabled = enabled) {
                        if (index != latestSelected) latestOnSelect(index)
                        scope.launch {
                            if (reduceMotion) listState.scrollToItem(index) else listState.animateScrollToItem(index)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = format(value),
                    style = if (isSelected) {
                        RunNoteTheme.androidTypography.metricMedium.copy(fontWeight = FontWeight.SemiBold)
                    } else {
                        MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")
                    },
                    color = if (isSelected) {
                        scheme.onSecondaryContainer
                    } else {
                        scheme.onSurfaceVariant.copy(alpha = 0.55f)
                    },
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun centeredItemIndex(state: LazyListState): Int? {
    val info = state.layoutInfo
    if (info.visibleItemsInfo.isEmpty()) return null
    val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.minByOrNull { item ->
        abs((item.offset + item.size / 2) - viewportCenter)
    }?.index
}

internal fun durationLabel(minutes: Int): String = "${minutes / 60} 小时 ${minutes % 60} 分"

internal fun minutesLabel(minutes: Long): String =
    if (minutes >= 60) "${minutes / 60} 小时 ${minutes % 60} 分" else "$minutes 分"
