// GENERATED FILE - DO NOT HAND-EDIT.
// Source: design/tokens/tokens.json + design/tokens/themes/{light,dark}.json
// Regenerate: python3 design/tokens/tools/build_android_tokens.py

package com.tingchieh.runnote.ui.theme.generated

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object RunNoteRadius {
    val control: Dp = 12.dp
    val controlEditorial: Dp = 10.dp
    val field: Dp = 10.dp
    val card: Dp = 24.dp
    val header: Dp = 16.dp
    val receiptSheet: Dp = 16.dp
    val well: Dp = 12.dp
    val sheet: Dp = 4.dp
    val pill: Dp = 9999.dp
    val brandMark: Dp = 10.dp
}

object RunNoteShapes {
    val control: RoundedCornerShape = RoundedCornerShape(RunNoteRadius.control)
    val controlEditorial: RoundedCornerShape = RoundedCornerShape(RunNoteRadius.controlEditorial)
    val field: RoundedCornerShape = RoundedCornerShape(RunNoteRadius.field)
    val card: RoundedCornerShape = RoundedCornerShape(RunNoteRadius.card)
    val header: RoundedCornerShape = RoundedCornerShape(RunNoteRadius.header)
    val receiptSheet: RoundedCornerShape = RoundedCornerShape(RunNoteRadius.receiptSheet)
    val well: RoundedCornerShape = RoundedCornerShape(RunNoteRadius.well)
    val sheet: RoundedCornerShape = RoundedCornerShape(RunNoteRadius.sheet)
    val pill: RoundedCornerShape = RoundedCornerShape(RunNoteRadius.pill)
    val brandMark: RoundedCornerShape = RoundedCornerShape(RunNoteRadius.brandMark)
    val receiptSheetTop: RoundedCornerShape = RoundedCornerShape(
        topStart = RunNoteRadius.receiptSheet,
        topEnd = RunNoteRadius.receiptSheet,
    )
    val headerTop: RoundedCornerShape = RoundedCornerShape(
        topStart = RunNoteRadius.header,
        topEnd = RunNoteRadius.header,
    )

    val Material3Shapes: Shapes = Shapes(
        extraSmall = sheet,
        small = controlEditorial,
        medium = controlEditorial,
        large = header,
        extraLarge = card,
    )
}
