// GENERATED FILE - DO NOT HAND-EDIT.
// Source: design/tokens/tokens.json + design/tokens/themes/{light,dark}.json
// Regenerate: python3 design/tokens/tools/build_android_tokens.py

package com.tingchieh.runnote.ui.theme.generated

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

const val RUNNOTE_TOKENS_VERSION: String = "1.0.0"
const val RUNNOTE_TOKENS_BASELINE: String = "4f4892c33bfbd5706c5ef56fe3e1316e0779b323"
const val RUNNOTE_SEMANTIC_COLOR_COUNT: Int = 158

@Immutable
class RunNoteColorScheme internal constructor(
    private val argbValues: LongArray,
) {
    val borderControl: Color get() = Color(argbValues[0]) // border.control
    val borderControlHover: Color get() = Color(argbValues[1]) // border.control-hover
    val borderDefault: Color get() = Color(argbValues[2]) // border.default
    val borderFocus: Color get() = Color(argbValues[3]) // border.focus
    val borderHero: Color get() = Color(argbValues[4]) // border.hero
    val borderRule: Color get() = Color(argbValues[5]) // border.rule
    val brandAction: Color get() = Color(argbValues[6]) // brand.action
    val brandActionHover: Color get() = Color(argbValues[7]) // brand.action-hover
    val brandLogo: Color get() = Color(argbValues[8]) // brand.logo
    val brandOnLogo: Color get() = Color(argbValues[9]) // brand.on-logo
    val brandOnPrimary: Color get() = Color(argbValues[10]) // brand.on-primary
    val brandPrimary: Color get() = Color(argbValues[11]) // brand.primary
    val brandPrimaryHover: Color get() = Color(argbValues[12]) // brand.primary-hover
    val brandPrimarySoft: Color get() = Color(argbValues[13]) // brand.primary-soft
    val chartCalendar0: Color get() = Color(argbValues[14]) // chart.calendar-0
    val chartCalendar1: Color get() = Color(argbValues[15]) // chart.calendar-1
    val chartCalendar2: Color get() = Color(argbValues[16]) // chart.calendar-2
    val chartCalendar3: Color get() = Color(argbValues[17]) // chart.calendar-3
    val chartCalendar4: Color get() = Color(argbValues[18]) // chart.calendar-4
    val chartCalendarActiveLabel: Color get() = Color(argbValues[19]) // chart.calendar-active-label
    val chartCalendarLabel: Color get() = Color(argbValues[20]) // chart.calendar-label
    val chartCalendarRing: Color get() = Color(argbValues[21]) // chart.calendar-ring
    val chartCalendarStrongLabel: Color get() = Color(argbValues[22]) // chart.calendar-strong-label
    val chartComparisonDown: Color get() = Color(argbValues[23]) // chart.comparison-down
    val chartPeak: Color get() = Color(argbValues[24]) // chart.peak
    val chartSeries: Color get() = Color(argbValues[25]) // chart.series
    val controlAccent: Color get() = Color(argbValues[26]) // control.accent
    val controlAccentSoft: Color get() = Color(argbValues[27]) // control.accent-soft
    val decorativeBlue: Color get() = Color(argbValues[28]) // decorative.blue
    val decorativeCoral: Color get() = Color(argbValues[29]) // decorative.coral
    val decorativeGreen: Color get() = Color(argbValues[30]) // decorative.green
    val decorativeHeadingBorder: Color get() = Color(argbValues[31]) // decorative.heading-border
    val decorativeInk: Color get() = Color(argbValues[32]) // decorative.ink
    val decorativePosterHeadingInk: Color get() = Color(argbValues[33]) // decorative.poster-heading-ink
    val decorativePosterYellow: Color get() = Color(argbValues[34]) // decorative.poster-yellow
    val decorativeYellow: Color get() = Color(argbValues[35]) // decorative.yellow
    val glassActionForeground: Color get() = Color(argbValues[36]) // glass.action-foreground
    val glassDangerForeground: Color get() = Color(argbValues[37]) // glass.danger-foreground
    val glassEdge: Color get() = Color(argbValues[38]) // glass.edge
    val glassFillBase: Color get() = Color(argbValues[39]) // glass.fill-base
    val glassReflection: Color get() = Color(argbValues[40]) // glass.reflection
    val glassRim: Color get() = Color(argbValues[41]) // glass.rim
    val glassShadow: Color get() = Color(argbValues[42]) // glass.shadow
    val glassSheen: Color get() = Color(argbValues[43]) // glass.sheen
    val glassSurface: Color get() = Color(argbValues[44]) // glass.surface
    val glassSurfaceHover: Color get() = Color(argbValues[45]) // glass.surface-hover
    val mapFootprintRoute1: Color get() = Color(argbValues[46]) // map.footprint-route-1
    val mapFootprintRoute2: Color get() = Color(argbValues[47]) // map.footprint-route-2
    val mapFootprintRoute3: Color get() = Color(argbValues[48]) // map.footprint-route-3
    val mapFootprintRoute4: Color get() = Color(argbValues[49]) // map.footprint-route-4
    val mapFootprintRoute5: Color get() = Color(argbValues[50]) // map.footprint-route-5
    val mapFootprintRoute6: Color get() = Color(argbValues[51]) // map.footprint-route-6
    val mapGlobeBorder: Color get() = Color(argbValues[52]) // map.globe-border
    val mapGlobeDot: Color get() = Color(argbValues[53]) // map.globe-dot
    val mapGlobeDotRegion: Color get() = Color(argbValues[54]) // map.globe-dot-region
    val mapGlobeDotRegionSelected: Color get() = Color(argbValues[55]) // map.globe-dot-region-selected
    val mapGlobeHalo: Color get() = Color(argbValues[56]) // map.globe-halo
    val mapGlobeLand: Color get() = Color(argbValues[57]) // map.globe-land
    val mapGlobeLandShadow: Color get() = Color(argbValues[58]) // map.globe-land-shadow
    val mapGlobeLimb: Color get() = Color(argbValues[59]) // map.globe-limb
    val mapGlobeOcean: Color get() = Color(argbValues[60]) // map.globe-ocean
    val mapGlobeRegion: Color get() = Color(argbValues[61]) // map.globe-region
    val mapGlobeRegionSelected: Color get() = Color(argbValues[62]) // map.globe-region-selected
    val mapGlobeSpace: Color get() = Color(argbValues[63]) // map.globe-space
    val mapHeat1: Color get() = Color(argbValues[64]) // map.heat-1
    val mapHeat16: Color get() = Color(argbValues[65]) // map.heat-16
    val mapHeat2: Color get() = Color(argbValues[66]) // map.heat-2
    val mapHeat4: Color get() = Color(argbValues[67]) // map.heat-4
    val mapHeat8: Color get() = Color(argbValues[68]) // map.heat-8
    val mapLocalBackground: Color get() = Color(argbValues[69]) // map.local-background
    val mapParticipant01: Color get() = Color(argbValues[70]) // map.participant-01
    val mapParticipant02: Color get() = Color(argbValues[71]) // map.participant-02
    val mapParticipant03: Color get() = Color(argbValues[72]) // map.participant-03
    val mapParticipant04: Color get() = Color(argbValues[73]) // map.participant-04
    val mapParticipant05: Color get() = Color(argbValues[74]) // map.participant-05
    val mapParticipant06: Color get() = Color(argbValues[75]) // map.participant-06
    val mapParticipant07: Color get() = Color(argbValues[76]) // map.participant-07
    val mapParticipant08: Color get() = Color(argbValues[77]) // map.participant-08
    val mapParticipant09: Color get() = Color(argbValues[78]) // map.participant-09
    val mapParticipant10: Color get() = Color(argbValues[79]) // map.participant-10
    val mapParticipant11: Color get() = Color(argbValues[80]) // map.participant-11
    val mapParticipant12: Color get() = Color(argbValues[81]) // map.participant-12
    val mapParticipant13: Color get() = Color(argbValues[82]) // map.participant-13
    val mapParticipant14: Color get() = Color(argbValues[83]) // map.participant-14
    val mapParticipant15: Color get() = Color(argbValues[84]) // map.participant-15
    val mapParticipant16: Color get() = Color(argbValues[85]) // map.participant-16
    val mapProvinceSea: Color get() = Color(argbValues[86]) // map.province-sea
    val mapProvinceUnvisited: Color get() = Color(argbValues[87]) // map.province-unvisited
    val mapReplayTravelled: Color get() = Color(argbValues[88]) // map.replay-travelled
    val mapReplayUntravelled: Color get() = Color(argbValues[89]) // map.replay-untravelled
    val mapRoute: Color get() = Color(argbValues[90]) // map.route
    val mapRouteThumbnail: Color get() = Color(argbValues[91]) // map.route-thumbnail
    val navActive: Color get() = Color(argbValues[92]) // nav.active
    val navHeaderTabTrack: Color get() = Color(argbValues[93]) // nav.header-tab-track
    val navHover: Color get() = Color(argbValues[94]) // nav.hover
    val navOnActive: Color get() = Color(argbValues[95]) // nav.on-active
    val navOnSegmentLens: Color get() = Color(argbValues[96]) // nav.on-segment-lens
    val navSegmentLens: Color get() = Color(argbValues[97]) // nav.segment-lens
    val navSegmentTrack: Color get() = Color(argbValues[98]) // nav.segment-track
    val overlayScrim: Color get() = Color(argbValues[99]) // overlay.scrim
    val overlayScrollbarThumb: Color get() = Color(argbValues[100]) // overlay.scrollbar-thumb
    val overlayShadowPopover: Color get() = Color(argbValues[101]) // overlay.shadow-popover
    val recapDockTint: Color get() = Color(argbValues[102]) // recap.dock-tint
    val recapForest: Color get() = Color(argbValues[103]) // recap.forest
    val recapForestDeep: Color get() = Color(argbValues[104]) // recap.forest-deep
    val recapForestInk: Color get() = Color(argbValues[105]) // recap.forest-ink
    val recapForestMuted: Color get() = Color(argbValues[106]) // recap.forest-muted
    val recapHeroNumber: Color get() = Color(argbValues[107]) // recap.hero-number
    val receiptCapAccent: Color get() = Color(argbValues[108]) // receipt.cap-accent
    val receiptCapBg: Color get() = Color(argbValues[109]) // receipt.cap-bg
    val receiptCapBorder: Color get() = Color(argbValues[110]) // receipt.cap-border
    val receiptCapInk: Color get() = Color(argbValues[111]) // receipt.cap-ink
    val receiptCapMuted: Color get() = Color(argbValues[112]) // receipt.cap-muted
    val receiptEdge: Color get() = Color(argbValues[113]) // receipt.edge
    val receiptInk: Color get() = Color(argbValues[114]) // receipt.ink
    val receiptLeader: Color get() = Color(argbValues[115]) // receipt.leader
    val receiptMark: Color get() = Color(argbValues[116]) // receipt.mark
    val receiptPerforation: Color get() = Color(argbValues[117]) // receipt.perforation
    val receiptYellow: Color get() = Color(argbValues[118]) // receipt.yellow
    val statusError: Color get() = Color(argbValues[119]) // status.error
    val statusErrorBorder: Color get() = Color(argbValues[120]) // status.error-border
    val statusErrorSoft: Color get() = Color(argbValues[121]) // status.error-soft
    val statusSuccess: Color get() = Color(argbValues[122]) // status.success
    val statusSuccessBorder: Color get() = Color(argbValues[123]) // status.success-border
    val statusSuccessSoft: Color get() = Color(argbValues[124]) // status.success-soft
    val statusWarning: Color get() = Color(argbValues[125]) // status.warning
    val statusWarningBorder: Color get() = Color(argbValues[126]) // status.warning-border
    val statusWarningSoft: Color get() = Color(argbValues[127]) // status.warning-soft
    val surfaceBackground: Color get() = Color(argbValues[128]) // surface.background
    val surfaceDefault: Color get() = Color(argbValues[129]) // surface.default
    val surfaceDesk: Color get() = Color(argbValues[130]) // surface.desk
    val surfaceHeader: Color get() = Color(argbValues[131]) // surface.header
    val surfaceHero: Color get() = Color(argbValues[132]) // surface.hero
    val surfaceMuted: Color get() = Color(argbValues[133]) // surface.muted
    val surfacePaper: Color get() = Color(argbValues[134]) // surface.paper
    val surfaceRecording: Color get() = Color(argbValues[135]) // surface.recording
    val surfaceWell: Color get() = Color(argbValues[136]) // surface.well
    val swatchDarkBg: Color get() = Color(argbValues[137]) // swatch.dark-bg
    val swatchDarkFg: Color get() = Color(argbValues[138]) // swatch.dark-fg
    val swatchLightBg: Color get() = Color(argbValues[139]) // swatch.light-bg
    val swatchLightFg: Color get() = Color(argbValues[140]) // swatch.light-fg
    val textDefault: Color get() = Color(argbValues[141]) // text.default
    val textDetail: Color get() = Color(argbValues[142]) // text.detail
    val textHeader: Color get() = Color(argbValues[143]) // text.header
    val textHeaderMuted: Color get() = Color(argbValues[144]) // text.header-muted
    val textMuted: Color get() = Color(argbValues[145]) // text.muted
    val textRecording: Color get() = Color(argbValues[146]) // text.recording
    val wellbeingAnxiety: Color get() = Color(argbValues[147]) // wellbeing.anxiety
    val wellbeingDose: Color get() = Color(argbValues[148]) // wellbeing.dose
    val wellbeingEffect: Color get() = Color(argbValues[149]) // wellbeing.effect
    val wellbeingEnergy: Color get() = Color(argbValues[150]) // wellbeing.energy
    val wellbeingFocus: Color get() = Color(argbValues[151]) // wellbeing.focus
    val wellbeingFunction: Color get() = Color(argbValues[152]) // wellbeing.function
    val wellbeingMood: Color get() = Color(argbValues[153]) // wellbeing.mood
    val wellbeingNote: Color get() = Color(argbValues[154]) // wellbeing.note
    val wellbeingSleep: Color get() = Color(argbValues[155]) // wellbeing.sleep
    val wellbeingSleepQuality: Color get() = Color(argbValues[156]) // wellbeing.sleep-quality
    val wellbeingWakeups: Color get() = Color(argbValues[157]) // wellbeing.wakeups

    fun toTokenMap(): Map<String, Color> = mapOf(
        "border.control" to borderControl,
        "border.control-hover" to borderControlHover,
        "border.default" to borderDefault,
        "border.focus" to borderFocus,
        "border.hero" to borderHero,
        "border.rule" to borderRule,
        "brand.action" to brandAction,
        "brand.action-hover" to brandActionHover,
        "brand.logo" to brandLogo,
        "brand.on-logo" to brandOnLogo,
        "brand.on-primary" to brandOnPrimary,
        "brand.primary" to brandPrimary,
        "brand.primary-hover" to brandPrimaryHover,
        "brand.primary-soft" to brandPrimarySoft,
        "chart.calendar-0" to chartCalendar0,
        "chart.calendar-1" to chartCalendar1,
        "chart.calendar-2" to chartCalendar2,
        "chart.calendar-3" to chartCalendar3,
        "chart.calendar-4" to chartCalendar4,
        "chart.calendar-active-label" to chartCalendarActiveLabel,
        "chart.calendar-label" to chartCalendarLabel,
        "chart.calendar-ring" to chartCalendarRing,
        "chart.calendar-strong-label" to chartCalendarStrongLabel,
        "chart.comparison-down" to chartComparisonDown,
        "chart.peak" to chartPeak,
        "chart.series" to chartSeries,
        "control.accent" to controlAccent,
        "control.accent-soft" to controlAccentSoft,
        "decorative.blue" to decorativeBlue,
        "decorative.coral" to decorativeCoral,
        "decorative.green" to decorativeGreen,
        "decorative.heading-border" to decorativeHeadingBorder,
        "decorative.ink" to decorativeInk,
        "decorative.poster-heading-ink" to decorativePosterHeadingInk,
        "decorative.poster-yellow" to decorativePosterYellow,
        "decorative.yellow" to decorativeYellow,
        "glass.action-foreground" to glassActionForeground,
        "glass.danger-foreground" to glassDangerForeground,
        "glass.edge" to glassEdge,
        "glass.fill-base" to glassFillBase,
        "glass.reflection" to glassReflection,
        "glass.rim" to glassRim,
        "glass.shadow" to glassShadow,
        "glass.sheen" to glassSheen,
        "glass.surface" to glassSurface,
        "glass.surface-hover" to glassSurfaceHover,
        "map.footprint-route-1" to mapFootprintRoute1,
        "map.footprint-route-2" to mapFootprintRoute2,
        "map.footprint-route-3" to mapFootprintRoute3,
        "map.footprint-route-4" to mapFootprintRoute4,
        "map.footprint-route-5" to mapFootprintRoute5,
        "map.footprint-route-6" to mapFootprintRoute6,
        "map.globe-border" to mapGlobeBorder,
        "map.globe-dot" to mapGlobeDot,
        "map.globe-dot-region" to mapGlobeDotRegion,
        "map.globe-dot-region-selected" to mapGlobeDotRegionSelected,
        "map.globe-halo" to mapGlobeHalo,
        "map.globe-land" to mapGlobeLand,
        "map.globe-land-shadow" to mapGlobeLandShadow,
        "map.globe-limb" to mapGlobeLimb,
        "map.globe-ocean" to mapGlobeOcean,
        "map.globe-region" to mapGlobeRegion,
        "map.globe-region-selected" to mapGlobeRegionSelected,
        "map.globe-space" to mapGlobeSpace,
        "map.heat-1" to mapHeat1,
        "map.heat-16" to mapHeat16,
        "map.heat-2" to mapHeat2,
        "map.heat-4" to mapHeat4,
        "map.heat-8" to mapHeat8,
        "map.local-background" to mapLocalBackground,
        "map.participant-01" to mapParticipant01,
        "map.participant-02" to mapParticipant02,
        "map.participant-03" to mapParticipant03,
        "map.participant-04" to mapParticipant04,
        "map.participant-05" to mapParticipant05,
        "map.participant-06" to mapParticipant06,
        "map.participant-07" to mapParticipant07,
        "map.participant-08" to mapParticipant08,
        "map.participant-09" to mapParticipant09,
        "map.participant-10" to mapParticipant10,
        "map.participant-11" to mapParticipant11,
        "map.participant-12" to mapParticipant12,
        "map.participant-13" to mapParticipant13,
        "map.participant-14" to mapParticipant14,
        "map.participant-15" to mapParticipant15,
        "map.participant-16" to mapParticipant16,
        "map.province-sea" to mapProvinceSea,
        "map.province-unvisited" to mapProvinceUnvisited,
        "map.replay-travelled" to mapReplayTravelled,
        "map.replay-untravelled" to mapReplayUntravelled,
        "map.route" to mapRoute,
        "map.route-thumbnail" to mapRouteThumbnail,
        "nav.active" to navActive,
        "nav.header-tab-track" to navHeaderTabTrack,
        "nav.hover" to navHover,
        "nav.on-active" to navOnActive,
        "nav.on-segment-lens" to navOnSegmentLens,
        "nav.segment-lens" to navSegmentLens,
        "nav.segment-track" to navSegmentTrack,
        "overlay.scrim" to overlayScrim,
        "overlay.scrollbar-thumb" to overlayScrollbarThumb,
        "overlay.shadow-popover" to overlayShadowPopover,
        "recap.dock-tint" to recapDockTint,
        "recap.forest" to recapForest,
        "recap.forest-deep" to recapForestDeep,
        "recap.forest-ink" to recapForestInk,
        "recap.forest-muted" to recapForestMuted,
        "recap.hero-number" to recapHeroNumber,
        "receipt.cap-accent" to receiptCapAccent,
        "receipt.cap-bg" to receiptCapBg,
        "receipt.cap-border" to receiptCapBorder,
        "receipt.cap-ink" to receiptCapInk,
        "receipt.cap-muted" to receiptCapMuted,
        "receipt.edge" to receiptEdge,
        "receipt.ink" to receiptInk,
        "receipt.leader" to receiptLeader,
        "receipt.mark" to receiptMark,
        "receipt.perforation" to receiptPerforation,
        "receipt.yellow" to receiptYellow,
        "status.error" to statusError,
        "status.error-border" to statusErrorBorder,
        "status.error-soft" to statusErrorSoft,
        "status.success" to statusSuccess,
        "status.success-border" to statusSuccessBorder,
        "status.success-soft" to statusSuccessSoft,
        "status.warning" to statusWarning,
        "status.warning-border" to statusWarningBorder,
        "status.warning-soft" to statusWarningSoft,
        "surface.background" to surfaceBackground,
        "surface.default" to surfaceDefault,
        "surface.desk" to surfaceDesk,
        "surface.header" to surfaceHeader,
        "surface.hero" to surfaceHero,
        "surface.muted" to surfaceMuted,
        "surface.paper" to surfacePaper,
        "surface.recording" to surfaceRecording,
        "surface.well" to surfaceWell,
        "swatch.dark-bg" to swatchDarkBg,
        "swatch.dark-fg" to swatchDarkFg,
        "swatch.light-bg" to swatchLightBg,
        "swatch.light-fg" to swatchLightFg,
        "text.default" to textDefault,
        "text.detail" to textDetail,
        "text.header" to textHeader,
        "text.header-muted" to textHeaderMuted,
        "text.muted" to textMuted,
        "text.recording" to textRecording,
        "wellbeing.anxiety" to wellbeingAnxiety,
        "wellbeing.dose" to wellbeingDose,
        "wellbeing.effect" to wellbeingEffect,
        "wellbeing.energy" to wellbeingEnergy,
        "wellbeing.focus" to wellbeingFocus,
        "wellbeing.function" to wellbeingFunction,
        "wellbeing.mood" to wellbeingMood,
        "wellbeing.note" to wellbeingNote,
        "wellbeing.sleep" to wellbeingSleep,
        "wellbeing.sleep-quality" to wellbeingSleepQuality,
        "wellbeing.wakeups" to wellbeingWakeups,
    )

    override fun equals(other: Any?): Boolean =
        this === other || (other is RunNoteColorScheme && argbValues.contentEquals(other.argbValues))

    override fun hashCode(): Int = argbValues.contentHashCode()
}

