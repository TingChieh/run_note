package com.tingchieh.runnote.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Material 3 emphasis tiers for RunNote action buttons.
 * Uses [MaterialTheme.colorScheme] for standard actions (supporting brand & dynamic color)
 * and [RunNoteTheme.fixed] error tokens when `danger = true`.
 */
enum class RunNoteButtonEmphasis {
    Filled,
    Tonal,
    Outlined,
    Text,
}

@Composable
fun RunNoteButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasis: RunNoteButtonEmphasis = RunNoteButtonEmphasis.Filled,
    enabled: Boolean = true,
    loading: Boolean = false,
    danger: Boolean = false,
    fullWidth: Boolean = false,
    @DrawableRes leadingIconRes: Int? = null,
) {
    val fixed = RunNoteTheme.fixed
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = RunNoteTheme.reduceMotion
    val interactiveEnabled = enabled && !loading
    val interactionSource = remember { MutableInteractionSource() }
    val sizingModifier = modifier
        .let { if (fullWidth) it.fillMaxWidth() else it }
        .runNotePressScale(
            interactionSource = interactionSource,
            enabled = interactiveEnabled,
            pressedScale = 0.97f,
        )
    val contentPadding = PaddingValues(
        horizontal = RunNoteTheme.androidSpacing.space4,
        vertical = RunNoteTheme.androidSpacing.space2,
    )
    // Editorial Bento: compact 12dp corners; only status pills and the top-bar run pill stay full.
    val shape = RunNoteTheme.androidShapes.medium
    val flatElevation = ButtonDefaults.buttonElevation(
        defaultElevation = RunNoteTheme.androidElevation.level0,
        pressedElevation = RunNoteTheme.androidElevation.level0,
        focusedElevation = RunNoteTheme.androidElevation.level0,
        hoveredElevation = RunNoteTheme.androidElevation.level0,
        disabledElevation = RunNoteTheme.androidElevation.level0,
    )

    val leadingKey = when {
        loading -> -1
        leadingIconRes != null -> leadingIconRes
        else -> 0
    }
    val buttonContent: @Composable () -> Unit = {
        if (leadingKey != 0) {
            AnimatedContent(
                targetState = leadingKey,
                transitionSpec = {
                    if (reduceMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(tween(RunNoteTheme.motion.chartSelectionMs)) + scaleIn(initialScale = 0.8f)) togetherWith
                            (fadeOut(tween(RunNoteTheme.motion.chartSelectionMs)) + scaleOut(targetScale = 0.8f))
                    }
                },
                label = "rn_button_leading",
            ) { state ->
                when {
                    state == -1 -> CircularProgressIndicator(
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                        strokeWidth = RunNoteTheme.borders.hairline,
                        color = LocalContentColor.current,
                    )
                    state > 0 -> Icon(
                        painter = painterResource(id = state),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                }
            }
            Spacer(modifier = Modifier.width(RunNoteTheme.androidSpacing.space2))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
        )
    }

    when (emphasis) {
        RunNoteButtonEmphasis.Filled -> Button(
            onClick = onClick,
            enabled = interactiveEnabled,
            interactionSource = interactionSource,
            shape = shape,
            elevation = flatElevation,
            colors = if (danger) {
                ButtonDefaults.buttonColors(
                    containerColor = fixed.error,
                    contentColor = fixed.onError,
                )
            } else {
                ButtonDefaults.buttonColors(
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary,
                )
            },
            contentPadding = contentPadding,
            modifier = sizingModifier,
        ) {
            buttonContent()
        }

        RunNoteButtonEmphasis.Tonal -> FilledTonalButton(
            onClick = onClick,
            enabled = interactiveEnabled,
            interactionSource = interactionSource,
            shape = shape,
            elevation = flatElevation,
            colors = if (danger) {
                ButtonDefaults.filledTonalButtonColors(
                    containerColor = fixed.errorContainer,
                    contentColor = fixed.onErrorContainer,
                )
            } else {
                ButtonDefaults.filledTonalButtonColors(
                    containerColor = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                )
            },
            contentPadding = contentPadding,
            modifier = sizingModifier,
        ) {
            buttonContent()
        }

        RunNoteButtonEmphasis.Outlined -> OutlinedButton(
            onClick = onClick,
            enabled = interactiveEnabled,
            interactionSource = interactionSource,
            shape = shape,
            border = BorderStroke(
                width = RunNoteTheme.borders.hairline,
                color = when {
                    !interactiveEnabled -> scheme.outlineVariant
                    danger -> fixed.errorBorder
                    else -> scheme.outline
                },
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = if (danger) fixed.error else scheme.primary,
            ),
            contentPadding = contentPadding,
            modifier = sizingModifier,
        ) {
            buttonContent()
        }

        RunNoteButtonEmphasis.Text -> TextButton(
            onClick = onClick,
            enabled = interactiveEnabled,
            interactionSource = interactionSource,
            shape = shape,
            colors = ButtonDefaults.textButtonColors(
                contentColor = if (danger) fixed.error else scheme.primary,
            ),
            contentPadding = PaddingValues(
                horizontal = RunNoteTheme.androidSpacing.space3,
                vertical = RunNoteTheme.androidSpacing.space2,
            ),
            modifier = sizingModifier,
        ) {
            buttonContent()
        }
    }
}

/**
 * Accessible icon action relying on M3 `minimumInteractiveComponentSize` for a 48dp touch target
 * while keeping the visible 40dp icon container and 24dp icon glyph.
 */
@Composable
fun RunNoteIconAction(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tonal: Boolean = false,
    tint: Color? = null,
    liveRegion: LiveRegionMode? = null,
) {
    val actionModifier = modifier
        .let { base ->
            if (liveRegion != null) {
                base.semantics { this.liveRegion = liveRegion }
            } else {
                base
            }
        }

    val iconSlot: @Composable () -> Unit = {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = LocalContentColor.current,
            modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
        )
    }

    if (tonal) {
        val baseContent = tint ?: MaterialTheme.colorScheme.onSecondaryContainer
        FilledTonalIconButton(
            onClick = onClick,
            enabled = enabled,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = baseContent,
                disabledContentColor = baseContent.copy(alpha = 0.38f),
            ),
            modifier = actionModifier,
            content = iconSlot,
        )
    } else {
        val baseContent = tint ?: MaterialTheme.colorScheme.onSurfaceVariant
        IconButton(
            onClick = onClick,
            enabled = enabled,
            colors = IconButtonDefaults.iconButtonColors(
                contentColor = baseContent,
                disabledContentColor = baseContent.copy(alpha = 0.38f),
            ),
            modifier = actionModifier,
            content = iconSlot,
        )
    }
}
