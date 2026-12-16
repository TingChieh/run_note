package com.tingchieh.runnote.ui.strength

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.strength.StrengthEditorState
import com.tingchieh.runnote.strength.StrengthMath
import com.tingchieh.runnote.strength.StrengthPeriodTotals
import com.tingchieh.runnote.strength.StrengthTemplate
import com.tingchieh.runnote.strength.StrengthUploadItem
import com.tingchieh.runnote.strength.StrengthWorkoutSummary
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteEmptyState
import com.tingchieh.runnote.ui.components.RunNoteIconAction
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSkeleton
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import java.time.LocalDate

/** How many templates show before "展开全部模板", the same as the Web form. */
internal const val TEMPLATE_PREVIEW = 6

/** A workout untouched for this long is offered as "上次的训练未完成" rather than "训练进行中". */
internal const val STALE_SESSION_MS = 24L * 60 * 60 * 1000

/** One-line status for the account page. */
fun strengthSummaryText(state: StrengthUiState): String {
    state.editor?.takeIf { it.hasContent }?.let { return "训练进行中 · ${progressText(it)}" }
    val waiting = state.queue.waiting.size
    if (waiting > 0) return "$waiting 次训练待上传"
    val recent = (state.recent as? Loadable.Content)?.data?.firstOrNull() ?: return "记录动作、组数与重量"
    return "最近 ${CompanionFormatters.formatMonthDayZh(recent.workoutDate)} · ${recent.title}"
}

/** "已完成 7/15 组" while sets remain, then "15 组 · 热身 3 组", counted like the Web form. */
internal fun progressText(editor: StrengthEditorState): String {
    val done = editor.doneSets
    val total = editor.totalSets
    if (done < total) return "已完成 $done/$total 组"
    val warmups = editor.doneWarmups
    return if (warmups > 0) "${done - warmups} 组 · 热身 $warmups 组" else "$done 组"
}

@Composable
internal fun StrengthPage(
    testTag: String,
    modifier: Modifier,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .imePadding()
            .verticalScroll(scrollState)
            .padding(
                start = RunNoteTheme.dimens.pageMarginCompact,
                top = RunNoteTheme.androidSpacing.space4,
                end = RunNoteTheme.dimens.pageMarginCompact,
                bottom = runNoteScrollBottomPadding(),
            )
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space6),
            content = content,
        )
    }
}

@Composable
internal fun SessionLoadFeedback(load: SessionLoad, onRetry: () -> Unit) {
    if (load == SessionLoad.LOADING) {
        RunNoteSkeleton(lineCount = 3, contentDescription = "正在读取训练草稿")
    } else if (load == SessionLoad.FAILED) {
        RunNoteInlineBanner(
            message = "无法读取本机训练草稿，请重试",
            tone = RunNoteBannerTone.Error,
            actionLabel = "重试",
            onAction = onRetry,
        )
    }
}

/** List-page callbacks. */
data class StrengthListActions(
    val onContinue: () -> Unit = {},
    val onStartBlank: () -> Unit = {},
    val onStartTemplate: (StrengthTemplate) -> Unit = {},
    val onDiscardSession: () -> Unit = {},
    val onDeleteTemplate: (String) -> Unit = {},
    val onOpenWorkout: (String) -> Unit = {},
    val onOpenPending: (String) -> Unit = {},
    val onRetryList: () -> Unit = {},
    val onRetryUpload: (String) -> Unit = {},
    val onDiscardUpload: (String) -> Unit = {},
)

private sealed interface PendingStart {
    data object Blank : PendingStart
    data class Template(val template: StrengthTemplate) : PendingStart
}

