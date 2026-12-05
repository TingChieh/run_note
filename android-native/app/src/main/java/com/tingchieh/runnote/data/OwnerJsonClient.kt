package com.tingchieh.runnote.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InterruptedIOException

/**
 * JSON envelope calls for the owner-only `/api/v1/me/...` routes. Bearer sessions need no CSRF
 * token (the server checks CSRF only for cookie sessions). Errors keep the server's code so callers
 * can tell a version conflict from a validation error; 401 stays [CompanionApiException.Unauthorized]
 * so [AuthorizedCompanionRepository] can refresh once.
 *
 * Request and response bodies are private health data: nothing here logs them.
 */
class OwnerJsonClient(
    private val httpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun call(
        serverUrl: String,
        accessToken: String,
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        body: JsonObject? = null,
    ): JsonElement = withContext(ioDispatcher) {
        val base = "${serverUrl.trimEnd('/')}$path".toHttpUrlOrNull()
            ?: throw CompanionApiException.Validation(code = "INVALID_SERVER", message = "服务器地址无效")
        val url = base.newBuilder().apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val requestBody = body?.toString()?.toRequestBody(JSON_MEDIA_TYPE.toMediaType())
        val request = Request.Builder()
            .url(url)
            .header("Accept", JSON_MEDIA_TYPE)
            .header("Cache-Control", "no-store")
            .header("Authorization", "Bearer $accessToken")
            .method(method, requestBody)
            .build()
        val response = try {
            httpClient.newCall(request).execute()
        } catch (timeout: InterruptedIOException) {
            throw CompanionApiException.NetworkError("连接服务器超时，请检查网络后重试", timeout)
        } catch (ex: IOException) {
            throw CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试", ex)
        }
        response.use { res ->
            val raw = try {
                res.body?.string().orEmpty()
            } catch (ex: IOException) {
                throw CompanionApiException.NetworkError("读取服务器响应失败，请重试", ex)
            }
            val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            val retryAfter = res.header("Retry-After")?.trim()?.toIntOrNull()
            if (!res.isSuccessful || root?.get("error") is JsonObject) {
                throw mapError(res.code, root, retryAfter)
            }
            val data = root?.get("data")
            if (data == null || data is JsonNull) throw CompanionApiException.InvalidResponse()
            data
        }
    }

    companion object {
        const val JSON_MEDIA_TYPE = "application/json"

        fun mapError(status: Int, root: JsonObject?, retryAfterSeconds: Int?): CompanionApiException {
            val error = root?.get("error") as? JsonObject
            val code = (error?.get("code") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            val message = (error?.get("message") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            return when (status) {
                401 -> CompanionApiException.Unauthorized(code ?: "AUTH_REQUIRED", message ?: "登录已过期，请重新登录")
                404 -> CompanionApiException.NotFound(code ?: "RESOURCE_NOT_FOUND", message ?: "找不到对应记录")
                422 -> CompanionApiException.Validation(code ?: "VALIDATION_ERROR", message ?: "提交的内容无效")
                429 -> CompanionApiException.RateLimited(
                    message = (message ?: "请求过于频繁，请稍后再试") +
                        (retryAfterSeconds?.takeIf { it > 0 }?.let { "（请在 $it 秒后重试）" } ?: ""),
                    retryAfterSeconds = retryAfterSeconds,
                )
                else -> CompanionApiException.ServerError(
                    statusCode = status,
                    code = code,
                    message = message ?: "服务器暂时无法处理请求（HTTP $status）",
                )
            }
        }
    }
}

/** A 409 with its server code, e.g. ENTRY_CHANGED or HEALTH_SYNC_TIMEZONE_CONFLICT. */
fun CompanionApiException.conflictCode(): String? =
    (this as? CompanionApiException.ServerError)?.takeIf { it.statusCode == 409 }?.code

