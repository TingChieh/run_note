package com.tingchieh.runnote.ui.daily

import com.tingchieh.runnote.healthsync.CloudHealthDay
import com.tingchieh.runnote.healthsync.HealthSyncSettings
import com.tingchieh.runnote.ui.health.readyHealthState
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingEntry
import com.tingchieh.runnote.wellbeing.WellbeingForm
import com.tingchieh.runnote.wellbeing.WellbeingRating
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
