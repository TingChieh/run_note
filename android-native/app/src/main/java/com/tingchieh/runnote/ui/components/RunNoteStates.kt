package com.tingchieh.runnote.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.delay

/**
 * Static loading skeleton using `surfaceContainerHigh` (no shimmer animation).
 * Defaults [delayMs] to [RunNoteTheme.motion.skeletonDelayMs] (300ms) to avoid flash on fast loads.
 */
@Composable
fun RunNoteSkeleton(
    modifier: Modifier = Modifier,
    lineCount: Int = 3,
    delayMs: Int = RunNoteTheme.motion.skeletonDelayMs,
    contentDescription: String = "正在加载内容",
) {
    var visible by remember(delayMs) { mutableStateOf(delayMs <= 0) }
    if (delayMs > 0) {
        LaunchedEffect(delayMs) {
            delay(delayMs.toLong())
            visible = true
        }
    }
    if (!visible) return

    val skeletonColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                this.contentDescription = contentDescription
                liveRegion = LiveRegionMode.Polite
            },
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
    ) {
        repeat(lineCount) { idx ->
            val widthFraction = when (idx % 3) {
                0 -> 0.55f
                1 -> 1f
                else -> 0.78f
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth(widthFraction)
                    .height(RunNoteTheme.androidSpacing.space4)
                    .clip(RunNoteTheme.androidShapes.small)
                    .background(skeletonColor),
            )
        }
    }
}

/**
 * Shared empty / full-page error state layout: icon (48dp) + title + concise description + single action.
 */
@Composable
fun RunNoteStateView(
    title: String,
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    description: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    isError: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val liveMode = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
    val iconTint = if (isError) fixed.error else scheme.onSurfaceVariant

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = RunNoteTheme.androidSpacing.space6,
                vertical = RunNoteTheme.androidSpacing.space8,
            )
            .semantics { liveRegion = liveMode },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(RunNoteTheme.dimens.emptyStateIconSize),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        if (!description.isNullOrBlank()) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space1))
            RunNoteButton(
                text = actionLabel,
                onClick = onAction,
                emphasis = if (isError) RunNoteButtonEmphasis.Filled else RunNoteButtonEmphasis.Tonal,
            )
        }
    }
}

@Composable
fun RunNoteEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    @DrawableRes iconRes: Int = R.drawable.ic_rn_info,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    RunNoteStateView(
        title = title,
        iconRes = iconRes,
        modifier = modifier,
        description = description,
        actionLabel = actionLabel,
        onAction = onAction,
        isError = false,
    )
}

@Composable
fun RunNoteErrorState(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    @DrawableRes iconRes: Int = R.drawable.ic_rn_error,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    RunNoteStateView(
        title = title,
        iconRes = iconRes,
        modifier = modifier,
        description = description,
        actionLabel = actionLabel,
        onAction = onAction,
        isError = true,
    )
}