@Composable
fun StrengthScreen(
    state: StrengthUiState,
    isOnline: Boolean,
    actions: StrengthListActions,
    modifier: Modifier = Modifier,
    nowMs: Long = System.currentTimeMillis(),
) {
    var pendingDiscard by remember { mutableStateOf<StrengthUploadItem?>(null) }
    var pendingStart by remember { mutableStateOf<PendingStart?>(null) }
    var confirmDiscardSession by remember { mutableStateOf(false) }
    var pendingTemplateDelete by remember { mutableStateOf<StrengthTemplate?>(null) }
    val session = state.editor?.takeIf { it.hasContent }
    val startOrAsk: (PendingStart) -> Unit = { start ->
        if (session != null) {
            pendingStart = start
        } else {
            when (start) {
                PendingStart.Blank -> actions.onStartBlank()
                is PendingStart.Template -> actions.onStartTemplate(start.template)
            }
        }
    }
    StrengthPage(testTag = "strength_screen", modifier = modifier) {
        if (isOnline) state.month?.let { MonthTotals(it) }
        if (session != null) {
            SessionCard(
                editor = session,
                stale = nowMs - state.editorUpdatedAtMs > STALE_SESSION_MS,
                onContinue = actions.onContinue,
                onDiscard = { confirmDiscardSession = true },
            )
        }
        if (state.sessionLoad != SessionLoad.READY) {
            SessionLoadFeedback(state.sessionLoad, actions.onRetryList)
        } else StartSection(
            templates = state.templates,
            templatesSupported = state.templatesSupported,
            isOnline = isOnline,
            onStartBlank = { startOrAsk(PendingStart.Blank) },
            onStartTemplate = { startOrAsk(PendingStart.Template(it)) },
            onDeleteTemplate = { pendingTemplateDelete = it },
        )
        if (state.queue.storageError) {
            RunNoteInlineBanner(
                message = "无法读写本机存储，上传队列暂不可用；请检查存储空间",
                tone = RunNoteBannerTone.Error,
                modifier = Modifier.testTag("strength_storage_error"),
            )
        }
        val waiting = state.queue.waiting
        if (waiting.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                RunNoteSectionHeader(title = "待上传", compact = true)
                RunNoteCard(contentPadding = PaddingValues(), modifier = Modifier.testTag("strength_queue")) {
                    waiting.forEachIndexed { index, item ->
                        key(item.idempotencyKey) {
                            QueueRow(
                                item = item,
                                isOnline = isOnline,
                                showDivider = index < waiting.lastIndex,
                                onOpen = { actions.onOpenPending(item.idempotencyKey) },
                                onRetry = { actions.onRetryUpload(item.idempotencyKey) },
                                onDiscard = { pendingDiscard = item },
                            )
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
            RunNoteSectionHeader(title = "最近训练", compact = true)
            when (val recent = state.recent) {
                Loadable.Loading -> RunNoteSkeleton(lineCount = 4, contentDescription = "正在加载最近训练")
                is Loadable.Error -> RunNoteInlineBanner(
                    message = recent.message,
                    tone = if (isOnline) RunNoteBannerTone.Error else RunNoteBannerTone.Info,
                    actionLabel = if (isOnline) "重试" else null,
                    onAction = if (isOnline) actions.onRetryList else null,
                    modifier = Modifier.testTag("strength_recent_error"),
                )
                is Loadable.Content -> if (recent.data.isEmpty()) {
                    RunNoteEmptyState(
                        title = "还没有力量训练",
                        iconRes = R.drawable.ic_rn_calendar_list,
                        modifier = Modifier.testTag("strength_empty"),
                    )
                } else {
                    RunNoteCard(contentPadding = PaddingValues(), modifier = Modifier.testTag("strength_recent")) {
                        recent.data.forEachIndexed { index, workout ->
                            RecentRow(
                                workout = workout,
                                showDivider = index < recent.data.lastIndex,
                                onOpen = { actions.onOpenWorkout(workout.id) },
                            )
                        }
                    }
                }
            }
        }
    }
    pendingStart?.let { start ->
        ConfirmDialog(
            title = "开始新训练？",
            text = "进行中的训练（${session?.let(::progressText).orEmpty()}）会被丢弃，无法恢复。",
            confirmLabel = "丢弃并开始",
            dismissLabel = "继续进行中的",
            onConfirm = {
                pendingStart = null
                when (start) {
                    PendingStart.Blank -> actions.onStartBlank()
                    is PendingStart.Template -> actions.onStartTemplate(start.template)
                }
            },
            onDismiss = {
                pendingStart = null
                actions.onContinue()
            },
            onCancel = { pendingStart = null },
            confirmTag = "strength_replace_confirm",
        )
    }
    if (confirmDiscardSession) {
        ConfirmDialog(
            title = "丢弃进行中的训练？",
            text = "已打勾的组不会保存，无法恢复。",
            confirmLabel = "丢弃",
            onConfirm = {
                confirmDiscardSession = false
                actions.onDiscardSession()
            },
            onDismiss = { confirmDiscardSession = false },
            confirmTag = "strength_session_discard_confirm",
        )
    }
    pendingTemplateDelete?.let { template ->
        ConfirmDialog(
            title = "删除模板「${template.name}」？",
            text = "已记录的训练不受影响。",
            confirmLabel = "删除",
            onConfirm = {
                pendingTemplateDelete = null
                actions.onDeleteTemplate(template.id)
            },
            onDismiss = { pendingTemplateDelete = null },
            confirmTag = "strength_template_delete_confirm",
        )
    }
    pendingDiscard?.let { item ->
        ConfirmDialog(
            title = "放弃这次未上传的训练？",
            text = "放弃后会从本机队列永久移除，无法恢复。",
            confirmLabel = "放弃",
            onConfirm = {
                pendingDiscard = null
                actions.onDiscardUpload(item.idempotencyKey)
            },
            onDismiss = { pendingDiscard = null },
            confirmTag = "strength_queue_discard_confirm",
        )
    }
}

/** A destructive confirmation; [onCancel] (scrim, back) defaults to [onDismiss]. */
@Composable
internal fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "取消",
    onCancel: () -> Unit = onDismiss,
    confirmTag: String? = null,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            RunNoteButton(
                text = confirmLabel,
                onClick = onConfirm,
                emphasis = RunNoteButtonEmphasis.Text,
                danger = true,
                modifier = if (confirmTag != null) Modifier.testTag(confirmTag) else Modifier,
            )
        },
        dismissButton = {
            RunNoteButton(text = dismissLabel, onClick = onDismiss, emphasis = RunNoteButtonEmphasis.Text)
        },
    )
}