object RunNoteColors {
    val Light: RunNoteColorScheme = RunNoteColorScheme(
        longArrayOf(
            0xFF7C8E82L, // border.control (borderControl): #7c8e82
            0xFF91ACA0L, // border.control-hover (borderControlHover): #91aca0
            0xFFE0E6DAL, // border.default (borderDefault): #e0e6da
            0xFF17745CL, // border.focus (borderFocus): #17745c
            0x00000000L, // border.hero (borderHero): #00000000
            0xFF202D23L, // border.rule (borderRule): #202d23
            0xFF218538L, // brand.action (brandAction): #218538
            0xFF176A2CL, // brand.action-hover (brandActionHover): #176a2c
            0xFF218538L, // brand.logo (brandLogo): #218538
            0xFFFFFFFFL, // brand.on-logo (brandOnLogo): #ffffff
            0xFFFFFFFFL, // brand.on-primary (brandOnPrimary): #ffffff
            0xFF17745CL, // brand.primary (brandPrimary): #17745c
            0xFF105D49L, // brand.primary-hover (brandPrimaryHover): #105d49
            0xFFE8F6DFL, // brand.primary-soft (brandPrimarySoft): #e8f6df
            0xFFEDF0EDL, // chart.calendar-0 (chartCalendar0): #edf0ed
            0xFF8DCC9CL, // chart.calendar-1 (chartCalendar1): #8dcc9c
            0xFF4CA76AL, // chart.calendar-2 (chartCalendar2): #4ca76a
            0xFF227B49L, // chart.calendar-3 (chartCalendar3): #227b49
            0xFF105332L, // chart.calendar-4 (chartCalendar4): #105332
            0xFF10231CL, // chart.calendar-active-label (chartCalendarActiveLabel): #10231c
            0xFF10231CL, // chart.calendar-label (chartCalendarLabel): #10231c
            0xFF183F30L, // chart.calendar-ring (chartCalendarRing): #183f30
            0xFFFFFFFFL, // chart.calendar-strong-label (chartCalendarStrongLabel): #ffffff
            0xFFC33E52L, // chart.comparison-down (chartComparisonDown): #c33e52
            0xFFE0AB00L, // chart.peak (chartPeak): #e0ab00
            0xFF27815CL, // chart.series (chartSeries): #27815c
            0xFF17745CL, // control.accent (controlAccent): #17745c
            0xFFE8F6DFL, // control.accent-soft (controlAccentSoft): #e8f6df
            0xFF4BB6DFL, // decorative.blue (decorativeBlue): #4bb6df
            0xFFF06373L, // decorative.coral (decorativeCoral): #f06373
            0xFF86A912L, // decorative.green (decorativeGreen): #86a912
            0xFFB5A43DL, // decorative.heading-border (decorativeHeadingBorder): #b5a43d
            0xFF20332BL, // decorative.ink (decorativeInk): #20332b
            0xFF20332BL, // decorative.poster-heading-ink (decorativePosterHeadingInk): #20332b
            0xFFF5C519L, // decorative.poster-yellow (decorativePosterYellow): #f5c519
            0xFFF5C519L, // decorative.yellow (decorativeYellow): #f5c519
            0xFF10251BL, // glass.action-foreground (glassActionForeground): #10251b
            0xFFFFFFFFL, // glass.danger-foreground (glassDangerForeground): #ffffff
            0xC2FFFFFFL, // glass.edge (glassEdge): #ffffffc2
            0xFFFFFFFFL, // glass.fill-base (glassFillBase): #ffffff
            0x1AFFFFFFL, // glass.reflection (glassReflection): #ffffff1a
            0x24456655L, // glass.rim (glassRim): #45665524
            0x24182B24L, // glass.shadow (glassShadow): #182b2424
            0x99FFFFFFL, // glass.sheen (glassSheen): #ffffff99
            0x1FFFFFFFL, // glass.surface (glassSurface): #ffffff1f
            0x3DFFFFFFL, // glass.surface-hover (glassSurfaceHover): #ffffff3d
            0xFF14785BL, // map.footprint-route-1 (mapFootprintRoute1): #14785b
            0xFF315CAFL, // map.footprint-route-2 (mapFootprintRoute2): #315caf
            0xFFB4552CL, // map.footprint-route-3 (mapFootprintRoute3): #b4552c
            0xFF854CAAL, // map.footprint-route-4 (mapFootprintRoute4): #854caa
            0xFF397D87L, // map.footprint-route-5 (mapFootprintRoute5): #397d87
            0xFFBA3970L, // map.footprint-route-6 (mapFootprintRoute6): #ba3970
            0xFFE4EAEEL, // map.globe-border (mapGlobeBorder): #e4eaee
            0xFFB4C6D0L, // map.globe-dot (mapGlobeDot): #b4c6d0
            0xFF5CBF80L, // map.globe-dot-region (mapGlobeDotRegion): #5cbf80
            0xFF2E9F5BL, // map.globe-dot-region-selected (mapGlobeDotRegionSelected): #2e9f5b
            0xFFD6E8F2L, // map.globe-halo (mapGlobeHalo): #d6e8f2
            0xFFFFFFFFL, // map.globe-land (mapGlobeLand): #ffffff
            0xFFC7D8E1L, // map.globe-land-shadow (mapGlobeLandShadow): #c7d8e1
            0xFFB5D3E5L, // map.globe-limb (mapGlobeLimb): #b5d3e5
            0xFFE3EDF2L, // map.globe-ocean (mapGlobeOcean): #e3edf2
            0xFFC4EAD0L, // map.globe-region (mapGlobeRegion): #c4ead0
            0xFF9FDCB3L, // map.globe-region-selected (mapGlobeRegionSelected): #9fdcb3
            0xFFF2F6F9L, // map.globe-space (mapGlobeSpace): #f2f6f9
            0xFFC0DFACL, // map.heat-1 (mapHeat1): #c0dfac
            0xFFBD432CL, // map.heat-16 (mapHeat16): #bd432c
            0xFF72B78AL, // map.heat-2 (mapHeat2): #72b78a
            0xFF2D9474L, // map.heat-4 (mapHeat4): #2d9474
            0xFFE69338L, // map.heat-8 (mapHeat8): #e69338
            0xFFEDF3EFL, // map.local-background (mapLocalBackground): #edf3ef
            0xFFB15B58L, // map.participant-01 (mapParticipant01): #b15b58
            0xFF6F609BL, // map.participant-02 (mapParticipant02): #6f609b
            0xFFD13B42L, // map.participant-03 (mapParticipant03): #d13b42
            0xFF487C3CL, // map.participant-04 (mapParticipant04): #487c3c
            0xFFCF4C8AL, // map.participant-05 (mapParticipant05): #cf4c8a
            0xFF5D72A0L, // map.participant-06 (mapParticipant06): #5d72a0
            0xFFA54477L, // map.participant-07 (mapParticipant07): #a54477
            0xFF007EAAL, // map.participant-08 (mapParticipant08): #007eaa
            0xFF827043L, // map.participant-09 (mapParticipant09): #827043
            0xFF526AC7L, // map.participant-10 (mapParticipant10): #526ac7
            0xFF788000L, // map.participant-11 (mapParticipant11): #788000
            0xFF00828CL, // map.participant-12 (mapParticipant12): #00828c
            0xFFA26700L, // map.participant-13 (mapParticipant13): #a26700
            0xFF9A5AC7L, // map.participant-14 (mapParticipant14): #9a5ac7
            0xFFC05419L, // map.participant-15 (mapParticipant15): #c05419
            0xFF008474L, // map.participant-16 (mapParticipant16): #008474
            0xFFA8B3A2L, // map.province-sea (mapProvinceSea): #a8b3a2
            0xFFD8DED4L, // map.province-unvisited (mapProvinceUnvisited): #d8ded4
            0xFF14785BL, // map.replay-travelled (mapReplayTravelled): #14785b
            0xFFA7B8AFL, // map.replay-untravelled (mapReplayUntravelled): #a7b8af
            0xFF14785BL, // map.route (mapRoute): #14785b
            0xFFE9F3DEL, // map.route-thumbnail (mapRouteThumbnail): #e9f3de
            0xFFE3F3D9L, // nav.active (navActive): #e3f3d9
            0x99FFFFFFL, // nav.header-tab-track (navHeaderTabTrack): #ffffff99
            0x0A000000L, // nav.hover (navHover): #0000000a
            0xFF14532DL, // nav.on-active (navOnActive): #14532d
            0xFF14532DL, // nav.on-segment-lens (navOnSegmentLens): #14532d
            0xFFCFEACDL, // nav.segment-lens (navSegmentLens): #cfeacd
            0xFFECEBE7L, // nav.segment-track (navSegmentTrack): #ecebe7
            0x80000000L, // overlay.scrim (overlayScrim): #00000080
            0x6B596B63L, // overlay.scrollbar-thumb (overlayScrollbarThumb): #596b636b
            0x261E302BL, // overlay.shadow-popover (overlayShadowPopover): #1e302b26
            0xFFFBF0BDL, // recap.dock-tint (recapDockTint): #fbf0bd
            0xFF124E3DL, // recap.forest (recapForest): #124e3d
            0xFF0B3529L, // recap.forest-deep (recapForestDeep): #0b3529
            0xFFF6F7F4L, // recap.forest-ink (recapForestInk): #f6f7f4
            0xFFB7D7CBL, // recap.forest-muted (recapForestMuted): #b7d7cb
            0xFFFFFFFFL, // recap.hero-number (recapHeroNumber): #ffffff
            0xFF1E2C22L, // receipt.cap-accent (receiptCapAccent): #1e2c22
            0xFFF5C519L, // receipt.cap-bg (receiptCapBg): #f5c519
            0xFFD9AC0FL, // receipt.cap-border (receiptCapBorder): #d9ac0f
            0xFF1E2C22L, // receipt.cap-ink (receiptCapInk): #1e2c22
            0xFF383D14L, // receipt.cap-muted (receiptCapMuted): #383d14
            0xFFD4DCD0L, // receipt.edge (receiptEdge): #d4dcd0
            0xFF1E2C22L, // receipt.ink (receiptInk): #1e2c22
            0xFFCCD5C8L, // receipt.leader (receiptLeader): #ccd5c8
            0xFFE0AB00L, // receipt.mark (receiptMark): #e0ab00
            0xFFC4CFC0L, // receipt.perforation (receiptPerforation): #c4cfc0
            0xFFF5C519L, // receipt.yellow (receiptYellow): #f5c519
            0xFFA52B32L, // status.error (statusError): #a52b32
            0xFFEFC9CCL, // status.error-border (statusErrorBorder): #efc9cc
            0xFFFFF1F1L, // status.error-soft (statusErrorSoft): #fff1f1
            0xFF176448L, // status.success (statusSuccess): #176448
            0xFFBCDCCAL, // status.success-border (statusSuccessBorder): #bcdcca
            0xFFECF7EFL, // status.success-soft (statusSuccessSoft): #ecf7ef
            0xFF805412L, // status.warning (statusWarning): #805412
            0xFFEAD7B3L, // status.warning-border (statusWarningBorder): #ead7b3
            0xFFFFF8E9L, // status.warning-soft (statusWarningSoft): #fff8e9
            0xFFF6F7F4L, // surface.background (surfaceBackground): #f6f7f4
            0xFFFFFFFFL, // surface.default (surfaceDefault): #ffffff
            0xFFEAECE4L, // surface.desk (surfaceDesk): #eaece4
            0xFFFBF0BDL, // surface.header (surfaceHeader): #fbf0bd
            0xFFFBF0BDL, // surface.hero (surfaceHero): #fbf0bd
            0xFFEFF2E9L, // surface.muted (surfaceMuted): #eff2e9
            0xFFFCFCF7L, // surface.paper (surfacePaper): #fcfcf7
            0xFFFCFCF7L, // surface.recording (surfaceRecording): #fcfcf7
            0xFFF2F4ECL, // surface.well (surfaceWell): #f2f4ec
            0xFF292725L, // swatch.dark-bg (swatchDarkBg): #292725
            0xFFF2F0EEL, // swatch.dark-fg (swatchDarkFg): #f2f0ee
            0xFFF6F7F4L, // swatch.light-bg (swatchLightBg): #f6f7f4
            0xFF202D23L, // swatch.light-fg (swatchLightFg): #202d23
            0xFF202D23L, // text.default (textDefault): #202d23
            0xFF263120L, // text.detail (textDetail): #263120
            0xFF2A2A12L, // text.header (textHeader): #2a2a12
            0xFF5A5628L, // text.header-muted (textHeaderMuted): #5a5628
            0xFF5C695EL, // text.muted (textMuted): #5c695e
            0xFF10251BL, // text.recording (textRecording): #10251b
            0xFFD9692FL, // wellbeing.anxiety (wellbeingAnxiety): #d9692f
            0xFF6F8F1CL, // wellbeing.dose (wellbeingDose): #6f8f1c
            0xFFC2485AL, // wellbeing.effect (wellbeingEffect): #c2485a
            0xFFC99700L, // wellbeing.energy (wellbeingEnergy): #c99700
            0xFF2B8CC4L, // wellbeing.focus (wellbeingFocus): #2b8cc4
            0xFF2E9E63L, // wellbeing.function (wellbeingFunction): #2e9e63
            0xFF7A6BD6L, // wellbeing.mood (wellbeingMood): #7a6bd6
            0xFFB8508CL, // wellbeing.note (wellbeingNote): #b8508c
            0xFF178F93L, // wellbeing.sleep (wellbeingSleep): #178f93
            0xFF4A67D8L, // wellbeing.sleep-quality (wellbeingSleepQuality): #4a67d8
            0xFF7A5BD0L, // wellbeing.wakeups (wellbeingWakeups): #7a5bd0
        ),
    )

