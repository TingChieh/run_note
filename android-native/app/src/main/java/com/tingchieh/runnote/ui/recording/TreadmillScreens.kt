package com.tingchieh.runnote.ui.recording

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeReminder
import com.tingchieh.runnote.recording.ManualActivityDraft
import com.tingchieh.runnote.recording.TreadmillMath
import com.tingchieh.runnote.recording.TreadmillPhase
import com.tingchieh.runnote.recording.TreadmillPrefs
import com.tingchieh.runnote.recording.TreadmillReviewSeed
import com.tingchieh.runnote.recording.TreadmillSession
import com.tingchieh.runnote.recording.TreadmillUploadItem
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteFilterChip
import com.tingchieh.runnote.ui.components.RunNoteGlassSegmentBar
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSegmentOption
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.components.RunNoteTintedStatusPill
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.components.runNotePressScale
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.RunNoteGlassBackdropHost
import com.tingchieh.runnote.ui.glass.RunNoteGlassSurface
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidRadius
import com.tingchieh.runnote.ui.theme.generated.RunNoteLineHeights
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

enum class RecordMode {
    OUTDOOR,
    TREADMILL,
}

data class TreadmillUiState(
    val session: TreadmillSession? = null,
    val prefs: TreadmillPrefs = TreadmillPrefs(),
    val pendingReview: TreadmillReviewSeed? = null,
    val lastSaved: TreadmillUploadItem? = null,
    val queue: List<TreadmillUploadItem> = emptyList(),
    val activeShoes: List<ShoeItem> = emptyList(),
    val submittingReview: Boolean = false,
    val error: String? = null,
)

class TreadmillActions(
    val onSelectMode: (RecordMode) -> Unit = {},
    val onStartTimer: () -> Unit = {},
    val onQuickLog: () -> Unit = {},
    val onPause: () -> Unit = {},
    val onResume: () -> Unit = {},
    val onSpeedChange: (Double?) -> Unit = {},
    val onInclineChange: (Double?) -> Unit = {},
    val onFinishToReview: () -> Unit = {},
    val onDiscardSession: () -> Unit = {},
    val onCancelReview: () -> Unit = {},
    val onSubmitReview: (ManualActivityDraft) -> Unit = {},
    val onAcknowledgeSaved: () -> Unit = {},
    val onRetryUpload: (String) -> Unit = {},
    val onDeleteUpload: (String) -> Unit = {},
)

/** Pre-run indoor treadmill content rendered inside the PreRunPage scroll body. */
@Composable
internal fun TreadmillPreRunContent(
    treadmill: TreadmillUiState,
    online: Boolean,
    nowWallMs: Long,
    actions: TreadmillActions,
    zone: ZoneId,
) {
    val scheme = MaterialTheme.colorScheme
    RunNoteSectionHeader(title = "室内跑步机")
    RunNoteCard(modifier = Modifier.testTag("treadmill_prerun_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                modifier = Modifier.weight(1f),
            ) {
                Surface(
                    shape = RunNoteTheme.androidShapes.full,
                    color = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer,
                    modifier = Modifier.size(RunNoteTheme.dimens.smallFabSize),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        TreadmillVectorGlyph(
                            tint = scheme.primary,
                            modifier = Modifier.size(RunNoteTheme.iconSizes.metric),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.borders.rule)) {
                    Text(
                        text = "室内跑步机",
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "免 GPS，跑完按表盘校准",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            RunNoteTintedStatusPill(
                text = "免定位",
                tone = scheme.primary,
                modifier = Modifier.testTag("treadmill_no_gps_pill"),
            )
        }
        Spacer(Modifier.height(RunNoteTheme.androidSpacing.space2))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            BentoMetricWell(
                label = "上次坡度",
                value = treadmill.prefs.lastInclinePct?.let { TreadmillMath.formatInclinePct(it) } ?: "1.0%",
                modifier = Modifier.weight(1f),
            )
            BentoMetricWell(
                label = "上次速度",
                value = treadmill.prefs.lastSpeedKmh?.let { "${TreadmillMath.formatSpeedKmh(it)} km/h" } ?: "未设置",
                modifier = Modifier.weight(1f),
            )
        }
    }

    RunNoteCard {
        TreadmillInfoRow(label = "定位权限", value = "不需要 · 省电", highlight = true)
        TreadmillInfoRow(
            label = "网络与同步",
            value = if (online) "在线 · 保存后自动上传" else "离线 · 联网后自动上传",
        )
        TreadmillInfoRow(label = "切后台 / 锁屏", value = "继续准确计时")
        TreadmillInfoRow(label = "默认分类", value = ManualActivityDraft.DEFAULT_TREADMILL_CATEGORY, showDivider = false)
    }

    treadmill.error?.let { err ->
        RunNoteInlineBanner(message = err, tone = RunNoteBannerTone.Error)
    }

    TreadmillUploadQueueSection(
        items = treadmill.queue,
        online = online,
        nowWallMs = nowWallMs,
        actions = actions,
        zone = zone,
    )
}

/** Floating Liquid Glass bottom action dock for PreRun treadmill mode. */
@Composable
internal fun TreadmillPreRunBottomDock(
    onStartTimer: () -> Unit,
    onQuickLog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    RunNoteGlassSurface(
        recipe = GlassRecipe.Dock,
        shape = RunNoteTheme.androidShapes.extraLarge,
        baseColor = RunNoteCardDefaults.containerColor(),
        shadowElevation = RunNoteTheme.androidElevation.level3,
        cornerRadiusHint = RunNoteAndroidRadius.extraLarge,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunNoteTheme.androidSpacing.space2),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            Button(
                onClick = onStartTimer,
                shape = RunNoteTheme.androidShapes.full,
                elevation = ButtonDefaults.buttonElevation(
                    RunNoteTheme.androidElevation.level0,
                    RunNoteTheme.androidElevation.level0,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = RunNoteTheme.dimens.fabExtendedHeight)
                    .testTag("treadmill_start"),
            ) {
                Text("开始跑步机计时", style = MaterialTheme.typography.titleMedium)
            }
            RunNoteButton(
                text = "跑完了？直接记一笔",
                onClick = onQuickLog,
                emphasis = RunNoteButtonEmphasis.Tonal,
                fullWidth = true,
                modifier = Modifier
                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                    .testTag("treadmill_quick_log"),
            )
        }
    }
}

/**
 * High-contrast live indoor treadmill timer screen (`recordingSurface` / `onRecording` ≥ 15:1).
 * Base surface, primary digits, and action buttons stay strictly solid and wallpaper-independent;
 * optional speed/incline tracks bloom a transient crystal Loupe only while pressed or dragged.
 */