@Composable
private fun MonthTotals(totals: StrengthPeriodTotals) {
    val scheme = MaterialTheme.colorScheme
    val spacing = RunNoteTheme.androidSpacing
    Column(
        verticalArrangement = Arrangement.spacedBy(spacing.space1),
        modifier = Modifier
            .semantics(mergeDescendants = true) {}
            .testTag("strength_month"),
    ) {
        Text(text = "本月", style = MaterialTheme.typography.titleSmall, color = scheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.space6)) {
            MonthFigure(value = "${totals.workoutCount}", unit = "次")
            MonthFigure(value = "${totals.workingSetCount}", unit = "组")
            if (totals.volumeKg > 0) {
                val volume = StrengthMath.formatVolume(totals.volumeKg)
                MonthFigure(value = volume.substringBefore(' '), unit = volume.substringAfter(' '))
            }
        }
    }
}

@Composable
private fun MonthFigure(value: String, unit: String) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1)) {
        Text(text = value, style = RunNoteTheme.androidTypography.metricMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            text = unit,
            style = RunNoteTheme.androidTypography.unit,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = RunNoteTheme.androidSpacing.space1),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionCard(editor: StrengthEditorState, stale: Boolean, onContinue: () -> Unit, onDiscard: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val spacing = RunNoteTheme.androidSpacing
    RunNoteCard(modifier = Modifier.testTag("strength_session")) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.space2)) {
            Text(
                text = if (stale) "上次的训练未完成（${CompanionFormatters.formatMonthDayZh(editor.date)}）" else "训练进行中",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
            )
            Text(
                text = listOfNotNull(editor.templateName, progressText(editor)).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.testTag("strength_session_progress"),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.space2), verticalArrangement = Arrangement.spacedBy(spacing.space2)) {
                RunNoteButton(text = "继续", onClick = onContinue, modifier = Modifier.testTag("strength_session_continue"))
                RunNoteButton(
                    text = "丢弃",
                    onClick = onDiscard,
                    emphasis = RunNoteButtonEmphasis.Text,
                    danger = true,
                    modifier = Modifier.testTag("strength_session_discard"),
                )
            }
        }
    }
}

@Composable
private fun StartSection(
    templates: List<StrengthTemplate>,
    templatesSupported: Boolean,
    isOnline: Boolean,
    onStartBlank: () -> Unit,
    onStartTemplate: (StrengthTemplate) -> Unit,
    onDeleteTemplate: (StrengthTemplate) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val shown = if (expanded) templates else templates.take(TEMPLATE_PREVIEW)
    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
        RunNoteSectionHeader(title = "开始训练", compact = true)
        RunNoteCard(contentPadding = PaddingValues(), modifier = Modifier.testTag("strength_start")) {
            shown.forEach { template ->
                key(template.id) {
                    RunNoteListRow(
                        headline = template.name,
                        supportingText = "${template.exercises.size} 个动作 · ${template.setCount} 组",
                        onClick = { onStartTemplate(template) },
                        trailingContent = { TemplateMenu(template = template, isOnline = isOnline, onDelete = onDeleteTemplate) },
                        showDivider = true,
                        itemModifier = Modifier.testTag("strength_template_${template.id}"),
                    )
                }
            }
            if (templates.size > TEMPLATE_PREVIEW) {
                RunNoteListRow(
                    headline = if (expanded) "收起模板" else "展开全部模板（${templates.size}）",
                    onClick = { expanded = !expanded },
                    showDivider = true,
                    itemModifier = Modifier.testTag("strength_templates_toggle"),
                )
            }
            RunNoteListRow(
                headline = "空白训练",
                leadingIconRes = R.drawable.ic_rn_plus,
                onClick = onStartBlank,
                itemModifier = Modifier.testTag("strength_new"),
            )
        }
        if (templatesSupported && templates.isEmpty()) {
            Text(
                text = "练完一次后，在详情页存为模板",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("strength_templates_empty"),
            )
        }
    }
}

