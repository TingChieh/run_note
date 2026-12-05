package com.tingchieh.runnote.ui.daily

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.ui.components.FeedbackTone
import com.tingchieh.runnote.ui.components.ReceiptSheetSurface
import com.tingchieh.runnote.ui.components.RunNoteFeedbackState
import com.tingchieh.runnote.ui.components.RunNoteFilterChip
import com.tingchieh.runnote.ui.components.RunNotePrimaryButton
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingField
import com.tingchieh.runnote.wellbeing.WellbeingLimits
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingValidation

@Composable
internal fun WellbeingCard(state: DailyUiState, sleepHint: HealthReading.Sleep?, actions: DailyHealthActions) {
    ReceiptSheetSurface(
        title = if (state.isToday) "今日身心" else "这一天的身心",
        meta = "仅自己可见 · 保存到你的 RUNNOTE 账号",
        modifier = Modifier.testTag("daily_wellbeing_card"),
    ) {
        when (val section = state.wellbeing) {
            WellbeingSectionState.Loading -> RunNoteSkeletonBlock(lineCount = 5, modifier = Modifier.testTag("wellbeing_loading"))
            is WellbeingSectionState.Unavailable -> RunNoteFeedbackState(
                title = "身心记录不可用",
                detail = section.message,
                tone = FeedbackTone.Info,
                actionLabel = "重新检查",
                onAction = actions.onRetryWellbeing,
                modifier = Modifier.testTag("wellbeing_unavailable"),
            )
            is WellbeingSectionState.LoadFailed -> RunNoteFeedbackState(
                title = if (section.offline) "暂时无法连接服务器" else "读取这一天的记录失败",
                detail = section.message,
                tone = FeedbackTone.Error,
                actionLabel = "重试",
                onAction = actions.onRetryWellbeing,
                modifier = Modifier.testTag("wellbeing_load_failed"),
            )
            is WellbeingSectionState.Editing -> WellbeingForm(section, state.isToday, dailyDateLabel(state.date, state.today), sleepHint, actions)
        }
    }
}

@Composable
private fun WellbeingForm(
    state: WellbeingSectionState.Editing,
    isToday: Boolean,
    dateLabel: String,
    sleepHint: HealthReading.Sleep?,
    actions: DailyHealthActions,
) {
    val colors = RunNoteTheme.colors
    val enabled = !state.busy
    state.notYet?.let { message ->
        RunNoteStatusStrip(message = message, tone = StatusStripTone.Warning, modifier = Modifier.testTag("wellbeing_not_yet"))
    }
    if (state.offline) {
        RunNoteStatusStrip(
            message = "离线：显示的是本机草稿，联网后再保存。",
            tone = StatusStripTone.Warning,
            modifier = Modifier.testTag("wellbeing_offline"),
        )
    } else if (state.restoredDraft && state.status == WellbeingStatus.Unsaved) {
        RunNoteStatusStrip(
            message = "已恢复上次未保存的内容，确认后点保存。",
            tone = StatusStripTone.Warning,
            modifier = Modifier.testTag("wellbeing_restored"),
        )
    }
    state.fieldErrors[WellbeingField.RATINGS]?.let { FieldError(it) }
    WellbeingRating.entries.filter { it != WellbeingRating.SLEEP_QUALITY }.forEach { rating ->
        ScaleField(
            label = rating.label,
            low = rating.low,
            high = rating.high,
            value = state.form.rating(rating),
            enabled = enabled,
            onChange = { actions.onRating(rating, it) },
            tag = "wellbeing_${rating.wire}",
        )
    }

    Text(text = "睡眠", style = RunNoteTheme.typography.labelSemibold, color = colors.textDefault)
    if (sleepHint != null) {
        val summary = sleepHint.summary
        Text(
            text = "Health Connect 记录：睡着 ${minutesLabel(summary.asleepMinutes)}，卧床 ${minutesLabel(summary.inBedMinutes)}。" +
                "仅供参考，不会自动填入。",
            style = RunNoteTheme.typography.caption,
            color = colors.textMuted,
            modifier = Modifier.testTag("wellbeing_sleep_hint"),
        )
    }
    RunNoteTextField(
        value = state.form.sleepHours,
        onValueChange = actions.onSleepHours,
        label = "睡眠时长（小时）",
        placeholder = "例如 7.5",
        supportingText = "0–24 小时，最多两位小数",
        errorText = state.fieldErrors[WellbeingField.SLEEP_HOURS],
        keyboardType = KeyboardType.Decimal,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().testTag("wellbeing_sleep_hours"),
    )
    ScaleField(
        label = WellbeingRating.SLEEP_QUALITY.label,
        low = WellbeingRating.SLEEP_QUALITY.low,
        high = WellbeingRating.SLEEP_QUALITY.high,
        value = state.form.rating(WellbeingRating.SLEEP_QUALITY),
        enabled = enabled,
        onChange = { actions.onRating(WellbeingRating.SLEEP_QUALITY, it) },
        tag = "wellbeing_sleep_quality",
    )
    ScaleField(
        // Same wording as the Web journal (WellbeingWakeups.svelte); the server range is 0–10.
        label = "夜间醒来",
        low = "整晚没醒",
        high = "醒来很多次",
        value = state.form.sleepWakeups,
        enabled = enabled,
        onChange = actions.onSleepWakeups,
        tag = "wellbeing_sleep_wakeups",
        unit = "次",
        max = WellbeingLimits.WAKEUPS_MAX,
    )
    state.fieldErrors[WellbeingField.SLEEP_WAKEUPS]?.let { FieldError(it) }

    val noteLength = WellbeingValidation.noteLength(state.form.note.trim())
    RunNoteTextField(
        value = state.form.note,
        onValueChange = actions.onNote,
        label = "当日备注",
        placeholder = "写点什么……",
        supportingText = "$noteLength / ${WellbeingLimits.NOTE_MAX} · 仅自己可见",
        errorText = state.fieldErrors[WellbeingField.NOTE],
        singleLine = false,
        maxLines = 8,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().testTag("wellbeing_note"),
    )

    StatusLine(state)
    val conflict = state.status as? WellbeingStatus.Conflict
    if (conflict != null) {
        RunNoteFeedbackState(
            title = conflict.message,
            detail = "可以载入云端版本（放弃本机修改），或用当前内容覆盖云端版本。",
            tone = FeedbackTone.Error,
            modifier = Modifier.testTag("wellbeing_conflict"),
        )
        RunNoteSecondaryButton(
            text = "载入云端版本",
            onClick = actions.onUseServerVersion,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("wellbeing_use_server"),
        )
        RunNoteSecondaryButton(
            text = "用我的版本覆盖",
            onClick = actions.onOverwrite,
            enabled = enabled,
            danger = true,
            modifier = Modifier.fillMaxWidth().testTag("wellbeing_overwrite"),
        )
    } else {
        val canSave = state.dirty || state.status is WellbeingStatus.Queued || state.status is WellbeingStatus.Error
        RunNotePrimaryButton(
            text = if (isToday) "保存今日状态" else "保存这一天",
            onClick = actions.onSave,
            enabled = enabled && canSave && state.notYet == null,
            loading = state.status == WellbeingStatus.Saving,
            modifier = Modifier.fillMaxWidth().testTag("wellbeing_save"),
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3),
    ) {
        RunNoteSecondaryButton(
            text = "撤销修改",
            onClick = actions.onDiscard,
            enabled = enabled && state.dirty,
            modifier = Modifier.weight(1f).testTag("wellbeing_discard"),
        )
        if (state.saved != null) {
            RunNoteSecondaryButton(
                text = "删除当天记录",
                onClick = actions.onRequestDelete,
                enabled = enabled,
                danger = true,
                modifier = Modifier.weight(1f).testTag("wellbeing_delete"),
            )
        }
    }
    if (state.confirmingDelete) {
        DailyConfirmDialog(
            title = "删除这一天的身心记录？",
            text = "将从你的账号中删除 $dateLabel 的评分、睡眠与备注。此操作无法撤销。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = actions.onConfirmDelete,
            onDismiss = actions.onCancelDelete,
            tag = "wellbeing_delete_dialog",
        )
    }
}

