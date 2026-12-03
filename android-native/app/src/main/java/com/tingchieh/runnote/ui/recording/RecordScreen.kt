package com.tingchieh.runnote.ui.recording

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import com.tingchieh.runnote.R
import com.tingchieh.runnote.recording.FinishOutcome
import com.tingchieh.runnote.recording.GpsSignal
import com.tingchieh.runnote.recording.InterruptReason
import com.tingchieh.runnote.recording.LocationAccess
import com.tingchieh.runnote.recording.PermissionAction
import com.tingchieh.runnote.recording.RecordingPermissionPolicy
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.recording.RecordingSession
import com.tingchieh.runnote.recording.RecordingStateMachine
import com.tingchieh.runnote.recording.UploadItem
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.ui.components.FeedbackTone
import com.tingchieh.runnote.ui.components.LedgerRow
import com.tingchieh.runnote.ui.components.ReceiptSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteFeedbackState
import com.tingchieh.runnote.ui.components.RunNotePrimaryButton
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteFontSizes
import com.tingchieh.runnote.ui.theme.generated.RunNoteFontWeights
import com.tingchieh.runnote.ui.theme.generated.RunNoteLetterSpacings
import com.tingchieh.runnote.ui.theme.generated.RunNoteLineHeights
import kotlinx.coroutines.launch
import java.time.ZoneId

class RecordActions(
    val onBack: () -> Unit = {},
    val onRequestPermission: () -> Unit = {},
    val onOpenAppSettings: () -> Unit = {},
    val onOpenLocationSettings: () -> Unit = {},
    val onStart: () -> Unit = {},
    val onPause: () -> Unit = {},
    val onResume: () -> Unit = {},
    val onFinish: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onDone: () -> Unit = {},
    val onRetryUpload: (String) -> Unit = {},
    val onDeleteUpload: (String) -> Unit = {},
)

/** Full-screen recording flow: pre-run check, live ink surface, saved summary and upload queue. */
@Composable
fun RecordScreen(
    state: RecordUiState,
    nowElapsedMs: Long,
    nowWallMs: Long,
    actions: RecordActions,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    when (val screen = state.screen) {
        RecordScreenState.Loading -> LightPage(actions.onBack, modifier) {
            Text("正在读取本机记录…", style = RunNoteTheme.typography.label, color = RunNoteTheme.colors.textMuted)
        }
        is RecordScreenState.PreRun -> PreRunPage(screen, state, nowWallMs, actions, modifier, zone)
        is RecordScreenState.Active ->
            if (screen.session.phase == RecordingPhase.FINISHING) {
                SavingPage(state.error, actions.onFinish, modifier)
            } else {
                ActivePage(screen, state.online, state.error, nowElapsedMs, actions, modifier, zone)
            }
        is RecordScreenState.Finished -> FinishedPage(screen, state, nowWallMs, actions, modifier, zone)
        RecordScreenState.ForeignSession -> LightPage(actions.onBack, modifier) {
            RunNoteFeedbackState(
                title = "本机有另一个账号未结束的记录",
                tone = FeedbackTone.Info,
                detail = "为保护隐私，这条记录不会显示，也不会上传到当前账号。登录原账号后可继续或结束它。",
                modifier = Modifier.testTag("record_foreign_session"),
            )
            RunNoteSecondaryButton(text = "返回", onClick = actions.onBack)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Light pages: pre-run, saved, foreign

@Composable
private fun LightPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = RunNoteTheme.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("record_screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = RunNoteTheme.spacing.space2, vertical = RunNoteTheme.spacing.space2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack, colors.textDefault)
            Text(
                text = "开跑",
                style = RunNoteTheme.typography.pageTitle,
                color = colors.textDefault,
                modifier = Modifier.semantics { heading() },
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = RunNoteTheme.layout.appPageMarginPhone),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
            content = content,
        )
        if (bottom != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceBackground)
                    .padding(horizontal = RunNoteTheme.layout.appPageMarginPhone, vertical = RunNoteTheme.spacing.space3),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
                content = bottom,
            )
        }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit, tint: Color) {
    IconButton(
        onClick = onBack,
        modifier = Modifier
            .defaultMinSize(RunNoteTheme.touchTargets.minAndroid, RunNoteTheme.touchTargets.minAndroid)
            .testTag("record_back"),
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_rn_chevron_left),
            contentDescription = "返回",
            tint = tint,
            modifier = Modifier.size(RunNoteTheme.iconSizes.control),
        )
    }
}

