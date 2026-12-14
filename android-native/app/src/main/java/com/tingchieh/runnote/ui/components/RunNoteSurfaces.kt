package com.tingchieh.runnote.ui.components

import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Tonal surface hierarchy matching Material 3 `surfaceContainer*` roles.
 * Shadow elevation stays at 0dp for content surfaces; hierarchy is expressed solely via tone.
 */
enum class RunNoteSurfaceLevel {
    Lowest,
    Low,
    Standard,
    High,
    Highest,
    ;

    @Composable
    @ReadOnlyComposable
    fun containerColor(): Color = when (this) {
        Lowest -> MaterialTheme.colorScheme.surfaceContainerLowest
        Low -> MaterialTheme.colorScheme.surfaceContainerLow
        Standard -> MaterialTheme.colorScheme.surfaceContainer
        High -> MaterialTheme.colorScheme.surfaceContainerHigh
        Highest -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
}

/**
 * Editorial Bento card face: crisp white on warm paper in light mode, warm charcoal one step
 * above the OLED page in dark mode. Never follows Material You (neutral roles stay on brand).
 */
object RunNoteCardDefaults {
    @Composable
    @ReadOnlyComposable
    fun containerColor(): Color =
        if (RunNoteTheme.isDark) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        }

    /** Recessed wells inside a card: date blocks, badges, segmented tracks. */
    @Composable
    @ReadOnlyComposable
    fun wellColor(): Color =
        if (RunNoteTheme.isDark) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        }

    val shape: Shape
        get() = RunNoteTheme.androidShapes.medium
}

/** Shared bottom-sheet surface so every sheet matches the card face and the 16dp top radius. */
object RunNoteSheetDefaults {
    @Composable
    @ReadOnlyComposable
    fun containerColor(): Color = RunNoteCardDefaults.containerColor()

    @Composable
    @ReadOnlyComposable
    fun contentColor(): Color = MaterialTheme.colorScheme.onSurface

    val shape: Shape
        get() = RunNoteTheme.androidShapes.bottomSheetTop
}

internal val LocalRunNoteCardHostView = compositionLocalOf<View?> { null }
internal val LocalRunNoteCardDepth = compositionLocalOf { 0 }

/**
 * Flat Editorial Bento card: card face from [RunNoteCardDefaults], 1dp `outlineVariant`
 * hairline, 12dp corners and zero elevation. Pass [level] only to render a specific
 * `surfaceContainer*` step of the tonal ladder.
 *
 * Tracks the host [View] and card nesting depth via [CompositionLocalProvider] so popups,
 * dialogs, and bottom sheets (which render in their own window/view) reset to top-level card
 * context automatically while direct same-window nesting adapts softly without crashing.
 */
@Composable
fun RunNoteCard(
    modifier: Modifier = Modifier,
    level: RunNoteSurfaceLevel? = null,
    shape: Shape = RunNoteCardDefaults.shape,
    bordered: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(RunNoteTheme.androidSpacing.space4),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val currentHostView = LocalView.current
    val insideSameWindowCard = LocalRunNoteCardHostView.current === currentHostView &&
        LocalRunNoteCardDepth.current > 0
    val nextDepth = if (insideSameWindowCard) LocalRunNoteCardDepth.current + 1 else 1

    val border = if (bordered || insideSameWindowCard) {
        BorderStroke(RunNoteTheme.borders.hairline, MaterialTheme.colorScheme.outlineVariant)
    } else {
        null
    }
    val containerColor = level?.containerColor() ?: RunNoteCardDefaults.containerColor()
    val contentColor = MaterialTheme.colorScheme.onSurface
    val cardContent: @Composable () -> Unit = {
        CompositionLocalProvider(
            LocalRunNoteCardHostView provides currentHostView,
            LocalRunNoteCardDepth provides nextDepth,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                content = content,
            )
        }
    }

    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                .runNotePressScale(interactionSource = interactionSource, pressedScale = 0.985f),
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            tonalElevation = RunNoteTheme.androidElevation.level0,
            shadowElevation = RunNoteTheme.androidElevation.level0,
            border = border,
            content = cardContent,
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            tonalElevation = RunNoteTheme.androidElevation.level0,
            shadowElevation = RunNoteTheme.androidElevation.level0,
            border = border,
            content = cardContent,
        )
    }
}

/**
 * Section heading row with TalkBack heading semantics and an optional 48dp trailing text action.
 */
@Composable
fun RunNoteSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionEnabled: Boolean = true,
    actionModifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            color = if (compact) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (actionLabel != null && onAction != null) {
            RunNoteButton(
                text = actionLabel,
                onClick = onAction,
                emphasis = RunNoteButtonEmphasis.Text,
                enabled = actionEnabled,
                modifier = actionModifier,
            )
        }
    }
}

/**
 * 1dp `outlineVariant` divider with optional start inset aligned to list text.
 */
@Composable
fun RunNoteDivider(
    modifier: Modifier = Modifier,
    insetStart: Boolean = false,
) {
    HorizontalDivider(
        modifier = modifier.let { base ->
            if (insetStart) {
                base.padding(
                    start = RunNoteTheme.androidSpacing.space4 +
                        RunNoteTheme.dimens.avatarVisualSize +
                        RunNoteTheme.androidSpacing.space4,
                )
            } else {
                base
            }
        },
        thickness = RunNoteTheme.borders.hairline,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}