@Composable
private fun StatusLine(state: WellbeingSectionState.Editing) {
    val (message, tone) = when (val status = state.status) {
        WellbeingStatus.Synced -> (if (state.saved != null) "已保存到云端" else "这一天还没有记录") to null
        WellbeingStatus.Unsaved -> "有未保存的修改（已暂存在本机）" to StatusStripTone.Warning
        WellbeingStatus.Saving -> "正在保存…" to null
        WellbeingStatus.Deleting -> "正在删除…" to null
        WellbeingStatus.JustSaved -> "已保存" to StatusStripTone.Success
        WellbeingStatus.JustDeleted -> "已删除这一天的记录" to StatusStripTone.Success
        is WellbeingStatus.Queued -> status.message to StatusStripTone.Warning
        is WellbeingStatus.Error -> status.message to StatusStripTone.Error
        is WellbeingStatus.Conflict -> return
    }
    if (tone == null) {
        Text(
            text = message,
            style = RunNoteTheme.typography.caption,
            color = RunNoteTheme.colors.textMuted,
            modifier = Modifier
                .testTag("wellbeing_status")
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    } else {
        RunNoteStatusStrip(message = message, tone = tone, modifier = Modifier.testTag("wellbeing_status"))
    }
}

@Composable
private fun FieldError(message: String) {
    Text(
        text = message,
        style = RunNoteTheme.typography.caption,
        color = RunNoteTheme.colors.statusError,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/**
 * A 0–[max] answer as a wrap of chips (each a full touch target); tapping the chosen value again
 * clears it, because "not answered" differs from 0.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScaleField(
    label: String,
    low: String,
    high: String,
    value: Int?,
    enabled: Boolean,
    onChange: (Int?) -> Unit,
    tag: String,
    unit: String = "",
    max: Int = WellbeingLimits.RATING_MAX,
) {
    val colors = RunNoteTheme.colors
    val current = value?.let { if (unit.isEmpty()) "$it / $max" else "$it $unit" } ?: "未填写"
    Column(
        modifier = Modifier.fillMaxWidth().testTag(tag),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { contentDescription = "$label：$current" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
        ) {
            Text(text = label, style = RunNoteTheme.typography.labelSemibold, color = colors.textDefault, modifier = Modifier.weight(1f))
            Text(text = current, style = RunNoteTheme.typography.label, color = colors.textMuted, modifier = Modifier.testTag("${tag}_value"))
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
        ) {
            (0..max).forEach { option ->
                val selected = option == value
                RunNoteFilterChip(
                    label = option.toString(),
                    selected = selected,
                    enabled = enabled,
                    onClick = { onChange(if (selected) null else option) },
                    modifier = Modifier
                        .testTag("${tag}_$option")
                        .semantics { contentDescription = "$label $option${unit.ifEmpty { " 分" }}" + if (selected) "，已选，再点一次清除" else "" },
                )
            }
        }
        Text(
            text = "0 = $low · $max = $high",
            style = RunNoteTheme.typography.caption,
            color = colors.textMuted,
        )
    }
}

internal fun minutesLabel(minutes: Long): String =
    if (minutes >= 60) "${minutes / 60} 小时 ${minutes % 60} 分" else "$minutes 分"
