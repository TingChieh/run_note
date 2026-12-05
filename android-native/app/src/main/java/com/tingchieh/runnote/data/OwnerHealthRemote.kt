package com.tingchieh.runnote.data

import com.tingchieh.runnote.healthsync.CloudHealthDay
import com.tingchieh.runnote.healthsync.HealthDailyAggregate
import com.tingchieh.runnote.healthsync.HealthSyncSettings
import com.tingchieh.runnote.healthsync.HealthSyncUploadResult
import com.tingchieh.runnote.wellbeing.BatchDosePayload
import com.tingchieh.runnote.wellbeing.BatchDoseResult
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DosePatch
import com.tingchieh.runnote.wellbeing.DosePayload
import com.tingchieh.runnote.wellbeing.Medication
import com.tingchieh.runnote.wellbeing.MedicationPatch
import com.tingchieh.runnote.wellbeing.MedicationPayload
import com.tingchieh.runnote.wellbeing.StockAction
import com.tingchieh.runnote.wellbeing.StockPayload
import com.tingchieh.runnote.wellbeing.Symptom
import com.tingchieh.runnote.wellbeing.SymptomName
import com.tingchieh.runnote.wellbeing.SymptomPayload
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingCsvExport
import com.tingchieh.runnote.wellbeing.WellbeingCsvKind
import com.tingchieh.runnote.wellbeing.WellbeingDay
import com.tingchieh.runnote.wellbeing.WellbeingEntry
import com.tingchieh.runnote.wellbeing.WellbeingPayload
import com.tingchieh.runnote.wellbeing.WellbeingReport
import com.tingchieh.runnote.wellbeing.WellbeingTrends
import java.time.LocalDate

/**
 * The signed-in session belongs to a different account (or server) than the screen or draft that
 * asked: nothing was sent.
 */
class OwnerAccountMismatchException : Exception("当前登录账号已变更，已取消本次操作")

/**
 * The owner's private daily journal. Every call names the account it is for; it is refused before
 * any request if the current session is another account's, so a draft can never be filed elsewhere.
 */
interface WellbeingRemote {
    suspend fun getWellbeingDay(accountKey: String, day: LocalDate): WellbeingDay

    suspend fun saveWellbeingEntry(
        accountKey: String,
        day: LocalDate,
        payload: WellbeingPayload,
        base: WellbeingBase?,
    ): WellbeingEntry

    suspend fun deleteWellbeingEntry(accountKey: String, day: LocalDate)

    suspend fun getWellbeingTrends(accountKey: String, days: Int): WellbeingTrends

    suspend fun getWellbeingReport(accountKey: String, start: LocalDate, end: LocalDate): WellbeingReport

    suspend fun downloadWellbeingReportCsv(
        accountKey: String,
        start: LocalDate,
        end: LocalDate,
        kind: WellbeingCsvKind,
    ): WellbeingCsvExport
}

/**
 * The owner's medicines, doses (with their side effects) and stock, with the same per-call account
 * check as [WellbeingRemote].
 * Nothing is cached or queued: every change needs the server, which keeps the stock ledger.
 */
interface MedicationRemote {
    suspend fun listMedications(accountKey: String): List<Medication>

    suspend fun createMedication(accountKey: String, payload: MedicationPayload): Medication

    suspend fun updateMedication(accountKey: String, id: String, patch: MedicationPatch): Medication

    suspend fun deleteMedication(accountKey: String, id: String)

    suspend fun changeStock(accountKey: String, id: String, action: StockAction, payload: StockPayload): Medication

    /** The day's doses and side effects (and the account's today and time zone) from `GET /days/{day}`. */
    suspend fun getDoseDay(accountKey: String, day: LocalDate): WellbeingDay

    suspend fun createDose(accountKey: String, payload: DosePayload): Dose

    suspend fun batchDoses(accountKey: String, payload: BatchDosePayload): BatchDoseResult

    suspend fun updateDose(accountKey: String, id: String, patch: DosePatch): Dose

    suspend fun deleteDose(accountKey: String, id: String)

    /** Earlier side-effect names for one-tap choices; optional, so callers may ignore a failure. */
    suspend fun listSymptomNames(accountKey: String): List<SymptomName>

    suspend fun createSymptom(accountKey: String, payload: SymptomPayload): Symptom

    suspend fun deleteSymptom(accountKey: String, id: String)
}

/** Opt-in cloud daily health summaries, with the same account check as [WellbeingRemote]. */
interface HealthSyncRemote {
    suspend fun getHealthSyncSettings(accountKey: String): HealthSyncSettings

    suspend fun setHealthSyncEnabled(accountKey: String, enabled: Boolean): HealthSyncSettings

    suspend fun getCloudHealthDay(accountKey: String, day: LocalDate): CloudHealthDay?

    suspend fun uploadHealthDay(accountKey: String, aggregate: HealthDailyAggregate): HealthSyncUploadResult

    suspend fun deleteCloudHealthDay(accountKey: String, day: LocalDate, expectedId: String)

    suspend fun deleteAllCloudHealth(accountKey: String, disable: Boolean): Int
}
