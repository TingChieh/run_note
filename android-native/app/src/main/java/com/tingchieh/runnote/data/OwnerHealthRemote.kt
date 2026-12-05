package com.tingchieh.runnote.data

import com.tingchieh.runnote.healthsync.CloudHealthDay
import com.tingchieh.runnote.healthsync.HealthDailyAggregate
import com.tingchieh.runnote.healthsync.HealthSyncSettings
import com.tingchieh.runnote.healthsync.HealthSyncUploadResult
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingDay
import com.tingchieh.runnote.wellbeing.WellbeingEntry
import com.tingchieh.runnote.wellbeing.WellbeingPayload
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
