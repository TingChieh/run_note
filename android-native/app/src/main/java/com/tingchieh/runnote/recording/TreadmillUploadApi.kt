package com.tingchieh.runnote.recording

import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import com.tingchieh.runnote.data.CompanionApiException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.UUID

/** Sends a manual/treadmill draft with the active session, verified against [accountKey]. */
interface TreadmillUploadSource {
    suspend fun createManualActivity(accountKey: String, draft: ManualActivityDraft): RecordingUploadResult
}

interface TreadmillUploadApi {
    suspend fun createManualActivity(
        serverUrl: String,
        accessToken: String,
        expectedOwnerId: String,
        draft: ManualActivityDraft,
    ): RecordingUploadResult
}

/**
 * `POST /api/v1/activities` with JSON body, `expected_owner_id`, and `Idempotency-Key` header.
 * Older servers without this endpoint answer 404/405, mapped to a clear actionable error while
 * keeping the run safely queued on disk.
 */
class OkHttpTreadmillUploadApi(
    private val httpClient: OkHttpClient = OkHttpMobileAuthApi.defaultHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : TreadmillUploadApi {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun createManualActivity(
        serverUrl: String,
        accessToken: String,
        expectedOwnerId: String,
        draft: ManualActivityDraft,
    ): RecordingUploadResult = withContext(ioDispatcher) {
        UUID.fromString(draft.idempotencyKey)
        val url = "${serverUrl.trimEnd('/')}$PATH".toHttpUrlOrNull()
            ?: throw RecordingUploadException.Rejected("INVALID_SERVER", "服务器地址无效")
        val payload = buildBody(draft, expectedOwnerId).toString()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $accessToken")
            .header("Idempotency-Key", draft.idempotencyKey)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val response = try {
            httpClient.newCall(request).execute()
        } catch (_: IOException) {
            throw RecordingUploadException.Network()
        }
        response.use { res ->
            val raw = try {
                res.body?.string().orEmpty()
            } catch (_: IOException) {
                throw RecordingUploadException.Network("读取服务器响应失败，将自动重试")
            }
            val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            if (!res.isSuccessful) {
                throw mapError(res.code, root, res.header("Retry-After")?.trim()?.toIntOrNull())
            }
            parseResult(root, replayed = res.code == 200)
        }
    }

    internal fun buildBody(draft: ManualActivityDraft, expectedOwnerId: String): JsonObject = buildJsonObject {
        draft.title?.trim()?.takeIf { it.isNotEmpty() }?.let { put("title", it) }
        put("distance_m", draft.distanceM)
        put("timer_seconds", draft.timerSeconds)
        draft.elapsedSeconds?.let { put("elapsed_seconds", it) }
        put("activity_date", draft.activityDate)
        put("timezone", draft.timezone)
        draft.startedAtIso?.let { put("started_at", it) }
        draft.endedAtIso?.let { put("ended_at", it) }
        put("category", draft.category.trim())
        put("notes", draft.notes)
        if (draft.tags.isNotEmpty()) {
            put("tags", buildJsonArray { draft.tags.forEach { add(JsonPrimitive(it)) } })
        }
        draft.shoeId?.let { put("shoe_id", it) }
        draft.caloriesKcal?.let { put("calories_kcal", it) }
        draft.steps?.let { put("steps", it) }
        draft.avgHeartRateBpm?.let { put("avg_heart_rate_bpm", it) }
        draft.maxHeartRateBpm?.let { put("max_heart_rate_bpm", it) }
        put("mode", draft.mode)
        put("recording_method", draft.recordingMethod)
        draft.inclinePct?.let { put("incline_pct", it) }
        put("expected_owner_id", expectedOwnerId)
    }

    internal fun parseResult(root: JsonObject?, replayed: Boolean): RecordingUploadResult {
        val data = root?.get("data") as? JsonObject ?: throw RecordingUploadException.InvalidResponse()
        val id = (data["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw RecordingUploadException.InvalidResponse()
        runCatching { UUID.fromString(id) }.getOrElse { throw RecordingUploadException.InvalidResponse() }
        val duration = data.metric("timer_seconds") ?: data.metric("elapsed_seconds")
        return RecordingUploadResult(id, data.metric("distance_m"), duration, replayed)
    }

    private fun JsonObject.metric(key: String): Double? {
        val value = this[key] ?: return null
        if (value is JsonNull) return null
        val prim = value as? JsonPrimitive ?: return null
        return (prim.doubleOrNull ?: prim.content.toDoubleOrNull())?.takeIf { it.isFinite() && it >= 0.0 }
    }

    internal fun mapError(status: Int, root: JsonObject?, retryAfter: Int?): Exception {
        val error = root?.get("error") as? JsonObject
        val code = (error?.get("code") as? JsonPrimitive)?.content.orEmpty()
        val message = (error?.get("message") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
        return when {
            status == 401 -> CompanionApiException.Unauthorized(code.ifEmpty { "AUTH_REQUIRED" }, message ?: "登录已过期，请重新登录")
            status == 404 && code != "RESOURCE_NOT_FOUND" ->
                RecordingUploadException.Rejected("SERVER_UNSUPPORTED", "当前服务器版本暂不支持跑步机记录保存，请先更新服务端")
            status == 405 ->
                RecordingUploadException.Rejected("SERVER_UNSUPPORTED", "当前服务器版本暂不支持跑步机记录保存，请先更新服务端")
            status == 409 && code == "ACCOUNT_MISMATCH" ->
                RecordingUploadException.AccountMismatch(message ?: "当前登录账号已变更，已取消保存")
            status == 429 -> RecordingUploadException.RateLimited(retryAfter, message ?: "服务器繁忙，稍后自动重试")
            status == 408 || status >= 500 ->
                RecordingUploadException.Server(status, message ?: "服务器暂时无法处理（HTTP $status），稍后自动重试")
            else ->
                RecordingUploadException.Rejected(code.ifEmpty { "HTTP_$status" }, message ?: "服务器拒绝了这条记录（HTTP $status）")
        }
    }

    companion object {
        const val PATH = "/api/v1/activities"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
