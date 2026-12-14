package com.tingchieh.runnote.ui.shoes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeReminder
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteKeyValueRow
import com.tingchieh.runnote.ui.components.RunNoteLiquidProgressBar
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSkeleton
import com.tingchieh.runnote.ui.components.RunNoteTintedStatusPill
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@Composable
fun ShoeDetailScreen(
    state: ShoeDetailState,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onSetRetired: (Boolean) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var showDeleteDialog by rememberSaveable(state.shoeId) { mutableStateOf(false) }
    val shoe = (state.shoe as? Loadable.Content)?.data

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surface)
            .verticalScroll(rememberScrollState())
            .padding(
                start = RunNoteTheme.dimens.pageMarginCompact,
                top = RunNoteTheme.androidSpacing.space4,
                end = RunNoteTheme.dimens.pageMarginCompact,
                bottom = runNoteScrollBottomPadding(),
            )
            .testTag("shoe_detail_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
        ) {
            when (val loadable = state.shoe) {
                Loadable.Loading -> RunNoteSkeleton(
                    lineCount = 5,
                    contentDescription = "正在加载跑鞋详情",
                    modifier = Modifier.testTag("shoe_detail_loading"),
                )
                is Loadable.Error -> RunNoteErrorState(
                    title = "跑鞋加载失败",
                    description = loadable.message,
                    actionLabel = "重试",
                    onAction = onRetry,
                    modifier = Modifier.testTag("shoe_detail_error"),
                )
                is Loadable.Content -> {
                    val reduceMotion = RunNoteTheme.reduceMotion
                    AnimatedVisibility(
                        visible = state.refreshError != null,
                        enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
                        exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
                    ) {
                        state.refreshError?.let { refreshError ->
                            RunNoteInlineBanner(
                                message = "刷新失败：$refreshError",
                                tone = RunNoteBannerTone.Error,
                                actionLabel = "重试",
                                onAction = onRetry,
                                modifier = Modifier.testTag("shoe_detail_refresh_error"),
                            )
                        }
                    }
                    ShoeDetailContent(
                        shoe = loadable.data,
                        state = state,
                        onEdit = onEdit,
                        onSetRetired = onSetRetired,
                        onRequestDelete = { showDeleteDialog = true },
                    )
                }
            }
        }
    }

    if (showDeleteDialog && shoe != null) {
        ShoeDeleteDialog(
            shoe = shoe,
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            },
            onRetire = {
                showDeleteDialog = false
                onSetRetired(true)
            },
            onDismiss = { showDeleteDialog = false },
        )
    }
}

