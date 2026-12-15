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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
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
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteGlassSegmentBar
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSegmentOption
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.RunNoteGlassBackdropHost
import com.tingchieh.runnote.ui.glass.RunNoteGlassSurface
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidRadius
import com.tingchieh.runnote.ui.theme.generated.RunNoteFontWeights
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
    treadmillModeEnabled: Boolean = false,
    selectedMode: RecordMode = RecordMode.OUTDOOR,
    treadmillState: TreadmillUiState? = null,
    treadmillActions: TreadmillActions = TreadmillActions(),
    accountKey: String = "",
    timezone: String = zone.id,
    newDraftId: () -> String = { java.util.UUID.randomUUID().toString() },
) {
    if (treadmillModeEnabled && treadmillState != null && state.screen is RecordScreenState.PreRun) {
        val pendingReview = treadmillState.pendingReview
        val activeTreadmill = treadmillState.session
        val savedTreadmill = treadmillState.lastSaved
        when {
            pendingReview != null -> {
                TreadmillReviewPage(
                    seed = pendingReview,
                    accountKey = accountKey,
                    timezone = timezone,
                    activeShoes = treadmillState.activeShoes,
                    nowWallMs = nowWallMs,
                    newDraftId = newDraftId,
                    onBack = treadmillActions.onCancelReview,
                    onSubmit = treadmillActions.onSubmitReview,
                    modifier = modifier,
                    zone = zone,
                    isSubmitting = treadmillState.submittingReview,
                )
                return
            }
            activeTreadmill != null -> {
                TreadmillActivePage(
                    session = activeTreadmill,
                    online = state.online,
                    nowElapsedMs = nowElapsedMs,
                    onBack = actions.onBack,
                    actions = treadmillActions,
                    modifier = modifier,
                )
                return
            }
            savedTreadmill != null -> {
                val liveItem = treadmillState.queue.firstOrNull { it.idempotencyKey == savedTreadmill.idempotencyKey } ?: savedTreadmill
                TreadmillSavedPage(
                    item = liveItem,
                    online = state.online,
                    nowWallMs = nowWallMs,
                    onDone = {
                        treadmillActions.onAcknowledgeSaved()
                        actions.onBack()
                    },
                    onRetry = treadmillActions.onRetryUpload,
                    zone = zone,
                    modifier = modifier,
                )
                return
            }
        }
    }
    when (val screen = state.screen) {
        RecordScreenState.Loading -> LightPage(actions.onBack, modifier) {
            Text(
                "正在读取本机记录…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        is RecordScreenState.PreRun -> PreRunPage(
            screen = screen,
            state = state,
            nowWallMs = nowWallMs,
            actions = actions,
            modifier = modifier,
            zone = zone,
            treadmillModeEnabled = treadmillModeEnabled,
            selectedMode = selectedMode,
            treadmillState = treadmillState,
            treadmillActions = treadmillActions,
        )
        is RecordScreenState.Active ->
            if (screen.session.phase == RecordingPhase.FINISHING) {
                SavingPage(state.error, actions.onFinish, modifier)
            } else {
                ActivePage(screen, state.online, state.error, nowElapsedMs, actions, modifier, zone)
            }
        is RecordScreenState.Finished -> FinishedPage(screen, state, nowWallMs, actions, modifier, zone)
        RecordScreenState.ForeignSession -> LightPage(actions.onBack, modifier) {
            NoticeCard(
                title = "本机有另一个账号未结束的记录",
                detail = "为保护隐私，这条记录不会显示，也不会上传到当前账号。登录原账号后可继续或结束它。",
                modifier = Modifier.testTag("record_foreign_session"),
            )
            RunNoteButton(
                text = "返回",
                onClick = actions.onBack,
                emphasis = RunNoteButtonEmphasis.Outlined,
                fullWidth = true,
                modifier = Modifier.defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin),
            )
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
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("record_screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = RunNoteTheme.dimens.topAppBarSmallHeight)
                .padding(horizontal = RunNoteTheme.androidSpacing.space1),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            BackButton(onBack, scheme.onSurface)
            Text(
                text = "开跑",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .readableWidth()
                .padding(horizontal = RunNoteTheme.dimens.pageMarginCompact)
                .padding(bottom = RunNoteTheme.androidSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
            content = content,
        )
        if (bottom != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .readableWidth()
                    .padding(horizontal = RunNoteTheme.dimens.pageMarginCompact, vertical = RunNoteTheme.androidSpacing.space3),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                content = bottom,
            )
        }
    }
}

/** One column, centred, no wider than the reading width on tablets and landscape windows. */
@Composable
private fun Modifier.readableWidth(): Modifier = this
    .wrapContentWidth(Alignment.CenterHorizontally)
    .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle)
    .fillMaxWidth()

/** The one primary action of a light page; [minHeight] sets how much it dominates the page. */
@Composable
private fun PrimaryAction(
    text: String,
    onClick: () -> Unit,
    minHeight: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RunNoteTheme.androidShapes.full,
        elevation = ButtonDefaults.buttonElevation(RunNoteTheme.androidElevation.level0, RunNoteTheme.androidElevation.level0),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeight),
    ) {
        Text(text, style = MaterialTheme.typography.titleLarge)
    }
}