@Composable
private fun PreRunPage(
    screen: RecordScreenState.PreRun,
    state: RecordUiState,
    nowWallMs: Long,
    actions: RecordActions,
    modifier: Modifier,
    zone: ZoneId,
) {
    val colors = RunNoteTheme.colors
    val readiness = screen.readiness
    val permissionAction = RecordingPermissionPolicy.actionFor(readiness.access)
    LightPage(
        onBack = actions.onBack,
        modifier = modifier,
        bottom = {
            when {
                permissionAction == PermissionAction.REQUEST -> RunNotePrimaryButton(
                    text = "允许使用精确位置",
                    onClick = actions.onRequestPermission,
                    modifier = Modifier.testTag("record_request_permission"),
                )
                permissionAction == PermissionAction.OPEN_APP_SETTINGS -> RunNotePrimaryButton(
                    text = "打开应用权限设置",
                    onClick = actions.onOpenAppSettings,
                    modifier = Modifier.testTag("record_open_app_settings"),
                )
                !readiness.locationEnabled -> RunNotePrimaryButton(
                    text = "打开定位服务",
                    onClick = actions.onOpenLocationSettings,
                    modifier = Modifier.testTag("record_open_location_settings"),
                )
                else -> RunNotePrimaryButton(
                    text = "开始跑步",
                    onClick = actions.onStart,
                    enabled = readiness.canStart,
                    modifier = Modifier.testTag("record_start"),
                )
            }
        },
    ) {
        ReceiptSectionHeader(eyebrow = "PRE-RUN CHECK · 准备开跑", title = "GPS 记录", showTopRule = false)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RunNoteTheme.shapes.well)
                .background(colors.surfaceWell)
                .border(RunNoteTheme.borders.hairline, colors.borderDefault, RunNoteTheme.shapes.well)
                .padding(RunNoteTheme.spacing.space4),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
        ) {
            Text("定位精度 · GPS", style = RunNoteTheme.typography.eyebrowMono, color = colors.textMuted)
            Text(
                text = preRunHeadline(readiness.access, readiness.locationEnabled, screen.gps),
                style = RunNoteTheme.typography.figure,
                color = colors.textDefault,
                modifier = Modifier
                    .testTag("record_gps_headline")
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
            Text(
                text = preRunDetail(readiness.access, readiness.locationEnabled, screen.gps),
                style = RunNoteTheme.typography.labelSemibold,
                color = colors.brandPrimary,
            )
        }
        Column {
            LedgerRow(label = "定位方式", value = "手机 GPS · 前台服务", valueMaxLines = Int.MAX_VALUE)
            LedgerRow(
                label = "网络与同步",
                value = if (state.online) "在线 · 结束后自动上传" else "离线 · 联网后自动上传",
                valueMaxLines = Int.MAX_VALUE,
                modifier = Modifier.testTag("record_network_row").semantics(mergeDescendants = true) {},
            )
            LedgerRow(label = "通知", value = if (readiness.notificationsGranted) "已允许" else "未允许", valueMaxLines = Int.MAX_VALUE)
        }
        PermissionNotice(readiness.access)
        if (readiness.access == LocationAccess.GRANTED && !readiness.locationEnabled) {
            RunNoteFeedbackState(
                title = "定位服务已关闭",
                tone = FeedbackTone.Error,
                detail = "打开系统定位后才能搜索 GPS 并开始记录。",
                modifier = Modifier.testTag("record_location_disabled"),
            )
        }
        if (!readiness.notificationsGranted) {
            RunNoteStatusStrip(
                message = "通知未开启：记录照常进行，但通知栏不会显示用时和暂停按钮。",
                tone = StatusStripTone.Warning,
                modifier = Modifier.testTag("record_notifications_denied"),
            )
        }
        if (readiness.batterySaverLimitsGps) {
            RunNoteStatusStrip(
                message = "省电模式会在熄屏后限制 GPS，轨迹可能中断。跑步时建议关闭省电模式。",
                tone = StatusStripTone.Warning,
                modifier = Modifier.testTag("record_battery_saver"),
            )
        }
        state.error?.let { RunNoteStatusStrip(message = it, tone = StatusStripTone.Error) }
        UploadQueueSection(state, nowWallMs, actions, zone)
    }
}

