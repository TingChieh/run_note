package com.tingchieh.runnote.healthsync

import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.OwnerJsonClient
import com.tingchieh.runnote.data.StrictJson.array
import com.tingchieh.runnote.data.StrictJson.boolean
import com.tingchieh.runnote.data.StrictJson.date
import com.tingchieh.runnote.data.StrictJson.long
import com.tingchieh.runnote.data.StrictJson.obj
import com.tingchieh.runnote.data.StrictJson.optionalDate
import com.tingchieh.runnote.data.StrictJson.optionalTimestamp
import com.tingchieh.runnote.data.StrictJson.string
import com.tingchieh.runnote.data.StrictJson.timestamp
import com.tingchieh.runnote.data.StrictJson.uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.OkHttpClient
import java.time.LocalDate

/** `HealthSyncSettingsView`. Cached per account so the toggle shows its last known state offline. */
@Serializable
data class HealthSyncSettings(
    val enabled: Boolean,
    val storedDays: Int,
    val latestDate: String?,
    val lastSyncedAt: String?,
)

/** The identity of one stored daily summary: enough to show it exists and to delete exactly it. */
data class CloudHealthDay(val id: String, val date: LocalDate, val timezone: String, val updatedAt: String)

data class HealthSyncUploadResult(val created: Int, val updated: Int, val days: List<CloudHealthDay>)

/** Owner-only opt-in daily aggregates (`/api/v1/me/health-sync`). There is no raw-sample route. */
interface HealthSyncApi {
    suspend fun getSettings(serverUrl: String, accessToken: String): HealthSyncSettings

    suspend fun setEnabled(serverUrl: String, accessToken: String, enabled: Boolean): HealthSyncSettings

    suspend fun getDay(serverUrl: String, accessToken: String, day: LocalDate): CloudHealthDay?

    suspend fun uploadDay(serverUrl: String, accessToken: String, aggregate: HealthDailyAggregate): HealthSyncUploadResult

    suspend fun deleteDay(serverUrl: String, accessToken: String, day: LocalDate, expectedId: String)

    /** Deletes every stored summary; with [disable] the opt-in is switched off in the same transaction. */
    suspend fun deleteAll(serverUrl: String, accessToken: String, disable: Boolean): Int
}

class OkHttpHealthSyncApi(
    httpClient: OkHttpClient = OkHttpMobileAuthApi.defaultHttpClient(),
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : HealthSyncApi {
    private val client = OwnerJsonClient(httpClient, ioDispatcher)

    override suspend fun getSettings(serverUrl: String, accessToken: String): HealthSyncSettings =
        parseSettings(client.call(serverUrl, accessToken, "GET", "$PATH/settings"))

    override suspend fun setEnabled(serverUrl: String, accessToken: String, enabled: Boolean): HealthSyncSettings =
        parseSettings(
            client.call(
                serverUrl,
                accessToken,
                "PATCH",
                "$PATH/settings",
                body = buildJsonObject { put("enabled", JsonPrimitive(enabled)) },
            ),
        )

    override suspend fun getDay(serverUrl: String, accessToken: String, day: LocalDate): CloudHealthDay? {
        val data = client.call(
            serverUrl,
            accessToken,
            "GET",
            "$PATH/days",
            query = mapOf("from" to day.toString(), "to" to day.toString(), "limit" to "1"),
        ).obj()
        return data.array("items").map { parseDay(it) }.singleOrNull { it.date == day }
    }

    override suspend fun uploadDay(
        serverUrl: String,
        accessToken: String,
        aggregate: HealthDailyAggregate,
    ): HealthSyncUploadResult {
        val body = buildJsonObject { put("items", JsonArray(listOf(aggregate.toJson()))) }
        val data = client.call(serverUrl, accessToken, "PUT", "$PATH/days", body = body).obj()
        val days = data.array("items").map { parseDay(it) }
        if (days.none { it.date == aggregate.date }) throw CompanionApiException.InvalidResponse()
        return HealthSyncUploadResult(
            created = data.long("created_count", 0L..31L).toInt(),
            updated = data.long("updated_count", 0L..31L).toInt(),
            days = days,
        )
    }

    override suspend fun deleteDay(serverUrl: String, accessToken: String, day: LocalDate, expectedId: String) {
        val data = client.call(
            serverUrl,
            accessToken,
            "DELETE",
            "$PATH/days/$day",
            query = mapOf("expected_id" to expectedId),
        ).obj()
        if (data["deleted"] != JsonPrimitive(true)) throw CompanionApiException.InvalidResponse()
    }

    override suspend fun deleteAll(serverUrl: String, accessToken: String, disable: Boolean): Int {
        val data = client.call(
            serverUrl,
            accessToken,
            "DELETE",
            "$PATH/days",
            query = mapOf("disable" to disable.toString()),
        ).obj()
        if (data["deleted"] != JsonPrimitive(true)) throw CompanionApiException.InvalidResponse()
        return data.long("deleted_count", 0L..Int.MAX_VALUE.toLong()).toInt()
    }

    companion object {
        const val PATH = "/api/v1/me/health-sync"

        fun parseSettings(data: JsonElement): HealthSyncSettings {
            val obj: JsonObject = data.obj()
            return HealthSyncSettings(
                enabled = obj.boolean("enabled"),
                storedDays = obj.long("stored_days", 0L..Int.MAX_VALUE.toLong()).toInt(),
                latestDate = obj.optionalDate("latest_date")?.toString(),
                lastSyncedAt = obj.optionalTimestamp("last_synced_at"),
            )
        }

        fun parseDay(data: JsonElement): CloudHealthDay {
            val obj = data.obj()
            return CloudHealthDay(
                id = obj.uuid("id"),
                date = obj.date("summary_date"),
                timezone = obj.string("timezone"),
                updatedAt = obj.timestamp("updated_at"),
            )
        }
    }
}