    val Dark: RunNoteColorScheme = RunNoteColorScheme(
        longArrayOf(
            0xFF827D77L, // border.control (borderControl): #827d77
            0xFF8B8680L, // border.control-hover (borderControlHover): #8b8680
            0xFF46433FL, // border.default (borderDefault): #46433f
            0xFFD9D5CFL, // border.focus (borderFocus): #d9d5cf
            0xFF46433FL, // border.hero (borderHero): #46433f
            0xFFF2F0EEL, // border.rule (borderRule): #f2f0ee
            0xFF8A847DL, // brand.action (brandAction): #8a847d
            0xFFA39D95L, // brand.action-hover (brandActionHover): #a39d95
            0xFFF2F0EEL, // brand.logo (brandLogo): #f2f0ee
            0xFF1D1C1AL, // brand.on-logo (brandOnLogo): #1d1c1a
            0xFF10251BL, // brand.on-primary (brandOnPrimary): #10251b
            0xFF77D4ACL, // brand.primary (brandPrimary): #77d4ac
            0xFF9CE4C3L, // brand.primary-hover (brandPrimaryHover): #9ce4c3
            0xFF2C3A32L, // brand.primary-soft (brandPrimarySoft): #2c3a32
            0xFF3E3B39L, // chart.calendar-0 (chartCalendar0): #3e3b39
            0xFF347247L, // chart.calendar-1 (chartCalendar1): #347247
            0xFF60AA72L, // chart.calendar-2 (chartCalendar2): #60aa72
            0xFF90CC96L, // chart.calendar-3 (chartCalendar3): #90cc96
            0xFFC7EDB5L, // chart.calendar-4 (chartCalendar4): #c7edb5
            0xFF10231CL, // chart.calendar-active-label (chartCalendarActiveLabel): #10231c
            0xFFF2F0EEL, // chart.calendar-label (chartCalendarLabel): #f2f0ee
            0xFFF2F0EEL, // chart.calendar-ring (chartCalendarRing): #f2f0ee
            0xFF10231CL, // chart.calendar-strong-label (chartCalendarStrongLabel): #10231c
            0xFFFFADB1L, // chart.comparison-down (chartComparisonDown): #ffadb1
            0xFFF5C519L, // chart.peak (chartPeak): #f5c519
            0xFF77D4ACL, // chart.series (chartSeries): #77d4ac
            0xFFD9D5CFL, // control.accent (controlAccent): #d9d5cf
            0xFF46433FL, // control.accent-soft (controlAccentSoft): #46433f
            0xFF4BB6DFL, // decorative.blue (decorativeBlue): #4bb6df
            0xFFF06373L, // decorative.coral (decorativeCoral): #f06373
            0xFF86A912L, // decorative.green (decorativeGreen): #86a912
            0xFF9C884FL, // decorative.heading-border (decorativeHeadingBorder): #9c884f
            0xFF20332BL, // decorative.ink (decorativeInk): #20332b
            0xFFFFE9A5L, // decorative.poster-heading-ink (decorativePosterHeadingInk): #ffe9a5
            0xFF54451DL, // decorative.poster-yellow (decorativePosterYellow): #54451d
            0xFFF5C519L, // decorative.yellow (decorativeYellow): #f5c519
            0xFFF2F0EEL, // glass.action-foreground (glassActionForeground): #f2f0ee
            0xFF301318L, // glass.danger-foreground (glassDangerForeground): #301318
            0x40FFFFFFL, // glass.edge (glassEdge): #ffffff40
            0xFF474544L, // glass.fill-base (glassFillBase): #474544
            0x05FFFFFFL, // glass.reflection (glassReflection): #ffffff05
            0x38000000L, // glass.rim (glassRim): #00000038
            0x47000000L, // glass.shadow (glassShadow): #00000047
            0x2EFFFFFFL, // glass.sheen (glassSheen): #ffffff2e
            0x66474544L, // glass.surface (glassSurface): #47454466
            0x99474544L, // glass.surface-hover (glassSurfaceHover): #47454499
            0xFF77D4ACL, // map.footprint-route-1 (mapFootprintRoute1): #77d4ac
            0xFF94BAFFL, // map.footprint-route-2 (mapFootprintRoute2): #94baff
            0xFFF2B087L, // map.footprint-route-3 (mapFootprintRoute3): #f2b087
            0xFFD3A2EDL, // map.footprint-route-4 (mapFootprintRoute4): #d3a2ed
            0xFF8BD0D9L, // map.footprint-route-5 (mapFootprintRoute5): #8bd0d9
            0xFFF29BBBL, // map.footprint-route-6 (mapFootprintRoute6): #f29bbb
            0xFF33302DL, // map.globe-border (mapGlobeBorder): #33302d
            0xFF4D4945L, // map.globe-dot (mapGlobeDot): #4d4945
            0xFF4F9A69L, // map.globe-dot-region (mapGlobeDotRegion): #4f9a69
            0xFF76C992L, // map.globe-dot-region-selected (mapGlobeDotRegionSelected): #76c992
            0xFF3A4540L, // map.globe-halo (mapGlobeHalo): #3a4540
            0xFF3B3835L, // map.globe-land (mapGlobeLand): #3b3835
            0xFF1A1918L, // map.globe-land-shadow (mapGlobeLandShadow): #1a1918
            0xFF000000L, // map.globe-limb (mapGlobeLimb): #000000
            0xFF252321L, // map.globe-ocean (mapGlobeOcean): #252321
            0xFF3A5143L, // map.globe-region (mapGlobeRegion): #3a5143
            0xFF4B6D58L, // map.globe-region-selected (mapGlobeRegionSelected): #4b6d58
            0xFF292725L, // map.globe-space (mapGlobeSpace): #292725
            0xFFC0DFACL, // map.heat-1 (mapHeat1): #c0dfac
            0xFFBD432CL, // map.heat-16 (mapHeat16): #bd432c
            0xFF72B78AL, // map.heat-2 (mapHeat2): #72b78a
            0xFF2D9474L, // map.heat-4 (mapHeat4): #2d9474
            0xFFE69338L, // map.heat-8 (mapHeat8): #e69338
            0xFF302E2CL, // map.local-background (mapLocalBackground): #302e2c
            0xFFB15B58L, // map.participant-01 (mapParticipant01): #b15b58
            0xFF6F609BL, // map.participant-02 (mapParticipant02): #6f609b
            0xFFD13B42L, // map.participant-03 (mapParticipant03): #d13b42
            0xFF487C3CL, // map.participant-04 (mapParticipant04): #487c3c
            0xFFCF4C8AL, // map.participant-05 (mapParticipant05): #cf4c8a
            0xFF5D72A0L, // map.participant-06 (mapParticipant06): #5d72a0
            0xFFA54477L, // map.participant-07 (mapParticipant07): #a54477
            0xFF007EAAL, // map.participant-08 (mapParticipant08): #007eaa
            0xFF827043L, // map.participant-09 (mapParticipant09): #827043
            0xFF526AC7L, // map.participant-10 (mapParticipant10): #526ac7
            0xFF788000L, // map.participant-11 (mapParticipant11): #788000
            0xFF00828CL, // map.participant-12 (mapParticipant12): #00828c
            0xFFA26700L, // map.participant-13 (mapParticipant13): #a26700
            0xFF9A5AC7L, // map.participant-14 (mapParticipant14): #9a5ac7
            0xFFC05419L, // map.participant-15 (mapParticipant15): #c05419
            0xFF008474L, // map.participant-16 (mapParticipant16): #008474
            0xFF6F7A74L, // map.province-sea (mapProvinceSea): #6f7a74
            0xFF45423EL, // map.province-unvisited (mapProvinceUnvisited): #45423e
            0xFF77D4ACL, // map.replay-travelled (mapReplayTravelled): #77d4ac
            0xFF6F6A64L, // map.replay-untravelled (mapReplayUntravelled): #6f6a64
            0xFF77D4ACL, // map.route (mapRoute): #77d4ac
            0xFF2C3A31L, // map.route-thumbnail (mapRouteThumbnail): #2c3a31
            0xFF4D4644L, // nav.active (navActive): #4d4644
            0xFF292725L, // nav.header-tab-track (navHeaderTabTrack): #292725
            0x12FFFFFFL, // nav.hover (navHover): #ffffff12
            0xFFF2F0EEL, // nav.on-active (navOnActive): #f2f0ee
            0xFFF2F0EEL, // nav.on-segment-lens (navOnSegmentLens): #f2f0ee
            0xFF5A5552L, // nav.segment-lens (navSegmentLens): #5a5552
            0xFF3E3B39L, // nav.segment-track (navSegmentTrack): #3e3b39
            0x80000000L, // overlay.scrim (overlayScrim): #00000080
            0x75B1ACA6L, // overlay.scrollbar-thumb (overlayScrollbarThumb): #b1aca675
            0x261E302BL, // overlay.shadow-popover (overlayShadowPopover): #1e302b26
            0xFF37332EL, // recap.dock-tint (recapDockTint): #37332e
            0xFF1E2421L, // recap.forest (recapForest): #1e2421
            0xFF151917L, // recap.forest-deep (recapForestDeep): #151917
            0xFFF2F0EEL, // recap.forest-ink (recapForestInk): #f2f0ee
            0xFFA9B6AEL, // recap.forest-muted (recapForestMuted): #a9b6ae
            0xFF77D4ACL, // recap.hero-number (recapHeroNumber): #77d4ac
            0xFF77D4ACL, // receipt.cap-accent (receiptCapAccent): #77d4ac
            0xFF1C1B19L, // receipt.cap-bg (receiptCapBg): #1c1b19
            0xFF3C3935L, // receipt.cap-border (receiptCapBorder): #3c3935
            0xFFF2F0EEL, // receipt.cap-ink (receiptCapInk): #f2f0ee
            0xFFA9B6AEL, // receipt.cap-muted (receiptCapMuted): #a9b6ae
            0xFF4A4641L, // receipt.edge (receiptEdge): #4a4641
            0xFF1C1B19L, // receipt.ink (receiptInk): #1c1b19
            0xFF524D47L, // receipt.leader (receiptLeader): #524d47
            0xFFF5C519L, // receipt.mark (receiptMark): #f5c519
            0xFF56514BL, // receipt.perforation (receiptPerforation): #56514b
            0xFFF5D36CL, // receipt.yellow (receiptYellow): #f5d36c
            0xFFFFADB1L, // status.error (statusError): #ffadb1
            0xFF91525CL, // status.error-border (statusErrorBorder): #91525c
            0xFF40252AL, // status.error-soft (statusErrorSoft): #40252a
            0xFF9FE1B6L, // status.success (statusSuccess): #9fe1b6
            0xFF4C8362L, // status.success-border (statusSuccessBorder): #4c8362
            0xFF24392DL, // status.success-soft (statusSuccessSoft): #24392d
            0xFFF5D391L, // status.warning (statusWarning): #f5d391
            0xFF806B41L, // status.warning-border (statusWarningBorder): #806b41
            0xFF3A3020L, // status.warning-soft (statusWarningSoft): #3a3020
            0xFF292725L, // surface.background (surfaceBackground): #292725
            0xFF33312FL, // surface.default (surfaceDefault): #33312f
            0xFF201E1CL, // surface.desk (surfaceDesk): #201e1c
            0xFF3A3735L, // surface.header (surfaceHeader): #3a3735
            0xFF33312FL, // surface.hero (surfaceHero): #33312f
            0xFF3E3B39L, // surface.muted (surfaceMuted): #3e3b39
            0xFF312F2CL, // surface.paper (surfacePaper): #312f2c
            0xFF161514L, // surface.recording (surfaceRecording): #161514
            0xFF272523L, // surface.well (surfaceWell): #272523
            0xFF292725L, // swatch.dark-bg (swatchDarkBg): #292725
            0xFFF2F0EEL, // swatch.dark-fg (swatchDarkFg): #f2f0ee
            0xFFF6F7F4L, // swatch.light-bg (swatchLightBg): #f6f7f4
            0xFF202D23L, // swatch.light-fg (swatchLightFg): #202d23
            0xFFF2F0EEL, // text.default (textDefault): #f2f0ee
            0xFFFFE9A5L, // text.detail (textDetail): #ffe9a5
            0xFFF2F0EEL, // text.header (textHeader): #f2f0ee
            0xFFB1ACA6L, // text.header-muted (textHeaderMuted): #b1aca6
            0xFFB1ACA6L, // text.muted (textMuted): #b1aca6
            0xFFF6F4F1L, // text.recording (textRecording): #f6f4f1
            0xFFFFAB80L, // wellbeing.anxiety (wellbeingAnxiety): #ffab80
            0xFFC3E66BL, // wellbeing.dose (wellbeingDose): #c3e66b
            0xFFFF9AA8L, // wellbeing.effect (wellbeingEffect): #ff9aa8
            0xFFFFD75EL, // wellbeing.energy (wellbeingEnergy): #ffd75e
            0xFF7CC7F2L, // wellbeing.focus (wellbeingFocus): #7cc7f2
            0xFF7FDBA5L, // wellbeing.function (wellbeingFunction): #7fdba5
            0xFFB3A8FFL, // wellbeing.mood (wellbeingMood): #b3a8ff
            0xFFF2A1C8L, // wellbeing.note (wellbeingNote): #f2a1c8
            0xFF6FE0DCL, // wellbeing.sleep (wellbeingSleep): #6fe0dc
            0xFF9DB1FFL, // wellbeing.sleep-quality (wellbeingSleepQuality): #9db1ff
            0xFFBBA8FFL, // wellbeing.wakeups (wellbeingWakeups): #bba8ff
        ),
    )

