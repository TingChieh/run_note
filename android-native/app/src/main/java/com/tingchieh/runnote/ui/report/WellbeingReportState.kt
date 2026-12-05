package com.tingchieh.runnote.ui.report

import com.tingchieh.runnote.wellbeing.WellbeingCsvExport
import com.tingchieh.runnote.wellbeing.WellbeingCsvKind
import com.tingchieh.runnote.wellbeing.WellbeingReport
import com.tingchieh.runnote.wellbeing.WellbeingReportRangeMode
import java.time.LocalDate
import java.time.ZoneId

data class PendingCsvShare(
    val id: Long,
    val export: WellbeingCsvExport,
)

/**
 * In-memory state of the private wellbeing report & CSV export screen. Nothing here is saved to
 * disk or instance state; leaving the route discards all loaded report data.
 */
data class WellbeingReportUiState(
    val selectedMode: WellbeingReportRangeMode = WellbeingReportRangeMode.SEVEN,
    val today: LocalDate,
    val zone: ZoneId,
    val customStartText: String,
    val customEndText: String,
    val customStartError: String? = null,
    val customEndError: String? = null,
    val customRangeError: String? = null,
    val requestedStart: LocalDate,
    val requestedEnd: LocalDate,
    val loading: Boolean = true,
    val report: WellbeingReport? = null,
    val previousReport: WellbeingReport? = null,
    val unavailableMessage: String? = null,
    val errorMessage: String? = null,
    val failedRangeLabel: String? = null,
    val offline: Boolean = false,
    val exportingKind: WellbeingCsvKind? = null,
    val exportStatusMessage: String? = null,
    val exportError: String? = null,
    val failedExportKind: WellbeingCsvKind? = null,
    val pendingShare: PendingCsvShare? = null,
)
