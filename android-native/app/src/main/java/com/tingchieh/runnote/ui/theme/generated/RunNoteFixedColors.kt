// GENERATED FILE - DO NOT HAND-EDIT.
// Source: design/tokens/android/android.tokens.json + design/tokens/themes/{light,dark}.json
// Regenerate: python3 design/tokens/tools/build_android_tokens.py

package com.tingchieh.runnote.ui.theme.generated

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Fixed Android extension colors that never follow Material You wallpaper extraction.
 * Covers brand mark, chart/data series & peak yellow, recording safety surface & yellow
 * live pill, semantic status, map/footprints/heatmap, and health/sleep indicators.
 */
@Immutable
data class RunNoteFixedColors(
    val brand: Color,
    val onBrand: Color,
    val brandLogo: Color,
    val brandOnLogo: Color,
    val dataPrimary: Color,
    val dataPrimarySoft: Color,
    val dataHighlight: Color,
    val dataHighlightContainer: Color,
    val onDataHighlightContainer: Color,
    val recordingSurface: Color,
    val onRecording: Color,
    val recordingLive: Color,
    val recordingPill: Color,
    val onRecordingPill: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val errorBorder: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val warningBorder: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val successBorder: Color,
    val chartSeries: Color,
    val chartPeak: Color,
    val chartCalendar0: Color,
    val chartCalendar1: Color,
    val chartCalendar2: Color,
    val chartCalendar3: Color,
    val chartCalendar4: Color,
    val chartComparisonDown: Color,
    val mapLocalBackground: Color,
    val mapRoute: Color,
    val mapRouteCasing: Color,
    val mapMarkerBorder: Color,
    val mapEndpointEnd: Color,
    val mapFootprintRoute1: Color,
    val mapFootprintRoute2: Color,
    val mapFootprintRoute3: Color,
    val mapFootprintRoute4: Color,
    val mapFootprintRoute5: Color,
    val mapFootprintRoute6: Color,
    val mapHeat1: Color,
    val mapHeat2: Color,
    val mapHeat4: Color,
    val mapHeat8: Color,
    val mapHeat16: Color,
    val wellbeingAnxiety: Color,
    val wellbeingDose: Color,
    val wellbeingEffect: Color,
    val wellbeingEnergy: Color,
    val wellbeingFocus: Color,
    val wellbeingFunction: Color,
    val wellbeingMood: Color,
    val wellbeingNote: Color,
    val wellbeingSleep: Color,
    val wellbeingSleepQuality: Color,
    val wellbeingWakeups: Color,
    val sleepDeep: Color,
    val sleepLight: Color,
    val sleepRem: Color,
    val sleepAwake: Color,
) {
    fun toTokenMap(): Map<String, Color> = mapOf(
        "brand" to brand,
        "onBrand" to onBrand,
        "brandLogo" to brandLogo,
        "brandOnLogo" to brandOnLogo,
        "dataPrimary" to dataPrimary,
        "dataPrimarySoft" to dataPrimarySoft,
        "dataHighlight" to dataHighlight,
        "dataHighlightContainer" to dataHighlightContainer,
        "onDataHighlightContainer" to onDataHighlightContainer,
        "recordingSurface" to recordingSurface,
        "onRecording" to onRecording,
        "recordingLive" to recordingLive,
        "recordingPill" to recordingPill,
        "onRecordingPill" to onRecordingPill,
        "error" to error,
        "onError" to onError,
        "errorContainer" to errorContainer,
        "onErrorContainer" to onErrorContainer,
        "errorBorder" to errorBorder,
        "warning" to warning,
        "warningContainer" to warningContainer,
        "onWarningContainer" to onWarningContainer,
        "warningBorder" to warningBorder,
        "success" to success,
        "successContainer" to successContainer,
        "onSuccessContainer" to onSuccessContainer,
        "successBorder" to successBorder,
        "chartSeries" to chartSeries,
        "chartPeak" to chartPeak,
        "chartCalendar0" to chartCalendar0,
        "chartCalendar1" to chartCalendar1,
        "chartCalendar2" to chartCalendar2,
        "chartCalendar3" to chartCalendar3,
        "chartCalendar4" to chartCalendar4,
        "chartComparisonDown" to chartComparisonDown,
        "mapLocalBackground" to mapLocalBackground,
        "mapRoute" to mapRoute,
        "mapRouteCasing" to mapRouteCasing,
        "mapMarkerBorder" to mapMarkerBorder,
        "mapEndpointEnd" to mapEndpointEnd,
        "mapFootprintRoute1" to mapFootprintRoute1,
        "mapFootprintRoute2" to mapFootprintRoute2,
        "mapFootprintRoute3" to mapFootprintRoute3,
        "mapFootprintRoute4" to mapFootprintRoute4,
        "mapFootprintRoute5" to mapFootprintRoute5,
        "mapFootprintRoute6" to mapFootprintRoute6,
        "mapHeat1" to mapHeat1,
        "mapHeat2" to mapHeat2,
        "mapHeat4" to mapHeat4,
        "mapHeat8" to mapHeat8,
        "mapHeat16" to mapHeat16,
        "wellbeingAnxiety" to wellbeingAnxiety,
        "wellbeingDose" to wellbeingDose,
        "wellbeingEffect" to wellbeingEffect,
        "wellbeingEnergy" to wellbeingEnergy,
        "wellbeingFocus" to wellbeingFocus,
        "wellbeingFunction" to wellbeingFunction,
        "wellbeingMood" to wellbeingMood,
        "wellbeingNote" to wellbeingNote,
        "wellbeingSleep" to wellbeingSleep,
        "wellbeingSleepQuality" to wellbeingSleepQuality,
        "wellbeingWakeups" to wellbeingWakeups,
        "sleepDeep" to sleepDeep,
        "sleepLight" to sleepLight,
        "sleepRem" to sleepRem,
        "sleepAwake" to sleepAwake,
    )
}