@Composable
private fun PermissionNotice(access: LocationAccess) {
    val (title, tone, detail) = when (access) {
        LocationAccess.GRANTED -> return
        LocationAccess.NOT_REQUESTED -> Triple(
            "需要精确位置",
            FeedbackTone.Info,
            "记录轨迹需要“确切位置”。只在你开始记录后使用 GPS，通知栏会一直显示“记录中”；不申请后台位置权限。",
        )
        LocationAccess.DENIED_CAN_ASK -> Triple(
            "未获得位置权限",
            FeedbackTone.Error,
            "没有精确位置就无法记录轨迹。RunNote 只在记录期间使用 GPS。",
        )
        LocationAccess.DENIED_PERMANENTLY -> Triple(
            "位置权限已被拒绝",
            FeedbackTone.Error,
            "请在系统设置 > 权限 > 位置中选择“仅在使用该应用时允许”，并打开“使用确切位置”。",
        )
        LocationAccess.APPROXIMATE_CAN_ASK, LocationAccess.APPROXIMATE_SETTINGS -> Triple(
            "只有大致位置",
            FeedbackTone.Error,
            "大致位置的误差有几百米，画不出轨迹。请允许“确切位置”。",
        )
    }
    RunNoteFeedbackState(title = title, tone = tone, detail = detail, modifier = Modifier.testTag("record_permission_notice"))
}

private fun preRunHeadline(access: LocationAccess, enabled: Boolean, gps: GpsSignal): String = when {
    access != LocationAccess.GRANTED -> "未授权"
    !enabled -> "已关闭"
    gps is GpsSignal.Fix -> gps.accuracyM?.let { "±${it.toInt()} m" } ?: "已定位"
    gps is GpsSignal.Weak -> "信号弱"
    else -> "搜索中"
}

private fun preRunDetail(access: LocationAccess, enabled: Boolean, gps: GpsSignal): String = when {
    access != LocationAccess.GRANTED -> "需要精确位置权限"
    !enabled -> "系统定位服务已关闭"
    gps is GpsSignal.Fix -> "GPS 已就绪"
    gps is GpsSignal.Weak -> "可以开始，到开阔处精度会更好"
    else -> "可以先开始，定位后自动记录轨迹"
}

