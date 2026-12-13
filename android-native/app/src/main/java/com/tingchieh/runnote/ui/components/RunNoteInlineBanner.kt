package com.tingchieh.runnote.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Semantic tone for [RunNoteInlineBanner].
 * Error, Warning, and Success use fixed status colors from [RunNoteTheme.fixed]; Info uses
 * neutral `surfaceContainerHigh`.
 */
enum class RunNoteBannerTone {
    Error,
    Warning,
    Success,
    Info,
}

private data class BannerStyle(
    val containerColor: Color,
    val contentColor: Color,
    val borderColor: Color,
    val iconColor: Color,
    @DrawableRes val iconRes: Int,
    val liveRegionMode: LiveRegionMode,
)

/**
 * Inline status banner following `design-system.md` §1.2 & §4:
 * icon + text + tonal container (replaces legacy 3dp left-edge status strip).
 * Error announces with [LiveRegionMode.Assertive]; Warning/Success/Info use [LiveRegionMode.Polite].
 */
@Composable
fun RunNoteInlineBanner(
    message: String,
    tone: RunNoteBannerTone,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionEnabled: Boolean = true,
    actionModifier: Modifier = Modifier,
) {
    val fixed = RunNoteTheme.fixed
    val scheme = MaterialTheme.colorScheme
    val style = when (tone) {
        RunNoteBannerTone.Error -> BannerStyle(
            containerColor = fixed.errorContainer,
            contentColor = fixed.onErrorContainer,
            borderColor = fixed.errorBorder,
            iconColor = fixed.error,
            iconRes = R.drawable.ic_rn_error,
            liveRegionMode = LiveRegionMode.Assertive,
        )
        RunNoteBannerTone.Warning -> BannerStyle(
            containerColor = fixed.warningContainer,
            contentColor = fixed.onWarningContainer,
            borderColor = fixed.warningBorder,
            iconColor = fixed.warning,
            iconRes = R.drawable.ic_rn_warning,
            liveRegionMode = LiveRegionMode.Polite,
        )
        RunNoteBannerTone.Success -> BannerStyle(
            containerColor = fixed.successContainer,
            contentColor = fixed.onSuccessContainer,
            borderColor = fixed.successBorder,
            iconColor = fixed.success,
            iconRes = R.drawable.ic_rn_success,
            liveRegionMode = LiveRegionMode.Polite,
        )
        RunNoteBannerTone.Info -> BannerStyle(
            containerColor = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
            borderColor = scheme.outlineVariant,
            iconColor = scheme.onSurfaceVariant,
            iconRes = R.drawable.ic_rn_info,
            liveRegionMode = LiveRegionMode.Polite,
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = style.liveRegionMode },
        shape = RunNoteTheme.androidShapes.medium,
        color = style.containerColor,
        contentColor = style.contentColor,
        tonalElevation = RunNoteTheme.androidElevation.level0,
        shadowElevation = RunNoteTheme.androidElevation.level0,
        border = BorderStroke(RunNoteTheme.borders.hairline, style.borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = RunNoteTheme.androidSpacing.space3,
                    vertical = RunNoteTheme.androidSpacing.space3,
                ),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                painter = painterResource(id = style.iconRes),
                contentDescription = null,
                tint = style.iconColor,
                modifier = Modifier.size(RunNoteTheme.iconSizes.control),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = style.contentColor,
                )
                if (actionLabel != null && onAction != null) {
                    RunNoteButton(
                        text = actionLabel,
                        onClick = onAction,
                        emphasis = RunNoteButtonEmphasis.Text,
                        enabled = actionEnabled,
                        danger = tone == RunNoteBannerTone.Error,
                        modifier = actionModifier,
                    )
                }
            }
        }
    }
}
