package com.tingchieh.runnote.ui.server

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteIconAction
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSurfaceLevel
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Hosts [ServerSettingsScreen] with its ViewModel. [onClose] runs after Cancel, back, or a
 * completed switch. [viewModelKey] separates the login-screen and signed-in instances.
 *
 * Inside the signed-in shell back belongs to the NavHost, which previews the pop itself. The
 * [standalone] login-screen page owns back: [onBackProgress] receives the Android 14+ gesture
 * progress so the caller can preview the login screen, and [onBackGestureEnd] runs whenever that
 * gesture ends: released, cancelled, or cut short because this page left the screen. Releasing then
 * closes once (as Cancel does); a cancelled gesture closes nothing. Older Android versions and the
 * 3-button back send no progress and close at once, as before. [standaloneBackEnabled] goes false
 * once the page is closing, so a back press during its exit animation is the login screen's.
 */
@Composable
fun ServerSettingsRoute(
    support: ServerSettingsSupport,
    switchServer: (String?) -> Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModelKey: String = "server_settings",
    recordingInProgress: Boolean = false,
    standalone: Boolean = false,
    standaloneBackEnabled: Boolean = true,
    onBackProgress: (Float) -> Unit = {},
    onBackGestureEnd: () -> Unit = {},
) {
    val vm: ServerSettingsViewModel = viewModel(
        key = viewModelKey,
        factory = ServerSettingsViewModel.factory(support, switchServer),
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    val close = {
        vm.reset()
        onClose()
    }
    LaunchedEffect(state.step) {
        if (state.step == ServerSettingsStep.Done) close()
    }
    if (standalone) {
        // The handler's coroutine outlives recompositions, so it reads the latest callbacks.
        val latestClose by rememberUpdatedState(close)
        val latestOnBackProgress by rememberUpdatedState(onBackProgress)
        val latestOnBackGestureEnd by rememberUpdatedState(onBackGestureEnd)
        PredictiveBackHandler(enabled = standaloneBackEnabled) { gesture ->
            try {
                gesture.collect { event -> latestOnBackProgress(event.progress) }
            } finally {
                latestOnBackGestureEnd()
            }
            latestClose()
        }
    }
    ServerSettingsScreen(
        state = state,
        onInputChange = vm::onInputChange,
        onSave = vm::save,
        onCancel = close,
        onRestoreOfficial = vm::restoreOfficial,
        onRetryCheck = vm::retryCheck,
        onSwitchWithoutCheck = vm::switchWithoutCheck,
        onDismissStep = vm::dismissStep,
        onConfirmSwitch = vm::confirmSwitch,
        recordingInProgress = recordingInProgress,
        standalone = standalone,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerSettingsScreen(
    state: ServerSettingsUiState,
    onInputChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onRestoreOfficial: () -> Unit,
    onRetryCheck: () -> Unit,
    onSwitchWithoutCheck: () -> Unit,
    onDismissStep: () -> Unit,
    onConfirmSwitch: () -> Unit,
    modifier: Modifier = Modifier,
    recordingInProgress: Boolean = false,
    /** True on the login screen, where no app scaffold provides insets or a back button. */
    standalone: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed

    val bodyContent: @Composable (PaddingValues) -> Unit = { innerPadding ->
        ServerSettingsBody(
            state = state,
            onInputChange = onInputChange,
            onSave = onSave,
            onCancel = onCancel,
            onRestoreOfficial = onRestoreOfficial,
            onRetryCheck = onRetryCheck,
            onSwitchWithoutCheck = onSwitchWithoutCheck,
            onDismissStep = onDismissStep,
            recordingInProgress = recordingInProgress,
            standalone = standalone,
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.surface)
                .padding(innerPadding),
        )
    }

    if (standalone) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = scheme.surface,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "服务器",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics { heading() },
                        )
                    },
                    navigationIcon = {
                        RunNoteIconAction(
                            iconRes = R.drawable.ic_rn_chevron_left,
                            contentDescription = "返回",
                            onClick = onCancel,
                            modifier = Modifier.testTag("server_settings_back"),
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = scheme.surface,
                        scrolledContainerColor = scheme.surfaceContainer,
                        titleContentColor = scheme.onSurface,
                        navigationIconContentColor = scheme.onSurface,
                    ),
                )
            },
            content = bodyContent,
        )
    } else {
        bodyContent(PaddingValues())
    }

    val confirming = state.step as? ServerSettingsStep.Confirming
    if (confirming != null) {
        val targetLabel = if (state.isOfficialTarget(confirming.target)) {
            "官方服务器 ${confirming.target}"
        } else {
            confirming.target
        }
        val text = buildString {
            append("将切换到 ").append(targetLabel).append("。\n\n")
            append("本机的登录状态、会话凭据和离线缓存将被清除，需要在新服务器重新登录。")
            append("尚未上传的跑步记录会保留在本机，只有切回原服务器并登录同一账号后才会继续上传。")
            if (!confirming.healthChecked) append("\n\n未通过连接检查，切换后可能暂时无法登录。")
            if (recordingInProgress) append("\n\n正在记录跑步，结束或放弃后才能切换服务器。")
        }
        AlertDialog(
            onDismissRequest = onDismissStep,
            title = {
                Text(
                    text = "切换服务器？",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface,
                )
            },
            text = {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.testTag("server_confirm_text"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmSwitch,
                    enabled = !recordingInProgress,
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("server_confirm_switch"),
                ) {
                    Text(
                        text = "清除并切换",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (recordingInProgress) {
                            scheme.onSurface.copy(alpha = RunNoteTheme.opacity.disabled)
                        } else {
                            fixed.error
                        },
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissStep,
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("server_confirm_cancel"),
                ) {
                    Text(
                        text = "取消",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurface,
                    )
                }
            },
            containerColor = scheme.surfaceContainerHigh,
        )
    }
}