@Composable
private fun FinishedPage(
    screen: RecordScreenState.Finished,
    state: RecordUiState,
    nowWallMs: Long,
    actions: RecordActions,
    modifier: Modifier,
    zone: ZoneId,
) {
    val colors = RunNoteTheme.colors
    LightPage(
        onBack = actions.onDone,
        modifier = modifier,
        bottom = {
            RunNotePrimaryButton(text = "完成", onClick = actions.onDone, modifier = Modifier.testTag("record_done"))
        },
    ) {
        val item = screen.item
        if (screen.outcome is FinishOutcome.NotEnoughPoints || item == null) {
            RunNoteFeedbackState(
                title = "这次没有保存",
                tone = FeedbackTone.Info,
                detail = "没有采集到足够的 GPS 轨迹点（至少 2 个），所以没有可上传的记录。",
                modifier = Modifier.testTag("record_not_saved"),
            )
            return@LightPage
        }
        ReceiptSectionHeader(eyebrow = "SAVED · 已保存", title = "跑步已保存在本机", showTopRule = false)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = formatKm(item.previewDistanceM),
                style = RunNoteTheme.typography.figure,
                color = colors.textDefault,
                modifier = Modifier.testTag("record_saved_distance"),
            )
            Text(
                text = " km",
                style = RunNoteTheme.typography.unitMono,
                color = colors.textMuted,
                modifier = Modifier.padding(bottom = RunNoteTheme.spacing.space2),
            )
        }
        Column {
            LedgerRow(label = "开始", value = formatDayTime(item.startedAtMs, zone), valueMaxLines = Int.MAX_VALUE)
            LedgerRow(label = "用时（本机）", value = formatElapsed(item.activeMs), valueMaxLines = Int.MAX_VALUE)
            LedgerRow(label = "轨迹点", value = "${item.pointCount} 点 · ${item.segmentCount} 段", valueMaxLines = Int.MAX_VALUE)
            if (item.status == UploadStatus.UPLOADED) {
                item.serverDistanceM?.let { LedgerRow(label = "服务端距离", value = "${formatKm(it)} km", valueMaxLines = Int.MAX_VALUE) }
                item.serverElapsedS?.let { LedgerRow(label = "服务端用时", value = formatElapsed((it * 1000).toLong()), valueMaxLines = Int.MAX_VALUE) }
            }
        }
        UploadStatusStrip(item, state.online, nowWallMs, zone, Modifier.testTag("record_saved_upload_status").semantics(mergeDescendants = true) {})
        if (item.status == UploadStatus.FAILED) {
            RunNoteSecondaryButton(
                text = "立即重试上传",
                onClick = { actions.onRetryUpload(item.idempotencyKey) },
                modifier = Modifier.testTag("record_saved_retry"),
            )
        }
        Text(
            text = "本机数字只是预览，距离、用时与配速以服务端计算为准。",
            style = RunNoteTheme.typography.caption,
            color = colors.textMuted,
        )
    }
}

@Composable
private fun UploadStatusStrip(item: UploadItem, online: Boolean, nowWallMs: Long, zone: ZoneId, modifier: Modifier = Modifier) {
    val (message, tone) = uploadStatusText(item, online, nowWallMs, zone)
    RunNoteStatusStrip(message = message, tone = tone, modifier = modifier)
}

fun uploadStatusText(item: UploadItem, online: Boolean, nowWallMs: Long, zone: ZoneId): Pair<String, StatusStripTone> =
    when (item.status) {
        UploadStatus.UPLOADED -> "已上传到 RunNote" to StatusStripTone.Success
        UploadStatus.UPLOADING -> "正在上传…" to StatusStripTone.Warning
        UploadStatus.PENDING ->
            (if (online) "等待上传" else "已保存在本机，联网后自动上传") to StatusStripTone.Warning
        UploadStatus.FAILED -> {
            val reason = item.lastError ?: "上传失败"
            val retryAt = item.nextRetryAtMs
            when {
                item.permanentError -> "上传失败：$reason" to StatusStripTone.Error
                retryAt == null -> reason to StatusStripTone.Error
                !online -> "$reason · 联网后自动重试" to StatusStripTone.Warning
                retryAt <= nowWallMs -> "$reason · 即将重试" to StatusStripTone.Warning
                else -> "$reason · ${formatClock(retryAt, zone)} 自动重试" to StatusStripTone.Warning
            }
        }
    }

