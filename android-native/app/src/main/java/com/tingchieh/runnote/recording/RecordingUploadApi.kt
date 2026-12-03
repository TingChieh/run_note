package com.tingchieh.runnote.recording

import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import com.tingchieh.runnote.data.CompanionApiException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.UUID

data class RecordingUploadRequest(
    val idempotencyKey: String,
    val timezone: String,
    val gpx: String,
)

data class RecordingUploadResult(
    val activityId: String,
    val distanceM: Double?,
    val elapsedSeconds: Double?,
    /** 200: the server already had this Idempotency-Key with the same bytes. */
    val replayed: Boolean,
)

/** Upload failures other than 401, which stays a [CompanionApiException.Unauthorized] for refresh. */
sealed class RecordingUploadException(message: String) : Exception(message) {
    class Network(message: String = "网络不可用，联网后自动重试") : RecordingUploadException(message)
    /** The signed-in account is not the one that recorded this run. */
    class AccountMismatch(message: String = "当前登录账号与记录所属账号不同，未上传") : RecordingUploadException(message)
    /** GPX_DUPLICATE: the same run is already on the server; treat as uploaded. */
    class Duplicate(val existingActivityId: String, message: String) : RecordingUploadException(message)
    class RateLimited(val retryAfterSeconds: Int?, message: String) : RecordingUploadException(message)
    class Server(val statusCode: Int, message: String) : RecordingUploadException(message)
    /** A 4xx the server will give again for these bytes (invalid GPX, too large, key conflict). */
    class Rejected(val code: String, message: String) : RecordingUploadException(message)
    class InvalidResponse(message: String = "服务器返回了无法解析的数据") : RecordingUploadException(message)
}

interface RecordingUploadApi {
    suspend fun uploadGpx(
        serverUrl: String,
        accessToken: String,
        expectedOwnerId: String,
        request: RecordingUploadRequest,
    ): RecordingUploadResult
}

/**
 * `POST /api/v1/gpx-imports` with the existing contract: multipart `file`, `timezone`,
 * `time_mode=absolute`, `expected_owner_id` (the server answers 409 ACCOUNT_MISMATCH rather than
 * filing the run under another account) and the `Idempotency-Key` header (a resend of the same
 * bytes returns the existing activity with 200). Bearer sessions need no CSRF token.
 */
class OkHttpRecordingUploadApi(
    private val httpClient: OkHttpClient = OkHttpMobileAuthApi.defaultHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : RecordingUploadApi {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun uploadGpx(
        serverUrl: String,
        accessToken: String,
        expectedOwnerId: String,
        request: RecordingUploadRequest,
    ): RecordingUploadResult = withContext(ioDispatcher) {
        UUID.fromString(request.idempotencyKey)
        val url = "${serverUrl.trimEnd('/')}$PATH".toHttpUrlOrNull()
            ?: throw RecordingUploadException.Rejected("INVALID_SERVER", "服务器地址无效")
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                "runnote-recording-${request.idempotencyKey}.gpx",
                request.gpx.toByteArray(Charsets.UTF_8).toRequestBody(GPX_MEDIA_TYPE),
            )
            .addFormDataPart("time_mode", "absolute")
            .addFormDataPart("timezone", request.timezone)
            .addFormDataPart("expected_owner_id", expectedOwnerId)
            .build()
        val httpRequest = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $accessToken")
            .header("Idempotency-Key", request.idempotencyKey)
            .post(body)
            .build()
        val response = try {
            httpClient.newCall(httpRequest).execute()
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
            if (!res.isSuccessful) throw mapError(res.code, root, res.header("Retry-After")?.trim()?.toIntOrNull())
            parseResult(root, replayed = res.code == 200)
        }
    }

    internal fun parseResult(root: JsonObject?, replayed: Boolean): RecordingUploadResult {
        val data = root?.get("data") as? JsonObject ?: throw RecordingUploadException.InvalidResponse()
        val activity = data["activity"] as? JsonObject ?: throw RecordingUploadException.InvalidResponse()
        val id = (activity["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw RecordingUploadException.InvalidResponse()
        runCatching { UUID.fromString(id) }.getOrElse { throw RecordingUploadException.InvalidResponse() }
        return RecordingUploadResult(id, activity.metric("distance_m"), activity.metric("elapsed_seconds"), replayed)
    }

    private fun JsonObject.metric(key: String): Double? {
        val value = this[key] ?: return null
        if (value is JsonNull) return null
        val prim = value as? JsonPrimitive ?: return null
        return (prim.doubleOrNull ?: prim.content.toDoubleOrNull())?.takeIf { it.isFinite() && it >= 0 }
    }

    internal fun mapError(status: Int, root: JsonObject?, retryAfter: Int?): Exception {
        val error = root?.get("error") as? JsonObject
        val code = (error?.get("code") as? JsonPrimitive)?.content.orEmpty()
        val message = (error?.get("message") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
        return when {
            status == 401 -> CompanionApiException.Unauthorized(code.ifEmpty { "AUTH_REQUIRED" }, message ?: "登录已过期，请重新登录")
            status == 409 && code == "ACCOUNT_MISMATCH" -> RecordingUploadException.AccountMismatch(message ?: "当前登录账号已变更，已取消上传")
            status == 409 && code.endsWith("_DUPLICATE") -> {
                val existing = ((error?.get("details") as? JsonArray)?.firstOrNull() as? JsonObject)
                    ?.get("existing_activity_id")?.let { (it as? JsonPrimitive)?.content }
                    ?.takeIf { runCatching { UUID.fromString(it) }.isSuccess }
                if (existing != null) {
                    RecordingUploadException.Duplicate(existing, message ?: "此运动记录已经导入")
                } else {
                    RecordingUploadException.Rejected(code, message ?: "此运动记录已经导入")
                }
            }
            status == 429 -> RecordingUploadException.RateLimited(retryAfter, message ?: "服务器繁忙，稍后自动重试")
            status == 408 || status >= 500 -> RecordingUploadException.Server(status, message ?: "服务器暂时无法处理（HTTP $status），稍后自动重试")
            else -> RecordingUploadException.Rejected(code.ifEmpty { "HTTP_$status" }, message ?: "服务器拒绝了这条记录（HTTP $status）")
        }
    }

    companion object {
        const val PATH = "/api/v1/gpx-imports"
        private val GPX_MEDIA_TYPE = "application/gpx+xml".toMediaType()
    }
}
