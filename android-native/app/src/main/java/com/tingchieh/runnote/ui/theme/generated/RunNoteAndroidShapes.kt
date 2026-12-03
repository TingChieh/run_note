// GENERATED FILE - DO NOT HAND-EDIT.
// Source: design/tokens/android/android.tokens.json + design/tokens/themes/{light,dark}.json
// Regenerate: python3 design/tokens/tools/build_android_tokens.py

package com.tingchieh.runnote.ui.theme.generated

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object RunNoteAndroidRadius {
    val extraSmall: Dp = 4.dp
    val small: Dp = 8.dp
    val medium: Dp = 12.dp
    val large: Dp = 16.dp
    val extraLarge: Dp = 28.dp
}

object RunNoteAndroidShapes {
    val extraSmall: RoundedCornerShape = RoundedCornerShape(RunNoteAndroidRadius.extraSmall)
    val small: RoundedCornerShape = RoundedCornerShape(RunNoteAndroidRadius.small)
    val medium: RoundedCornerShape = RoundedCornerShape(RunNoteAndroidRadius.medium)
    val large: RoundedCornerShape = RoundedCornerShape(RunNoteAndroidRadius.large)
    val extraLarge: RoundedCornerShape = RoundedCornerShape(RunNoteAndroidRadius.extraLarge)
    val full: RoundedCornerShape = CircleShape
    val bottomSheetTop: RoundedCornerShape = RoundedCornerShape(
        topStart = RunNoteAndroidRadius.extraLarge,
        topEnd = RunNoteAndroidRadius.extraLarge,
    )

    val Material3Shapes: Shapes = Shapes(
        extraSmall = extraSmall,
        small = small,
        medium = medium,
        large = large,
        extraLarge = extraLarge,
    )
}
