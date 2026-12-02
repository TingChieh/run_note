package com.tingchieh.runnote.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MobileUser(
    val id: String,
    val email: String,
    val username: String,
    @SerialName("display_name") val displayName: String,
    val timezone: String = "Asia/Shanghai",
    @SerialName("is_admin") val isAdmin: Boolean = false,
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

@Serializable
data class StoredAuthSession(
    @SerialName("server_url") val serverUrl: String,
    @SerialName("access_token") val accessToken: String,
    @SerialName("access_expires_at") val accessExpiresAt: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("refresh_expires_at") val refreshExpiresAt: String,
    val user: MobileUser,
)

@Serializable
data class MobileLoginRequest(
    val email: String,
    val password: String,
    @SerialName("device_label") val deviceLabel: String = "",
    @SerialName("client_version") val clientVersion: String = "",
)

@Serializable
data class MobileRefreshRequest(
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("client_version") val clientVersion: String? = null,
)

@Serializable
data class MobileLogoutRequest(
    @SerialName("revoke_all_devices") val revokeAllDevices: Boolean = false,
)

@Serializable
data class ApiErrorDetail(
    val field: String? = null,
    val reason: String? = null,
)

@Serializable
data class ApiErrorBody(
    val code: String,
    val message: String,
    val details: List<ApiErrorDetail> = emptyList(),
)

@Serializable
data class ApiMeta(
    @SerialName("request_id") val requestId: String? = null,
)

@Serializable
data class ApiEnvelope<T>(
    val data: T? = null,
    val error: ApiErrorBody? = null,
    val meta: ApiMeta? = null,
)

@Serializable
data class MobileAuthData(
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("access_token") val accessToken: String,
    @SerialName("access_expires_at") val accessExpiresAt: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("refresh_expires_at") val refreshExpiresAt: String,
    val user: MobileUser,
)

@Serializable
data class LogoutData(
    @SerialName("logged_out") val loggedOut: Boolean = true,
)

sealed class AuthApiException(
    override val message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    class Unauthorized(
        val code: String,
        message: String,
    ) : AuthApiException(message)

    class Validation(
        val code: String,
        message: String,
    ) : AuthApiException(message)

    class RateLimited(
        message: String,
        val retryAfterSeconds: Int? = null,
    ) : AuthApiException(message)

    class ServerError(
        val statusCode: Int,
        val code: String?,
        message: String,
    ) : AuthApiException(message)

    class NetworkError(
        message: String,
        cause: Throwable? = null,
    ) : AuthApiException(message, cause)
}

class SecureStorageException(
    message: String = "无法访问本机安全存储",
    cause: Throwable? = null,
) : RuntimeException(message, cause)
