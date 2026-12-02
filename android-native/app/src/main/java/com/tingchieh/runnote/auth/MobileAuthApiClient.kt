package com.tingchieh.runnote.auth

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

interface MobileAuthApi {
    suspend fun login(
        serverUrl: String,
        email: String,
        password: String,
        deviceLabel: String,
        clientVersion: String,
    ): MobileAuthData

    suspend fun refresh(
        serverUrl: String,
        refreshToken: String,
        clientVersion: String?,
    ): MobileAuthData

    suspend fun logout(
        serverUrl: String,
        accessToken: String,
        revokeAllDevices: Boolean = false,
    )
}

class OkHttpMobileAuthApi(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : MobileAuthApi {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    override suspend fun login(
        serverUrl: String,
        email: String,
        password: String,
        deviceLabel: String,
        clientVersion: String,
    ): MobileAuthData {
        val body = json.encodeToString(
            MobileLoginRequest.serializer(),
            MobileLoginRequest(
                email = email.trim(),
                password = password,
                deviceLabel = sanitizeMetadata(deviceLabel, maxLength = 80),
                clientVersion = sanitizeMetadata(clientVersion, maxLength = 32),
            ),
        )
        return postEnvelope(
            url = "${serverUrl.trimEnd('/')}$PATH_LOGIN",
            jsonBody = body,
            bearerToken = null,
            dataSerializer = MobileAuthData.serializer(),
        )
    }

    override suspend fun refresh(
        serverUrl: String,
        refreshToken: String,
        clientVersion: String?,
    ): MobileAuthData {
        val body = json.encodeToString(
            MobileRefreshRequest.serializer(),
            MobileRefreshRequest(
                refreshToken = refreshToken.trim(),
                clientVersion = clientVersion?.let { sanitizeMetadata(it, maxLength = 32) },
            ),
        )
        return postEnvelope(
            url = "${serverUrl.trimEnd('/')}$PATH_REFRESH",
            jsonBody = body,
            bearerToken = null,
            dataSerializer = MobileAuthData.serializer(),
        )
    }

    override suspend fun logout(
        serverUrl: String,
        accessToken: String,
        revokeAllDevices: Boolean,
    ) {
        val body = json.encodeToString(
            MobileLogoutRequest.serializer(),
            MobileLogoutRequest(revokeAllDevices = revokeAllDevices),
        )
        val result = postEnvelope(
            url = "${serverUrl.trimEnd('/')}$PATH_LOGOUT",
            jsonBody = body,
            bearerToken = accessToken,
            dataSerializer = LogoutData.serializer(),
        )
        if (!result.loggedOut) {
            throw AuthApiException.ServerError(
                statusCode = 200,
                code = "LOGOUT_NOT_CONFIRMED",
                message = "服务器未确认完成退出",
            )
        }
    }

    private suspend fun <T> postEnvelope(
        url: String,
        jsonBody: String,
        bearerToken: String?,
        dataSerializer: KSerializer<T>,
    ): T = withContext(ioDispatcher) {
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Accept", JSON_MEDIA_TYPE_STR)
            .header("Cache-Control", "no-store")
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
        if (!bearerToken.isNullOrBlank()) {
            requestBuilder.header("Authorization", "Bearer $bearerToken")
        }

        val response = try {
            httpClient.newCall(requestBuilder.build()).execute()
        } catch (ex: IOException) {
            throw AuthApiException.NetworkError("无法连接服务器，请检查网络或服务器地址", ex)
        }

        response.use { res ->
            val rawBody = try {
                res.body?.string().orEmpty()
            } catch (ex: IOException) {
                throw AuthApiException.NetworkError("读取服务器响应失败", ex)
            }
            val retryAfter = res.header("Retry-After")?.trim()?.toIntOrNull()
            val envelopeSerializer = ApiEnvelope.serializer(dataSerializer)

            if (res.isSuccessful) {
                val parsed = try {
                    json.decodeFromString(envelopeSerializer, rawBody)
                } catch (_: Exception) {
                    throw AuthApiException.ServerError(
                        statusCode = res.code,
                        code = "INVALID_RESPONSE",
                        message = "服务器返回了无法解析的响应",
                    )
                }
                if (parsed.error != null) {
                    throw mapApiError(res.code, parsed.error, retryAfter)
                }
                return@withContext parsed.data ?: throw AuthApiException.ServerError(
                    statusCode = res.code,
                    code = "EMPTY_RESPONSE",
                    message = "服务器未返回会话数据",
                )
            }

            val errorBody = parseErrorBody(rawBody)
            throw mapApiError(res.code, errorBody, retryAfter)
        }
    }

    private fun parseErrorBody(rawBody: String): ApiErrorBody? {
        if (rawBody.isBlank()) return null
        return runCatching {
            json.decodeFromString(ApiEnvelope.serializer(LogoutData.serializer()), rawBody).error
        }.getOrNull() ?: runCatching {
            val generic = json.decodeFromString(ApiEnvelope.serializer(MobileAuthData.serializer()), rawBody)
            generic.error
        }.getOrNull()
    }

    private fun mapApiError(
        statusCode: Int,
        error: ApiErrorBody?,
        retryAfterSeconds: Int?,
    ): AuthApiException {
        val code = error?.code.orEmpty()
        val message = error?.message?.takeIf { it.isNotBlank() }
        return when (statusCode) {
            401 -> AuthApiException.Unauthorized(
                code = code.ifEmpty { "UNAUTHORIZED" },
                message = message ?: "登录已过期，请重新登录",
            )
            422 -> AuthApiException.Validation(
                code = code.ifEmpty { "VALIDATION_ERROR" },
                message = message ?: "邮箱或密码格式不正确",
            )
            429 -> AuthApiException.RateLimited(
                message = message ?: "请求过于频繁，请稍后再试",
                retryAfterSeconds = retryAfterSeconds,
            )
            else -> AuthApiException.ServerError(
                statusCode = statusCode,
                code = code.ifEmpty { null },
                message = message ?: "服务器暂时无法处理请求（HTTP $statusCode）",
            )
        }
    }

    companion object {
        const val PATH_LOGIN = "/api/v1/mobile/auth/login"
        const val PATH_REFRESH = "/api/v1/mobile/auth/refresh"
        const val PATH_LOGOUT = "/api/v1/mobile/auth/logout"

        private const val JSON_MEDIA_TYPE_STR = "application/json"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        internal fun sanitizeMetadata(raw: String, maxLength: Int): String =
            raw.filter { ch -> ch.code >= 0x20 && ch.code != 0x7F }
                .trim()
                .take(maxLength)
    }
}
