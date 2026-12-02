package com.tingchieh.runnote.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.tingchieh.runnote.ui.theme.generated.RunNoteBorders
import com.tingchieh.runnote.ui.theme.generated.RunNoteColorScheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteColors
import com.tingchieh.runnote.ui.theme.generated.RunNoteElevation
import com.tingchieh.runnote.ui.theme.generated.RunNoteIconSizes
import com.tingchieh.runnote.ui.theme.generated.RunNoteLayout
import com.tingchieh.runnote.ui.theme.generated.RunNoteOpacity
import com.tingchieh.runnote.ui.theme.generated.RunNoteRadius
import com.tingchieh.runnote.ui.theme.generated.RunNoteShapes
import com.tingchieh.runnote.ui.theme.generated.RunNoteSpacing
import com.tingchieh.runnote.ui.theme.generated.RunNoteTouchTargets
import com.tingchieh.runnote.ui.theme.generated.RunNoteTypography

/**
 * Dynamic Material You color extraction is intentionally disabled per
 * design/specs/cross-platform.md section 2.
 */
const val RUNNOTE_DYNAMIC_COLOR_ENABLED: Boolean = false

val LocalRunNoteColors = staticCompositionLocalOf<RunNoteColorScheme> { RunNoteColors.Light }

object RunNoteTheme {
    val colors: RunNoteColorScheme
        @Composable
        @ReadOnlyComposable
        get() = LocalRunNoteColors.current

    val typography: RunNoteTypography = RunNoteTypography
    val shapes: RunNoteShapes = RunNoteShapes
    val radius: RunNoteRadius = RunNoteRadius
    val spacing: RunNoteSpacing = RunNoteSpacing
    val layout: RunNoteLayout = RunNoteLayout
    val borders: RunNoteBorders = RunNoteBorders
    val touchTargets: RunNoteTouchTargets = RunNoteTouchTargets
    val opacity: RunNoteOpacity = RunNoteOpacity
    val iconSizes: RunNoteIconSizes = RunNoteIconSizes
    val elevation: RunNoteElevation = RunNoteElevation
}

@Composable
fun RunNoteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) RunNoteColors.Dark else RunNoteColors.Light
    val material3Colors = RunNoteColors.toMaterial3ColorScheme(darkTheme = darkTheme)

    CompositionLocalProvider(LocalRunNoteColors provides colors) {
        MaterialTheme(
            colorScheme = material3Colors,
            typography = RunNoteTypography.Material3Typography,
            shapes = RunNoteShapes.Material3Shapes,
            content = content,
        )
    }
}