    fun toMaterial3ColorScheme(darkTheme: Boolean): ColorScheme {
        val c = if (darkTheme) Dark else Light
        return if (darkTheme) {
            darkColorScheme(
                primary = c.brandPrimary,
                onPrimary = c.brandOnPrimary,
                primaryContainer = c.brandPrimarySoft,
                onPrimaryContainer = c.textDefault,
                secondary = c.controlAccent,
                onSecondary = c.brandOnPrimary,
                secondaryContainer = c.controlAccentSoft,
                onSecondaryContainer = c.textDefault,
                tertiary = c.receiptMark,
                onTertiary = c.receiptInk,
                background = c.surfaceBackground,
                onBackground = c.textDefault,
                surface = c.surfaceDefault,
                onSurface = c.textDefault,
                surfaceVariant = c.surfaceMuted,
                onSurfaceVariant = c.textMuted,
                surfaceTint = Color.Transparent,
                surfaceContainerLowest = c.surfaceDefault,
                surfaceContainerLow = c.surfacePaper,
                surfaceContainer = c.surfaceWell,
                surfaceContainerHigh = c.surfaceMuted,
                surfaceContainerHighest = c.surfaceDesk,
                outline = c.borderControl,
                outlineVariant = c.borderDefault,
                error = c.statusError,
                onError = c.brandOnPrimary,
                errorContainer = c.statusErrorSoft,
                onErrorContainer = c.statusError,
                scrim = c.overlayScrim,
            )
        } else {
            lightColorScheme(
                primary = c.brandPrimary,
                onPrimary = c.brandOnPrimary,
                primaryContainer = c.brandPrimarySoft,
                onPrimaryContainer = c.textDefault,
                secondary = c.controlAccent,
                onSecondary = c.brandOnPrimary,
                secondaryContainer = c.controlAccentSoft,
                onSecondaryContainer = c.textDefault,
                tertiary = c.receiptMark,
                onTertiary = c.receiptInk,
                background = c.surfaceBackground,
                onBackground = c.textDefault,
                surface = c.surfaceDefault,
                onSurface = c.textDefault,
                surfaceVariant = c.surfaceMuted,
                onSurfaceVariant = c.textMuted,
                surfaceTint = Color.Transparent,
                surfaceContainerLowest = c.surfaceDefault,
                surfaceContainerLow = c.surfacePaper,
                surfaceContainer = c.surfaceWell,
                surfaceContainerHigh = c.surfaceMuted,
                surfaceContainerHighest = c.surfaceDesk,
                outline = c.borderControl,
                outlineVariant = c.borderDefault,
                error = c.statusError,
                onError = c.brandOnPrimary,
                errorContainer = c.statusErrorSoft,
                onErrorContainer = c.statusError,
                scrim = c.overlayScrim,
            )
        }
    }
}
