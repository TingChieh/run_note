package com.tingchieh.runnote.ui.daily

import com.tingchieh.runnote.healthsync.CloudHealthDay
import com.tingchieh.runnote.healthsync.HealthSyncSettings
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingEntry
import com.tingchieh.runnote.wellbeing.WellbeingField
import com.tingchieh.runnote.wellbeing.WellbeingForm
import com.tingchieh.runnote.wellbeing.WellbeingTrends
import java.time.LocalDate

/** Where the day's answers stand relative to the server. */
sealed interface WellbeingStatus {
    /** The form shows exactly what the server has (or an empty day with nothing typed). */
    data object Synced : WellbeingStatus

    /** Edited and kept on this device, not yet saved. */
    data object Unsaved : WellbeingStatus
    data object Saving : WellbeingStatus
    data object Deleting : WellbeingStatus
    data object JustSaved : WellbeingStatus
    data object JustDeleted : WellbeingStatus

    /** Saved while unreachable: kept on this device and retried when the app is next in front. */
    data class Queued(val message: String) : WellbeingStatus

    /** Another device saved this day after the edit began; the owner chooses which version wins. */
    data class Conflict(val message: String, val server: WellbeingEntry?) : WellbeingStatus
    data class Error(val message: String) : WellbeingStatus
}

sealed interface WellbeingSectionState {
    data object Loading : WellbeingSectionState

    /** The journal is not switched on for this account (or the server predates it). */
    data class Unavailable(val message: String) : WellbeingSectionState
    data class LoadFailed(val message: String, val offline: Boolean) : WellbeingSectionState
    data class Editing(
        val form: WellbeingForm,
        /** The server's entry for the day; null for an empty day. */
        val saved: WellbeingEntry?,
        /** The version the current edit started from, sent as `based_on`. */
        val base: WellbeingBase,
        val status: WellbeingStatus,
        val fieldErrors: Map<WellbeingField, String> = emptyMap(),
        /** The form came from a draft kept on this device rather than from the server. */
        val restoredDraft: Boolean = false,
        /** The server could not be reached; the form shows the local draft. */
        val offline: Boolean = false,
        val confirmingDelete: Boolean = false,
        /**
         * Set when the selected (device-local) day is still in the future in the account's timezone:
         * the server would refuse it, so saving waits until that day arrives there.
         */
        val notYet: String? = null,
    ) : WellbeingSectionState {
        val dirty: Boolean get() = form != (saved?.toForm() ?: WellbeingForm())
        val busy: Boolean get() = status == WellbeingStatus.Saving || status == WellbeingStatus.Deleting
    }
}

sealed interface CloudDayState {
    data object Unknown : CloudDayState
    data object Loading : CloudDayState
    data object None : CloudDayState
    data class Stored(val day: CloudHealthDay) : CloudDayState
    data class Failed(val message: String) : CloudDayState
}

enum class CloudAction { TOGGLE, UPLOAD, DELETE_DAY, DELETE_ALL }

enum class CloudConfirm { ENABLE, DELETE_DAY, DELETE_ALL }

data class CloudSectionState(
    val settings: HealthSyncSettings? = null,
    /** True until the first server answer; [settings] may meanwhile show the cached value. */
    val loading: Boolean = true,
    /** Settings could not be refreshed; [settings] (if any) is the last known value. */
    val loadError: String? = null,
    val day: CloudDayState = CloudDayState.Unknown,
    val busy: CloudAction? = null,
    val confirm: CloudConfirm? = null,
    val message: String? = null,
    val error: String? = null,
    /** The server already holds this date under another time zone; deleting that day resolves it. */
    val timezoneConflict: Boolean = false,
) {
    val enabled: Boolean get() = settings?.enabled == true
}

/** The last-7-days check-in overview at the top of the screen; quietly hidden when unreadable. */
sealed interface WeekOverviewState {
    data object Loading : WeekOverviewState
    data object Hidden : WeekOverviewState
    data class Ready(val trends: WellbeingTrends) : WeekOverviewState
}

data class DailyUiState(
    val date: LocalDate,
    val today: LocalDate,
    val earliest: LocalDate,
    val wellbeing: WellbeingSectionState = WellbeingSectionState.Loading,
    val cloud: CloudSectionState = CloudSectionState(),
    /** Doses the server holds for [date]; null until read or when it cannot be read. */
    val doseCount: Int? = null,
    val overview: WeekOverviewState = WeekOverviewState.Hidden,
) {
    val canGoPrevious: Boolean get() = date.isAfter(earliest)
    val canGoNext: Boolean get() = date.isBefore(today)
    val isToday: Boolean get() = date == today
}
