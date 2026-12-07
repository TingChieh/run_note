package com.tingchieh.runnote.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Material 3 list row wrapper enforcing RunNote `listItemHeight1/2/3` (>= 48dp touch target),
 * optional `primaryContainer` leading badge, and optional inset 1dp `outlineVariant` divider.
 */
@Composable
fun RunNoteListRow(
    headline: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    overlineText: String? = null,
    trailingText: String? = null,
    @DrawableRes leadingIconRes: Int? = null,
    leadingIconContainerColor: Color? = null,
    leadingIconContentColor: Color? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    showDivider: Boolean = false,
    itemModifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val minHeight = when {
        !overlineText.isNullOrBlank() && !supportingText.isNullOrBlank() -> RunNoteTheme.dimens.listItemHeight3
        !supportingText.isNullOrBlank() || !overlineText.isNullOrBlank() -> RunNoteTheme.dimens.listItemHeight2
        else -> RunNoteTheme.dimens.listItemHeight1
    }

    val listItemModifier = itemModifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = minHeight)
        .let { base ->
            if (onClick != null) {
                base.clickable(role = Role.Button, onClick = onClick)
            } else {
                base
            }
        }

    Column(modifier = modifier.semantics(mergeDescendants = true) {}) {
        ListItem(
            headlineContent = {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                )
            },
            overlineContent = overlineText?.let { text ->
                {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            },
            supportingContent = supportingText?.let { text ->
                {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            },
            leadingContent = leadingIconRes?.let { resId ->
                {
                    Box(
                        modifier = Modifier
                            .size(RunNoteTheme.dimens.avatarVisualSize)
                            .clip(RunNoteTheme.androidShapes.full)
                            .background(leadingIconContainerColor ?: scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(id = resId),
                            contentDescription = null,
                            tint = leadingIconContentColor ?: scheme.onPrimaryContainer,
                            modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                        )
                    }
                }
            },
            trailingContent = trailingContent ?: trailingText?.let { text ->
                {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            },
            colors = ListItemDefaults.colors(
                containerColor = Color.Transparent,
                headlineColor = scheme.onSurface,
                supportingColor = scheme.onSurfaceVariant,
                overlineColor = scheme.onSurfaceVariant,
                trailingIconColor = scheme.onSurfaceVariant,
            ),
            modifier = listItemModifier,
        )
        if (showDivider) {
            RunNoteDivider(insetStart = leadingIconRes != null)
        }
    }
}

/**
 * Clean non-receipt key-value metric row (`SansSerif` + `tnum` capped at [METRIC_MAX_FONT_SCALE],
 * unit in `onSurfaceVariant`, TalkBack-friendly missing-value description).
 */
@Composable
fun RunNoteKeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String = "",
    talkBackSpokenValue: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val spoken = talkBackSpokenValue ?: CompanionFormatters.talkBackMetric(label, value, unit)
    val currentDensity = LocalDensity.current
    val cappedMetricDensity = Density(
        density = currentDensity.density,
        fontScale = currentDensity.fontScale.coerceAtMost(RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE),
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = RunNoteTheme.androidSpacing.space8)
            .padding(vertical = RunNoteTheme.androidSpacing.space2)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                Text(
                    text = value,
                    style = RunNoteTheme.androidTypography.metricSmall,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (unit.isNotBlank() && value != CompanionFormatters.MISSING_VALUE) {
                Text(
                    text = unit,
                    style = RunNoteTheme.androidTypography.unit,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Accessible collapsible disclosure helper with a 48dp toggle row and `LocalReduceMotion` support.
 */
@Composable
fun RunNoteDisclosure(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = RunNoteTheme.reduceMotion
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(
            durationMillis = if (reduceMotion) 0 else RunNoteTheme.motion.chartSelectionMs,
        ),
        label = "disclosure_chevron_rotation",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RunNoteTheme.androidShapes.small)
                .clickable(role = Role.Button, onClick = onToggle)
                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                .padding(
                    horizontal = RunNoteTheme.androidSpacing.space2,
                    vertical = RunNoteTheme.androidSpacing.space2,
                )
                .semantics(mergeDescendants = true) {
                    stateDescription = if (expanded) "已展开" else "已收起"
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = scheme.primary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(id = R.drawable.ic_rn_chevron_down),
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier
                    .size(RunNoteTheme.iconSizes.control)
                    .rotate(chevronRotation),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = if (reduceMotion) {
                EnterTransition.None
            } else {
                expandVertically(tween(RunNoteTheme.motion.destinationFadeMs)) +
                    fadeIn(tween(RunNoteTheme.motion.destinationFadeMs))
            },
            exit = if (reduceMotion) {
                ExitTransition.None
            } else {
                shrinkVertically(tween(RunNoteTheme.motion.destinationFadeMs)) +
                    fadeOut(tween(RunNoteTheme.motion.destinationFadeMs))
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = RunNoteTheme.androidSpacing.space2,
                        end = RunNoteTheme.androidSpacing.space2,
                        bottom = RunNoteTheme.androidSpacing.space2,
                    ),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                content = content,
            )
        }
    }
}