object RunNoteFixedColorSchemes {
    val Light: RunNoteFixedColors = RunNoteFixedColors(
        brand = Color(0xFF17745CL), // #17745c
        onBrand = Color(0xFFFFFFFFL), // #ffffff
        brandLogo = Color(0xFF218538L), // #218538
        brandOnLogo = Color(0xFFFFFFFFL), // #ffffff
        dataPrimary = Color(0xFF17745CL), // #17745c
        dataPrimarySoft = Color(0xFFCFEACDL), // #cfeacd
        dataHighlight = Color(0xFFE0AB00L), // #e0ab00
        dataHighlightContainer = Color(0xFFF5C519L), // #f5c519
        onDataHighlightContainer = Color(0xFF1E2C22L), // #1e2c22
        recordingSurface = Color(0xFFFCFCF7L), // #fcfcf7
        onRecording = Color(0xFF10251BL), // #10251b
        recordingLive = Color(0xFFF5C519L), // #f5c519
        recordingPill = Color(0xFFF5C519L), // #f5c519
        onRecordingPill = Color(0xFF1E2C22L), // #1e2c22
        error = Color(0xFFA52B32L), // #a52b32
        onError = Color(0xFFFFFFFFL), // #ffffff
        errorContainer = Color(0xFFFFF1F1L), // #fff1f1
        onErrorContainer = Color(0xFFA52B32L), // #a52b32
        errorBorder = Color(0xFFEFC9CCL), // #efc9cc
        warning = Color(0xFF805412L), // #805412
        warningContainer = Color(0xFFFFF8E9L), // #fff8e9
        onWarningContainer = Color(0xFF805412L), // #805412
        warningBorder = Color(0xFFEAD7B3L), // #ead7b3
        success = Color(0xFF176448L), // #176448
        successContainer = Color(0xFFECF7EFL), // #ecf7ef
        onSuccessContainer = Color(0xFF176448L), // #176448
        successBorder = Color(0xFFBCDCCAL), // #bcdcca
        chartSeries = Color(0xFF27815CL), // #27815c
        chartPeak = Color(0xFFE0AB00L), // #e0ab00
        chartCalendar0 = Color(0xFFEDF0EDL), // #edf0ed
        chartCalendar1 = Color(0xFF8DCC9CL), // #8dcc9c
        chartCalendar2 = Color(0xFF4CA76AL), // #4ca76a
        chartCalendar3 = Color(0xFF227B49L), // #227b49
        chartCalendar4 = Color(0xFF105332L), // #105332
        chartComparisonDown = Color(0xFFC33E52L), // #c33e52
        mapLocalBackground = Color(0xFFEDF3EFL), // #edf3ef
        mapRoute = Color(0xFF14785BL), // #14785b
        mapRouteCasing = Color(0xFFFFFFFFL), // #ffffff
        mapMarkerBorder = Color(0xFFF2F0EEL), // #f2f0ee
        mapEndpointEnd = Color(0xFFBD432CL), // #bd432c
        mapFootprintRoute1 = Color(0xFF14785BL), // #14785b
        mapFootprintRoute2 = Color(0xFF315CAFL), // #315caf
        mapFootprintRoute3 = Color(0xFFB4552CL), // #b4552c
        mapFootprintRoute4 = Color(0xFF854CAAL), // #854caa
        mapFootprintRoute5 = Color(0xFF397D87L), // #397d87
        mapFootprintRoute6 = Color(0xFFBA3970L), // #ba3970
        mapHeat1 = Color(0xFFC0DFACL), // #c0dfac
        mapHeat2 = Color(0xFF72B78AL), // #72b78a
        mapHeat4 = Color(0xFF2D9474L), // #2d9474
        mapHeat8 = Color(0xFFE69338L), // #e69338
        mapHeat16 = Color(0xFFBD432CL), // #bd432c
        wellbeingAnxiety = Color(0xFFD9692FL), // #d9692f
        wellbeingDose = Color(0xFF6F8F1CL), // #6f8f1c
        wellbeingEffect = Color(0xFFC2485AL), // #c2485a
        wellbeingEnergy = Color(0xFFC99700L), // #c99700
        wellbeingFocus = Color(0xFF2B8CC4L), // #2b8cc4
        wellbeingFunction = Color(0xFF2E9E63L), // #2e9e63
        wellbeingMood = Color(0xFF7A6BD6L), // #7a6bd6
        wellbeingNote = Color(0xFFB8508CL), // #b8508c
        wellbeingSleep = Color(0xFF178F93L), // #178f93
        wellbeingSleepQuality = Color(0xFF4A67D8L), // #4a67d8
        wellbeingWakeups = Color(0xFF7A5BD0L), // #7a5bd0
        sleepDeep = Color(0xFF315CAFL), // #315caf
        sleepLight = Color(0xFF94BAFFL), // #94baff
        sleepRem = Color(0xFF397D87L), // #397d87
        sleepAwake = Color(0xFFE69338L), // #e69338
    )