@Composable
internal fun TreadmillActivePage(
    session: TreadmillSession,
    online: Boolean,
    nowElapsedMs: Long,
    onBack: () -> Unit,
    actions: TreadmillActions,
    modifier: Modifier = Modifier,
) {
    val fixed = RunNoteTheme.fixed
    val ink = fixed.onRecording
    val surface = fixed.recordingSurface
    val accent = fixed.mapRoute
    val inclineTone = fixed.wellbeingEnergy
    val elapsedMs = session.elapsedMs(nowElapsedMs)
    val estDistanceM = session.estimatedDistanceM(nowElapsedMs)
    var keepAwake by rememberSaveable(session.sessionId) { mutableStateOf(true) }
    var confirmFinish by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }

    val view = LocalView.current
    DisposableEffect(view, keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }

    val reduceMotion = RunNoteTheme.reduceMotion
    val isRecording = session.phase == TreadmillPhase.RECORDING
    val isPaused = !isRecording
    val pausedMorph by animateFloatAsState(
        targetValue = if (isPaused) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "tm_pause_morph",
    )
    val heroInkAlpha by animateFloatAsState(
        targetValue = if (isPaused) 0.78f else 1f,
        animationSpec = if (reduceMotion) snap() else tween(220),
        label = "tm_hero_ink_alpha",
    )
    val statusText = buildString {
        append(
            when (session.phase) {
                TreadmillPhase.RECORDING -> "跑步机计时"
                TreadmillPhase.PAUSED -> "跑步机已暂停"
                TreadmillPhase.RECOVERED -> "计时已恢复"
            },
        )
        if (!online) append(" · 离线")
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(surface)
            .testTag("treadmill_active_screen"),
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
                    .heightIn(min = maxHeight)
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle)
                    .fillMaxWidth()
                    .padding(
                        horizontal = RunNoteTheme.dimens.pageMarginCompact,
                        vertical = RunNoteTheme.androidSpacing.space2,
                    ),
            ) {
                // Top bar: back + crisp vector phase badge + refined keep-screen-on pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    androidx.compose.material3.IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .defaultMinSize(RunNoteTheme.touchTargets.minAndroid, RunNoteTheme.touchTargets.minAndroid)
                            .testTag("treadmill_active_back"),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_rn_chevron_left),
                            contentDescription = "返回",
                            tint = ink,
                            modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .testTag("treadmill_status_line")
                            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    ) {
                        TreadmillPhaseIndicatorBadge(
                            isRecording = isRecording,
                            accent = accent,
                            pausedTone = inclineTone,
                            ink = ink,
                            surface = surface,
                        )
                        AnimatedContent(
                            targetState = statusText,
                            transitionSpec = {
                                if (reduceMotion) {
                                    fadeIn(snap()) togetherWith fadeOut(snap())
                                } else {
                                    (fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 3 }) togetherWith
                                        (fadeOut(tween(120)) + slideOutVertically(tween(140)) { -it / 3 })
                                }
                            },
                            label = "tm_status_text",
                        ) { label ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    val keepAwakeInteraction = remember { MutableInteractionSource() }
                    val keepAwakeBg by animateColorAsState(
                        targetValue = if (keepAwake) lerp(surface, accent, 0.13f) else lerp(surface, ink, 0.05f),
                        animationSpec = if (reduceMotion) snap() else tween(180),
                        label = "tm_keep_awake_bg",
                    )
                    val keepAwakeBorder by animateColorAsState(
                        targetValue = if (keepAwake) accent.copy(alpha = 0.34f) else lerp(surface, ink, 0.16f),
                        animationSpec = if (reduceMotion) snap() else tween(180),
                        label = "tm_keep_awake_border",
                    )
                    val keepAwakeInk by animateColorAsState(
                        targetValue = if (keepAwake) ink else ink.copy(alpha = 0.62f),
                        animationSpec = if (reduceMotion) snap() else tween(180),
                        label = "tm_keep_awake_ink",
                    )
                    Surface(
                        onClick = { keepAwake = !keepAwake },
                        interactionSource = keepAwakeInteraction,
                        shape = RunNoteTheme.androidShapes.full,
                        color = keepAwakeBg,
                        contentColor = keepAwakeInk,
                        border = BorderStroke(RunNoteTheme.borders.hairline, keepAwakeBorder),
                        modifier = Modifier
                            .defaultMinSize(minHeight = RunNoteTheme.dimens.topBarPillHeight)
                            .runNotePressScale(keepAwakeInteraction, pressedScale = 0.96f)
                            .testTag("treadmill_keep_awake"),
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = RunNoteTheme.androidSpacing.space3,
                                vertical = RunNoteTheme.androidSpacing.space1,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                        ) {
                            TreadmillKeepAwakeGlyph(
                                awake = keepAwake,
                                tint = if (keepAwake) accent else keepAwakeInk,
                                modifier = Modifier.size(RunNoteTheme.androidSpacing.space3 + RunNoteTheme.borders.rule),
                            )
                            Text(
                                text = if (keepAwake) "常亮" else "常亮关",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = keepAwakeInk,
                            )
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                // Hero elapsed timer
                val elapsedText = formatElapsed(elapsedMs)
                val density = LocalDensity.current
                val capped = Density(density.density, density.fontScale.coerceAtMost(RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "已用时",
                        style = MaterialTheme.typography.labelLarge,
                        color = ink.copy(alpha = 0.72f),
                    )
                    Spacer(Modifier.height(RunNoteTheme.androidSpacing.space1))
                    CompositionLocalProvider(LocalDensity provides capped) {
                        Text(
                            text = elapsedText,
                            style = RunNoteTheme.androidTypography.recordHeroMax.copy(
                                lineHeight = RunNoteTheme.androidTypography.recordHeroMax.fontSize * RunNoteLineHeights.rec,
                            ),
                            color = ink.copy(alpha = heroInkAlpha),
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .testTag("treadmill_elapsed")
                                .semantics { contentDescription = "已用时 $elapsedText" },
                        )
                    }
                }

                Spacer(Modifier.height(RunNoteTheme.androidSpacing.space4))

                // Honest reference readout strip
                Surface(
                    shape = RunNoteTheme.androidShapes.medium,
                    color = ink.copy(alpha = 0.06f),
                    contentColor = ink,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = RunNoteTheme.androidSpacing.space4,
                                vertical = RunNoteTheme.androidSpacing.space3,
                            ),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (session.currentSpeedKmh != null || estDistanceM != null) {
                            Text(
                                text = "参考配速 ${TreadmillMath.paceFromSpeedKmh(session.currentSpeedKmh)}",
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                color = ink,
                            )
                            Text(
                                text = estDistanceM?.let { "估算 ≈ ${formatKm(it)} km" } ?: "—",
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                color = ink,
                                modifier = Modifier.testTag("treadmill_estimated_distance"),
                            )
                        } else {
                            Text(
                                text = "跑完按跑步机屏幕校准距离",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ink.copy(alpha = 0.78f),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(RunNoteTheme.androidSpacing.space5))

                // Speed tactile liquid track + step buttons (blooms crystal Loupe only on touch/drag)
                val speed = session.currentSpeedKmh
                val speedSpan = (TreadmillMath.SLIDER_SPEED_MAX - TreadmillMath.SLIDER_SPEED_MIN).toFloat()
                val speedFrac = if (speed == null) {
                    0f
                } else {
                    ((speed.toFloat() - TreadmillMath.SLIDER_SPEED_MIN.toFloat()) / speedSpan).coerceIn(0f, 1f)
                }
                TreadmillLiveControlRow(
                    title = "当前速度",
                    valueText = speed?.let { "${TreadmillMath.formatSpeedKmh(it)} km/h" } ?: "未设置",
                    readoutText = speed?.let { "${TreadmillMath.formatSpeedKmh(it)} km/h · ${TreadmillMath.paceFromSpeedKmh(it)}" },
                    fraction = speedFrac,
                    tone = accent,
                    ink = ink,
                    surface = surface,
                    steps = 34,
                    onDecrement = {
                        val base = speed ?: 8.5
                        actions.onSpeedChange(TreadmillMath.clampSpeedKmh(base - 0.5))
                    },
                    onIncrement = {
                        val base = speed ?: 8.0
                        actions.onSpeedChange(TreadmillMath.clampSpeedKmh(base + 0.5))
                    },
                    onFraction = { f ->
                        val next = TreadmillMath.SLIDER_SPEED_MIN + f * speedSpan
                        actions.onSpeedChange(TreadmillMath.clampSpeedKmh(next))
                    },
                    decrementTag = "treadmill_speed_dec",
                    incrementTag = "treadmill_speed_inc",
                    sliderTag = "treadmill_speed_slider",
                )

                Spacer(Modifier.height(RunNoteTheme.androidSpacing.space4))

                // Incline tactile liquid track + step buttons
                val incline = session.currentInclinePct ?: 0.0
                val inclineSpan = (TreadmillMath.SLIDER_INCLINE_MAX - TreadmillMath.SLIDER_INCLINE_MIN).toFloat()
                val inclineFrac = ((incline.toFloat() - TreadmillMath.SLIDER_INCLINE_MIN.toFloat()) / inclineSpan).coerceIn(0f, 1f)
                TreadmillLiveControlRow(
                    title = "当前坡度",
                    valueText = TreadmillMath.formatInclinePct(incline),
                    readoutText = "坡度 ${TreadmillMath.formatInclinePct(incline)}",
                    fraction = inclineFrac,
                    tone = inclineTone,
                    ink = ink,
                    surface = surface,
                    steps = 30,
                    onDecrement = { actions.onInclineChange(TreadmillMath.clampInclinePct(incline - 0.5)) },
                    onIncrement = { actions.onInclineChange(TreadmillMath.clampInclinePct(incline + 0.5)) },
                    onFraction = { f ->
                        val next = TreadmillMath.SLIDER_INCLINE_MIN + f * inclineSpan
                        actions.onInclineChange(TreadmillMath.clampInclinePct(next))
                    },
                    decrementTag = "treadmill_incline_dec",
                    incrementTag = "treadmill_incline_inc",
                    sliderTag = "treadmill_incline_slider",
                )

                Spacer(Modifier.weight(1f))

                // Bottom solid high-contrast editorial action dock with seamless pause <-> resume morph
                // and a fixed-height secondary slot so hero clock & sliders never jump vertically.
                val compactFont = density.fontScale < 1.35f
                TreadmillActionTray(ink = ink, surface = surface) {
                    if (compactFont) {
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val totalW = maxWidth
                            val gap = RunNoteTheme.androidSpacing.space2
                            val m = pausedMorph.coerceIn(0f, 1f)
                            val targetPrimaryW = (totalW - gap) * 0.43f
                            val targetFinishW = (totalW - gap - targetPrimaryW).coerceAtLeast(RunNoteTheme.dimens.touchMin)
                            val primaryW = totalW + (targetPrimaryW - totalW) * m
                            val activeGap = gap * m
                            val finishW = (totalW - primaryW - activeGap).coerceAtLeast(RunNoteTheme.androidElevation.level0)
                            val finishAlpha = ((m - 0.16f) / 0.64f).coerceIn(0f, 1f)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TreadmillPrimaryActionPill(
                                    isRecording = isRecording,
                                    reduceMotion = reduceMotion,
                                    onClick = if (isPaused) actions.onResume else actions.onPause,
                                    modifier = Modifier
                                        .width(primaryW)
                                        .testTag(if (isPaused) "treadmill_resume" else "treadmill_pause"),
                                )
                                if (m > 0.01f) {
                                    Spacer(Modifier.width(activeGap))
                                    if (finishW > RunNoteTheme.androidElevation.level0) {
                                        Box(
                                            modifier = Modifier
                                                .width(finishW)
                                                .clip(RunNoteTheme.androidShapes.full)
                                                .graphicsLayer {
                                                    alpha = finishAlpha
                                                    val s = 0.94f + 0.06f * finishAlpha
                                                    scaleY = s
                                                },
                                            contentAlignment = Alignment.CenterEnd,
                                        ) {
                                            TreadmillHoldFinishPill(
                                                text = "长按结束",
                                                accent = accent,
                                                ink = ink,
                                                surface = surface,
                                                onConfirmed = actions.onFinishToReview,
                                                onTap = { confirmFinish = true },
                                                modifier = Modifier
                                                    .requiredWidth(targetFinishW)
                                                    .testTag("treadmill_finish"),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                        ) {
                            TreadmillPrimaryActionPill(
                                isRecording = isRecording,
                                reduceMotion = reduceMotion,
                                onClick = if (isPaused) actions.onResume else actions.onPause,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(if (isPaused) "treadmill_resume" else "treadmill_pause"),
                            )
                            AnimatedVisibility(
                                visible = isPaused,
                                enter = if (reduceMotion) fadeIn(snap()) else expandVertically(spring(dampingRatio = 0.80f, stiffness = 420f)) + fadeIn(tween(180)),
                                exit = if (reduceMotion) fadeOut(snap()) else shrinkVertically(spring(dampingRatio = 0.85f, stiffness = 440f)) + fadeOut(tween(120)),
                            ) {
                                TreadmillHoldFinishPill(
                                    text = "长按结束",
                                    accent = accent,
                                    ink = ink,
                                    surface = surface,
                                    onConfirmed = actions.onFinishToReview,
                                    onTap = { confirmFinish = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("treadmill_finish"),
                                )
                            }
                        }
                    }
                }
                // Reserve a constant bottom slot so pausing/resuming never shifts the timer or sliders.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(RunNoteTheme.dimens.touchMin + RunNoteTheme.androidSpacing.space1),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isPaused,
                        enter = if (reduceMotion) {
                            fadeIn(snap())
                        } else {
                            fadeIn(tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = tween(220))
                        },
                        exit = if (reduceMotion) {
                            fadeOut(snap())
                        } else {
                            fadeOut(tween(140)) + scaleOut(targetScale = 0.94f, animationSpec = tween(140))
                        },
                    ) {
                        TextButton(
                            onClick = { confirmDiscard = true },
                            modifier = Modifier
                                .defaultMinSize(RunNoteTheme.dimens.touchMin, RunNoteTheme.dimens.touchMin)
                                .testTag("treadmill_discard"),
                        ) {
                            Text(
                                text = "放弃这次计时",
                                style = MaterialTheme.typography.labelLarge,
                                color = ink.copy(alpha = 0.62f),
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmFinish) {
        TreadmillInkDialog(
            title = "结束计时并校准距离？",
            text = "下一步可以按跑步机屏幕填写准确距离，确认后再保存。",
            confirmLabel = "去校准",
            onConfirm = {
                confirmFinish = false
                actions.onFinishToReview()
            },
            onDismiss = { confirmFinish = false },
            confirmTag = "treadmill_finish_confirm",
            danger = false,
        )
    }
    if (confirmDiscard) {
        TreadmillInkDialog(
            title = "放弃这次计时？",
            text = "本次已计时的 ${formatElapsed(elapsedMs)} 将被删除，无法恢复。",
            confirmLabel = "放弃",
            onConfirm = {
                confirmDiscard = false
                actions.onDiscardSession()
            },
            onDismiss = { confirmDiscard = false },
            confirmTag = "treadmill_discard_confirm",
            danger = true,
        )
    }
}

@Composable
private fun TreadmillLiveControlRow(
    title: String,
    valueText: String,
    readoutText: String?,
    fraction: Float,
    tone: androidx.compose.ui.graphics.Color,
    ink: androidx.compose.ui.graphics.Color,
    surface: androidx.compose.ui.graphics.Color,
    steps: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onFraction: (Float) -> Unit,
    decrementTag: String,
    incrementTag: String,
    sliderTag: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = ink)
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = ink,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            TreadmillStepCircle(label = "−", desc = "降低$title", ink = ink, surface = surface, onClick = onDecrement, tag = decrementTag)
            val opaqueWell = lerp(surface, ink, 0.07f)
            val opaqueBorder = lerp(surface, ink, 0.16f)
            val opaqueDots = lerp(surface, ink, 0.36f)
            TreadmillLiquidSlider(
                label = title,
                valueText = valueText,
                fraction = fraction,
                tone = tone,
                onFractionChange = onFraction,
                readoutText = readoutText,
                steps = steps,
                wellColor = opaqueWell,
                faceColor = surface,
                borderColor = opaqueBorder,
                dotColorBase = opaqueDots,
                modifier = Modifier
                    .weight(1f)
                    .testTag(sliderTag),
            )
            TreadmillStepCircle(label = "+", desc = "提高$title", ink = ink, surface = surface, onClick = onIncrement, tag = incrementTag)
        }
    }
}

@Composable
private fun TreadmillStepCircle(
    label: String,
    desc: String,
    ink: androidx.compose.ui.graphics.Color,
    surface: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    tag: String,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RunNoteTheme.androidShapes.full,
        color = lerp(surface, ink, 0.045f),
        contentColor = ink,
        border = BorderStroke(RunNoteTheme.borders.hairline, lerp(surface, ink, 0.20f)),
        modifier = Modifier
            .size(RunNoteTheme.dimens.touchMin)
            .runNotePressScale(interactionSource, pressedScale = 0.94f)
            .semantics { contentDescription = desc }
            .testTag(tag),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = ink)
        }
    }
}

/**
 * Shared post-run calibration & quick-log Editorial Bento × Liquid Glass screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TreadmillReviewPage(
    seed: TreadmillReviewSeed,
    accountKey: String,
    timezone: String,
    activeShoes: List<ShoeItem>,
    nowWallMs: Long,
    newDraftId: () -> String,
    onBack: () -> Unit,
    onSubmit: (ManualActivityDraft) -> Unit,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
    isSubmitting: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val isFromTimer = seed.recordingMethod == ManualActivityDraft.METHOD_TIMER
    // Use the exact same effective timezone for initial date/time fields and submitted timestamps
    // so differing device and account timezones never shift the recorded start instant or date.
    val effectiveZone = remember(timezone, zone) {
        runCatching { ZoneId.of(timezone) }.getOrDefault(zone)
    }
    val initialDate = remember(seed, nowWallMs, effectiveZone) {
        val ms = seed.startedAtWallMs ?: nowWallMs
        Instant.ofEpochMilli(ms).atZone(effectiveZone).toLocalDate()
    }
    val initialTime = remember(seed, nowWallMs, effectiveZone) {
        val ms = seed.startedAtWallMs ?: nowWallMs
        Instant.ofEpochMilli(ms).atZone(effectiveZone).toLocalTime().withSecond(0).withNano(0)
    }
    val draftIdempotencyKey = rememberSaveable(seed.sessionId, seed.recordingMethod) {
        seed.sessionId ?: newDraftId()
    }

    var distanceKm by rememberSaveable(seed.sessionId, seed.recordingMethod) {
        mutableDoubleStateOf(seed.initialDistanceKm ?: 5.0)
    }
    var timerSeconds by rememberSaveable(seed.sessionId, seed.recordingMethod) {
        mutableIntStateOf(seed.timerSeconds.coerceAtLeast(1))
    }
    var selectedDateIso by rememberSaveable(seed.sessionId, seed.recordingMethod) {
        mutableStateOf(initialDate.toString())
    }
    var selectedHour by rememberSaveable(seed.sessionId, seed.recordingMethod) {
        mutableIntStateOf(initialTime.hour)
    }
    var selectedMinute by rememberSaveable(seed.sessionId, seed.recordingMethod) {
        mutableIntStateOf(initialTime.minute)
    }
    var inclinePct by rememberSaveable(seed.sessionId, seed.recordingMethod) {
        mutableDoubleStateOf(seed.inclinePct ?: 1.0)
    }
    var selectedShoeId by rememberSaveable(seed.sessionId, seed.recordingMethod) {
        mutableStateOf(seed.shoeId)
    }
    var moreExpanded by rememberSaveable(seed.sessionId, seed.recordingMethod) {
        mutableStateOf(false)
    }
    var titleInput by rememberSaveable(seed.sessionId, seed.recordingMethod) { mutableStateOf("") }
    var categoryInput by rememberSaveable(seed.sessionId, seed.recordingMethod) {
        mutableStateOf(ManualActivityDraft.DEFAULT_TREADMILL_CATEGORY)
    }
    var avgHrInput by rememberSaveable(seed.sessionId, seed.recordingMethod) { mutableStateOf("") }
    var maxHrInput by rememberSaveable(seed.sessionId, seed.recordingMethod) { mutableStateOf("") }
    var caloriesInput by rememberSaveable(seed.sessionId, seed.recordingMethod) { mutableStateOf("") }
    var stepsInput by rememberSaveable(seed.sessionId, seed.recordingMethod) { mutableStateOf("") }
    var notesInput by rememberSaveable(seed.sessionId, seed.recordingMethod) { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    var showDistanceDialog by remember { mutableStateOf(false) }
    var showDurationDialog by remember { mutableStateOf(false) }
    var showDateTimeDialog by remember { mutableStateOf(false) }
    var showInclineDialog by remember { mutableStateOf(false) }

    val distanceM = (distanceKm * 1000.0).coerceAtLeast(10.0)
    val previewSpeed = TreadmillMath.speedKmhFromMetrics(distanceM, timerSeconds.toDouble())
    val previewPace = if (previewSpeed != null) formatPace(timerSeconds * 1000L, distanceM) else "—"
    val scrollState = rememberScrollState()
    val glassTier = RunNoteTheme.glassTier

    val submit: () -> Unit = submitBlock@{
        if (isSubmitting) return@submitBlock
        val avgHr = avgHrInput.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
        val maxHr = maxHrInput.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
        val calories = caloriesInput.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
        val steps = stepsInput.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
        if (avgHrInput.isNotBlank() && (avgHr == null || avgHr !in 1..300)) {
            validationError = "平均心率需为 1–300 的整数"
            return@submitBlock
        }
        if (maxHrInput.isNotBlank() && (maxHr == null || maxHr !in 1..300)) {
            validationError = "最高心率需为 1–300 的整数"
            return@submitBlock
        }
        if (avgHr != null && maxHr != null && avgHr > maxHr) {
            validationError = "平均心率不能高于最高心率"
            return@submitBlock
        }
        if (caloriesInput.isNotBlank() && (calories == null || calories < 0)) {
            validationError = "热量需为非负整数"
            return@submitBlock
        }
        if (stepsInput.isNotBlank() && (steps == null || steps < 0)) {
            validationError = "步数需为非负整数"
            return@submitBlock
        }
        if (distanceKm < TreadmillMath.MIN_DISTANCE_KM || timerSeconds < 1) {
            validationError = "请填写有效的距离和用时"
            return@submitBlock
        }
        validationError = null

        val parsedDate = runCatching { LocalDate.parse(selectedDateIso) }.getOrDefault(initialDate)
        val startZdt = if (isFromTimer && seed.startedAtWallMs != null) {
            Instant.ofEpochMilli(seed.startedAtWallMs).atZone(effectiveZone)
        } else {
            ZonedDateTime.of(parsedDate, LocalTime.of(selectedHour, selectedMinute), effectiveZone)
        }
        val elapsedSec = maxOf(timerSeconds, if (isFromTimer) seed.elapsedSeconds else timerSeconds)
        val endZdt = if (isFromTimer && seed.endedAtWallMs != null) {
            Instant.ofEpochMilli(seed.endedAtWallMs).atZone(effectiveZone)
        } else {
            startZdt.plusSeconds(elapsedSec.toLong())
        }
        val finalTitle = titleInput.trim().takeIf { it.isNotEmpty() }
            ?: TreadmillMath.defaultTreadmillTitle(startZdt.hour)
        val validShoeId = selectedShoeId?.takeIf { id -> activeShoes.isEmpty() || activeShoes.any { it.id == id } }

        onSubmit(
            ManualActivityDraft(
                idempotencyKey = draftIdempotencyKey,
                accountKey = accountKey,
                timezone = timezone,
                title = finalTitle,
                distanceM = TreadmillMath.roundDistanceKm(distanceKm) * 1000.0,
                timerSeconds = timerSeconds.toDouble(),
                elapsedSeconds = elapsedSec.toDouble(),
                activityDate = parsedDate.toString(),
                startedAtIso = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(startZdt),
                endedAtIso = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(endZdt),
                category = categoryInput.trim().ifEmpty { ManualActivityDraft.DEFAULT_TREADMILL_CATEGORY },
                notes = notesInput,
                shoeId = validShoeId,
                caloriesKcal = calories,
                steps = steps,
                avgHeartRateBpm = avgHr,
                maxHeartRateBpm = maxHr,
                mode = ManualActivityDraft.MODE_TREADMILL,
                recordingMethod = seed.recordingMethod,
                inclinePct = inclinePct,
                avgSpeedKmhHint = seed.speedKmhHint ?: previewSpeed,
            ),
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .testTag("treadmill_review_screen"),
    ) {
        RunNoteGlassBackdropHost(
            modifier = Modifier.fillMaxSize(),
            invalidationSignal = { Triple(scrollState.value, moreExpanded, validationError) },
            captureEnabled = glassTier.usesLiveBackdrop,
            backdropContent = {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(scheme.surface),
                ) {
                    // Top bar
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
                            onClick = onBack,
                            modifier = Modifier.testTag("treadmill_review_back"),
                        )
                        Text(
                            text = if (isFromTimer) "核对跑步机记录" else "记一笔跑步机",
                            style = MaterialTheme.typography.titleLarge,
                            color = scheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { heading() },
                        )
                        if (isFromTimer) {
                            RunNoteTintedStatusPill(
                                text = "计时 ${formatElapsed(seed.timerSeconds * 1000L)}",
                                tone = scheme.primary,
                            )
                        }
                    }

                    // Scrollable Editorial Bento form
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .testTag("treadmill_review_scroll")
                            .wrapContentWidth(Alignment.CenterHorizontally)
                            .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle)
                            .fillMaxWidth()
                            .padding(horizontal = RunNoteTheme.dimens.pageMarginCompact)
                            .padding(bottom = RunNoteTheme.dimens.bottomSheetPeekHeight + RunNoteTheme.androidSpacing.space8),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
                    ) {
                        validationError?.let { msg ->
                            RunNoteInlineBanner(message = msg, tone = RunNoteBannerTone.Error)
                        }

                        // 1. Distance Hero Card with interactive ruler dial & Loupe
                        RunNoteCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("屏幕距离", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
                                Text(
                                    text = if (seed.wasEstimated) "已按估算预填，点数字直输" else "滑动刻度或点数字直输",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                NudgeChip(
                                    text = "−0.1",
                                    desc = "减少 0.1 公里",
                                    onClick = { distanceKm = TreadmillMath.roundDistanceKm(distanceKm - 0.1) },
                                    tag = "treadmill_dist_dec",
                                )
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                                    modifier = Modifier
                                        .clip(RunNoteTheme.androidShapes.medium)
                                        .clickable(role = Role.Button) { showDistanceDialog = true }
                                        .padding(
                                            horizontal = RunNoteTheme.androidSpacing.space3,
                                            vertical = RunNoteTheme.androidSpacing.space1,
                                        )
                                        .testTag("treadmill_distance_value"),
                                ) {
                                    Text(
                                        text = String.format(Locale.ROOT, "%.2f", distanceKm),
                                        style = RunNoteTheme.androidTypography.metricLarge,
                                        color = scheme.onSurface,
                                    )
                                    Text(
                                        text = "km",
                                        style = RunNoteTheme.androidTypography.unitHero,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                                NudgeChip(
                                    text = "+0.1",
                                    desc = "增加 0.1 公里",
                                    onClick = { distanceKm = TreadmillMath.roundDistanceKm(distanceKm + 0.1) },
                                    tag = "treadmill_dist_inc",
                                )
                            }

                            TreadmillDistanceRulerDial(
                                distanceKm = distanceKm,
                                onDistanceKmChange = { distanceKm = it },
                            )

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                            ) {
                                listOf(3.0, 5.0, 8.0, 10.0).forEach { km ->
                                    RunNoteFilterChip(
                                        label = "${km.toInt()} km",
                                        selected = kotlin.math.abs(distanceKm - km) < 0.005,
                                        onClick = { distanceKm = km },
                                        modifier = Modifier.testTag("treadmill_dist_preset_${km.toInt()}"),
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                            ) {
                                BentoMetricWell(
                                    label = "平均配速",
                                    value = if (previewPace == "—") "—" else "$previewPace/km",
                                    modifier = Modifier.weight(1f),
                                )
                                BentoMetricWell(
                                    label = "平均速度",
                                    value = previewSpeed?.let { "${TreadmillMath.formatSpeedKmh(it)} km/h" } ?: "—",
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        // 2. Duration & Date Card
                        RunNoteCard {
                            val mins = timerSeconds / 60
                            val secs = timerSeconds % 60
                            val durLabel = when {
                                mins == 0 -> "${secs} 秒"
                                secs == 0 -> "${mins} 分"
                                else -> "${mins} 分 ${secs} 秒"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RunNoteTheme.androidShapes.small)
                                    .clickable(role = Role.Button) { showDurationDialog = true }
                                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                    .testTag("treadmill_duration_row"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("用时", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
                                Text(
                                    text = "$durLabel ›",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.primary,
                                )
                            }

                            val sliderMaxMin = 120f
                            val sliderMinMin = 5f
                            val durFrac = (((timerSeconds / 60f) - sliderMinMin) / (sliderMaxMin - sliderMinMin)).coerceIn(0f, 1f)
                            TreadmillLiquidSlider(
                                label = "用时",
                                valueText = durLabel,
                                fraction = durFrac,
                                tone = RunNoteTheme.fixed.wellbeingSleep,
                                onFractionChange = { f ->
                                    val nextMin = (sliderMinMin + f * (sliderMaxMin - sliderMinMin)).roundToInt().coerceIn(5, 120)
                                    timerSeconds = nextMin * 60
                                },
                                readoutText = "${(timerSeconds / 60)} 分钟",
                                steps = 115,
                                modifier = Modifier.testTag("treadmill_duration_slider"),
                            )

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                            ) {
                                listOf(20, 30, 45, 60).forEach { m ->
                                    RunNoteFilterChip(
                                        label = "$m 分",
                                        selected = timerSeconds == m * 60,
                                        onClick = { timerSeconds = m * 60 },
                                        modifier = Modifier.testTag("treadmill_dur_preset_$m"),
                                    )
                                }
                            }

                            RunNoteDivider()
                            val dateDisplay = remember(selectedDateIso, selectedHour, selectedMinute, nowWallMs, zone) {
                                val today = Instant.ofEpochMilli(nowWallMs).atZone(zone).toLocalDate()
                                val picked = runCatching { LocalDate.parse(selectedDateIso) }.getOrDefault(today)
                                val dayText = when (picked) {
                                    today -> "今天"
                                    today.minusDays(1) -> "昨天"
                                    else -> selectedDateIso
                                }
                                String.format(Locale.ROOT, "%s %02d:%02d", dayText, selectedHour, selectedMinute)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RunNoteTheme.androidShapes.small)
                                    .clickable(role = Role.Button) { showDateTimeDialog = true }
                                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                    .testTag("treadmill_datetime_row"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("日期与时间", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                                Text(
                                    text = "$dateDisplay ›",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.onSurface,
                                )
                            }
                        }

                        // 3. Incline (Glass Segment Bar) & Editorial Shoe Picker Card
                        RunNoteCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RunNoteTheme.androidShapes.small)
                                    .clickable(role = Role.Button) { showInclineDialog = true }
                                    .defaultMinSize(minHeight = RunNoteTheme.dimens.topBarPillHeight)
                                    .testTag("treadmill_incline_row"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("坡度", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
                                Text(
                                    text = "${TreadmillMath.formatInclinePct(inclinePct)} ›",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.primary,
                                )
                            }
                            val inclineOptions = remember {
                                listOf(
                                    RunNoteSegmentOption(0.0, "0%", "treadmill_incline_0"),
                                    RunNoteSegmentOption(1.0, "1.0%", "treadmill_incline_1"),
                                    RunNoteSegmentOption(2.0, "2.0%", "treadmill_incline_2"),
                                    RunNoteSegmentOption(5.0, "5.0%", "treadmill_incline_5"),
                                )
                            }
                            val matchedIncline = inclineOptions
                                .firstOrNull { kotlin.math.abs(it.value - inclinePct) < 0.05 }
                                ?.value
                            RunNoteGlassSegmentBar(
                                options = inclineOptions,
                                selectedValue = matchedIncline,
                                onSelect = { inclinePct = it },
                                surroundingColor = RunNoteCardDefaults.containerColor(),
                            )

                            if (activeShoes.isNotEmpty()) {
                                Spacer(Modifier.height(RunNoteTheme.androidSpacing.space1))
                                RunNoteDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("跑鞋", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
                                    if (selectedShoeId != null) {
                                        Text(
                                            text = "清除",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = scheme.primary,
                                            modifier = Modifier
                                                .clip(RunNoteTheme.androidShapes.small)
                                                .clickable(role = Role.Button) { selectedShoeId = null }
                                                .padding(
                                                    horizontal = RunNoteTheme.androidSpacing.space2,
                                                    vertical = RunNoteTheme.androidSpacing.space1,
                                                )
                                                .testTag("treadmill_shoe_none"),
                                        )
                                    } else {
                                        Text(
                                            text = "选填",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = scheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (activeShoes.size == 1) {
                                    val shoe = activeShoes.first()
                                    TreadmillShoeCardTile(
                                        shoe = shoe,
                                        selected = selectedShoeId == shoe.id,
                                        onClick = { selectedShoeId = if (selectedShoeId == shoe.id) null else shoe.id },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("treadmill_shoe_${shoe.id}"),
                                    )
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                                    ) {
                                        activeShoes.forEach { shoe ->
                                            TreadmillShoeCardTile(
                                                shoe = shoe,
                                                selected = selectedShoeId == shoe.id,
                                                onClick = {
                                                    selectedShoeId = if (selectedShoeId == shoe.id) null else shoe.id
                                                },
                                                modifier = Modifier
                                                    .widthIn(
                                                        min = RunNoteTheme.dimens.bottomSheetPeekHeight + RunNoteTheme.androidSpacing.space12,
                                                        max = RunNoteTheme.dimens.mapHeroHeightMin,
                                                    )
                                                    .testTag("treadmill_shoe_${shoe.id}"),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 4. Collapsible More Details Card
                        RunNoteCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RunNoteTheme.androidShapes.small)
                                    .clickable(role = Role.Button) { moreExpanded = !moreExpanded }
                                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                    .testTag("treadmill_more_toggle"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "更多（心率、热量、步数、备注）",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurfaceVariant,
                                )
                                Text(
                                    text = if (moreExpanded) "收起" else "展开",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = scheme.primary,
                                )
                            }
                            AnimatedVisibility(visible = moreExpanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = RunNoteTheme.androidSpacing.space3),
                                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                                ) {
                                    RunNoteTextField(
                                        value = titleInput,
                                        onValueChange = { titleInput = it },
                                        label = "标题（留空自动命名）",
                                        placeholder = TreadmillMath.defaultTreadmillTitle(selectedHour),
                                        modifier = Modifier.testTag("treadmill_title_input"),
                                    )
                                    RunNoteTextField(
                                        value = categoryInput,
                                        onValueChange = { categoryInput = it },
                                        label = "分类",
                                        placeholder = ManualActivityDraft.DEFAULT_TREADMILL_CATEGORY,
                                        modifier = Modifier.testTag("treadmill_category_input"),
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                                    ) {
                                        RunNoteTextField(
                                            value = avgHrInput,
                                            onValueChange = { avgHrInput = it.filter(Char::isDigit) },
                                            label = "平均心率",
                                            placeholder = "bpm",
                                            keyboardType = KeyboardType.Number,
                                            modifier = Modifier.weight(1f).testTag("treadmill_avg_hr_input"),
                                        )
                                        RunNoteTextField(
                                            value = maxHrInput,
                                            onValueChange = { maxHrInput = it.filter(Char::isDigit) },
                                            label = "最高心率",
                                            placeholder = "bpm",
                                            keyboardType = KeyboardType.Number,
                                            modifier = Modifier.weight(1f).testTag("treadmill_max_hr_input"),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                                    ) {
                                        RunNoteTextField(
                                            value = caloriesInput,
                                            onValueChange = { caloriesInput = it.filter(Char::isDigit) },
                                            label = "消耗热量",
                                            placeholder = "kcal",
                                            keyboardType = KeyboardType.Number,
                                            modifier = Modifier.weight(1f).testTag("treadmill_cal_input"),
                                        )
                                        RunNoteTextField(
                                            value = stepsInput,
                                            onValueChange = { stepsInput = it.filter(Char::isDigit) },
                                            label = "步数",
                                            placeholder = "步",
                                            keyboardType = KeyboardType.Number,
                                            modifier = Modifier.weight(1f).testTag("treadmill_steps_input"),
                                        )
                                    }
                                    RunNoteTextField(
                                        value = notesInput,
                                        onValueChange = { notesInput = it },
                                        label = "备注（选填）",
                                        singleLine = false,
                                        maxLines = 4,
                                        imeAction = ImeAction.Default,
                                        modifier = Modifier.testTag("treadmill_notes_input"),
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
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = RunNoteTheme.androidSpacing.space2,
                                    end = RunNoteTheme.androidSpacing.space2,
                                    top = RunNoteTheme.androidSpacing.space2,
                                    bottom = RunNoteTheme.androidSpacing.space3,
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                        ) {
                            Button(
                                onClick = submit,
                                enabled = !isSubmitting,
                                shape = RunNoteTheme.androidShapes.full,
                                elevation = ButtonDefaults.buttonElevation(
                                    RunNoteTheme.androidElevation.level0,
                                    RunNoteTheme.androidElevation.level0,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = RunNoteTheme.dimens.fabExtendedHeight)
                                    .testTag("treadmill_save"),
                            ) {
                                Text(
                                    if (isSubmitting) "正在保存…" else "保存跑步记录",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            Text(
                                text = "平均配速预览，保存后以服务端计算为准",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
        )
    }

    if (showDistanceDialog) {
        var text by remember { mutableStateOf(String.format(Locale.ROOT, "%.2f", distanceKm)) }
        var error by remember { mutableStateOf<String?>(null) }
        TreadmillInputDialog(
            title = "输入屏幕距离（km）",
            onDismiss = { showDistanceDialog = false },
            confirmTag = "treadmill_dist_dialog_confirm",
            onConfirm = {
                val parsed = text.trim().toDoubleOrNull()
                if (parsed == null || !parsed.isFinite() || parsed < TreadmillMath.MIN_DISTANCE_KM || parsed > TreadmillMath.MAX_DISTANCE_KM) {
                    error = "请输入 0.01–200 之间的数字"
                } else {
                    distanceKm = TreadmillMath.roundDistanceKm(parsed)
                    showDistanceDialog = false
                }
            },
        ) {
            RunNoteTextField(
                value = text,
                onValueChange = { text = it; error = null },
                label = "距离（公里）",
                placeholder = "例如 5.24",
                errorText = error,
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Done,
                modifier = Modifier.testTag("treadmill_dist_dialog_input"),
            )
        }
    }

    if (showDurationDialog) {
        var minText by remember { mutableStateOf((timerSeconds / 60).toString()) }
        var secText by remember { mutableStateOf((timerSeconds % 60).toString()) }
        var error by remember { mutableStateOf<String?>(null) }
        TreadmillInputDialog(
            title = "输入运动用时",
            onDismiss = { showDurationDialog = false },
            confirmTag = "treadmill_dur_dialog_confirm",
            onConfirm = {
                val m = minText.trim().ifEmpty { "0" }.toIntOrNull()
                val s = secText.trim().ifEmpty { "0" }.toIntOrNull()
                val total = if (m != null && s != null && s in 0..59) m * 60 + s else -1
                if (total < 1 || total > 86_400) {
                    error = "请输入有效分钟与 0–59 秒"
                } else {
                    timerSeconds = total
                    showDurationDialog = false
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    RunNoteTextField(
                        value = minText,
                        onValueChange = { minText = it.filter(Char::isDigit); error = null },
                        label = "分钟",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f).testTag("treadmill_dur_min_input"),
                    )
                    RunNoteTextField(
                        value = secText,
                        onValueChange = { secText = it.filter(Char::isDigit); error = null },
                        label = "秒",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f).testTag("treadmill_dur_sec_input"),
                    )
                }
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = RunNoteTheme.fixed.error) }
            }
        }
    }

    if (showDateTimeDialog) {
        val today = Instant.ofEpochMilli(nowWallMs).atZone(zone).toLocalDate()
        var dateInput by remember { mutableStateOf(selectedDateIso) }
        var hourInput by remember { mutableStateOf(String.format(Locale.ROOT, "%02d", selectedHour)) }
        var minuteInput by remember { mutableStateOf(String.format(Locale.ROOT, "%02d", selectedMinute)) }
        var error by remember { mutableStateOf<String?>(null) }
        TreadmillInputDialog(
            title = "日期与开始时间",
            onDismiss = { showDateTimeDialog = false },
            confirmTag = "treadmill_datetime_dialog_confirm",
            onConfirm = {
                val parsed = runCatching { LocalDate.parse(dateInput.trim()) }.getOrNull()
                val h = hourInput.trim().toIntOrNull()
                val m = minuteInput.trim().toIntOrNull()
                if (parsed == null || parsed.year !in 1900..2100 || h == null || h !in 0..23 || m == null || m !in 0..59) {
                    error = "请输入合法的日期和时间"
                } else {
                    selectedDateIso = parsed.toString()
                    selectedHour = h
                    selectedMinute = m
                    showDateTimeDialog = false
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    RunNoteFilterChip(label = "今天", selected = dateInput == today.toString(), onClick = { dateInput = today.toString() })
                    RunNoteFilterChip(label = "昨天", selected = dateInput == today.minusDays(1).toString(), onClick = { dateInput = today.minusDays(1).toString() })
                }
                RunNoteTextField(
                    value = dateInput,
                    onValueChange = { dateInput = it; error = null },
                    label = "日期（YYYY-MM-DD）",
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    RunNoteTextField(
                        value = hourInput,
                        onValueChange = { hourInput = it.filter(Char::isDigit).take(2); error = null },
                        label = "时（0–23）",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                    RunNoteTextField(
                        value = minuteInput,
                        onValueChange = { minuteInput = it.filter(Char::isDigit).take(2); error = null },
                        label = "分（0–59）",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = RunNoteTheme.fixed.error) }
            }
        }
    }

    if (showInclineDialog) {
        var text by remember { mutableStateOf(String.format(Locale.ROOT, "%.1f", inclinePct)) }
        var error by remember { mutableStateOf<String?>(null) }
        TreadmillInputDialog(
            title = "输入坡度（%）",
            onDismiss = { showInclineDialog = false },
            confirmTag = "treadmill_incline_dialog_confirm",
            onConfirm = {
                val parsed = text.trim().toDoubleOrNull()
                if (parsed == null || !parsed.isFinite() || parsed < 0.0 || parsed > 15.0) {
                    error = "请输入 0.0–15.0 之间的数字"
                } else {
                    inclinePct = TreadmillMath.clampInclinePct(parsed)
                    showInclineDialog = false
                }
            },
        ) {
            RunNoteTextField(
                value = text,
                onValueChange = { text = it; error = null },
                label = "坡度（0.0–15.0%）",
                placeholder = "例如 3.5",
                errorText = error,
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Done,
                modifier = Modifier.testTag("treadmill_incline_dialog_input"),
            )
        }
    }
}

/** Confirmation receipt after saving a treadmill run into the local queue / server. */
@Composable
internal fun TreadmillSavedPage(
    item: TreadmillUploadItem,
    online: Boolean,
    nowWallMs: Long,
    onDone: () -> Unit,
    onRetry: (String) -> Unit,
    zone: ZoneId,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("treadmill_saved_screen"),
    ) {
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
                contentDescription = "完成并返回",
                onClick = onDone,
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
                .verticalScroll(rememberScrollState())
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle)
                .fillMaxWidth()
                .padding(horizontal = RunNoteTheme.dimens.pageMarginCompact),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
        ) {
            RunNoteSectionHeader(
                title = if (item.status == UploadStatus.UPLOADED) "跑步机记录已同步" else "跑步机记录已保存",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1)) {
                Text(
                    text = formatKm(item.serverDistanceM ?: item.draft.distanceM),
                    style = RunNoteTheme.androidTypography.metricHero,
                    color = scheme.onSurface,
                    modifier = Modifier.alignByBaseline().testTag("treadmill_saved_distance"),
                )
                Text(
                    text = "km",
                    style = RunNoteTheme.androidTypography.unitHero,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            RunNoteCard {
                TreadmillInfoRow(label = "标题", value = item.draft.title ?: "跑步机")
                TreadmillInfoRow(label = "日期", value = item.draft.activityDate)
                TreadmillInfoRow(
                    label = "用时",
                    value = formatElapsed(((item.serverElapsedS ?: item.draft.timerSeconds) * 1000.0).toLong()),
                )
                item.draft.inclinePct?.let {
                    TreadmillInfoRow(label = "坡度", value = TreadmillMath.formatInclinePct(it), showDivider = false)
                }
            }
            val (msg, tone) = treadmillUploadStatusText(item, online, nowWallMs, zone)
            RunNoteInlineBanner(
                message = msg,
                tone = when (tone) {
                    StatusStripTone.Success -> RunNoteBannerTone.Success
                    StatusStripTone.Warning -> RunNoteBannerTone.Warning
                    StatusStripTone.Error -> RunNoteBannerTone.Error
                },
                modifier = Modifier.testTag("treadmill_saved_status"),
            )
            if (item.status == UploadStatus.FAILED) {
                RunNoteButton(
                    text = "立即重试上传",
                    onClick = { onRetry(item.idempotencyKey) },
                    emphasis = RunNoteButtonEmphasis.Outlined,
                    fullWidth = true,
                    modifier = Modifier.testTag("treadmill_saved_retry"),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle)
                .fillMaxWidth()
                .padding(horizontal = RunNoteTheme.dimens.pageMarginCompact, vertical = RunNoteTheme.androidSpacing.space3),
        ) {
            Button(
                onClick = onDone,
                shape = RunNoteTheme.androidShapes.full,
                elevation = ButtonDefaults.buttonElevation(RunNoteTheme.androidElevation.level0, RunNoteTheme.androidElevation.level0),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = RunNoteTheme.dimens.fabExtendedHeight)
                    .testTag("treadmill_saved_done"),
            ) {
                Text("完成", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
internal fun TreadmillUploadQueueSection(
    items: List<TreadmillUploadItem>,
    online: Boolean,
    nowWallMs: Long,
    actions: TreadmillActions,
    zone: ZoneId,
) {
    if (items.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    var confirmDelete by rememberSaveable { mutableStateOf<String?>(null) }
    Column(
        modifier = Modifier.testTag("treadmill_upload_queue"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
    ) {
        RunNoteSectionHeader(title = "最近跑步机同步")
        RunNoteCard {
            items.forEachIndexed { idx, item ->
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1)) {
                    Text(
                        text = "${item.draft.activityDate} · ${formatKm(item.serverDistanceM ?: item.draft.distanceM)} km · ${formatElapsed((item.draft.timerSeconds * 1000.0).toLong())}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurface,
                    )
                    val (msg, tone) = treadmillUploadStatusText(item, online, nowWallMs, zone)
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = when (tone) {
                            StatusStripTone.Error -> fixed.error
                            StatusStripTone.Warning -> fixed.warning
                            StatusStripTone.Success -> fixed.success
                        },
                    )
                    if (item.status == UploadStatus.FAILED || item.status == UploadStatus.PENDING) {
                        Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                            if (item.status == UploadStatus.FAILED) {
                                RunNoteButton(
                                    text = "重试",
                                    onClick = { actions.onRetryUpload(item.idempotencyKey) },
                                    emphasis = RunNoteButtonEmphasis.Text,
                                )
                            }
                            RunNoteButton(
                                text = "删除",
                                onClick = { confirmDelete = item.idempotencyKey },
                                emphasis = RunNoteButtonEmphasis.Text,
                                danger = true,
                            )
                        }
                    }
                }
                if (idx < items.lastIndex) RunNoteDivider()
            }
        }
    }
    confirmDelete?.let { key ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("删除这条本机跑步机记录？") },
            text = { Text("它还没有上传，删除后无法恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = null
                        actions.onDeleteUpload(key)
                    },
                ) { Text("删除", color = fixed.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("取消") }
            },
        )
    }
}

