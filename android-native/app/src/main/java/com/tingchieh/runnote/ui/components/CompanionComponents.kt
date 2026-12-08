package com.tingchieh.runnote.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.data.TrendBucket
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@Composable
fun ReceiptSheetSurface(
    title: String,
    meta: String,
    modifier: Modifier = Modifier,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = RunNoteTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RunNoteTheme.shapes.receiptSheet)
            .background(colors.surfacePaper)
            .border(
                width = RunNoteTheme.borders.hairline,
                color = colors.receiptEdge,
                shape = RunNoteTheme.shapes.receiptSheet,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.receiptCapBg)
                .padding(
                    horizontal = RunNoteTheme.spacing.receiptSheetPadMin,
                    vertical = RunNoteTheme.spacing.headerPadMin,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
            ) {
                Text(
                    text = title,
                    style = RunNoteTheme.typography.pageTitle,
                    color = colors.receiptCapInk,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = meta,
                    style = RunNoteTheme.typography.metaMono,
                    color = colors.receiptCapMuted,
                )
            }
            if (headerAction != null) {
                headerAction()
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(RunNoteTheme.borders.hairline)
                .background(colors.receiptCapBorder),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunNoteTheme.spacing.receiptSheetPadMin),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
            content = content,
        )
    }
}

@Composable
fun ReceiptSectionHeader(
    eyebrow: String,
    title: String,
    modifier: Modifier = Modifier,
    showTopRule: Boolean = true,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = RunNoteTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
    ) {
        if (showTopRule) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(RunNoteTheme.borders.rule)
                    .background(colors.borderRule),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
            ) {
                Text(
                    text = eyebrow,
                    style = RunNoteTheme.typography.eyebrowMono,
                    color = colors.brandPrimary,
                )
                Text(
                    text = title,
                    style = RunNoteTheme.typography.sectionTitle,
                    color = colors.textDefault,
                    modifier = Modifier.semantics { heading() },
                )
            }
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    modifier = Modifier.defaultMinSize(
                        minWidth = RunNoteTheme.touchTargets.minAndroid,
                        minHeight = RunNoteTheme.touchTargets.minAndroid,
                    ),
                ) {
                    Text(
                        text = actionLabel,
                        style = RunNoteTheme.typography.labelSemibold,
                        color = colors.brandPrimary,
                    )
                }
            }
        }
    }
}

@Composable
fun YearStepper(
    year: Int,
    canDecrement: Boolean,
    canIncrement: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    onReceiptCap: Boolean = true,
) {
    val colors = RunNoteTheme.colors
    val contentColor = if (onReceiptCap) colors.receiptCapInk else colors.textDefault
    val borderColor = if (onReceiptCap) colors.receiptCapBorder else colors.borderControl

    Row(
        modifier = modifier
            .clip(RunNoteTheme.shapes.controlEditorial)
            .border(RunNoteTheme.borders.hairline, borderColor, RunNoteTheme.shapes.controlEditorial)
            .testTag("year_stepper"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onDecrement,
            enabled = canDecrement,
            modifier = Modifier
                .defaultMinSize(
                    minWidth = RunNoteTheme.touchTargets.minAndroid,
                    minHeight = RunNoteTheme.touchTargets.minAndroid,
                )
                .testTag("year_prev_button"),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_rn_chevron_left),
                contentDescription = "上一年",
                tint = if (canDecrement) contentColor else contentColor.copy(alpha = RunNoteTheme.opacity.disabledButton),
                modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
            )
        }
        Text(
            text = year.toString(),
            style = RunNoteTheme.typography.metaMono,
            color = contentColor,
            modifier = Modifier
                .padding(horizontal = RunNoteTheme.spacing.space2)
                .testTag("year_stepper_value"),
        )
        IconButton(
            onClick = onIncrement,
            enabled = canIncrement,
            modifier = Modifier
                .defaultMinSize(
                    minWidth = RunNoteTheme.touchTargets.minAndroid,
                    minHeight = RunNoteTheme.touchTargets.minAndroid,
                )
                .testTag("year_next_button"),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_rn_chevron_right),
                contentDescription = "下一年",
                tint = if (canIncrement) contentColor else contentColor.copy(alpha = RunNoteTheme.opacity.disabledButton),
                modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
            )
        }
    }
}

enum class FeedbackTone {
    Empty,
    Error,
    Info,
}