    val Dark: RunNoteFixedColors = RunNoteFixedColors(
        brand = Color(0xFF77D4ACL), // #77d4ac
        onBrand = Color(0xFF10251BL), // #10251b
        brandLogo = Color(0xFFF2F0EEL), // #f2f0ee
        brandOnLogo = Color(0xFF1D1C1AL), // #1d1c1a
        dataPrimary = Color(0xFF77D4ACL), // #77d4ac
        dataPrimarySoft = Color(0xFF2C3A32L), // #2c3a32
        dataHighlight = Color(0xFFF5C519L), // #f5c519
        dataHighlightContainer = Color(0xFF3A3020L), // #3a3020
        onDataHighlightContainer = Color(0xFFF5D391L), // #f5d391
        recordingSurface = Color(0xFF161514L), // #161514
        onRecording = Color(0xFFF6F4F1L), // #f6f4f1
        recordingLive = Color(0xFFF5C519L), // #f5c519
        recordingPill = Color(0xFFF5C519L), // #f5c519
        onRecordingPill = Color(0xFF1E2C22L), // #1e2c22
        error = Color(0xFFFFADB1L), // #ffadb1
        onError = Color(0xFF10251BL), // #10251b
        errorContainer = Color(0xFF40252AL), // #40252a
        onErrorContainer = Color(0xFFFFADB1L), // #ffadb1
        errorBorder = Color(0xFF91525CL), // #91525c
        warning = Color(0xFFF5D391L), // #f5d391
        warningContainer = Color(0xFF3A3020L), // #3a3020
        onWarningContainer = Color(0xFFF5D391L), // #f5d391
        warningBorder = Color(0xFF806B41L), // #806b41
        success = Color(0xFF9FE1B6L), // #9fe1b6
        successContainer = Color(0xFF24392DL), // #24392d
        onSuccessContainer = Color(0xFF9FE1B6L), // #9fe1b6
        successBorder = Color(0xFF4C8362L), // #4c8362
        chartSeries = Color(0xFF77D4ACL), // #77d4ac
        chartPeak = Color(0xFFF5C519L), // #f5c519
        chartCalendar0 = Color(0xFF3E3B39L), // #3e3b39
        chartCalendar1 = Color(0xFF347247L), // #347247
        chartCalendar2 = Color(0xFF60AA72L), // #60aa72
        chartCalendar3 = Color(0xFF90CC96L), // #90cc96
        chartCalendar4 = Color(0xFFC7EDB5L), // #c7edb5
        chartComparisonDown = Color(0xFFFFADB1L), // #ffadb1
        mapLocalBackground = Color(0xFF302E2CL), // #302e2c
        mapRoute = Color(0xFF77D4ACL), // #77d4ac
        mapRouteCasing = Color(0xFF302E2CL), // #302e2c
        mapMarkerBorder = Color(0xFFF2F0EEL), // #f2f0ee
        mapEndpointEnd = Color(0xFFBD432CL), // #bd432c
        mapFootprintRoute1 = Color(0xFF77D4ACL), // #77d4ac
        mapFootprintRoute2 = Color(0xFF94BAFFL), // #94baff
        mapFootprintRoute3 = Color(0xFFF2B087L), // #f2b087
        mapFootprintRoute4 = Color(0xFFD3A2EDL), // #d3a2ed
        mapFootprintRoute5 = Color(0xFF8BD0D9L), // #8bd0d9
        mapFootprintRoute6 = Color(0xFFF29BBBL), // #f29bbb
        mapHeat1 = Color(0xFFC0DFACL), // #c0dfac
        mapHeat2 = Color(0xFF72B78AL), // #72b78a
        mapHeat4 = Color(0xFF2D9474L), // #2d9474
        mapHeat8 = Color(0xFFE69338L), // #e69338
        mapHeat16 = Color(0xFFBD432CL), // #bd432c
        wellbeingAnxiety = Color(0xFFFFAB80L), // #ffab80
        wellbeingDose = Color(0xFFC3E66BL), // #c3e66b
        wellbeingEffect = Color(0xFFFF9AA8L), // #ff9aa8
        wellbeingEnergy = Color(0xFFFFD75EL), // #ffd75e
        wellbeingFocus = Color(0xFF7CC7F2L), // #7cc7f2
        wellbeingFunction = Color(0xFF7FDBA5L), // #7fdba5
        wellbeingMood = Color(0xFFB3A8FFL), // #b3a8ff
        wellbeingNote = Color(0xFFF2A1C8L), // #f2a1c8
        wellbeingSleep = Color(0xFF6FE0DCL), // #6fe0dc
        wellbeingSleepQuality = Color(0xFF9DB1FFL), // #9db1ff
        wellbeingWakeups = Color(0xFFBBA8FFL), // #bba8ff
        sleepDeep = Color(0xFF315CAFL), // #315caf
        sleepLight = Color(0xFF94BAFFL), // #94baff
        sleepRem = Color(0xFF397D87L), // #397d87
        sleepAwake = Color(0xFFE69338L), // #e69338
    )

    fun forTheme(darkTheme: Boolean): RunNoteFixedColors =
        if (darkTheme) Dark else Light
}