internal fun treadmillUploadStatusText(
    item: TreadmillUploadItem,
    online: Boolean,
    nowWallMs: Long,
    zone: ZoneId,
): Pair<String, StatusStripTone> = when (item.status) {
    UploadStatus.UPLOADED -> "已上传到 RunNote" to StatusStripTone.Success
    UploadStatus.UPLOADING -> "正在上传…" to StatusStripTone.Warning
    UploadStatus.PENDING -> (if (online) "等待上传" else "已保存在本机，联网后自动上传") to StatusStripTone.Warning
    UploadStatus.FAILED -> {
        val reason = item.lastError ?: "上传失败"
        val retryAt = item.nextRetryAtMs
        when {
            item.permanentError -> reason to StatusStripTone.Error
            retryAt == null -> reason to StatusStripTone.Error
            !online -> "$reason · 联网后自动重试" to StatusStripTone.Warning
            retryAt <= nowWallMs -> "$reason · 即将重试" to StatusStripTone.Warning
            else -> "$reason · ${formatClock(retryAt, zone)} 自动重试" to StatusStripTone.Warning
        }
    }
}

@Composable
private fun BentoMetricWell(label: String, value: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RunNoteTheme.androidShapes.medium,
        color = RunNoteCardDefaults.wellColor(),
        contentColor = scheme.onSurface,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = RunNoteTheme.androidSpacing.space3,
                vertical = RunNoteTheme.androidSpacing.space2,
            ),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.borders.rule),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurface,
            )
        }
    }
}

