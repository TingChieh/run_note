// GENERATED FILE - DO NOT HAND-EDIT.
// Source: design/tokens/android/android.tokens.json + design/tokens/themes/{light,dark}.json
// Regenerate: python3 design/tokens/tools/build_android_tokens.py

package com.tingchieh.runnote.ui.theme.generated

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

object RunNoteAndroidTypography {
    const val METRIC_MAX_FONT_SCALE: Float = 1.5f

    val displaySmall: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 36.sp,
        fontWeight = FontWeight(400),
        lineHeight = 44.sp,
        letterSpacing = 0.sp,
    )
    val headlineLarge: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 32.sp,
        fontWeight = FontWeight(600),
        lineHeight = 40.sp,
        letterSpacing = 0.sp,
    )
    val headlineSmall: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 24.sp,
        fontWeight = FontWeight(600),
        lineHeight = 32.sp,
        letterSpacing = 0.sp,
    )
    val titleLarge: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 22.sp,
        fontWeight = FontWeight(500),
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    )
    val titleMedium: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        fontWeight = FontWeight(600),
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    )
    val titleSmall: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        fontWeight = FontWeight(600),
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    )
    val bodyLarge: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        fontWeight = FontWeight(400),
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    )
    val bodyMedium: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        fontWeight = FontWeight(400),
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    )
    val bodySmall: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        fontWeight = FontWeight(400),
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
    )
    val labelLarge: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        fontWeight = FontWeight(500),
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    )
    val labelMedium: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        fontWeight = FontWeight(500),
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
    )
    val labelSmall: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        fontWeight = FontWeight(500),
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
    )
    val metricHero: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 56.sp,
        fontWeight = FontWeight(700),
        lineHeight = 60.sp,
        letterSpacing = (-0.02).em,
        fontFeatureSettings = "tnum",
    )
    val metricHeroExpanded: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 64.sp,
        fontWeight = FontWeight(700),
        lineHeight = 68.sp,
        letterSpacing = (-0.02).em,
        fontFeatureSettings = "tnum",
    )
    val metricLarge: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 32.sp,
        fontWeight = FontWeight(600),
        lineHeight = 36.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    )
    val metricMedium: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 22.sp,
        fontWeight = FontWeight(600),
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    )
    val metricSmall: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 17.sp,
        fontWeight = FontWeight(600),
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    )
    val recordHeroMax: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 120.sp,
        fontWeight = FontWeight(700),
        lineHeight = 124.sp,
        letterSpacing = (-0.03).em,
        fontFeatureSettings = "tnum",
    )
    val recordSecondaryMax: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 52.sp,
        fontWeight = FontWeight(700),
        lineHeight = 56.sp,
        letterSpacing = (-0.02).em,
        fontFeatureSettings = "tnum",
    )
    val unitHero: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 20.sp,
        fontWeight = FontWeight(500),
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    )
    val unit: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        fontWeight = FontWeight(500),
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    )

    val Material3Typography: Typography = Typography(
        displayLarge = metricHeroExpanded,
        displayMedium = metricHero,
        displaySmall = displaySmall,
        headlineLarge = headlineLarge,
        headlineMedium = headlineSmall,
        headlineSmall = headlineSmall,
        titleLarge = titleLarge,
        titleMedium = titleMedium,
        titleSmall = titleSmall,
        bodyLarge = bodyLarge,
        bodyMedium = bodyMedium,
        bodySmall = bodySmall,
        labelLarge = labelLarge,
        labelMedium = labelMedium,
        labelSmall = labelSmall,
    )
}
