// GENERATED FILE - DO NOT HAND-EDIT.
// Source: design/tokens/android/android.tokens.json + design/tokens/themes/{light,dark}.json
// Regenerate: python3 design/tokens/tools/build_android_tokens.py

package com.tingchieh.runnote.ui.theme.generated

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

const val RUNNOTE_ANDROID_TOKENS_VERSION: String = "1.0.0"
const val RUNNOTE_SHARED_TOKENS_VERSION: String = "1.0.0"

/**
 * Normative RunNote brand Material 3 color schemes (light and dark).
 * Used on Android 11 and below, when system dynamic color is turned off,
 * or as full fallback when a dynamic scheme fails runtime contrast validation.
 */
object RunNoteBrandScheme {
    val Light: ColorScheme = lightColorScheme(
        primary = Color(0xFF17745CL), // #17745c
        onPrimary = Color(0xFFFFFFFFL), // #ffffff
        primaryContainer = Color(0xFFCFEACDL), // #cfeacd
        onPrimaryContainer = Color(0xFF14532DL), // #14532d
        secondary = Color(0xFF17745CL), // #17745c
        onSecondary = Color(0xFFFFFFFFL), // #ffffff
        secondaryContainer = Color(0xFFE3F3D9L), // #e3f3d9
        onSecondaryContainer = Color(0xFF14532DL), // #14532d
        tertiary = Color(0xFFE0AB00L), // #e0ab00
        onTertiary = Color(0xFF1E2C22L), // #1e2c22
        tertiaryContainer = Color(0xFFF5C519L), // #f5c519
        onTertiaryContainer = Color(0xFF1E2C22L), // #1e2c22
        background = Color(0xFFF6F7F4L), // #f6f7f4
        onBackground = Color(0xFF202D23L), // #202d23
        surface = Color(0xFFF6F7F4L), // #f6f7f4
        onSurface = Color(0xFF202D23L), // #202d23
        surfaceVariant = Color(0xFFEFF2E9L), // #eff2e9
        onSurfaceVariant = Color(0xFF5C695EL), // #5c695e
        surfaceContainerLowest = Color(0xFFFFFFFFL), // #ffffff
        surfaceContainerLow = Color(0xFFFCFCF7L), // #fcfcf7
        surfaceContainer = Color(0xFFF2F4ECL), // #f2f4ec
        surfaceContainerHigh = Color(0xFFEFF2E9L), // #eff2e9
        surfaceContainerHighest = Color(0xFFEAECE4L), // #eaece4
        outline = Color(0xFF7C8E82L), // #7c8e82
        outlineVariant = Color(0xFFE0E6DAL), // #e0e6da
        error = Color(0xFFA52B32L), // #a52b32
        onError = Color(0xFFFFFFFFL), // #ffffff
        errorContainer = Color(0xFFFFF1F1L), // #fff1f1
        onErrorContainer = Color(0xFFA52B32L), // #a52b32
        inverseSurface = Color(0xFF202D23L), // #202d23
        inverseOnSurface = Color(0xFFF6F7F4L), // #f6f7f4
        inversePrimary = Color(0xFF77D4ACL), // #77d4ac
        scrim = Color(0x80000000L), // #00000080
        surfaceTint = Color.Transparent,
    )

    val Dark: ColorScheme = darkColorScheme(
        primary = Color(0xFF77D4ACL), // #77d4ac
        onPrimary = Color(0xFF10251BL), // #10251b
        primaryContainer = Color(0xFF2C3A32L), // #2c3a32
        onPrimaryContainer = Color(0xFF9CE4C3L), // #9ce4c3
        secondary = Color(0xFF77D4ACL), // #77d4ac
        onSecondary = Color(0xFF10251BL), // #10251b
        secondaryContainer = Color(0xFF2C3A32L), // #2c3a32
        onSecondaryContainer = Color(0xFFC7EDB5L), // #c7edb5
        tertiary = Color(0xFFF5C519L), // #f5c519
        onTertiary = Color(0xFF1C1B19L), // #1c1b19
        tertiaryContainer = Color(0xFF3A3020L), // #3a3020
        onTertiaryContainer = Color(0xFFF5D391L), // #f5d391
        background = Color(0xFF1C1B19L), // #1c1b19
        onBackground = Color(0xFFF2F0EEL), // #f2f0ee
        surface = Color(0xFF1C1B19L), // #1c1b19
        onSurface = Color(0xFFF2F0EEL), // #f2f0ee
        surfaceVariant = Color(0xFF312F2CL), // #312f2c
        onSurfaceVariant = Color(0xFFB1ACA6L), // #b1aca6
        surfaceContainerLowest = Color(0xFF161514L), // #161514
        surfaceContainerLow = Color(0xFF201E1CL), // #201e1c
        surfaceContainer = Color(0xFF292725L), // #292725
        surfaceContainerHigh = Color(0xFF312F2CL), // #312f2c
        surfaceContainerHighest = Color(0xFF3A3735L), // #3a3735
        outline = Color(0xFF827D77L), // #827d77
        outlineVariant = Color(0xFF46433FL), // #46433f
        error = Color(0xFFFFADB1L), // #ffadb1
        onError = Color(0xFF10251BL), // #10251b
        errorContainer = Color(0xFF40252AL), // #40252a
        onErrorContainer = Color(0xFFFFADB1L), // #ffadb1
        inverseSurface = Color(0xFFF2F0EEL), // #f2f0ee
        inverseOnSurface = Color(0xFF1C1B19L), // #1c1b19
        inversePrimary = Color(0xFF17745CL), // #17745c
        scrim = Color(0x80000000L), // #00000080
        surfaceTint = Color.Transparent,
    )

    fun colorScheme(darkTheme: Boolean): ColorScheme =
        if (darkTheme) Dark else Light

    fun roleMap(darkTheme: Boolean): Map<String, Color> {
        val s = colorScheme(darkTheme)
        return mapOf(
            "primary" to s.primary,
            "onPrimary" to s.onPrimary,
            "primaryContainer" to s.primaryContainer,
            "onPrimaryContainer" to s.onPrimaryContainer,
            "secondary" to s.secondary,
            "onSecondary" to s.onSecondary,
            "secondaryContainer" to s.secondaryContainer,
            "onSecondaryContainer" to s.onSecondaryContainer,
            "tertiary" to s.tertiary,
            "onTertiary" to s.onTertiary,
            "tertiaryContainer" to s.tertiaryContainer,
            "onTertiaryContainer" to s.onTertiaryContainer,
            "background" to s.background,
            "onBackground" to s.onBackground,
            "surface" to s.surface,
            "onSurface" to s.onSurface,
            "surfaceVariant" to s.surfaceVariant,
            "onSurfaceVariant" to s.onSurfaceVariant,
            "surfaceContainerLowest" to s.surfaceContainerLowest,
            "surfaceContainerLow" to s.surfaceContainerLow,
            "surfaceContainer" to s.surfaceContainer,
            "surfaceContainerHigh" to s.surfaceContainerHigh,
            "surfaceContainerHighest" to s.surfaceContainerHighest,
            "outline" to s.outline,
            "outlineVariant" to s.outlineVariant,
            "error" to s.error,
            "onError" to s.onError,
            "errorContainer" to s.errorContainer,
            "onErrorContainer" to s.onErrorContainer,
            "inverseSurface" to s.inverseSurface,
            "inverseOnSurface" to s.inverseOnSurface,
            "inversePrimary" to s.inversePrimary,
            "scrim" to s.scrim,
        )
    }
}