@Composable
private fun TreadmillInfoRow(
    label: String,
    value: String,
    highlight: Boolean = false,
    showDivider: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                .padding(vertical = RunNoteTheme.androidSpacing.space2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = if (highlight) scheme.primary else scheme.onSurface,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        if (showDivider) RunNoteDivider()
    }
}

@Composable
private fun NudgeChip(text: String, desc: String, onClick: () -> Unit, tag: String) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RunNoteTheme.androidShapes.full,
        color = RunNoteCardDefaults.wellColor(),
        contentColor = scheme.onSurface,
        border = BorderStroke(RunNoteTheme.borders.hairline, scheme.outlineVariant),
        modifier = Modifier
            .size(RunNoteTheme.dimens.touchMin)
            .semantics { contentDescription = desc }
            .testTag(tag),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = scheme.onSurface,
            )
        }
    }
}

@Composable
private fun TreadmillShoeCardTile(
    shoe: ShoeItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = RunNoteTheme.isDark
    val interactionSource = remember { MutableInteractionSource() }
    val containerColor = if (selected) {
        lerp(RunNoteCardDefaults.containerColor(), scheme.primary, if (isDark) 0.16f else 0.08f)
    } else {
        RunNoteCardDefaults.wellColor()
    }
    val borderColor = if (selected) {
        scheme.primary.copy(alpha = if (isDark) 0.65f else 0.55f)
    } else {
        scheme.outlineVariant.copy(alpha = 0.72f)
    }
    val badgeBg = if (selected) {
        lerp(RunNoteCardDefaults.containerColor(), scheme.primary, if (isDark) 0.26f else 0.14f)
    } else {
        RunNoteCardDefaults.containerColor()
    }
    val supporting = remember(shoe) {
        buildList {
            val brandModel = listOfNotNull(
                shoe.brand?.takeIf { it.isNotBlank() },
                shoe.model?.takeIf { it.isNotBlank() },
            ).joinToString(" ")
            if (brandModel.isNotBlank()) add(brandModel)
            add("累计 ${CompanionFormatters.formatDistanceKm(shoe.totalDistanceM)}")
            when (shoe.reminder) {
                ShoeReminder.NEAR -> add("临近更换")
                ShoeReminder.DUE -> add("建议更换")
                null -> Unit
            }
        }.joinToString(" · ")
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RunNoteTheme.androidShapes.medium,
        color = containerColor,
        contentColor = scheme.onSurface,
        border = BorderStroke(
            width = if (selected) RunNoteTheme.borders.hairline * 1.5f else RunNoteTheme.borders.hairline,
            color = borderColor,
        ),
        modifier = modifier
            .defaultMinSize(minHeight = RunNoteTheme.dimens.listItemHeight1)
            .runNotePressScale(interactionSource, pressedScale = 0.98f)
            .semantics { this.selected = selected },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = RunNoteTheme.androidSpacing.space3,
                    vertical = RunNoteTheme.androidSpacing.space2 + RunNoteTheme.borders.rule,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            Box(
                modifier = Modifier
                    .size(RunNoteTheme.dimens.topBarPillHeight)
                    .background(badgeBg, RunNoteTheme.androidShapes.full),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_rn_shoe),
                    contentDescription = null,
                    tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.borders.rule),
            ) {
                Text(
                    text = shoe.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(RunNoteTheme.dimens.navigationIconSize)
                    .then(
                        if (selected) {
                            Modifier.background(scheme.primary, RunNoteTheme.androidShapes.full)
                        } else {
                            Modifier.border(
                                RunNoteTheme.borders.hairline * 1.5f,
                                scheme.outlineVariant,
                                RunNoteTheme.androidShapes.full,
                            )
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rn_check),
                        contentDescription = "已选",
                        tint = scheme.onPrimary,
                        modifier = Modifier.size(RunNoteTheme.androidSpacing.space3 + RunNoteTheme.borders.rule),
                    )
                }
            }
        }
    }
}

