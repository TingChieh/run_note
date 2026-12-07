package com.tingchieh.runnote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.tingchieh.runnote.R
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteSurfaceLevel
import com.tingchieh.runnote.ui.components.RunNoteTextField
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
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val focusManager = LocalFocusManager.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = RunNoteTheme.dimens.pageMarginCompact,
                vertical = RunNoteTheme.androidSpacing.space6,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space5),
        ) {
            // Brand mark + page heading
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                ) {
                    Box(
                        modifier = Modifier
                            .size(RunNoteTheme.dimens.avatarVisualSize)
                            .clip(RunNoteTheme.androidShapes.medium)
                            .background(fixed.brand),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_runnote_glyph),
                            contentDescription = null,
                            tint = fixed.onBrand,
                            modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                        )
                    }
                    Text(
                        text = "RunNote",
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                    )
                }

                Text(
                    text = "登录",
                    style = MaterialTheme.typography.headlineSmall,
                    color = scheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
            }

            // Status banners above the form
            if (!state.errorMessage.isNullOrBlank()) {
                RunNoteInlineBanner(
                    message = state.errorMessage,
                    tone = RunNoteBannerTone.Error,
                    modifier = Modifier.testTag("login_error_banner"),
                )
            } else if (!state.warningMessage.isNullOrBlank()) {
                RunNoteInlineBanner(
                    message = state.warningMessage,
                    tone = RunNoteBannerTone.Warning,
                    modifier = Modifier
                        .testTag("login_warning_banner")
                        .semantics { liveRegion = LiveRegionMode.Assertive },
                )
            } else if (!state.noticeMessage.isNullOrBlank()) {
                RunNoteInlineBanner(
                    message = state.noticeMessage,
                    tone = RunNoteBannerTone.Success,
                    modifier = Modifier.testTag("login_notice_banner"),
                )
            }

            // Credentials form
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4)) {
                RunNoteTextField(
                    value = state.email,
                    onValueChange = onEmailChange,
                    label = "邮箱",
                    enabled = !state.isSubmitting,
                    singleLine = true,
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                    autoCorrectEnabled = false,
                    contentType = ContentType.EmailAddress,
                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    modifier = Modifier
                        .testTag("email_input")
                        .semantics { contentDescription = "邮箱" },
                )

                RunNoteTextField(
                    value = state.password,
                    onValueChange = onPasswordChange,
                    label = "密码",
                    supportingText = "12–128 个字符",
                    enabled = !state.isSubmitting,
                    singleLine = true,
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false,
                    contentType = ContentType.Password,
                    visualTransformation = if (state.passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        val toggleLabel = if (state.passwordVisible) "隐藏密码" else "显示密码"
                        TextButton(
                            onClick = onTogglePasswordVisibility,
                            enabled = !state.isSubmitting,
                            contentPadding = PaddingValues(horizontal = RunNoteTheme.androidSpacing.space2),
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = RunNoteTheme.dimens.touchMin,
                                    minHeight = RunNoteTheme.dimens.touchMin,
                                )
                                .testTag("password_visibility_toggle")
                                .semantics { contentDescription = toggleLabel },
                        ) {
                            Text(
                                text = if (state.passwordVisible) "隐藏" else "显示",
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.primary,
                            )
                        }
                    },
                    onDone = {
                        if (state.canSubmit) {
                            focusManager.clearFocus()
                            onSubmit()
                        }
                    },
                    modifier = Modifier
                        .testTag("password_input")
                        .semantics { contentDescription = "密码" },
                )

                RunNoteButton(
                    text = if (state.isSubmitting) "正在登录…" else "登录",
                    onClick = {
                        focusManager.clearFocus()
                        onSubmit()
                    },
                    emphasis = RunNoteButtonEmphasis.Filled,
                    enabled = state.canSubmit,
                    loading = state.isSubmitting,
                    fullWidth = true,
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("login_submit_button"),
                )
            }

            // Server row
            RunNoteCard(level = RunNoteSurfaceLevel.Low) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .testTag("login_server_url")
                            .semantics(mergeDescendants = true) {},
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                    ) {
                        Text(
                            text = "服务器",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                        )
                        Text(
                            text = state.serverUrl,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurface,
                        )
                    }
                    if (onChangeServer != null) {
                        TextButton(
                            onClick = onChangeServer,
                            enabled = !state.isSubmitting,
                            contentPadding = PaddingValues(horizontal = RunNoteTheme.androidSpacing.space3),
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = RunNoteTheme.dimens.touchMin,
                                    minHeight = RunNoteTheme.dimens.touchMin,
                                )
                                .testTag("login_change_server")
                                .semantics { contentDescription = "更改服务器" },
                        ) {
                            Text(
                                text = "更改",
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.primary,
                            )
                        }
                    }
                }
            }

            Text(
                text = "登录凭据仅加密保存在本机",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}
