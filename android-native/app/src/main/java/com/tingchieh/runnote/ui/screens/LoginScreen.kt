package com.tingchieh.runnote.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.ui.components.LedgerRow
import com.tingchieh.runnote.ui.components.PerforatedDivider
import com.tingchieh.runnote.ui.components.ReceiptCardContainer
import com.tingchieh.runnote.ui.components.RunNoteBrandBar
import com.tingchieh.runnote.ui.components.RunNotePrimaryButton
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@Composable
fun LoginScreen(
    state: AuthUiState.Unauthenticated,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    /** Opens server settings (self-hosted URL); null hides the entry. */
    onChangeServer: (() -> Unit)? = null,
) {
    val colors = RunNoteTheme.colors
    val focusManager = LocalFocusManager.current
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.textDefault,
        unfocusedTextColor = colors.textDefault,
        disabledTextColor = colors.textDefault.copy(alpha = RunNoteTheme.opacity.disabled),
        focusedContainerColor = colors.surfaceDefault,
        unfocusedContainerColor = colors.surfaceDefault,
        disabledContainerColor = colors.surfaceMuted,
        focusedBorderColor = colors.controlAccent,
        unfocusedBorderColor = colors.borderControl,
        disabledBorderColor = colors.borderDefault,
        errorBorderColor = colors.statusError,
        cursorColor = colors.controlAccent,
        focusedSupportingTextColor = colors.textMuted,
        unfocusedSupportingTextColor = colors.textMuted,
        errorSupportingTextColor = colors.statusError,
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = RunNoteTheme.layout.appPageMarginPhone,
                vertical = RunNoteTheme.spacing.space6,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space6),
    ) {
        RunNoteBrandBar(
            modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
        )

        ReceiptCardContainer(
            title = "登录",
            meta = "RUNNOTE · 账号登录",
            modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
        ) {
            if (!state.errorMessage.isNullOrBlank()) {
                RunNoteStatusStrip(
                    message = state.errorMessage,
                    tone = StatusStripTone.Error,
                    modifier = Modifier.testTag("login_error_banner"),
                )
            } else if (!state.warningMessage.isNullOrBlank()) {
                RunNoteStatusStrip(
                    message = state.warningMessage,
                    tone = StatusStripTone.Warning,
                    modifier = Modifier.testTag("login_warning_banner"),
                )
            } else if (!state.noticeMessage.isNullOrBlank()) {
                RunNoteStatusStrip(
                    message = state.noticeMessage,
                    tone = StatusStripTone.Success,
                    modifier = Modifier.testTag("login_notice_banner"),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
            ) {
                LedgerRow(
                    label = "服务器",
                    value = state.serverUrl,
                    valueMaxLines = Int.MAX_VALUE,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("login_server_url")
                        .semantics(mergeDescendants = true) {},
                )
                if (onChangeServer != null) {
                    TextButton(
                        onClick = onChangeServer,
                        enabled = !state.isSubmitting,
                        contentPadding = PaddingValues(horizontal = RunNoteTheme.spacing.space2),
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = RunNoteTheme.touchTargets.minAndroid,
                                minHeight = RunNoteTheme.touchTargets.minAndroid,
                            )
                            .testTag("login_change_server")
                            .semantics { contentDescription = "更改服务器" },
                    ) {
                        Text(
                            text = "更改",
                            style = RunNoteTheme.typography.label,
                            color = colors.brandPrimary,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2)) {
                Text(
                    text = "邮箱",
                    style = RunNoteTheme.typography.label,
                    color = colors.textDefault,
                )
                OutlinedTextField(
                    value = state.email,
                    onValueChange = onEmailChange,
                    enabled = !state.isSubmitting,
                    singleLine = true,
                    textStyle = RunNoteTheme.typography.body,
                    shape = RunNoteTheme.shapes.field,
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = RunNoteTheme.touchTargets.fieldTouch)
                        .testTag("email_input")
                        .semantics {
                            contentDescription = "邮箱"
                            contentType = ContentType.EmailAddress
                        },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2)) {
                Text(
                    text = "密码",
                    style = RunNoteTheme.typography.label,
                    color = colors.textDefault,
                )
                OutlinedTextField(
                    value = state.password,
                    onValueChange = onPasswordChange,
                    enabled = !state.isSubmitting,
                    singleLine = true,
                    textStyle = RunNoteTheme.typography.body,
                    shape = RunNoteTheme.shapes.field,
                    colors = fieldColors,
                    visualTransformation = if (state.passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    supportingText = {
                        Text(
                            text = "12–128 个字符",
                            style = RunNoteTheme.typography.caption,
                            color = colors.textMuted,
                        )
                    },
                    trailingIcon = {
                        val toggleLabel = if (state.passwordVisible) "隐藏密码" else "显示密码"
                        TextButton(
                            onClick = onTogglePasswordVisibility,
                            enabled = !state.isSubmitting,
                            contentPadding = PaddingValues(horizontal = RunNoteTheme.spacing.space2),
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = RunNoteTheme.touchTargets.minAndroid,
                                    minHeight = RunNoteTheme.touchTargets.minAndroid,
                                )
                                .testTag("password_visibility_toggle")
                                .semantics { contentDescription = toggleLabel },
                        ) {
                            Text(
                                text = if (state.passwordVisible) "隐藏" else "显示",
                                style = RunNoteTheme.typography.label,
                                color = colors.brandPrimary,
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                        autoCorrectEnabled = false,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (state.canSubmit) {
                                focusManager.clearFocus()
                                onSubmit()
                            }
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = RunNoteTheme.touchTargets.fieldTouch)
                        .testTag("password_input")
                        .semantics {
                            contentDescription = "密码"
                            contentType = ContentType.Password
                        },
                )
            }

            RunNotePrimaryButton(
                text = if (state.isSubmitting) "正在登录…" else "登录",
                onClick = {
                    focusManager.clearFocus()
                    onSubmit()
                },
                enabled = state.canSubmit,
                loading = state.isSubmitting,
                modifier = Modifier.testTag("login_submit_button"),
            )

            PerforatedDivider()

            Text(
                text = "登录凭据仅加密保存在本机",
                style = RunNoteTheme.typography.caption,
                color = colors.textMuted,
            )
        }
    }
}