@Composable
private fun UploadQueueSection(state: RecordUiState, nowWallMs: Long, actions: RecordActions, zone: ZoneId) {
    if (state.queue.isEmpty()) return
    val colors = RunNoteTheme.colors
    var confirmDelete by rememberSaveable { mutableStateOf<String?>(null) }
    Column(
        modifier = Modifier.testTag("record_upload_queue"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3),
    ) {
        ReceiptSectionHeader(eyebrow = "UPLOAD QUEUE · 上传队列", title = "本机记录")
        state.queue.forEach { item ->
            Column(
                modifier = Modifier.testTag("record_queue_item_${item.idempotencyKey}"),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
            ) {
                Text(
                    text = "${formatDayTime(item.startedAtMs, zone)} · ${formatKm(item.previewDistanceM)} km · ${formatElapsed(item.activeMs)}",
                    style = RunNoteTheme.typography.metaMono,
                    color = colors.textDefault,
                )
                val (message, tone) = uploadStatusText(item, state.online, nowWallMs, zone)
                Text(
                    text = message,
                    style = RunNoteTheme.typography.label,
                    color = when (tone) {
                        StatusStripTone.Error -> colors.statusError
                        StatusStripTone.Warning -> colors.statusWarning
                        StatusStripTone.Success -> colors.statusSuccess
                    },
                    modifier = Modifier.testTag("record_queue_status_${item.idempotencyKey}"),
                )
                if (item.status == UploadStatus.FAILED || item.status == UploadStatus.PENDING) {
                    Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2)) {
                        if (item.status == UploadStatus.FAILED) {
                            QueueAction("重试", "record_queue_retry_${item.idempotencyKey}") { actions.onRetryUpload(item.idempotencyKey) }
                        }
                        QueueAction("删除", "record_queue_delete_${item.idempotencyKey}", danger = true) {
                            confirmDelete = item.idempotencyKey
                        }
                    }
                }
            }
        }
    }
    confirmDelete?.let { key ->
        ConfirmDialog(
            title = "删除这条本机记录？",
            text = "它还没有上传，删除后无法恢复。",
            confirmLabel = "删除",
            onConfirm = {
                confirmDelete = null
                actions.onDeleteUpload(key)
            },
            onDismiss = { confirmDelete = null },
        )
    }
}

@Composable
private fun QueueAction(label: String, tag: String, danger: Boolean = false, onClick: () -> Unit) {
    val colors = RunNoteTheme.colors
    TextButton(
        onClick = onClick,
        modifier = Modifier
            .defaultMinSize(RunNoteTheme.touchTargets.minAndroid, RunNoteTheme.touchTargets.minAndroid)
            .testTag(tag),
    ) {
        Text(label, style = RunNoteTheme.typography.labelSemibold, color = if (danger) colors.statusError else colors.brandPrimary)
    }
}

// ---------------------------------------------------------------------------------------------
// Ink surface: recording, paused, recovered, saving

/**
 * The recording surface. Its weighted spacers centre the figures and push the actions to the
 * bottom of the window; when notices, a narrow window or a large font make the content taller than
 * the window, the spacers collapse and the page scrolls, so no action is ever squeezed or cut off.
 */
@Composable
private fun InkPage(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(RunNoteTheme.colors.surfaceRecording)
            .testTag("record_screen"),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    // Under the scroll the height is unbounded: weights share out what is left of
                    // this minimum, and are zero once the content is taller.
                    .heightIn(min = maxHeight)
                    .padding(horizontal = RunNoteTheme.layout.appPageMarginPhone, vertical = RunNoteTheme.spacing.space2),
                content = content,
            )
        }
    }
}

@Composable
private fun SavingPage(error: String?, onRetry: () -> Unit, modifier: Modifier) {
    val ink = RunNoteTheme.colors.textRecording
    InkPage(modifier) {
        Spacer(Modifier.weight(1f))
        if (error == null) {
            Row(
                modifier = Modifier.fillMaxWidth().testTag("record_saving"),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(color = ink, strokeWidth = RunNoteTheme.borders.rule, modifier = Modifier.size(RunNoteTheme.iconSizes.metric))
                Text("正在保存到本机…", style = RunNoteTheme.typography.cardTitle, color = ink)
            }
        } else {
            // The run and its points are still on the device; saving can be retried once space is freed.
            InkNotice(text = "$error。轨迹仍保存在本机，腾出空间后重试保存。", tag = "record_save_failed")
        }
        Spacer(Modifier.weight(1f))
        if (error != null) {
            InkButton("重试保存", onRetry, Modifier.testTag("record_save_retry"))
        }
    }
}

