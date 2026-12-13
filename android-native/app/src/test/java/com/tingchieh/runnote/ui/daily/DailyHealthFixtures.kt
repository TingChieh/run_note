package com.tingchieh.runnote.ui.daily

import com.tingchieh.runnote.healthsync.CloudHealthDay
import com.tingchieh.runnote.healthsync.HealthSyncSettings
import com.tingchieh.runnote.ui.health.readyHealthState
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingEntry
import com.tingchieh.runnote.wellbeing.WellbeingForm
import com.tingchieh.runnote.wellbeing.TrendDay
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingTrends
import java.math.BigDecimal
import java.time.LocalDate

val FIXTURE_DAY: LocalDate = LocalDate.parse("2026-12-03")

val fixtureEntry = WellbeingEntry(
    date = FIXTURE_DAY,
    ratings = mapOf(WellbeingRating.MOOD to 7, WellbeingRating.ANXIETY to 3, WellbeingRating.SLEEP_QUALITY to 6),
    sleepHours = BigDecimal("7.5"),
    sleepWakeups = 1,
    note = "合成备注：晨跑后精神不错",
    updatedAt = "2026-12-03T10:00:00.000001Z",
)

fun dailyState(
    wellbeing: WellbeingSectionState = WellbeingSectionState.Editing(
        form = fixtureEntry.toForm(),
        saved = fixtureEntry,
        base = WellbeingBase.Version(fixtureEntry.updatedAt),
        status = WellbeingStatus.Synced,
    ),
    cloud: CloudSectionState = CloudSectionState(
        settings = HealthSyncSettings(enabled = false, storedDays = 0, latestDate = null, lastSyncedAt = null),
        loading = false,
    ),
    date: LocalDate = FIXTURE_DAY,
) = DailyUiState(
    date = date,
    today = FIXTURE_DAY,
    earliest = FIXTURE_DAY.minusDays(29),
    wellbeing = wellbeing,
    cloud = cloud,
)

fun editedState(): DailyUiState {
    val editing = dailyState().wellbeing as WellbeingSectionState.Editing
    return dailyState(
        wellbeing = editing.copy(
            form = editing.form.withRating(WellbeingRating.ENERGY, 5).copy(note = "合成备注：下午有点累"),
            status = WellbeingStatus.Unsaved,
        ),
        cloud = CloudSectionState(
            settings = HealthSyncSettings(true, 12, "2026-12-02", "2026-12-02T13:00:00Z"),
            loading = false,
            day = CloudDayState.Stored(
                CloudHealthDay("00000000-0000-4000-8000-000000000001", FIXTURE_DAY, "Asia/Shanghai", "2026-12-03T12:00:00Z"),
            ),
        ),
    )
}

fun emptyWellbeing() = WellbeingSectionState.Editing(
    form = WellbeingForm(),
    saved = null,
    base = WellbeingBase.EmptyDay,
    status = WellbeingStatus.Synced,
)

val fixtureHealth = readyHealthState()

/** Seven synthetic days ending on [FIXTURE_DAY]: three recorded check-ins, the rest blank. */
fun fixtureTrends(recorded: Boolean = true): WellbeingTrends {
    val start = FIXTURE_DAY.minusDays(6)
    val answers = if (recorded) {
        mapOf(
            2 to Triple(mapOf(WellbeingRating.MOOD to 5, WellbeingRating.ANXIETY to 4, WellbeingRating.ENERGY to 6), "6.5", 2),
            4 to Triple(mapOf(WellbeingRating.MOOD to 6, WellbeingRating.ANXIETY to 3), "7", 1),
            6 to Triple(mapOf(WellbeingRating.MOOD to 7, WellbeingRating.ANXIETY to 2, WellbeingRating.ENERGY to 8), "7.5", 0),
        )
    } else {
        emptyMap()
    }
    val series = (0..6).map { offset ->
        val answer = answers[offset]
        TrendDay(
            date = start.plusDays(offset.toLong()),
            ratings = answer?.first.orEmpty(),
            sleepHours = answer?.second?.let(::BigDecimal),
            sleepWakeups = answer?.third,
            doseCount = 0,
            symptomCount = 0,
            symptomMaxSeverity = null,
        )
    }
    return WellbeingTrends(7, start, FIXTURE_DAY, "Asia/Shanghai", answers.size, series, emptyList())
}