@Composable
private fun TreadmillActionTray(
    ink: Color,
    surface: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RunNoteTheme.androidShapes.extraLarge,
        color = lerp(surface, ink, 0.045f),
        border = BorderStroke(RunNoteTheme.borders.hairline, lerp(surface, ink, 0.12f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunNoteTheme.androidSpacing.space2),
        ) {
            content()
        }
    }
}

@Composable
private fun TreadmillPrimaryActionPill(
    isRecording: Boolean,
    reduceMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fixed = RunNoteTheme.fixed
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RunNoteTheme.androidShapes.full,
        colors = ButtonDefaults.buttonColors(
            containerColor = fixed.onRecording,
            contentColor = fixed.recordingSurface,
        ),
        elevation = ButtonDefaults.buttonElevation(
            RunNoteTheme.androidElevation.level0,
            RunNoteTheme.androidElevation.level0,
        ),
        modifier = modifier
            .defaultMinSize(minHeight = RunNoteTheme.dimens.navigationBarHeight)
            .runNotePressScale(interactionSource, pressedScale = 0.97f),
    ) {
        AnimatedContent(
            targetState = isRecording,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.88f, animationSpec = tween(200))) togetherWith
                        (fadeOut(tween(110)) + scaleOut(targetScale = 0.88f, animationSpec = tween(110)))
                }
            },
            label = "tm_primary_action_content",
        ) { live ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                if (live) {
                    TreadmillPauseGlyph(
                        tint = fixed.recordingSurface,
                        modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                    )
                } else {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rn_play),
                        contentDescription = null,
                        tint = fixed.recordingSurface,
                        modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                    )
                }
                Text(
                    text = if (live) "暂停" else "继续",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun TreadmillHoldFinishPill(
    text: String,
    accent: Color,
    ink: Color,
    surface: Color,
    onConfirmed: () -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    holdMillis: Int = 1_500,
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var completed by remember { mutableStateOf(false) }
    val sweepColor = lerp(surface, accent, 0.22f)
    val edgeColor = accent.copy(alpha = 0.55f)
    val edgeWidthDp = RunNoteTheme.borders.rule

    Box(
        modifier = modifier
            .widthIn(min = RunNoteTheme.dimens.touchMin)
            .defaultMinSize(minHeight = RunNoteTheme.dimens.navigationBarHeight)
            .clip(RunNoteTheme.androidShapes.full)
            .background(surface)
            .border(RunNoteTheme.borders.hairline, lerp(surface, ink, 0.22f), RunNoteTheme.androidShapes.full)
            .drawBehind {
                val p = progress.value
                if (p > 0.002f) {
                    val fillW = size.width * p
                    drawRect(color = sweepColor, size = Size(fillW, size.height))
                    val edgePx = edgeWidthDp.toPx()
                    drawLine(
                        color = edgeColor,
                        start = Offset(fillW, 0f),
                        end = Offset(fillW, size.height),
                        strokeWidth = edgePx,
                    )
                }
            }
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
                onClick(label = "结束计时") {
                    onTap()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = RunNoteTheme.androidSpacing.space3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_rn_check),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(RunNoteTheme.iconSizes.control),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ink,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TreadmillInputDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmTag: String,
    onConfirm: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RunNoteTheme.androidShapes.extraLarge,
            color = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
            tonalElevation = RunNoteTheme.androidElevation.level0,
            shadowElevation = RunNoteTheme.androidElevation.level3,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(RunNoteTheme.androidSpacing.space6),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = scheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                content()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2, Alignment.End),
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    TextButton(onClick = onConfirm, modifier = Modifier.testTag(confirmTag)) { Text("确定") }
                }
            }
        }
    }
}

@Composable
private fun TreadmillInkDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmTag: String,
    danger: Boolean,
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