@Composable
private fun ActivePage(
    screen: RecordScreenState.Active,
    online: Boolean,
    storageError: String?,
    nowElapsedMs: Long,
    actions: RecordActions,
    modifier: Modifier,
    zone: ZoneId,
) {
    val colors = RunNoteTheme.colors
    val ink = colors.textRecording
    val session = screen.session
    val elapsed = session.elapsedMs(nowElapsedMs)
    var confirmFinish by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }

    InkPage(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(actions.onBack, ink)
            Text(
                text = statusLine(session, screen.gps, online),
                style = RunNoteTheme.typography.labelSemibold,
                color = ink,
                modifier = Modifier
                    .weight(1f)
                    .testTag("record_status_line")
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        val accountSwitch = session.interruptReason == InterruptReason.ACCOUNT_SWITCH
        if (session.phase == RecordingPhase.RECOVERED) {
            InkNotice(
                text = buildString {
                    append("记录在 ")
                    append(formatClock(session.recoveredAtWallMs ?: session.lastHeartbeatWallMs, zone).take(5))
                    if (accountSwitch) {
                        append(" 因登录失效、本机登录了其他账号而暂停保存，")
                    } else {
                        append(" 被系统中断，")
                    }
                    append("已保留 ${session.pointCount} 个轨迹点和 ${formatElapsed(session.accumulatedActiveMs)} 用时。")
                    if (!session.segmentLimitReached) append("继续会从当前位置开始新的一段。")
                },
                tag = "record_recovered_notice",
            )
        } else if (session.recoveredAtWallMs != null && session.phase == RecordingPhase.RECORDING) {
            InkNotice(
                text = if (accountSwitch) "记录曾因切换账号暂停，已继续记录；暂停期间没有轨迹。" else "记录曾被系统中断，已继续记录；中断期间没有轨迹。",
                tag = "record_auto_resumed_notice",
            )
        }
        if (session.segmentLimitReached && session.phase != RecordingPhase.RECORDING) {
            InkNotice(
                text = "暂停次数已达上限（${RecordingStateMachine.MAX_SEGMENTS} 段），无法继续这次记录。请结束保存，已记录的轨迹都会保留。",
                tag = "record_segment_limit",
            )
        }
        if (storageError != null) {
            // Points (or a pause) failed to persist: say plainly that the track is not being kept.
            InkNotice(text = "$storageError。新的轨迹点暂时没有保存，记录可能不完整。", tag = "record_storage_error")
        }
        if (session.pointLimitReached) {
            InkNotice(text = "轨迹点已达上限 ${RecordingStateMachine.MAX_POINTS}，请结束本次记录。", tag = "record_point_limit")
        }
        Spacer(Modifier.weight(1f))
        RecordingFigures(session.distanceM, elapsed)
        Spacer(Modifier.height(RunNoteTheme.spacing.space2))
        Text(
            text = "本机预览 · 以服务端计算为准",
            style = RunNoteTheme.typography.caption,
            color = ink,
        )
        Spacer(Modifier.weight(1f))
        when (session.phase) {
            RecordingPhase.RECORDING -> InkButton("暂停", actions.onPause, Modifier.testTag("record_pause"))
            else -> {
                val access = screen.readiness.access
                when {
                    // Resuming would reuse the last segment and bridge the gap: finishing is the only way on.
                    session.segmentLimitReached -> Unit
                    RecordingPermissionPolicy.actionFor(access) == PermissionAction.REQUEST ->
                        InkButton("允许精确位置后继续", actions.onRequestPermission, Modifier.testTag("record_request_permission"))
                    RecordingPermissionPolicy.actionFor(access) == PermissionAction.OPEN_APP_SETTINGS ->
                        InkButton("打开应用权限设置", actions.onOpenAppSettings, Modifier.testTag("record_open_app_settings"))
                    !screen.readiness.locationEnabled ->
                        InkButton("打开定位服务", actions.onOpenLocationSettings, Modifier.testTag("record_open_location_settings"))
                    else -> InkButton("继续", actions.onResume, Modifier.testTag("record_resume"))
                }
                Spacer(Modifier.height(RunNoteTheme.spacing.space3))
                HoldToConfirmButton(
                    text = "长按结束",
                    onConfirmed = actions.onFinish,
                    onTap = { confirmFinish = true },
                    modifier = Modifier.testTag("record_finish"),
                )
                TextButton(
                    onClick = { confirmDiscard = true },
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .defaultMinSize(RunNoteTheme.touchTargets.minAndroid, RunNoteTheme.touchTargets.minAndroid)
                        .testTag("record_discard"),
                ) {
                    Text("放弃这次记录", style = RunNoteTheme.typography.label, color = ink)
                }
            }
        }
    }

    if (confirmFinish) {
        ConfirmDialog(
            title = "结束并保存？",
            text = if (session.pointCount >= 2) {
                "记录会保存在本机，联网后自动上传。"
            } else {
                "还没有足够的 GPS 轨迹点，结束后这次不会保存。"
            },
            confirmLabel = "结束",
            onConfirm = {
                confirmFinish = false
                actions.onFinish()
            },
            onDismiss = { confirmFinish = false },
            confirmTag = "record_finish_confirm",
            danger = false,
        )
    }
    if (confirmDiscard) {
        ConfirmDialog(
            title = "放弃这次记录？",
            text = "已记录的 ${session.pointCount} 个轨迹点会从本机删除，无法恢复。",
            confirmLabel = "放弃",
            onConfirm = {
                confirmDiscard = false
                actions.onDiscard()
            },
            onDismiss = { confirmDiscard = false },
            confirmTag = "record_discard_confirm",
        )
    }
}

