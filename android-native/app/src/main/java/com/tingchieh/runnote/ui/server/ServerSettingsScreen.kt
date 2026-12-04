package com.tingchieh.runnote.ui.server

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tingchieh.runnote.ui.components.LedgerRow
import com.tingchieh.runnote.ui.components.PerforatedDivider
import com.tingchieh.runnote.ui.components.ReceiptCardContainer
import com.tingchieh.runnote.ui.components.RunNotePrimaryButton
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Hosts [ServerSettingsScreen] with its ViewModel. [onClose] runs after Cancel, back, or a
 * completed switch. [viewModelKey] separates the login-screen and signed-in instances.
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
    if (standalone) BackHandler(onBack = close)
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
    val colors = RunNoteTheme.colors
    val step = state.step
    val editing = step == ServerSettingsStep.Editing
    val checking = step as? ServerSettingsStep.Checking
    val failed = step as? ServerSettingsStep.CheckFailed
    val locked = recordingInProgress || !editing

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .let { if (standalone) it.windowInsetsPadding(WindowInsets.safeDrawing).imePadding() else it }
            .verticalScroll(rememberScrollState())
            .padding(
                start = RunNoteTheme.layout.appPageMarginPhone,
                top = RunNoteTheme.spacing.space4,
                end = RunNoteTheme.layout.appPageMarginPhone,
                bottom = if (standalone) RunNoteTheme.spacing.space6 else runNoteScrollBottomPadding(),
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
    ) {
        ReceiptCardContainer(
            title = "服务器",
            meta = "RUNNOTE · 服务器设置",
            modifier = Modifier
                .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                .testTag("server_settings_card"),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2)) {
                LedgerRow(
                    label = "当前服务器",
                    value = state.current.url,
                    valueMaxLines = Int.MAX_VALUE,
                    modifier = Modifier.testTag("server_current_url").semantics(mergeDescendants = true) {},
                )
                LedgerRow(
                    label = "来源",
                    value = if (state.current.isOfficial) "官方默认" else "自定义（自托管）",
                    modifier = Modifier.testTag("server_current_source").semantics(mergeDescendants = true) {},
                )
            }
            if (state.current.cleartext) {
                RunNoteStatusStrip(
                    message = "当前连接未加密（HTTP），仅适用于本机或模拟器调试",
                    tone = StatusStripTone.Warning,
                    modifier = Modifier.testTag("server_current_http_warning").semantics(mergeDescendants = true) {},
                )
            }
            Text(
                text = "仅在连接自己部署的 RunNote 时修改。切换服务器会清除本机的登录状态和离线缓存，" +
                    "需要在新服务器重新登录。服务器必须使用 HTTPS 和受信任的证书；自签名证书需要其 CA 证书已在系统证书库中受信任。",
                style = RunNoteTheme.typography.label,
                color = colors.textMuted,
                modifier = Modifier.testTag("server_settings_explanation"),
            )

            PerforatedDivider()

            RunNoteTextField(
                value = state.input,
                onValueChange = onInputChange,
                label = "服务器地址",
                placeholder = "https://run.example.com",
                errorText = state.inputError,
                enabled = !locked,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
                autoCorrectEnabled = false,
                onDone = onSave,
                modifier = Modifier.testTag("server_url_field"),
            )
            if (state.inputCleartext && state.inputError == null) {
                RunNoteStatusStrip(
                    message = "HTTP 连接不加密，只能用于本机或模拟器地址（localhost、127.0.0.1、10.0.2.2）",
                    tone = StatusStripTone.Warning,
                    modifier = Modifier.testTag("server_input_http_warning").semantics(mergeDescendants = true) {},
                )
            }
            if (!state.errorMessage.isNullOrBlank()) {
                RunNoteStatusStrip(
                    message = state.errorMessage,
                    tone = StatusStripTone.Error,
                    modifier = Modifier.testTag("server_error_banner").semantics(mergeDescendants = true) {},
                )
            }
            if (checking != null) {
                Text(
                    text = "正在检查 ${checking.target} …",
                    style = RunNoteTheme.typography.label,
                    color = colors.textMuted,
                    modifier = Modifier.testTag("server_checking"),
                )
            }
            if (failed != null) {
                RunNoteStatusStrip(
                    message = "无法连接 ${failed.target}：${failed.message}。服务器设置未更改。",
                    tone = StatusStripTone.Error,
                    modifier = Modifier.testTag("server_check_failed").semantics(mergeDescendants = true) {},
                )
                RunNotePrimaryButton(
                    text = "重试",
                    onClick = onRetryCheck,
                    modifier = Modifier.testTag("server_retry_check"),
                )
                RunNoteSecondaryButton(
                    text = "仍然切换（跳过连接检查）",
                    onClick = onSwitchWithoutCheck,
                    danger = true,
                    modifier = Modifier.testTag("server_switch_anyway"),
                )
                RunNoteSecondaryButton(
                    text = "取消",
                    onClick = onDismissStep,
                    modifier = Modifier.testTag("server_dismiss_failure"),
                )
            }
            if (recordingInProgress) {
                Text(
                    text = "正在记录跑步，结束或放弃后才能切换服务器。",
                    style = RunNoteTheme.typography.label,
                    color = colors.textMuted,
                    modifier = Modifier.testTag("server_switch_blocked"),
                )
            }

            if (failed == null) {
                RunNotePrimaryButton(
                    text = if (checking != null) "正在检查连接…" else "保存",
                    onClick = onSave,
                    enabled = !locked && state.input.isNotBlank(),
                    loading = checking != null,
                    modifier = Modifier.testTag("server_save_button"),
                )
                RunNoteSecondaryButton(
                    text = "取消",
                    onClick = if (checking != null) onDismissStep else onCancel,
                    modifier = Modifier.testTag("server_cancel_button"),
                )
                RunNoteSecondaryButton(
                    text = "恢复官方默认",
                    onClick = onRestoreOfficial,
                    enabled = !locked && !state.current.isOfficial,
                    modifier = Modifier.testTag("server_restore_default_button"),
                )
            }
        }
    }

    val confirming = step as? ServerSettingsStep.Confirming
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
        }
        AlertDialog(
            onDismissRequest = onDismissStep,
            title = { Text("切换服务器？", style = RunNoteTheme.typography.cardTitle) },
            text = {
                Text(text, style = RunNoteTheme.typography.body, modifier = Modifier.testTag("server_confirm_text"))
            },
            confirmButton = {
                TextButton(onClick = onConfirmSwitch, modifier = Modifier.testTag("server_confirm_switch")) {
                    Text("清除并切换", style = RunNoteTheme.typography.labelSemibold, color = colors.statusError)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissStep, modifier = Modifier.testTag("server_confirm_cancel")) {
                    Text("取消", style = RunNoteTheme.typography.labelSemibold, color = colors.textDefault)
                }
            },
            containerColor = colors.surfacePaper,
        )
    }
}
