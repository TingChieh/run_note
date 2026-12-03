package com.tingchieh.runnote.ui.theme

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidElevation
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidShapes
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidSpacing
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidTypography
import com.tingchieh.runnote.ui.theme.generated.RunNoteBorders
import com.tingchieh.runnote.ui.theme.generated.RunNoteBrandScheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteColorScheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteColors
import com.tingchieh.runnote.ui.theme.generated.RunNoteDimens
import com.tingchieh.runnote.ui.theme.generated.RunNoteElevation
import com.tingchieh.runnote.ui.theme.generated.RunNoteFixedColorSchemes
import com.tingchieh.runnote.ui.theme.generated.RunNoteFixedColors
import com.tingchieh.runnote.ui.theme.generated.RunNoteIconSizes
import com.tingchieh.runnote.ui.theme.generated.RunNoteLayout
import com.tingchieh.runnote.ui.theme.generated.RunNoteMotion
import com.tingchieh.runnote.ui.theme.generated.RunNoteOpacity
import com.tingchieh.runnote.ui.theme.generated.RunNoteRadius
import com.tingchieh.runnote.ui.theme.generated.RunNoteShapes
import com.tingchieh.runnote.ui.theme.generated.RunNoteSpacing
import com.tingchieh.runnote.ui.theme.generated.RunNoteTouchTargets
import com.tingchieh.runnote.ui.theme.generated.RunNoteTypography

val LocalRunNoteColors = staticCompositionLocalOf<RunNoteColorScheme> { RunNoteColors.Light }

val LocalRunNoteFixedColors = staticCompositionLocalOf<RunNoteFixedColors> {
    RunNoteFixedColorSchemes.Light
}

val LocalRunNoteIsDark = staticCompositionLocalOf { false }

/**
 * True when the system has animations disabled (Settings.Global.ANIMATOR_DURATION_SCALE == 0f).
 * Motion transitions should skip to their end state, while hold-to-finish recording timers remain
 * timestamp-based and unaffected by animator scale.
 */
val LocalReduceMotion = staticCompositionLocalOf { false }

fun supportsDynamicColor(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.S

fun readSystemReduceMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
}.getOrDefault(false)

internal fun resolveMaterial3ColorScheme(
    darkTheme: Boolean,
    useSystemColor: Boolean,
    sdkInt: Int = Build.VERSION.SDK_INT,
    dynamicSchemeSupplier: () -> ColorScheme?,
): ColorScheme {
    if (supportsDynamicColor(sdkInt) && useSystemColor) {
        val candidate = runCatching { dynamicSchemeSupplier() }.getOrNull()
        val validated = candidate?.let(DynamicColorValidator::validatedOrNull)
        if (validated != null) {
            return validated.copy(surfaceTint = Color.Transparent)
        }
    }
    return RunNoteBrandScheme.colorScheme(darkTheme = darkTheme)
}

object RunNoteTheme {
    val colors: RunNoteColorScheme
        @Composable
        @ReadOnlyComposable
        get() = LocalRunNoteColors.current

    /** Fixed brand/data/recording/status/map/health colors that never follow Material You wallpaper. */
    val fixed: RunNoteFixedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalRunNoteFixedColors.current

    val isDark: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalRunNoteIsDark.current

    val reduceMotion: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalReduceMotion.current

    val dimens: RunNoteDimens = RunNoteDimens
    val androidSpacing: RunNoteAndroidSpacing = RunNoteAndroidSpacing
    val androidTypography: RunNoteAndroidTypography = RunNoteAndroidTypography
    val androidShapes: RunNoteAndroidShapes = RunNoteAndroidShapes
    val androidElevation: RunNoteAndroidElevation = RunNoteAndroidElevation
    val motion: RunNoteMotion = RunNoteMotion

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
    useSystemColor: Boolean = true,
    reduceMotion: Boolean? = null,
    sdkInt: Int = Build.VERSION.SDK_INT,
    dynamicColorSchemeProvider: ((darkTheme: Boolean) -> ColorScheme?)? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val legacyColors = if (darkTheme) RunNoteColors.Dark else RunNoteColors.Light
    val fixedColors = RunNoteFixedColorSchemes.forTheme(darkTheme = darkTheme)
    val resolvedReduceMotion = reduceMotion ?: readSystemReduceMotion(context)

    val material3Colors = resolveMaterial3ColorScheme(
        darkTheme = darkTheme,
        useSystemColor = useSystemColor,
        sdkInt = sdkInt,
        dynamicSchemeSupplier = {
            if (dynamicColorSchemeProvider != null) {
                dynamicColorSchemeProvider(darkTheme)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                null
            }
        },
    )

    CompositionLocalProvider(
        LocalRunNoteColors provides legacyColors,
        LocalRunNoteFixedColors provides fixedColors,
        LocalRunNoteIsDark provides darkTheme,
        LocalReduceMotion provides resolvedReduceMotion,
    ) {
        MaterialTheme(
            colorScheme = material3Colors,
            typography = RunNoteAndroidTypography.Material3Typography,
            shapes = RunNoteAndroidShapes.Material3Shapes,
            content = content,
        )
    }
}