fun statusLine(session: RecordingSession, gps: GpsSignal, online: Boolean): String {
    val phase = when (session.phase) {
        RecordingPhase.RECORDING -> "● 记录中"
        RecordingPhase.PAUSED -> "‖ 已暂停"
        RecordingPhase.RECOVERED -> "‖ 记录已恢复"
        RecordingPhase.FINISHING -> "正在保存"
        RecordingPhase.IDLE -> ""
    }
    val parts = mutableListOf(phase)
    if (session.phase == RecordingPhase.RECORDING) parts += gpsStatusLabel(gps)
    if (!online) parts += "离线"
    return parts.joinToString(" · ")
}

@Composable
private fun InkNotice(text: String, tag: String) {
    val ink = RunNoteTheme.colors.textRecording
    Text(
        text = text,
        style = RunNoteTheme.typography.label,
        color = ink,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = RunNoteTheme.spacing.space2)
            .border(RunNoteTheme.borders.hairline, ink, RunNoteTheme.shapes.controlEditorial)
            .padding(RunNoteTheme.spacing.space3)
            .testTag(tag),
    )
}

@Composable
private fun RecordingFigures(distanceM: Double, elapsedMs: Long) {
    val ink = RunNoteTheme.colors.textRecording
    val km = formatKm(distanceM)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val heroSize = fitFontSize(maxWidth, km.length + 1, RunNoteFontSizes.recHeroMax)
        val subSize = fitFontSize(maxWidth * 0.62f, 7, RunNoteFontSizes.recSub)
        Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = km,
                    style = recNumberStyle(heroSize, RunNoteLetterSpacings.rec),
                    color = ink,
                    modifier = Modifier
                        .testTag("record_distance")
                        .semantics { contentDescription = "距离 $km 公里" },
                )
                Text(
                    text = "km",
                    style = recNumberStyle(RunNoteFontSizes.recUnit, RunNoteLetterSpacings.title),
                    color = ink,
                    modifier = Modifier.padding(start = RunNoteTheme.spacing.space1, bottom = RunNoteTheme.spacing.space3),
                )
            }
            FigureRow("用时", formatElapsed(elapsedMs), subSize, "record_elapsed")
            FigureRow("配速", formatPace(elapsedMs, distanceM), subSize, "record_pace")
        }
    }
}