@Composable
private fun ServerSettingsBody(
    state: ServerSettingsUiState,
    onInputChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onRestoreOfficial: () -> Unit,
    onRetryCheck: () -> Unit,
    onSwitchWithoutCheck: () -> Unit,
    onDismissStep: () -> Unit,
    recordingInProgress: Boolean,
    standalone: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val step = state.step
    val editing = step == ServerSettingsStep.Editing
    val checking = step as? ServerSettingsStep.Checking
    val failed = step as? ServerSettingsStep.CheckFailed
    val locked = recordingInProgress || !editing

    Column(
        modifier = modifier
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(
                start = RunNoteTheme.dimens.pageMarginCompact,
                top = RunNoteTheme.androidSpacing.space4,
                end = RunNoteTheme.dimens.pageMarginCompact,
                bottom = if (standalone) RunNoteTheme.androidSpacing.space6 else runNoteScrollBottomPadding(),
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle)
                .testTag("server_settings_card"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space5),
        ) {
            // Section 1: Current server status
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                RunNoteSectionHeader(title = "当前服务器", compact = true)
                RunNoteCard(
                    level = RunNoteSurfaceLevel.Low,
                    contentPadding = PaddingValues(),
                ) {
                    RunNoteListRow(
                        headline = "服务器地址",
                        supportingText = state.current.url,
                        showDivider = true,
                        itemModifier = Modifier.testTag("server_current_url"),
                    )
                    RunNoteListRow(
                        headline = "来源",
                        supportingText = if (state.current.isOfficial) "官方默认" else "自定义（自托管）",
                        itemModifier = Modifier.testTag("server_current_source"),
                    )
                }
                if (state.current.cleartext) {
                    RunNoteInlineBanner(
                        message = "当前连接未加密（HTTP），仅适用于本机或模拟器调试",
                        tone = RunNoteBannerTone.Warning,
                        modifier = Modifier
                            .testTag("server_current_http_warning")
                            .semantics(mergeDescendants = true) {},
                    )
                }
                Text(
                    text = "仅在连接自己部署的 RunNote 时修改。切换服务器会清除本机的登录状态和离线缓存，" +
                        "需要在新服务器重新登录。服务器必须使用 HTTPS 和受信任的证书；自签名证书需要其 CA 证书已在系统证书库中受信任。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.testTag("server_settings_explanation"),
                )
            }

            // Section 2: Smart input + connectivity check + actions
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                RunNoteSectionHeader(title = "更改服务器", compact = true)
                RunNoteCard(level = RunNoteSurfaceLevel.Low) {
                    RunNoteTextField(
                        value = state.input,
                        onValueChange = onInputChange,
                        label = "服务器地址",
                        placeholder = "run.example.com",
                        supportingText = "可直接输入域名，默认使用 HTTPS",
                        errorText = state.inputError,
                        enabled = !locked,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                        autoCorrectEnabled = false,
                        onDone = onSave,
                        modifier = Modifier.testTag("server_url_field"),
                    )
                    val preview = state.normalizedPreview
                    if (preview != null && state.inputError == null) {
                        Text(
                            text = "将连接到 $preview",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.primary,
                            modifier = Modifier
                                .testTag("server_normalized_preview")
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    if (state.inputCleartext && state.inputError == null) {
                        RunNoteInlineBanner(
                            message = "HTTP 连接不加密，只能用于本机或模拟器地址（localhost、127.0.0.1、10.0.2.2）",
                            tone = RunNoteBannerTone.Warning,
                            modifier = Modifier
                                .testTag("server_input_http_warning")
                                .semantics(mergeDescendants = true) {},
                        )
                    }
                    if (!state.errorMessage.isNullOrBlank()) {
                        RunNoteInlineBanner(
                            message = state.errorMessage,
                            tone = RunNoteBannerTone.Error,
                            modifier = Modifier
                                .testTag("server_error_banner")
                                .semantics(mergeDescendants = true) {},
                        )
                    }
                    if (checking != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("server_checking")
                                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                                strokeWidth = RunNoteTheme.borders.hairline,
                                color = scheme.primary,
                            )
                            Text(
                                text = "正在检查 ${checking.target} …",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (failed != null) {
                        RunNoteInlineBanner(
                            message = "无法连接 ${failed.target}：${failed.message}。服务器设置未更改。",
                            tone = RunNoteBannerTone.Error,
                            modifier = Modifier
                                .testTag("server_check_failed")
                                .semantics(mergeDescendants = true) {},
                        )
                        RunNoteButton(
                            text = "重试",
                            onClick = onRetryCheck,
                            emphasis = RunNoteButtonEmphasis.Filled,
                            fullWidth = true,
                            modifier = Modifier
                                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                .testTag("server_retry_check"),
                        )
                        RunNoteButton(
                            text = "仍然切换（跳过连接检查）",
                            onClick = onSwitchWithoutCheck,
                            emphasis = RunNoteButtonEmphasis.Outlined,
                            enabled = !recordingInProgress,
                            danger = true,
                            fullWidth = true,
                            modifier = Modifier
                                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                .testTag("server_switch_anyway"),
                        )
                        RunNoteButton(
                            text = "取消",
                            onClick = onDismissStep,
                            emphasis = RunNoteButtonEmphasis.Text,
                            fullWidth = true,
                            modifier = Modifier
                                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                .testTag("server_dismiss_failure"),
                        )
                    }
                    if (recordingInProgress) {
                        RunNoteInlineBanner(
                            message = "正在记录跑步，结束或放弃后才能切换服务器。",
                            tone = RunNoteBannerTone.Warning,
                            modifier = Modifier
                                .testTag("server_switch_blocked")
                                .semantics(mergeDescendants = true) {},
                        )
                    }
                    if (failed == null) {
                        RunNoteButton(
                            text = if (checking != null) "正在检查连接…" else "保存",
                            onClick = onSave,
                            emphasis = RunNoteButtonEmphasis.Filled,
                            enabled = !locked && state.input.isNotBlank(),
                            loading = checking != null,
                            fullWidth = true,
                            modifier = Modifier
                                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                .testTag("server_save_button"),
                        )
                        RunNoteButton(
                            text = "恢复官方默认",
                            onClick = onRestoreOfficial,
                            emphasis = RunNoteButtonEmphasis.Outlined,
                            enabled = !locked && !state.current.isOfficial,
                            fullWidth = true,
                            modifier = Modifier
                                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                .testTag("server_restore_default_button"),
                        )
                        RunNoteButton(
                            text = "取消",
                            onClick = if (checking != null) onDismissStep else onCancel,
                            emphasis = RunNoteButtonEmphasis.Text,
                            fullWidth = true,
                            modifier = Modifier
                                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                .testTag("server_cancel_button"),
                        )
                    }
                }
            }
        }
    }
}
