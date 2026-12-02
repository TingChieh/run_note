// GENERATED FILE - DO NOT HAND-EDIT.
// Source: design/tokens/tokens.json + design/tokens/themes/{light,dark}.json
// Regenerate: python3 design/tokens/tools/build_android_tokens.py

package com.tingchieh.runnote.ui.theme.generated

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

object RunNoteFontSizes {
    val caption: TextUnit = 12.sp
    val small: TextUnit = 14.sp
    val body: TextUnit = 16.sp
    val card: TextUnit = 18.sp
    val section: TextUnit = 20.sp
    val stat: TextUnit = 28.sp
    val title: TextUnit = 40.sp
    val display: TextUnit = 48.sp
    val figureMin: TextUnit = 64.sp
    val figureMax: TextUnit = 88.sp
    val periodHeroMin: TextUnit = 56.sp
    val periodHeroMax: TextUnit = 128.sp
    val recapHeroMin: TextUnit = 44.sp
    val recapHeroMax: TextUnit = 96.sp
    val recapUnitMin: TextUnit = 18.sp
    val recapUnitMax: TextUnit = 28.sp
    val recapLedgerMin: TextUnit = 22.sp
    val recapLedgerMax: TextUnit = 31.2.sp
    val recHeroMax: TextUnit = 136.sp
    val recHeroLongMax: TextUnit = 96.sp
    val recHeroXlongMax: TextUnit = 80.sp
    val recSub: TextUnit = 52.sp
    val recSubNarrowMin: TextUnit = 32.sp
    val recSubNarrowMax: TextUnit = 40.sp
    val recUnit: TextUnit = 24.sp
    val recAction: TextUnit = 22.sp
    val captionFluidMin: TextUnit = 11.sp
    val bodyFluidMin: TextUnit = 14.sp
    val statFluidMin: TextUnit = 22.sp
}

object RunNoteFontWeights {
    val regular: FontWeight = FontWeight(400)
    val medium: FontWeight = FontWeight(500)
    val semibold: FontWeight = FontWeight(600)
    val bold: FontWeight = FontWeight(700)
}

object RunNoteLineHeights {
    const val rec: Float = 0.9f
    const val solid: Float = 1f
    const val hero: Float = 1.02f
    const val tight: Float = 1.15f
    const val title: Float = 1.25f
    const val heading: Float = 1.4f
    const val body: Float = 1.65f
}

object RunNoteLetterSpacings {
    val title: TextUnit = 0.sp
    val heading: TextUnit = 0.sp
    val tight: TextUnit = (-0.03).em
    val rec: TextUnit = (-0.04).em
    val recSub: TextUnit = (-0.02).em
    val caps: TextUnit = (0.12).em
}

object RunNoteTypography {
    val pageTitle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 28.sp,
        fontWeight = FontWeight(700),
        lineHeight = 35.sp,
        letterSpacing = 0.sp,
    )
    val sectionTitle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 20.sp,
        fontWeight = FontWeight(600),
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    )
    val cardTitle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 18.sp,
        fontWeight = FontWeight(600),
        lineHeight = 25.2.sp,
        letterSpacing = 0.sp,
    )
    val body: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        fontWeight = FontWeight(400),
        lineHeight = 26.4.sp,
        letterSpacing = 0.sp,
    )
    val label: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        fontWeight = FontWeight(500),
        lineHeight = 19.6.sp,
        letterSpacing = 0.sp,
    )
    val caption: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        fontWeight = FontWeight(400),
        lineHeight = 16.8.sp,
        letterSpacing = 0.sp,
    )
    val metaMono: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 14.sp,
        fontWeight = FontWeight(400),
        lineHeight = 19.6.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    )
    val eyebrowMono: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        fontWeight = FontWeight(700),
        lineHeight = 16.8.sp,
        letterSpacing = (0.12).em,
    )
    val figure: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 64.sp,
        fontWeight = FontWeight(700),
        lineHeight = 64.sp,
        letterSpacing = (-0.03).em,
        fontFeatureSettings = "tnum",
    )
    val periodHero: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 56.sp,
        fontWeight = FontWeight(700),
        lineHeight = 56.sp,
        letterSpacing = (-0.03).em,
        fontFeatureSettings = "tnum",
    )
    val unitMono: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 14.sp,
        fontWeight = FontWeight(600),
        lineHeight = 14.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    )
    val labelSemibold: TextStyle = label.copy(fontWeight = RunNoteFontWeights.semibold)

    val Material3Typography: Typography = Typography(
        displayLarge = periodHero,
        displayMedium = figure,
        displaySmall = pageTitle,
        headlineLarge = pageTitle,
        headlineMedium = sectionTitle,
        headlineSmall = cardTitle,
        titleLarge = sectionTitle,
        titleMedium = cardTitle,
        titleSmall = labelSemibold,
        bodyLarge = body,
        bodyMedium = label,
        bodySmall = caption,
        labelLarge = labelSemibold,
        labelMedium = label,
        labelSmall = caption,
    )
}
