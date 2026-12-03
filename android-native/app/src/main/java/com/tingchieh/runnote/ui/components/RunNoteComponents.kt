package com.tingchieh.runnote.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@Composable
fun RunNoteBrandBar(
    modifier: Modifier = Modifier,
) {
    val colors = RunNoteTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3),
    ) {
        Box(
            modifier = Modifier
                .size(RunNoteTheme.spacing.space8)
                .clip(RunNoteTheme.shapes.brandMark)
                .background(colors.brandLogo),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_runnote_glyph),
                contentDescription = null,
                tint = colors.brandOnLogo,
                modifier = Modifier.size(RunNoteTheme.spacing.space8),
            )
        }
        Text(
            text = "RunNote",
            style = RunNoteTheme.typography.sectionTitle,
            color = colors.textDefault,
        )
    }
}

@Composable
fun ReceiptCardContainer(
    title: String,
    meta: String,
    modifier: Modifier = Modifier,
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.receiptCapBg)
                .padding(
                    horizontal = RunNoteTheme.spacing.receiptSheetPadMin,
                    vertical = RunNoteTheme.spacing.headerPadMin,
                ),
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

enum class StatusStripTone {
    Error,
    Warning,
    Success,
}

@Composable
fun RunNoteStatusStrip(
    message: String,
    tone: StatusStripTone,
    modifier: Modifier = Modifier,
) {
    val colors = RunNoteTheme.colors
    val containerColor: Color
    val contentColor: Color
    val accentBorderColor: Color
    val liveRegionMode: LiveRegionMode

    when (tone) {
        StatusStripTone.Error -> {
            containerColor = colors.statusErrorSoft
            contentColor = colors.statusError
            accentBorderColor = colors.statusErrorBorder
            liveRegionMode = LiveRegionMode.Assertive
        }
        StatusStripTone.Warning -> {
            containerColor = colors.statusWarningSoft
            contentColor = colors.statusWarning
            accentBorderColor = colors.statusWarningBorder
            liveRegionMode = LiveRegionMode.Assertive
        }
        StatusStripTone.Success -> {
            containerColor = colors.statusSuccessSoft
            contentColor = colors.statusSuccess
            accentBorderColor = colors.statusSuccessBorder
            liveRegionMode = LiveRegionMode.Polite
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RunNoteTheme.shapes.controlEditorial)
            .background(containerColor)
            .border(
                width = RunNoteTheme.borders.hairline,
                color = accentBorderColor,
                shape = RunNoteTheme.shapes.controlEditorial,
            )
            .semantics { liveRegion = liveRegionMode },
    ) {
        Box(
            modifier = Modifier
                .width(RunNoteTheme.borders.statusStrip)
                .fillMaxHeight()
                .background(accentBorderColor),
        )
        Text(
            text = message,
            style = RunNoteTheme.typography.label,
            color = contentColor,
            modifier = Modifier.padding(
                horizontal = RunNoteTheme.spacing.space3,
                vertical = RunNoteTheme.spacing.space3,
            ),
        )
    }
}

@Composable
fun PerforatedDivider(
    modifier: Modifier = Modifier,
) {
    val lineColor = RunNoteTheme.colors.receiptPerforation
    val strokeWidth = RunNoteTheme.borders.perforation
    val dashSize = RunNoteTheme.spacing.space2
    val gapSize = RunNoteTheme.spacing.space1
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(strokeWidth),
    ) {
        val y = size.height / 2f
        drawLine(
            color = lineColor,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = strokeWidth.toPx(),
            pathEffect = PathEffect.dashPathEffect(
                floatArrayOf(dashSize.toPx(), gapSize.toPx()),
                0f,
            ),
        )
    }
}

@Composable
fun LedgerRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    /** Pass [Int.MAX_VALUE] where the value must never be cut (it then wraps at large font sizes). */
    valueMaxLines: Int = 2,
) {
    val colors = RunNoteTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = RunNoteTheme.spacing.space1),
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
        Text(
            text = value,
            style = RunNoteTheme.typography.metaMono,
            color = colors.textDefault,
            maxLines = valueMaxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun RunNotePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val colors = RunNoteTheme.colors
    val disabledAlpha = RunNoteTheme.opacity.disabledButton
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = RunNoteTheme.shapes.controlEditorial,
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = RunNoteTheme.elevation.level0,
            pressedElevation = RunNoteTheme.elevation.level0,
            focusedElevation = RunNoteTheme.elevation.level0,
            hoveredElevation = RunNoteTheme.elevation.level0,
            disabledElevation = RunNoteTheme.elevation.level0,
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.brandPrimary,
            contentColor = colors.brandOnPrimary,
            disabledContainerColor = colors.brandPrimary.copy(alpha = disabledAlpha),
            disabledContentColor = colors.brandOnPrimary.copy(alpha = disabledAlpha),
        ),
        contentPadding = PaddingValues(
            horizontal = RunNoteTheme.spacing.space4,
            vertical = RunNoteTheme.spacing.space2,
        ),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(
                minWidth = RunNoteTheme.touchTargets.minAndroid,
                minHeight = RunNoteTheme.touchTargets.minAndroid,
            ),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
                strokeWidth = RunNoteTheme.borders.rule,
                color = colors.brandOnPrimary,
            )
            Spacer(modifier = Modifier.width(RunNoteTheme.spacing.space2))
        }
        Text(
            text = text,
            style = RunNoteTheme.typography.labelSemibold,
        )
    }
}

@Composable
fun RunNoteSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val colors = RunNoteTheme.colors
    val disabledAlpha = RunNoteTheme.opacity.disabledButton
    val contentColor = if (danger) colors.statusError else colors.textDefault
    val borderColor = if (danger) colors.statusErrorBorder else colors.borderControl
    val effectiveBorderColor = if (enabled) borderColor else borderColor.copy(alpha = disabledAlpha)

    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RunNoteTheme.shapes.controlEditorial,
        border = BorderStroke(RunNoteTheme.borders.hairline, effectiveBorderColor),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.Transparent,
            contentColor = contentColor,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = contentColor.copy(alpha = disabledAlpha),
        ),
        contentPadding = PaddingValues(
            horizontal = RunNoteTheme.spacing.space4,
            vertical = RunNoteTheme.spacing.space2,
        ),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(
                minWidth = RunNoteTheme.touchTargets.minAndroid,
                minHeight = RunNoteTheme.touchTargets.minAndroid,
            ),
    ) {
        Text(
            text = text,
            style = RunNoteTheme.typography.labelSemibold,
        )
    }
}
