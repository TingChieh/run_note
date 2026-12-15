package com.tingchieh.runnote.ui.components

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Material 3 form text field wrapper with label, supporting/error text, TalkBack error
 * semantics, 48dp minimum height, and IME next/done focus handling.
 */
@Composable
fun RunNoteTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    autoCorrectEnabled: Boolean = true,
    onNext: (() -> Unit)? = null,
    onDone: (() -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    contentType: ContentType? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val focusManager = LocalFocusManager.current
    val resolvedError = errorText?.takeIf { it.isNotBlank() }
    val hasError = resolvedError != null
    val resolvedSupporting = resolvedError ?: supportingText?.takeIf { it.isNotBlank() }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        readOnly = readOnly,
        singleLine = singleLine,
        maxLines = maxLines,
        textStyle = MaterialTheme.typography.bodyLarge,
        label = { Text(text = label) },
        placeholder = placeholder?.let { hint ->
            { Text(text = hint, style = MaterialTheme.typography.bodyLarge) }
        },
        supportingText = resolvedSupporting?.let { text ->
            {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = if (hasError) {
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    } else {
                        Modifier
                    },
                )
            }
        },
        isError = hasError,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        visualTransformation = visualTransformation,
        shape = RunNoteTheme.androidShapes.medium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = scheme.onSurface,
            unfocusedTextColor = scheme.onSurface,
            disabledTextColor = scheme.onSurface.copy(alpha = RunNoteTheme.opacity.disabled),
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = scheme.surfaceContainerHigh,
            errorContainerColor = Color.Transparent,
            focusedBorderColor = scheme.primary,
            unfocusedBorderColor = scheme.outline,
            disabledBorderColor = scheme.outlineVariant,
            errorBorderColor = fixed.error,
            focusedLabelColor = scheme.primary,
            unfocusedLabelColor = scheme.onSurfaceVariant,
            disabledLabelColor = scheme.onSurfaceVariant.copy(alpha = RunNoteTheme.opacity.disabled),
            errorLabelColor = fixed.error,
            cursorColor = scheme.primary,
            errorCursorColor = fixed.error,
            focusedSupportingTextColor = scheme.onSurfaceVariant,
            unfocusedSupportingTextColor = scheme.onSurfaceVariant,
            disabledSupportingTextColor = scheme.onSurfaceVariant.copy(alpha = RunNoteTheme.opacity.disabled),
            errorSupportingTextColor = fixed.error,
        ),
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction,
            autoCorrectEnabled = autoCorrectEnabled,
        ),
        keyboardActions = KeyboardActions(
            onNext = {
                if (onNext != null) {
                    onNext()
                } else {
                    focusManager.moveFocus(FocusDirection.Next)
                }
            },
            onDone = {
                focusManager.clearFocus()
                onDone?.invoke()
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
            .semantics {
                if (resolvedError != null) {
                    error(resolvedError)
                }
                if (contentType != null) {
                    this.contentType = contentType
                }
            },
    )
}
