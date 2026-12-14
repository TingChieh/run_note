package com.tingchieh.runnote.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Runtime WCAG 2.x contrast validator for Material You dynamic [ColorScheme] instances.
 *
 * Thresholds match design/specs/android/material-you.md section 4. If any required pair fails,
 * the caller must fall back to the entire [com.tingchieh.runnote.ui.theme.generated.RunNoteBrandScheme]
 * rather than mixing individual roles.
 */
object DynamicColorValidator {
    const val MIN_TEXT_CONTRAST: Double = 4.5
    const val MIN_OUTLINE_CONTRAST: Double = 3.0

    fun relativeLuminance(color: Color): Double {
        val srgb = color.convert(ColorSpaces.Srgb)
        fun linearize(channel: Float): Double {
            val c = channel.toDouble().coerceIn(0.0, 1.0)
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(srgb.red) +
            0.7152 * linearize(srgb.green) +
            0.0722 * linearize(srgb.blue)
    }

    fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /**
     * Card face RunNote actually paints content on: white `surfaceContainerLowest` in light mode,
     * warm charcoal `surfaceContainer` in dark mode (the lowest dark role is darker than the page).
     */
    fun cardSurface(scheme: ColorScheme, darkTheme: Boolean? = null): Color {
        val dark = darkTheme ?: (relativeLuminance(scheme.surface) < 0.5)
        return if (dark) scheme.surfaceContainer else scheme.surfaceContainerLowest
    }

    fun isValid(scheme: ColorScheme, darkTheme: Boolean? = null): Boolean {
        val textPairs = listOf(
            scheme.primary to cardSurface(scheme, darkTheme),
            scheme.onPrimary to scheme.primary,
            scheme.onPrimaryContainer to scheme.primaryContainer,
            scheme.onSecondary to scheme.secondary,
            scheme.onSecondaryContainer to scheme.secondaryContainer,
            scheme.onTertiary to scheme.tertiary,
            scheme.onTertiaryContainer to scheme.tertiaryContainer,
            scheme.onSurface to scheme.surface,
            scheme.onSurfaceVariant to scheme.surface,
            scheme.onSurfaceVariant to scheme.surfaceContainerHighest,
            scheme.primary to scheme.surface,
            scheme.inverseOnSurface to scheme.inverseSurface,
        )
        if (textPairs.any { (fg, bg) -> contrastRatio(fg, bg) < MIN_TEXT_CONTRAST }) {
            return false
        }
        return contrastRatio(scheme.outline, scheme.surface) >= MIN_OUTLINE_CONTRAST
    }

    fun validatedOrNull(candidate: ColorScheme, darkTheme: Boolean? = null): ColorScheme? =
        if (isValid(candidate, darkTheme)) candidate else null
}