@Composable
private fun FigureRow(label: String, value: String, size: TextUnit, tag: String) {
    val ink = RunNoteTheme.colors.textRecording
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = RunNoteTheme.typography.labelSemibold, color = ink, modifier = Modifier.padding(bottom = RunNoteTheme.spacing.space2))
        Text(
            text = value,
            style = recNumberStyle(size, RunNoteLetterSpacings.recSub),
            color = ink,
            modifier = Modifier.testTag(tag).semantics { contentDescription = "$label $value" },
        )
    }
}

@Composable
private fun fitFontSize(width: Dp, chars: Int, max: TextUnit): TextUnit {
    val density = LocalDensity.current
    // Monospaced digits are about 0.6 em wide.
    val fitted = with(density) { Dp(width.value / (chars * 0.62f)).toSp() }
    return if (fitted.value < max.value) fitted else max
}

private fun recNumberStyle(size: TextUnit, spacing: TextUnit) = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = RunNoteFontWeights.bold,
    fontSize = size,
    lineHeight = size * RunNoteLineHeights.rec,
    letterSpacing = spacing,
    fontFeatureSettings = "tnum",
)

/** The single ink action: 76 dp, full width, high contrast on the recording surface. */
@Composable
private fun InkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = RunNoteTheme.colors
    Button(
        onClick = onClick,
        shape = RunNoteTheme.shapes.controlEditorial,
        colors = ButtonDefaults.buttonColors(containerColor = colors.textRecording, contentColor = colors.surfaceRecording),
        elevation = ButtonDefaults.buttonElevation(RunNoteTheme.elevation.level0, RunNoteTheme.elevation.level0),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = RunNoteTheme.touchTargets.recordAction),
    ) {
        Text(text, style = TextStyle(fontSize = RunNoteFontSizes.recAction, fontWeight = RunNoteFontWeights.bold))
    }
}

/**
 * Finishing is guarded: hold for [holdMillis] (a fill shows progress, then a haptic tick), or tap
 * for a confirmation dialog. Screen readers get the tap path as the button's action.
 */
@Composable
private fun HoldToConfirmButton(
    text: String,
    onConfirmed: () -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    holdMillis: Int = 1_500,
) {
    val ink = RunNoteTheme.colors.textRecording
    val fill = ink.copy(alpha = RunNoteTheme.opacity.glass * 2)
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var completed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(min = RunNoteTheme.touchTargets.minAndroid)
            .defaultMinSize(minHeight = RunNoteTheme.touchTargets.recordAction)
            .clip(RunNoteTheme.shapes.controlEditorial)
            .border(RunNoteTheme.borders.rule, ink, RunNoteTheme.shapes.controlEditorial)
            .drawBehind { drawRect(fill, size = Size(size.width * progress.value, size.height)) }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        completed = false
                        val hold = scope.launch {
                            progress.snapTo(0f)
                            progress.animateTo(1f, tween(holdMillis, easing = LinearEasing))
                            completed = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onConfirmed()
                        }
                        tryAwaitRelease()
                        if (hold.isActive) {
                            hold.cancel()
                            scope.launch { progress.animateTo(0f) }
                        }
                    },
                    onTap = { if (!completed) onTap() },
                )
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = "结束记录") {
                    onTap()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TextStyle(fontSize = RunNoteFontSizes.recAction, fontWeight = RunNoteFontWeights.bold), color = ink)
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmTag: String = "record_dialog_confirm",
    danger: Boolean = true,
) {
    val colors = RunNoteTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = RunNoteTheme.typography.cardTitle) },
        text = { Text(text, style = RunNoteTheme.typography.body) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag(confirmTag)) {
                Text(
                    confirmLabel,
                    style = RunNoteTheme.typography.labelSemibold,
                    color = if (danger) colors.statusError else colors.brandPrimary,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", style = RunNoteTheme.typography.labelSemibold, color = colors.textDefault)
            }
        },
        containerColor = colors.surfacePaper,
    )
}