/** A titled explanation. Errors use the fixed status colours and are announced assertively. */
@Composable
private fun NoticeCard(title: String, detail: String, modifier: Modifier = Modifier, isError: Boolean = false) {
    val fixed = RunNoteTheme.fixed
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite },
        shape = RunNoteTheme.androidShapes.medium,
        color = if (isError) fixed.errorContainer else scheme.surfaceContainerHigh,
        contentColor = if (isError) fixed.onErrorContainer else scheme.onSurface,
        border = if (isError) BorderStroke(RunNoteTheme.borders.hairline, fixed.errorBorder) else null,
    ) {
        Column(
            modifier = Modifier.padding(RunNoteTheme.androidSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** One-line status. Warnings stay assertive: they say the run or its upload needs attention. */
@Composable
private fun RecordBanner(message: String, tone: StatusStripTone, modifier: Modifier = Modifier) {
    val urgent = if (tone == StatusStripTone.Warning) {
        Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
    } else {
        Modifier
    }
    RunNoteInlineBanner(
        message = message,
        tone = when (tone) {
            StatusStripTone.Error -> RunNoteBannerTone.Error
            StatusStripTone.Warning -> RunNoteBannerTone.Warning
            StatusStripTone.Success -> RunNoteBannerTone.Success
        },
        modifier = urgent.then(modifier),
    )
}

/** Label and value on one line; the value wraps instead of being cut at large font sizes. */
@Composable
private fun InfoRow(label: String, value: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                .padding(vertical = RunNoteTheme.androidSpacing.space2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurface,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        RunNoteDivider()
    }
}

/** Large figures stop growing at the design system's metric font-scale cap; labels do not. */
@Composable
private fun cappedMetricDensity(): Density {
    val density = LocalDensity.current
    return Density(density.density, density.fontScale.coerceAtMost(RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE))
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
    treadmillModeEnabled: Boolean = false,
    selectedMode: RecordMode = RecordMode.OUTDOOR,
    treadmillState: TreadmillUiState? = null,
    treadmillActions: TreadmillActions = TreadmillActions(),
) {
    val scheme = MaterialTheme.colorScheme
    val readiness = screen.readiness
    val permissionAction = RecordingPermissionPolicy.actionFor(readiness.access)

    val outdoorPrimaryCta: @Composable (Dp) -> Unit = { height ->
        when {
            permissionAction == PermissionAction.REQUEST -> PrimaryAction(
                text = "允许使用精确位置",
                onClick = actions.onRequestPermission,
                minHeight = height,
                modifier = Modifier.testTag("record_request_permission"),
            )
            permissionAction == PermissionAction.OPEN_APP_SETTINGS -> PrimaryAction(
                text = "打开应用权限设置",
                onClick = actions.onOpenAppSettings,
                minHeight = height,
                modifier = Modifier.testTag("record_open_app_settings"),
            )
            !readiness.locationEnabled -> PrimaryAction(
                text = "打开定位服务",
                onClick = actions.onOpenLocationSettings,
                minHeight = height,
                modifier = Modifier.testTag("record_open_location_settings"),
            )
            else -> PrimaryAction(
                text = "开始跑步",
                onClick = actions.onStart,
                minHeight = height,
                enabled = readiness.canStart,
                modifier = Modifier.testTag("record_start"),
            )
        }
    }

    val outdoorBody: @Composable ColumnScope.() -> Unit = {
        RunNoteSectionHeader(title = "GPS 记录")
        RunNoteCard {
            Text("定位精度 · GPS", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            CompositionLocalProvider(LocalDensity provides cappedMetricDensity()) {
                Text(
                    text = preRunHeadline(readiness.access, readiness.locationEnabled, screen.gps),
                    style = RunNoteTheme.androidTypography.metricLarge,
                    color = scheme.onSurface,
                    modifier = Modifier
                        .testTag("record_gps_headline")
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Text(
                text = preRunDetail(readiness.access, readiness.locationEnabled, screen.gps),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        Column {
            InfoRow(label = "定位方式", value = "手机 GPS · 前台服务")
            InfoRow(
                label = "网络与同步",
                value = if (state.online) "在线 · 结束后自动上传" else "离线 · 联网后自动上传",
                modifier = Modifier.testTag("record_network_row").semantics(mergeDescendants = true) {},
            )
            InfoRow(label = "通知", value = if (readiness.notificationsGranted) "已允许" else "未允许")
        }
        PermissionNotice(readiness.access)
        if (readiness.access == LocationAccess.GRANTED && !readiness.locationEnabled) {
            NoticeCard(
                title = "定位服务已关闭",
                detail = "打开系统定位后才能搜索 GPS 并开始记录。",
                isError = true,
                modifier = Modifier.testTag("record_location_disabled"),
            )
        }
        if (!readiness.notificationsGranted) {
            RecordBanner(
                message = "通知未开启：记录照常进行，但通知栏不会显示用时和暂停按钮。",
                tone = StatusStripTone.Warning,
                modifier = Modifier.testTag("record_notifications_denied"),
            )
        }
        if (readiness.batterySaverLimitsGps) {
            RecordBanner(
                message = "省电模式会在熄屏后限制 GPS，轨迹可能中断。跑步时建议关闭省电模式。",
                tone = StatusStripTone.Warning,
                modifier = Modifier.testTag("record_battery_saver"),
            )
        }
        state.error?.let { RecordBanner(message = it, tone = StatusStripTone.Error) }
        UploadQueueSection(state, nowWallMs, actions, zone)
    }

    if (!treadmillModeEnabled) {
        LightPage(
            onBack = actions.onBack,
            modifier = modifier,
            bottom = { outdoorPrimaryCta(RunNoteTheme.dimens.recordPrimaryPrepare) },
            content = outdoorBody,
        )
        return
    }

    val scrollState = rememberScrollState()
    val glassTier = RunNoteTheme.glassTier
    val modeOptions = remember {
        listOf(
            RunNoteSegmentOption(RecordMode.OUTDOOR, "户外 GPS", "record_mode_outdoor"),
            RunNoteSegmentOption(RecordMode.TREADMILL, "跑步机", "record_mode_treadmill"),
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("record_screen"),
    ) {
        RunNoteGlassBackdropHost(
            modifier = Modifier.fillMaxSize(),
            invalidationSignal = { scrollState.value + if (selectedMode == RecordMode.TREADMILL) 10_000 else 0 },
            captureEnabled = glassTier.usesLiveBackdrop,
            backdropContent = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(scheme.surface),
                ) {
                    TreadmillHeaderTrackWash(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RunNoteTheme.dimens.bottomSheetPeekHeight + RunNoteTheme.androidSpacing.space10),
                    )
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = RunNoteTheme.dimens.topAppBarSmallHeight)
                                .padding(horizontal = RunNoteTheme.androidSpacing.space2),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                        ) {
                            TreadmillGlassIconButton(
                                iconRes = R.drawable.ic_rn_chevron_left,
                                contentDescription = "返回",
                                onClick = actions.onBack,
                                modifier = Modifier.testTag("record_back"),
                            )
                            Text(
                                text = "开跑",
                                style = MaterialTheme.typography.titleLarge,
                                color = scheme.onSurface,
                                modifier = Modifier.semantics { heading() },
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(scrollState)
                                .readableWidth()
                                .padding(horizontal = RunNoteTheme.dimens.pageMarginCompact)
                                .padding(
                                    top = RunNoteTheme.androidSpacing.space1,
                                    bottom = RunNoteTheme.dimens.bottomSheetPeekHeight + RunNoteTheme.androidSpacing.space12,
                                ),
                            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
                        ) {
                            RunNoteGlassSegmentBar(
                                options = modeOptions,
                                selectedValue = selectedMode,
                                onSelect = treadmillActions.onSelectMode,
                            )
                            if (selectedMode == RecordMode.TREADMILL && treadmillState != null) {
                                TreadmillPreRunContent(
                                    treadmill = treadmillState,
                                    online = state.online,
                                    nowWallMs = nowWallMs,
                                    actions = treadmillActions,
                                    zone = zone,
                                )
                                UploadQueueSection(state, nowWallMs, actions, zone)
                            } else {
                                outdoorBody()
                                if (treadmillState != null && treadmillState.queue.isNotEmpty()) {
                                    TreadmillUploadQueueSection(
                                        items = treadmillState.queue,
                                        online = state.online,
                                        nowWallMs = nowWallMs,
                                        actions = treadmillActions,
                                        zone = zone,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            overlayContent = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = RunNoteTheme.dimens.pageMarginCompact,
                            vertical = RunNoteTheme.androidSpacing.space3,
                        ),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (selectedMode == RecordMode.TREADMILL) {
                        TreadmillPreRunBottomDock(
                            onStartTimer = treadmillActions.onStartTimer,
                            onQuickLog = treadmillActions.onQuickLog,
                            modifier = Modifier.widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle),
                        )
                    } else {
                        RunNoteGlassSurface(
                            recipe = GlassRecipe.Dock,
                            shape = RunNoteTheme.androidShapes.extraLarge,
                            baseColor = RunNoteCardDefaults.containerColor(),
                            shadowElevation = RunNoteTheme.androidElevation.level3,
                            cornerRadiusHint = RunNoteAndroidRadius.extraLarge,
                            modifier = Modifier
                                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle)
                                .fillMaxWidth(),
                        ) {
                            Box(modifier = Modifier.padding(RunNoteTheme.androidSpacing.space2)) {
                                outdoorPrimaryCta(RunNoteTheme.dimens.fabExtendedHeight)
                            }
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun PermissionNotice(access: LocationAccess) {
    val (title, isError, detail) = when (access) {
        LocationAccess.GRANTED -> return
        LocationAccess.NOT_REQUESTED -> Triple(
            "需要精确位置",
            false,
            "记录轨迹需要“确切位置”。只在你开始记录后使用 GPS，通知栏会一直显示“记录中”；不申请后台位置权限。",
        )
        LocationAccess.DENIED_CAN_ASK -> Triple(
            "未获得位置权限",
            true,
            "没有精确位置就无法记录轨迹。RunNote 只在记录期间使用 GPS。",
        )
        LocationAccess.DENIED_PERMANENTLY -> Triple(
            "位置权限已被拒绝",
            true,
            "请在系统设置 > 权限 > 位置中选择“仅在使用该应用时允许”，并打开“使用确切位置”。",
        )
        LocationAccess.APPROXIMATE_CAN_ASK, LocationAccess.APPROXIMATE_SETTINGS -> Triple(
            "只有大致位置",
            true,
            "大致位置的误差有几百米，画不出轨迹。请允许“确切位置”。",
        )
    }
    NoticeCard(title = title, detail = detail, isError = isError, modifier = Modifier.testTag("record_permission_notice"))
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
    val scheme = MaterialTheme.colorScheme
    LightPage(
        onBack = actions.onDone,
        modifier = modifier,
        bottom = {
            PrimaryAction(
                text = "完成",
                onClick = actions.onDone,
                minHeight = RunNoteTheme.dimens.fabExtendedHeight,
                modifier = Modifier.testTag("record_done"),
            )
        },
    ) {
        val item = screen.item
        if (screen.outcome is FinishOutcome.NotEnoughPoints || item == null) {
            NoticeCard(
                title = "这次没有保存",
                detail = "没有采集到足够的 GPS 轨迹点（至少 2 个），所以没有可上传的记录。",
                modifier = Modifier.testTag("record_not_saved"),
            )
            return@LightPage
        }
        RunNoteSectionHeader(title = "跑步已保存在本机")
        Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1)) {
            CompositionLocalProvider(LocalDensity provides cappedMetricDensity()) {
                Text(
                    text = formatKm(item.previewDistanceM),
                    style = RunNoteTheme.androidTypography.metricHero,
                    color = scheme.onSurface,
                    modifier = Modifier.alignByBaseline().testTag("record_saved_distance"),
                )
            }
            Text(
                text = "km",
                style = RunNoteTheme.androidTypography.unitHero,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.alignByBaseline(),
            )
        }
        Column {
            InfoRow(label = "开始", value = formatDayTime(item.startedAtMs, zone))
            InfoRow(label = "用时（本机）", value = formatElapsed(item.activeMs))
            InfoRow(label = "轨迹点", value = "${item.pointCount} 点 · ${item.segmentCount} 段")
            if (item.status == UploadStatus.UPLOADED) {
                item.serverDistanceM?.let {
                    InfoRow(label = "服务端距离", value = CompanionFormatters.formatDistanceKm(it))
                }
                item.serverElapsedS?.let { InfoRow(label = "服务端用时", value = formatElapsed((it * 1000).toLong())) }
            }
        }
        UploadStatusStrip(item, state.online, nowWallMs, zone, Modifier.testTag("record_saved_upload_status").semantics(mergeDescendants = true) {})
        if (item.status == UploadStatus.FAILED) {
            RunNoteButton(
                text = "立即重试上传",
                onClick = { actions.onRetryUpload(item.idempotencyKey) },
                emphasis = RunNoteButtonEmphasis.Outlined,
                fullWidth = true,
                modifier = Modifier
                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                    .testTag("record_saved_retry"),
            )
        }
        Text(
            text = "本机数字只是预览，距离、用时与配速以服务端计算为准。",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UploadStatusStrip(item: UploadItem, online: Boolean, nowWallMs: Long, zone: ZoneId, modifier: Modifier = Modifier) {
    val (message, tone) = uploadStatusText(item, online, nowWallMs, zone)
    RecordBanner(message = message, tone = tone, modifier = modifier)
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
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    var confirmDelete by rememberSaveable { mutableStateOf<String?>(null) }
    Column(
        modifier = Modifier.testTag("record_upload_queue"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
    ) {
        RunNoteSectionHeader(title = "本机记录")
        state.queue.forEach { item ->
            Column(
                modifier = Modifier.testTag("record_queue_item_${item.idempotencyKey}"),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Text(
                    text = "${formatDayTime(item.startedAtMs, zone)} · ${formatKm(item.previewDistanceM)} km · ${formatElapsed(item.activeMs)}",
                    style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurface,
                )
                val (message, tone) = uploadStatusText(item, state.online, nowWallMs, zone)
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (tone) {
                        StatusStripTone.Error -> fixed.error
                        StatusStripTone.Warning -> fixed.warning
                        StatusStripTone.Success -> fixed.success
                    },
                    modifier = Modifier.testTag("record_queue_status_${item.idempotencyKey}"),
                )
                if (item.status == UploadStatus.FAILED || item.status == UploadStatus.PENDING) {
                    Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                        if (item.status == UploadStatus.FAILED) {
                            QueueAction("重试", "record_queue_retry_${item.idempotencyKey}") { actions.onRetryUpload(item.idempotencyKey) }
                        }
                        QueueAction("删除", "record_queue_delete_${item.idempotencyKey}", danger = true) {
                            confirmDelete = item.idempotencyKey
                        }
                    }
                }
                RunNoteDivider()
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
    RunNoteButton(
        text = label,
        onClick = onClick,
        emphasis = RunNoteButtonEmphasis.Text,
        danger = danger,
        modifier = Modifier
            .defaultMinSize(RunNoteTheme.dimens.touchMin, RunNoteTheme.dimens.touchMin)
            .testTag(tag),
    )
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
            .background(RunNoteTheme.fixed.recordingSurface)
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
                    .readableWidth()
                    .padding(horizontal = RunNoteTheme.dimens.pageMarginCompact, vertical = RunNoteTheme.androidSpacing.space2),
                content = content,
            )
        }
    }
}

@Composable
private fun SavingPage(error: String?, onRetry: () -> Unit, modifier: Modifier) {
    val ink = RunNoteTheme.fixed.onRecording
    InkPage(modifier) {
        Spacer(Modifier.weight(1f))
        if (error == null) {
            Row(
                modifier = Modifier.fillMaxWidth().testTag("record_saving"),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(color = ink, strokeWidth = RunNoteTheme.borders.rule, modifier = Modifier.size(RunNoteTheme.iconSizes.metric))
                Text("正在保存到本机…", style = MaterialTheme.typography.titleMedium, color = ink)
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
    val ink = RunNoteTheme.fixed.onRecording
    val session = screen.session
    val elapsed = session.elapsedMs(nowElapsedMs)
    var confirmFinish by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }

    InkPage(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(actions.onBack, ink)
            Text(
                text = statusLine(session, screen.gps, online),
                style = MaterialTheme.typography.titleMedium,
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
        Spacer(Modifier.height(RunNoteTheme.androidSpacing.space2))
        Text(
            text = "本机预览 · 以服务端计算为准",
            style = MaterialTheme.typography.bodySmall,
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
                Spacer(Modifier.height(RunNoteTheme.androidSpacing.space3))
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
                        .defaultMinSize(RunNoteTheme.dimens.touchMin, RunNoteTheme.dimens.touchMin)
                        .testTag("record_discard"),
                ) {
                    Text("放弃这次记录", style = MaterialTheme.typography.labelLarge, color = ink)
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
    val ink = RunNoteTheme.fixed.onRecording
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = ink,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = RunNoteTheme.androidSpacing.space2)
            .border(RunNoteTheme.borders.rule, ink, RunNoteTheme.androidShapes.medium)
            .padding(RunNoteTheme.androidSpacing.space3)
            .testTag(tag),
    )
}

@Composable
private fun RecordingFigures(distanceM: Double, elapsedMs: Long) {
    val ink = RunNoteTheme.fixed.onRecording
    val km = formatKm(distanceM)
    val figures = cappedMetricDensity()
    val typography = RunNoteTheme.androidTypography
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val heroSize = fitFontSize(figures, maxWidth, km.length + 1, typography.recordHeroMax.fontSize)
        val subSize = fitFontSize(figures, maxWidth * 0.62f, 7, typography.recordSecondaryMax.fontSize)
        Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
            Row {
                CompositionLocalProvider(LocalDensity provides figures) {
                    Text(
                        text = km,
                        style = recNumberStyle(typography.recordHeroMax, heroSize),
                        color = ink,
                        modifier = Modifier
                            .alignByBaseline()
                            .testTag("record_distance")
                            .semantics { contentDescription = "距离 $km 公里" },
                    )
                }
                Text(
                    text = "km",
                    style = typography.unitHero,
                    color = ink,
                    modifier = Modifier.alignByBaseline().padding(start = RunNoteTheme.androidSpacing.space2),
                )
            }
            FigureRow("用时", formatElapsed(elapsedMs), subSize, "record_elapsed")
            FigureRow("配速", formatPace(elapsedMs, distanceM), subSize, "record_pace")
        }
    }
}

@Composable
private fun FigureRow(label: String, value: String, size: TextUnit, tag: String) {
    val ink = RunNoteTheme.fixed.onRecording
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = ink, modifier = Modifier.alignByBaseline())
        CompositionLocalProvider(LocalDensity provides cappedMetricDensity()) {
            Text(
                text = value,
                style = recNumberStyle(RunNoteTheme.androidTypography.recordSecondaryMax, size),
                color = ink,
                modifier = Modifier.alignByBaseline().testTag(tag).semantics { contentDescription = "$label $value" },
            )
        }
    }
}

private fun fitFontSize(density: Density, width: Dp, chars: Int, max: TextUnit): TextUnit {
    // Tabular digits are at most about 0.62 em wide.
    val fitted = with(density) { Dp(width.value / (chars * 0.62f)).toSp() }
    return if (fitted.value < max.value) fitted else max
}

private fun recNumberStyle(token: TextStyle, size: TextUnit) =
    token.copy(fontSize = size, lineHeight = size * RunNoteLineHeights.rec)

/** The label of both large recording actions. */
@Composable
private fun recActionStyle(): TextStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = RunNoteFontWeights.bold)

/** The single ink action: full width, high contrast on the recording surface. */
@Composable
private fun InkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val fixed = RunNoteTheme.fixed
    Button(
        onClick = onClick,
        shape = RunNoteTheme.androidShapes.full,
        colors = ButtonDefaults.buttonColors(containerColor = fixed.onRecording, contentColor = fixed.recordingSurface),
        elevation = ButtonDefaults.buttonElevation(RunNoteTheme.androidElevation.level0, RunNoteTheme.androidElevation.level0),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = RunNoteTheme.dimens.recordPrimaryLive),
    ) {
        Text(text, style = recActionStyle())
    }
}

/**
 * Finishing is guarded: hold for [holdMillis] (a fill shows progress, then a haptic tick), or tap
 * for a confirmation dialog. Screen readers get the tap path as the button's action.
 */
@Composable
internal fun HoldToConfirmButton(
    text: String,
    onConfirmed: () -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    holdMillis: Int = 1_500,
) {
    val ink = RunNoteTheme.fixed.onRecording
    val fill = ink.copy(alpha = RunNoteTheme.opacity.glass * 2)
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var completed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(min = RunNoteTheme.dimens.touchMin)
            .defaultMinSize(minHeight = RunNoteTheme.dimens.recordPrimaryLive)
            .clip(RunNoteTheme.androidShapes.full)
            .border(RunNoteTheme.borders.rule, ink, RunNoteTheme.androidShapes.full)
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
        Text(text, style = recActionStyle(), color = ink)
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
    val fixed = RunNoteTheme.fixed
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag(confirmTag)) {
                Text(
                    confirmLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (danger) fixed.error else fixed.onRecording,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", style = MaterialTheme.typography.titleMedium, color = fixed.onRecording)
            }
        },
        shape = RunNoteTheme.androidShapes.extraLarge,
        containerColor = fixed.recordingSurface,
        titleContentColor = fixed.onRecording,
        textContentColor = fixed.onRecording,
        tonalElevation = RunNoteTheme.androidElevation.level0,
    )
}