@Composable
fun RunNoteFeedbackState(
    title: String,
    tone: FeedbackTone,
    modifier: Modifier = Modifier,
    detail: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = RunNoteTheme.colors
    val bgColor: Color
    val borderColor: Color
    val titleColor: Color
    val liveMode: LiveRegionMode

    when (tone) {
        FeedbackTone.Error -> {
            bgColor = colors.statusErrorSoft
            borderColor = colors.statusErrorBorder
            titleColor = colors.statusError
            liveMode = LiveRegionMode.Assertive
        }
        FeedbackTone.Empty, FeedbackTone.Info -> {
            bgColor = colors.surfaceMuted
            borderColor = colors.borderDefault
            titleColor = colors.textDefault
            liveMode = LiveRegionMode.Polite
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RunNoteTheme.shapes.controlEditorial)
            .background(bgColor)
            .border(RunNoteTheme.borders.hairline, borderColor, RunNoteTheme.shapes.controlEditorial)
            .padding(RunNoteTheme.spacing.space4)
            .semantics { liveRegion = liveMode },
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
    ) {
        Text(
            text = title,
            style = RunNoteTheme.typography.labelSemibold,
            color = titleColor,
        )
        if (!detail.isNullOrBlank()) {
            Text(
                text = detail,
                style = RunNoteTheme.typography.label,
                color = colors.textMuted,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(RunNoteTheme.spacing.space1))
            RunNoteSecondaryButton(
                text = actionLabel,
                onClick = onAction,
            )
        }
    }
}

@Composable
fun RunNoteSkeletonBlock(
    lineCount: Int = 3,
    modifier: Modifier = Modifier,
) {
    val colors = RunNoteTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "正在加载内容" },
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3),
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
                    .height(RunNoteTheme.spacing.space4)
                    .clip(RunNoteTheme.shapes.sheet)
                    .background(colors.surfaceMuted),
            )
        }
    }
}

@Composable
fun LedgerMetricRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String = "",
) {
    val colors = RunNoteTheme.colors
    val spoken = CompanionFormatters.talkBackMetric(label, value, unit)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = RunNoteTheme.spacing.space1)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
    ) {
        Text(
            text = label,
            style = RunNoteTheme.typography.label,
            color = colors.textMuted,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(RunNoteTheme.borders.hairline)
                .background(colors.receiptLeader),
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
        ) {
            Text(
                text = value,
                style = RunNoteTheme.typography.metaMono,
                color = colors.textDefault,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (unit.isNotBlank() && value != CompanionFormatters.MISSING_VALUE) {
                Text(
                    text = unit,
                    style = RunNoteTheme.typography.unitMono,
                    color = colors.brandPrimary,
                )
            }
        }
    }
}

data class TripletMetricItem(
    val label: String,
    val value: String,
    val unit: String = "",
)