@Composable
private fun ShoeDetailContent(
    shoe: ShoeItem,
    state: ShoeDetailState,
    onEdit: () -> Unit,
    onSetRetired: (Boolean) -> Unit,
    onRequestDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = RunNoteTheme.reduceMotion
    RunNoteCard(
        modifier = Modifier
            .animateContentSize(
                animationSpec = if (reduceMotion) {
                    snap()
                } else {
                    tween(
                        durationMillis = RunNoteTheme.motion.destinationFadeMs,
                        easing = RunNoteMotionSpecs.emphasizedDecelerate,
                    )
                },
            )
            .testTag("shoe_detail_card"),
    ) {
        Text(
            text = shoe.name,
            style = MaterialTheme.typography.titleLarge,
            color = scheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        if (shoe.brandModel().isNotBlank()) {
            Text(
                text = shoe.brandModel(),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        val statusText = if (shoe.isRetired) "已退役（${shoe.retiredOn}）" else "使用中"
        val (wearLabel, wearTone) = shoeWearMeta(shoe)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            AnimatedContent(
                targetState = statusText,
                transitionSpec = {
                    with(RunNoteMotionSpecs) { readoutCrossfade(reduceMotion) }
                },
                label = "shoe_detail_status_transition",
            ) { displayStatus ->
                RunNoteTintedStatusPill(
                    text = displayStatus,
                    tone = if (shoe.isRetired) scheme.onSurfaceVariant else scheme.primary,
                    modifier = Modifier.testTag("shoe_detail_status"),
                )
            }
            if (!shoe.isRetired && shoe.replacementDistanceM != null && shoe.replacementDistanceM > 0.0) {
                RunNoteTintedStatusPill(text = wearLabel, tone = wearTone)
            }
        }
        shoe.replacementDistanceM?.takeIf { it > 0.0 }?.let { replaceM ->
            val progress = (shoe.totalDistanceM / replaceM).toFloat().coerceIn(0f, 1f)
            val remainM = (replaceM - shoe.totalDistanceM).coerceAtLeast(0.0)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Text(
                    text = if (remainM > 50.0) {
                        "已跑 ${CompanionFormatters.formatDistanceKm(shoe.totalDistanceM)} / ${CompanionFormatters.formatDistanceKm(replaceM)} · 剩余 ${CompanionFormatters.formatDistanceKm(remainM)}"
                    } else {
                        "已跑 ${CompanionFormatters.formatDistanceKm(shoe.totalDistanceM)} / ${CompanionFormatters.formatDistanceKm(replaceM)} · 已达更换里程"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                RunNoteLiquidProgressBar(
                    progress = progress,
                    tone = wearTone,
                    height = RunNoteTheme.androidSpacing.space6 + RunNoteTheme.androidSpacing.space1,
                )
            }
        }
        RunNoteKeyValueRow(label = "累计里程", value = CompanionFormatters.formatDistanceKm(shoe.totalDistanceM))
        RunNoteKeyValueRow(label = "活动里程", value = CompanionFormatters.formatDistanceKm(shoe.activityDistanceM))
        RunNoteKeyValueRow(label = "初始里程", value = CompanionFormatters.formatDistanceKm(shoe.initialDistanceM))
        RunNoteKeyValueRow(
            label = "更换提醒里程",
            value = shoe.replacementDistanceM?.let(CompanionFormatters::formatDistanceKm) ?: "未设置",
        )
        RunNoteKeyValueRow(label = "关联活动", value = "${shoe.activityCount} 条")
        RunNoteKeyValueRow(label = "购入日期", value = shoe.purchasedOn ?: "未设置")
    }

    shoe.reminderText()?.let { text ->
        RunNoteInlineBanner(
            message = text,
            tone = if (shoe.reminder == ShoeReminder.DUE) RunNoteBannerTone.Warning else RunNoteBannerTone.Info,
            modifier = Modifier.testTag("shoe_detail_reminder"),
        )
    }

    shoe.notes?.takeIf { it.isNotBlank() }?.let { notes ->
        Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
            RunNoteSectionHeader(title = "备注", compact = true)
            Text(text = notes, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
        }
    }

    AnimatedVisibility(
        visible = state.actionError != null,
        enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
        exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
    ) {
        state.actionError?.let { message ->
            RunNoteInlineBanner(
                message = message,
                tone = RunNoteBannerTone.Error,
                modifier = Modifier.testTag("shoe_detail_action_error"),
            )
        }
    }

    val buttonModifier = Modifier.defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
    RunNoteButton(
        text = "编辑",
        onClick = onEdit,
        emphasis = RunNoteButtonEmphasis.Tonal,
        enabled = !state.isBusy,
        fullWidth = true,
        modifier = buttonModifier.testTag("shoe_detail_edit"),
    )
    RunNoteButton(
        text = when {
            state.isChangingStatus -> "正在保存…"
            shoe.isRetired -> "重新启用"
            else -> "退役"
        },
        onClick = { onSetRetired(!shoe.isRetired) },
        emphasis = RunNoteButtonEmphasis.Outlined,
        enabled = !state.isBusy,
        loading = state.isChangingStatus,
        fullWidth = true,
        modifier = buttonModifier.testTag("shoe_detail_retire"),
    )
    RunNoteButton(
        text = if (state.isDeleting) "正在删除…" else "删除跑鞋",
        onClick = onRequestDelete,
        emphasis = RunNoteButtonEmphasis.Outlined,
        danger = true,
        enabled = !state.isBusy,
        loading = state.isDeleting,
        fullWidth = true,
        modifier = buttonModifier.testTag("shoe_detail_delete"),
    )
}

/**
 * The backend refuses to delete a shoe that still has activities (409 `SHOE_IN_USE`), so in that
 * case the dialog explains the way out instead of offering a delete that cannot succeed.
 */
@Composable
private fun ShoeDeleteDialog(
    shoe: ShoeItem,
    onConfirm: () -> Unit,
    onRetire: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val inUse = shoe.activityCount > 0
    val buttonModifier = Modifier.defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (inUse) "暂时无法删除" else "删除跑鞋？",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
            )
        },
        text = {
            Text(
                text = if (inUse) {
                    "「${shoe.name}」还关联着 ${shoe.activityCount} 条活动。请先在这些活动的详情里解除绑定" +
                        if (shoe.isRetired) "，再删除。" else "，或者让它退役以保留记录。"
                } else {
                    "将删除「${shoe.name}」，删除后无法恢复。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .testTag("shoe_delete_message"),
            )
        },
        confirmButton = {
            when {
                !inUse -> RunNoteButton(
                    text = "删除",
                    onClick = onConfirm,
                    emphasis = RunNoteButtonEmphasis.Text,
                    danger = true,
                    modifier = buttonModifier.testTag("shoe_delete_confirm"),
                )
                !shoe.isRetired -> RunNoteButton(
                    text = "退役",
                    onClick = onRetire,
                    emphasis = RunNoteButtonEmphasis.Text,
                    modifier = buttonModifier.testTag("shoe_delete_retire"),
                )
            }
        },
        dismissButton = {
            RunNoteButton(
                text = if (inUse) "知道了" else "取消",
                onClick = onDismiss,
                emphasis = RunNoteButtonEmphasis.Text,
                modifier = buttonModifier.testTag("shoe_delete_cancel"),
            )
        },
        containerColor = scheme.surfaceContainerHigh,
    )
}
