package com.tingchieh.runnote.ui.daily

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import com.tingchieh.runnote.R
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteKeyValueRow
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSheetDefaults
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.health.HealthRowState
import com.tingchieh.runnote.ui.health.HealthUiState
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

const val CLOUD_HEALTH_EXPLAINER =
    "可选，默认关闭。开启后，你可以把某一天的汇总数值（步数、距离、热量、心率、静息心率、睡眠时长与分期、HRV、" +
        "血氧、最大摄氧量、体重、体脂）上传到你自己的 RunNote 服务器，在网页端查看。只在你点“上传”时上传，" +
        "不上传原始记录、运动路线，也不会在后台上传；可随时关闭并删除。"

/** The Health Connect readings for [date] currently on screen, i.e. what an upload would summarize. */
fun readingsOnScreen(health: HealthUiState, date: LocalDate): List<HealthReading> =
    (health as? HealthUiState.Ready)?.takeIf { it.date == date }
        ?.rows?.values?.mapNotNull { (it as? HealthRowState.Value)?.reading }.orEmpty()

/**
 * Compact single-row entry for "数据与隐私 / 云端副本" at the bottom of the Daily Health page.
 * Tapping opens a modal bottom sheet with cloud sync controls and privacy details; confirmation
 * dialogs stay outside the sheet so they never disappear with it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CloudHealthSection(
    state: DailyUiState,
    health: HealthUiState,
    actions: DailyHealthActions,
    onOpenPrivacy: () -> Unit = {},
) {
    val cloud = state.cloud
    var showSheet by rememberSaveable { mutableStateOf(false) }
    val supporting = when {
        cloud.day is CloudDayState.Stored -> "这一天已上传 · 本机 Health Connect 仅只读 · 身心记录仅你可见"
        cloud.error != null -> "${cloud.error} · 点击处理"
        else -> "本机 Health Connect 仅只读 · 身心记录仅你可见"
    }
    RunNoteCard(
        contentPadding = PaddingValues(),
        modifier = Modifier.testTag("daily_cloud_card"),
    ) {
        RunNoteListRow(
            headline = cloudTitle(cloud),
            supportingText = supporting,
            onClick = { showSheet = true },
            trailingContent = {
                Icon(
                    painter = painterResource(id = R.drawable.ic_rn_chevron_right),
                    contentDescription = null,
                    modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                )
            },
            modifier = Modifier.testTag("daily_privacy"),
            itemModifier = Modifier.testTag("cloud_disclosure"),
        )
    }
    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RunNoteSheetDefaults.shape,
            containerColor = RunNoteSheetDefaults.containerColor(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = RunNoteTheme.androidSpacing.space5,
                        top = RunNoteTheme.androidSpacing.space2,
                        end = RunNoteTheme.androidSpacing.space5,
                        bottom = RunNoteTheme.androidSpacing.space6,
                    )
                    .testTag("cloud_sheet"),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
            ) {
                RunNoteSectionHeader(
                    title = "数据与隐私",
                    actionLabel = "隐私说明",
                    onAction = {
                        showSheet = false
                        onOpenPrivacy()
                    },
                    actionModifier = Modifier.testTag("health_privacy_info"),
                )
                Text(
                    text = "本机 Health Connect：只在本机读取和显示。云端副本：你主动上传到自己服务器的每日汇总。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("cloud_vs_device"),
                )
                CloudHealthControls(state, health, actions)
            }
        }
    }
    when (cloud.confirm) {
        CloudConfirm.ENABLE -> DailyConfirmDialog(
            title = "开启云端健康汇总？",
            text = "开启后不会自动上传。之后在某一天点“上传这一天的汇总”，才会把当天的汇总数值保存到你的账号；" +
                "不包含原始记录、睡眠时间点或运动路线。可随时关闭并删除。",
            confirmLabel = "开启",
            danger = false,
            onConfirm = actions.onConfirmEnableUpload,
            onDismiss = actions.onDismissCloudConfirm,
            tag = "cloud_enable_dialog",
        )
        CloudConfirm.DELETE_DAY -> DailyConfirmDialog(
            title = "删除 ${state.date} 的云端汇总？",
            text = "只删除服务器上这一天的汇总，Health Connect 和本机数据不受影响。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = actions.onConfirmDeleteCloudDay,
            onDismiss = actions.onDismissCloudConfirm,
            tag = "cloud_delete_day_dialog",
        )
        CloudConfirm.DELETE_ALL -> DailyConfirmDialog(
            title = "关闭并删除全部云端汇总？",
            text = "将关闭上传，并从服务器删除你上传过的全部 ${cloud.settings?.storedDays ?: 0} 天健康汇总。此操作无法撤销。",
            confirmLabel = "全部删除",
            danger = true,
            onConfirm = actions.onConfirmDeleteAllCloud,
            onDismiss = actions.onDismissCloudConfirm,
            tag = "cloud_delete_all_dialog",
        )
        null -> Unit
    }
}

private fun cloudTitle(cloud: CloudSectionState): String {
    val settings = cloud.settings
    return when {
        settings == null -> if (cloud.loading) "云端副本 · 读取中" else "云端副本 · 无法读取设置"
        settings.enabled -> "云端副本 · 已开启 · ${settings.storedDays} 天"
        settings.storedDays > 0 -> "云端副本 · 已关闭 · 仍保存 ${settings.storedDays} 天"
        else -> "云端副本 · 未开启"
    }
}

@Composable
private fun CloudHealthControls(state: DailyUiState, health: HealthUiState, actions: DailyHealthActions) {
    val scheme = MaterialTheme.colorScheme
    val cloud = state.cloud
    Text(
        text = CLOUD_HEALTH_EXPLAINER,
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant,
        modifier = Modifier.testTag("cloud_explainer"),
    )
    val settings = cloud.settings
    when {
        settings == null && cloud.loading -> RunNoteSkeletonBlock(lineCount = 2, modifier = Modifier.testTag("cloud_loading"))
        settings == null -> RunNoteInlineBanner(
            message = listOfNotNull("无法读取云端设置", cloud.loadError).joinToString("："),
            tone = RunNoteBannerTone.Error,
            actionLabel = "重试",
            onAction = actions.onRetryCloud,
            modifier = Modifier.testTag("cloud_load_failed"),
        )
        else -> {
            if (cloud.loadError != null) {
                RunNoteInlineBanner(
                    message = "显示的是上次读取的设置：${cloud.loadError}",
                    tone = RunNoteBannerTone.Warning,
                    modifier = Modifier.testTag("cloud_stale"),
                )
            }
            val busy = cloud.busy != null
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = RunNoteTheme.touchTargets.minAndroid)
                    .toggleable(
                        value = settings.enabled,
                        enabled = !busy,
                        role = Role.Switch,
                        onValueChange = { on -> if (on) actions.onRequestEnableUpload() else actions.onDisableUpload() },
                    )
                    .testTag("cloud_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("允许上传每日汇总", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
                    Text(
                        text = if (settings.enabled) "已开启：只在你点上传时上传" else "已关闭：不会上传任何健康数据",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Switch(checked = settings.enabled, onCheckedChange = null, enabled = !busy)
            }
            RunNoteKeyValueRow(
                label = "云端已保存",
                value = "${settings.storedDays} 天",
                modifier = Modifier.testTag("cloud_stored_days"),
            )
            settings.lastSyncedAt?.let { RunNoteKeyValueRow(label = "最近上传", value = formatInstant(it)) }
            DayStatus(cloud.day)
            if (settings.enabled) {
                val readings = readingsOnScreen(health, state.date)
                RunNoteButton(
                    text = "上传这一天的汇总",
                    onClick = actions.onUpload,
                    enabled = !busy && readings.isNotEmpty(),
                    loading = cloud.busy == CloudAction.UPLOAD,
                    fullWidth = true,
                    modifier = Modifier.testTag("cloud_upload"),
                )
                if (readings.isEmpty()) {
                    Text(
                        text = "需要先在上方读取到这一天的 Health Connect 数据。",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.testTag("cloud_upload_needs_data"),
                    )
                }
            }
            cloud.message?.let {
                RunNoteInlineBanner(message = it, tone = RunNoteBannerTone.Success, modifier = Modifier.testTag("cloud_message"))
            }
            cloud.error?.let {
                RunNoteInlineBanner(message = it, tone = RunNoteBannerTone.Error, modifier = Modifier.testTag("cloud_error"))
            }
            if (cloud.day is CloudDayState.Stored) {
                RunNoteButton(
                    text = if (cloud.timezoneConflict) "删除这一天的云端汇总后重新上传" else "删除这一天的云端汇总",
                    onClick = actions.onRequestDeleteCloudDay,
                    emphasis = RunNoteButtonEmphasis.Outlined,
                    enabled = !busy,
                    danger = true,
                    fullWidth = true,
                    modifier = Modifier.testTag("cloud_delete_day"),
                )
            }
            if (settings.enabled || settings.storedDays > 0) {
                RunNoteButton(
                    text = "关闭上传并删除全部云端汇总",
                    onClick = actions.onRequestDeleteAllCloud,
                    emphasis = RunNoteButtonEmphasis.Outlined,
                    enabled = !busy,
                    danger = true,
                    fullWidth = true,
                    modifier = Modifier.testTag("cloud_delete_all"),
                )
            }
        }
    }
}

@Composable
private fun DayStatus(day: CloudDayState) {
    val text = when (day) {
        CloudDayState.Unknown -> return
        CloudDayState.Loading -> "这一天：正在读取云端状态…"
        CloudDayState.None -> "这一天：云端没有汇总"
        is CloudDayState.Stored -> "这一天：云端已有汇总（${day.day.timezone}，更新于 ${formatInstant(day.day.updatedAt)}）"
        is CloudDayState.Failed -> "这一天：云端状态读取失败（${day.message}）"
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("cloud_day_status"),
    )
}

private val INSTANT_LABEL = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.US)

private fun formatInstant(raw: String): String =
    runCatching { INSTANT_LABEL.format(OffsetDateTime.parse(raw).atZoneSameInstant(ZoneId.systemDefault())) }.getOrDefault(raw)