@Composable
fun MetricTripletRow(
    items: List<TripletMetricItem>,
    modifier: Modifier = Modifier,
) {
    val colors = RunNoteTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(vertical = RunNoteTheme.spacing.space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { idx, item ->
            if (idx > 0) {
                Box(
                    modifier = Modifier
                        .width(RunNoteTheme.borders.hairline)
                        .fillMaxHeight()
                        .background(colors.borderDefault),
                )
            }
            val spoken = CompanionFormatters.talkBackMetric(item.label, item.value, item.unit)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = RunNoteTheme.spacing.space2)
                    .clearAndSetSemantics { contentDescription = spoken },
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
            ) {
                Text(
                    text = item.label,
                    style = RunNoteTheme.typography.caption,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
                ) {
                    Text(
                        text = item.value,
                        style = RunNoteTheme.typography.cardTitle,
                        color = colors.textDefault,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.unit.isNotBlank() && item.value != CompanionFormatters.MISSING_VALUE) {
                        Text(
                            text = item.unit,
                            style = RunNoteTheme.typography.unitMono,
                            color = colors.brandPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ActivityListRow(
    activity: ActivityItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
    horizontalPadding: Dp = RunNoteTheme.dimens.pageMarginCompact,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val density = LocalDensity.current
    val cappedMetricDensity = Density(
        density = density.density,
        fontScale = density.fontScale.coerceAtMost(RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE),
    )

    val monthDay = CompanionFormatters.formatMonthDay(activity.activityDate)
    val weekday = CompanionFormatters.formatWeekdayZh(activity.activityDate)
    val distanceVal = CompanionFormatters.formatDistanceValue(activity.distanceM)
    val durationVal = CompanionFormatters.formatDuration(activity.primaryDurationSeconds)
    val paceVal = CompanionFormatters.formatPaceValue(activity.avgPaceSecondsPerKm)
    val paceDisplay = CompanionFormatters.formatPace(activity.avgPaceSecondsPerKm)
    val startTime = CompanionFormatters.formatStartTime(activity.startedAt, activity.timezone)
    val hasQualityWarning =
        activity.temporalQuality != TemporalQuality.COMPLETE || activity.qualityWarnings.isNotEmpty()
    val nonPrivateVisibility = activity.visibility.takeIf { it != ActivityVisibility.PRIVATE }

    val spokenRow = buildString {
        append(activity.activityDate)
        if (weekday.isNotEmpty()) append(" $weekday")
        if (startTime != CompanionFormatters.MISSING_VALUE) append(" $startTime")
        append("，")
        append(activity.title)
        if (activity.category.isNotBlank()) {
            append("，分类：")
            append(activity.category)
        }
        append("，")
        append(CompanionFormatters.talkBackMetric("距离", distanceVal, "公里"))
        append("，")
        append(CompanionFormatters.talkBackMetric("用时", durationVal))
        append("，")
        append(CompanionFormatters.talkBackMetric("配速", paceVal, "每公里"))
        if (activity.hasRoute) {
            append("，含路线轨迹")
        }
        if (hasQualityWarning) {
            val detail = if (activity.temporalQuality != TemporalQuality.COMPLETE) {
                CompanionFormatters.qualityLabel(activity.temporalQuality)
            } else {
                activity.qualityWarnings.firstOrNull()?.let { CompanionFormatters.warningLabel(it) }
            }
            append("，数据质量提示")
            if (!detail.isNullOrBlank()) {
                append("：")
                append(detail)
            }
        }
        if (nonPrivateVisibility != null) {
            append("，可见性：")
            append(CompanionFormatters.visibilityLabel(nonPrivateVisibility))
        }
    }

    val metaParts = buildList {
        if (startTime != CompanionFormatters.MISSING_VALUE) add(startTime)
        if (activity.category.isNotBlank()) add(activity.category)
    }

    val visibilityIconRes = when (nonPrivateVisibility) {
        ActivityVisibility.PUBLIC -> R.drawable.ic_rn_globe
        ActivityVisibility.UNLISTED -> R.drawable.ic_rn_link
        ActivityVisibility.PRIVATE, null -> null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = RunNoteTheme.dimens.listItemHeight2)
            .padding(
                horizontal = horizontalPadding,
                vertical = RunNoteTheme.androidSpacing.space3,
            )
            .semantics(mergeDescendants = true) { contentDescription = spokenRow }
            .testTag("activity_row_${activity.id}"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        if (stacked) {
            val stackedMeta = buildList {
                add(if (weekday.isNotEmpty()) "$monthDay $weekday" else monthDay)
                if (startTime != CompanionFormatters.MISSING_VALUE) add(startTime)
                if (activity.category.isNotBlank()) add(activity.category)
            }
            Text(
                text = stackedMeta.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = activity.title,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                    ) {
                        Text(
                            text = distanceVal,
                            style = RunNoteTheme.androidTypography.metricSmall,
                            color = scheme.onSurface,
                            maxLines = 1,
                        )
                        if (distanceVal != CompanionFormatters.MISSING_VALUE) {
                            Text(
                                text = "km",
                                style = RunNoteTheme.androidTypography.unit,
                                color = scheme.primary,
                                maxLines = 1,
                            )
                        }
                    }
                    ActivityStatusIcons(
                        activityId = activity.id,
                        hasRoute = activity.hasRoute,
                        hasQualityWarning = hasQualityWarning,
                        visibilityIconRes = visibilityIconRes,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = durationVal,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = paceDisplay,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
            ) {
                // Leading date column (48dp token)
                CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                    Column(
                        modifier = Modifier
                            .width(RunNoteTheme.dimens.activityRowLeading)
                            .padding(top = RunNoteTheme.androidSpacing.space1),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                    ) {
                        Text(
                            text = monthDay,
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            maxLines = 1,
                        )
                        if (weekday.isNotEmpty()) {
                            Text(
                                text = weekday,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Text + metrics column
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    // Row 1: title + primary distance
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                    ) {
                        Text(
                            text = activity.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                            ) {
                                Text(
                                    text = distanceVal,
                                    style = RunNoteTheme.androidTypography.metricSmall,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                )
                                if (distanceVal != CompanionFormatters.MISSING_VALUE) {
                                    Text(
                                        text = "km",
                                        style = RunNoteTheme.androidTypography.unit,
                                        color = scheme.primary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    // Row 2: time + category + status icons (route, quality warning, non-private visibility)
                    if (metaParts.isNotEmpty() || activity.hasRoute || hasQualityWarning || visibilityIconRes != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                        ) {
                            if (metaParts.isNotEmpty()) {
                                Text(
                                    text = metaParts.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                            ActivityStatusIcons(
                                activityId = activity.id,
                                hasRoute = activity.hasRoute,
                                hasQualityWarning = hasQualityWarning,
                                visibilityIconRes = visibilityIconRes,
                            )
                        }
                    }

                    // Row 3: secondary metrics (duration + pace)
                    CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = durationVal,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            Text(
                                text = paceDisplay,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityStatusIcons(
    activityId: String,
    hasRoute: Boolean,
    hasQualityWarning: Boolean,
    visibilityIconRes: Int?,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    if (!hasRoute && !hasQualityWarning && visibilityIconRes == null) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        if (hasRoute) {
            Icon(
                painter = painterResource(id = R.drawable.ic_rn_route),
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier
                    .size(RunNoteTheme.iconSizes.stepper)
                    .testTag("activity_route_icon_$activityId"),
            )
        }
        if (hasQualityWarning) {
            Icon(
                painter = painterResource(id = R.drawable.ic_rn_warning),
                contentDescription = null,
                tint = fixed.warning,
                modifier = Modifier
                    .size(RunNoteTheme.iconSizes.stepper)
                    .testTag("activity_quality_warning_$activityId"),
            )
        }
        if (visibilityIconRes != null) {
            Icon(
                painter = painterResource(id = visibilityIconRes),
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier
                    .size(RunNoteTheme.iconSizes.stepper)
                    .testTag("activity_visibility_icon_$activityId"),
            )
        }
    }
}

@Composable
fun UnderlineTabStrip(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RunNoteTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .border(
                border = BorderStroke(RunNoteTheme.borders.hairline, colors.borderDefault),
                shape = RunNoteTheme.shapes.sheet,
            )
            .clip(RunNoteTheme.shapes.sheet)
            .background(colors.surfaceWell),
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
    ) {
        tabs.forEachIndexed { idx, label ->
            val isSelected = idx == selectedIndex
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Tab) { onSelect(idx) }
                    .defaultMinSize(minHeight = RunNoteTheme.touchTargets.minAndroid)
                    .semantics { selected = isSelected }
                    .testTag("underline_tab_$idx"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = RunNoteTheme.spacing.space2),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = if (isSelected) RunNoteTheme.typography.labelSemibold else RunNoteTheme.typography.label,
                        color = if (isSelected) colors.textDefault else colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(RunNoteTheme.borders.rule)
                        .background(if (isSelected) colors.borderRule else Color.Transparent),
                )
            }
        }
    }
}

/**
 * Editorial rectangular monthly trend chart matching design/specs/components.md §7:
 * - Straight rectangular bars in brand.primary
 * - Single peak bar in chart.peak (with 1dp ink border in light theme for contrast compensation)
 * - Baseline only (no gridlines)
 * - TalkBack summary + expandable full data table
 */
@Composable
fun MonthlyTrendBarChart(
    buckets: List<TrendBucket>,
    year: Int,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = RunNoteTheme.isDark,
) {
    val colors = RunNoteTheme.colors
    val fixed = RunNoteTheme.fixed
    var tableExpanded by remember { mutableStateOf(false) }

    val maxDistance = remember(buckets) { buckets.maxOfOrNull { it.distanceM } ?: 0.0 }
    val peakIndex = remember(buckets, maxDistance) {
        if (maxDistance <= 0.0) -1 else buckets.indexOfFirst { it.distanceM == maxDistance }
    }
    val peakBucket = buckets.getOrNull(peakIndex)
    val chartSummary = remember(buckets, peakBucket, year) {
        if (peakBucket == null || peakBucket.distanceM <= 0.0) {
            "$year 年各月暂无跑步里程记录"
        } else {
            val monthName = CompanionFormatters.formatMonthLabelShort(peakBucket.bucketStart)
            val dist = CompanionFormatters.formatDistanceKm(peakBucket.distanceM)
            "$year 年月度里程柱状图，峰值 $monthName $dist，共 ${buckets.count { it.activityCount > 0 }} 个活跃月"
        }
    }

    val barColor = fixed.dataPrimary
    val peakColor = fixed.dataHighlight
    val peakInkBorder = colors.textDefault
    val baselineColor = colors.borderDefault
    val emptySlotColor = colors.receiptPerforation
    val chartHeight = RunNoteTheme.spacing.space12 + RunNoteTheme.spacing.space12 + RunNoteTheme.spacing.space8
    val baselineStroke = RunNoteTheme.borders.hairline

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("monthly_trend_chart"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3),
    ) {
        // Peak readout bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (peakBucket != null && peakBucket.distanceM > 0.0) {
                    "峰值 · ${CompanionFormatters.formatMonthLabelShort(peakBucket.bucketStart)} ${CompanionFormatters.formatDistanceKm(peakBucket.distanceM)}"
                } else {
                    "月度里程分布"
                },
                style = RunNoteTheme.typography.labelSemibold,
                color = colors.textDefault,
            )
            Text(
                text = "$year",
                style = RunNoteTheme.typography.metaMono,
                color = colors.textMuted,
            )
        }

        // Canvas chart inside surfaceWell
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RunNoteTheme.shapes.well)
                .background(colors.surfaceWell)
                .padding(RunNoteTheme.spacing.space3)
                .semantics { contentDescription = chartSummary },
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(chartHeight),
            ) {
                val count = buckets.size.coerceAtLeast(1)
                val slotWidth = size.width / count
                val barWidth = (slotWidth * 0.56f).coerceAtMost(28f * density)
                val chartBottom = size.height - baselineStroke.toPx()
                val usableHeight = (chartBottom - baselineStroke.toPx() * 2f).coerceAtLeast(1f)

                // Baseline only (no gridlines per components.md §7)
                drawLine(
                    color = baselineColor,
                    start = Offset(0f, chartBottom),
                    end = Offset(size.width, chartBottom),
                    strokeWidth = baselineStroke.toPx(),
                )

                buckets.forEachIndexed { idx, bucket ->
                    val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                    if (bucket.distanceM <= 0.0 || maxDistance <= 0.0) {
                        val slotH = baselineStroke.toPx() * 2f
                        drawRect(
                            color = emptySlotColor,
                            topLeft = Offset(left, chartBottom - slotH),
                            size = Size(barWidth, slotH),
                        )
                    } else {
                        val ratio = (bucket.distanceM / maxDistance).toFloat().coerceIn(0.06f, 1f)
                        val barH = usableHeight * ratio
                        val top = chartBottom - barH
                        val isPeak = idx == peakIndex
                        drawRect(
                            color = if (isPeak) peakColor else barColor,
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barH),
                        )
                        if (isPeak && !darkTheme) {
                            drawRect(
                                color = peakInkBorder,
                                topLeft = Offset(left, top),
                                size = Size(barWidth, barH),
                                style = Stroke(width = baselineStroke.toPx()),
                            )
                        }
                    }
                }
            }

            // Month axis labels
            Row(modifier = Modifier.fillMaxWidth()) {
                buckets.forEachIndexed { idx, bucket ->
                    val isPeak = idx == peakIndex && bucket.distanceM > 0.0
                    Text(
                        text = CompanionFormatters.parseLocalDate(bucket.bucketStart)?.monthValue?.toString() ?: "",
                        style = if (isPeak) RunNoteTheme.typography.labelSemibold else RunNoteTheme.typography.caption,
                        color = if (isPeak) colors.textDefault else colors.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Expandable data table fallback for accessibility (components.md §7)
        TextButton(
            onClick = { tableExpanded = !tableExpanded },
            modifier = Modifier
                .defaultMinSize(
                    minWidth = RunNoteTheme.touchTargets.minAndroid,
                    minHeight = RunNoteTheme.touchTargets.minAndroid,
                )
                .testTag("toggle_trends_table_button"),
        ) {
            Text(
                text = if (tableExpanded) "收起月度数据表" else "展开月度数据表",
                style = RunNoteTheme.typography.labelSemibold,
                color = colors.brandPrimary,
            )
        }

        if (tableExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("trends_data_table"),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
            ) {
                buckets.forEach { bucket ->
                    val monthLabel = CompanionFormatters.formatMonthLabelShort(bucket.bucketStart)
                    val dist = CompanionFormatters.formatDistanceKm(bucket.distanceM)
                    val runs = "${bucket.activityCount} 次"
                    val partialTag = if (bucket.isPartial) " · 进行中" else ""
                    LedgerMetricRow(
                        label = "$monthLabel$partialTag",
                        value = "$dist · $runs",
                    )
                }
            }
        }
    }
}