@Composable
private fun TemplateMenu(template: StrengthTemplate, isOnline: Boolean, onDelete: (StrengthTemplate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        RunNoteIconAction(
            iconRes = R.drawable.ic_rn_more_vert,
            contentDescription = "模板 ${template.name} 的更多操作",
            onClick = { open = true },
            modifier = Modifier.testTag("strength_template_${template.id}_more"),
        )
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            val tint = if (isOnline) RunNoteTheme.fixed.error else MaterialTheme.colorScheme.onSurfaceVariant
            DropdownMenuItem(
                text = { Text(text = if (isOnline) "删除模板" else "删除模板（需联网）", style = MaterialTheme.typography.bodyLarge, color = tint) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rn_delete),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                    )
                },
                enabled = isOnline,
                onClick = {
                    open = false
                    onDelete(template)
                },
                modifier = Modifier.testTag("strength_template_delete"),
            )
        }
    }
}

@Composable
private fun RecentRow(workout: StrengthWorkoutSummary, showDivider: Boolean, onOpen: () -> Unit) {
    val date = workout.workoutDate
    val names = workout.exerciseNames.joinToString("、")
    val volume = if (workout.volumeKg > 0) "训练量 ${StrengthMath.formatVolume(workout.volumeKg)}" else null
    RunNoteListRow(
        headline = workout.title,
        overlineText = "${CompanionFormatters.formatMonthDayZh(date)} ${CompanionFormatters.formatWeekdayZh(date)}",
        supportingText = listOfNotNull(names.takeIf { it.isNotEmpty() }, volume).joinToString(" · "),
        trailingText = "${workout.workingSetCount} 组",
        onClick = onOpen,
        showDivider = showDivider,
        itemModifier = Modifier.testTag("strength_recent_${workout.id}"),
    )
}

/** Actions sit under the status, not trailing, so long error text keeps its width at any font size. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QueueRow(
    item: StrengthUploadItem,
    isOnline: Boolean,
    showDivider: Boolean,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val spacing = RunNoteTheme.androidSpacing
    val date = runCatching { LocalDate.parse(item.draft.workoutDate) }.getOrNull()
    val failed = item.status == UploadStatus.FAILED
    val status = when (item.status) {
        UploadStatus.UPLOADING -> "正在上传…"
        UploadStatus.FAILED -> item.lastError ?: "上传失败"
        else -> if (isOnline) "等待上传" else "离线中，连网后自动上传"
    }
    Column(modifier = Modifier.fillMaxWidth().testTag("strength_queue_${item.idempotencyKey}")) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = "查看本机记录", onClick = onOpen)
                .padding(start = spacing.space4, top = spacing.space3, end = spacing.space4, bottom = spacing.space2)
                .testTag("strength_queue_${item.idempotencyKey}_open"),
            verticalArrangement = Arrangement.spacedBy(spacing.space1),
        ) {
            Text(
                text = buildString {
                    date?.let { append(CompanionFormatters.formatMonthDayZh(it)).append(" · ") }
                    append(item.draft.title ?: "${item.draft.exercises.size} 个动作")
                    append(" · ${item.draft.setCount} 组")
                },
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
            )
            Text(
                text = status,
                style = MaterialTheme.typography.bodyMedium,
                color = if (failed) scheme.error else scheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (failed) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.space2),
                modifier = Modifier.padding(start = spacing.space2, end = spacing.space4, bottom = spacing.space2),
            ) {
                RunNoteButton(
                    text = "重试",
                    onClick = onRetry,
                    emphasis = RunNoteButtonEmphasis.Text,
                    enabled = isOnline,
                    modifier = Modifier.testTag("strength_queue_retry"),
                )
                if (item.permanentError) {
                    RunNoteButton(
                        text = "放弃",
                        onClick = onDiscard,
                        emphasis = RunNoteButtonEmphasis.Text,
                        danger = true,
                        modifier = Modifier.testTag("strength_queue_discard"),
                    )
                }
            }
        }
        if (showDivider) RunNoteDivider()
    }
}
