package com.tingchieh.runnote.auth

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface RestoreResult {
    data class Authenticated(val session: StoredAuthSession) : RestoreResult
    data class Unauthenticated(val lastServerUrl: String?) : RestoreResult
    data class SessionExpired(val message: String, val lastServerUrl: String?) : RestoreResult
    data class TransientError(val message: String, val storedSession: StoredAuthSession) : RestoreResult
}

sealed interface LoginResult {
    data class Success(val session: StoredAuthSession) : LoginResult
    data class Failure(val message: String, val isUnauthorized: Boolean = false) : LoginResult
}

sealed interface RefreshResult {
    data class Success(val session: StoredAuthSession) : RefreshResult
    data class SessionExpired(val message: String) : RefreshResult
    data class Failure(val message: String) : RefreshResult
}

data class LogoutResult(
    val serverRevoked: Boolean,
    val warningMessage: String? = null,
)

class MobileAuthRepository(
    private val api: MobileAuthApi,
    private val tokenStore: TokenStore,
    private val deviceLabel: String,
    private val clientVersion: String,
    private val allowDebugLoopbackHttp: Boolean,
) {
    // Serialize token refreshes so rotated refresh tokens are never replayed concurrently.
    private val refreshMutex = Mutex()

    fun defaultServerUrl(buildDefaultUrl: String): String =
        tokenStore.readLastServerUrl()?.takeIf { it.isNotBlank() } ?: buildDefaultUrl

    suspend fun restoreSession(): RestoreResult {
        val stored = tokenStore.readSession()
            ?: return RestoreResult.Unauthenticated(tokenStore.readLastServerUrl())

        val validatedUrl = ServerUrlPolicy.validate(stored.serverUrl, allowDebugLoopbackHttp)
        if (!validatedUrl.valid || validatedUrl.normalizedUrl == null) {
            tokenStore.clearSession()
            return RestoreResult.SessionExpired("已保存的服务器地址无效，请重新登录", null)
        }

        return when (val refreshed = refreshInternal(stored, validatedUrl.normalizedUrl)) {
            is RefreshResult.Success -> RestoreResult.Authenticated(refreshed.session)
            is RefreshResult.SessionExpired -> RestoreResult.SessionExpired(
                message = refreshed.message,
                lastServerUrl = validatedUrl.normalizedUrl,
            )
            is RefreshResult.Failure -> RestoreResult.TransientError(
                message = refreshed.message,
                storedSession = stored,
            )
        }
    }

    suspend fun login(
        rawServerUrl: String,
        email: String,
        password: String,
    ): LoginResult {
        val urlCheck = ServerUrlPolicy.validate(rawServerUrl, allowDebugLoopbackHttp)
        if (!urlCheck.valid || urlCheck.normalizedUrl == null) {
            return LoginResult.Failure(urlCheck.reason ?: "服务器地址无效")
        }
        val normalizedEmail = email.trim()
        if (normalizedEmail.isEmpty() || !EMAIL_PATTERN.matches(normalizedEmail)) {
            return LoginResult.Failure("请输入有效的邮箱地址")
        }
        if (password.length !in PASSWORD_MIN_LENGTH..PASSWORD_MAX_LENGTH) {
            return LoginResult.Failure("密码长度需为 12–128 个字符")
        }

        val serverUrl = urlCheck.normalizedUrl
        return try {
            val data = api.login(
                serverUrl = serverUrl,
                email = normalizedEmail,
                password = password,
                deviceLabel = deviceLabel,
                clientVersion = clientVersion,
            )
            val session = StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = data.accessToken,
                accessExpiresAt = data.accessExpiresAt,
                refreshToken = data.refreshToken,
                refreshExpiresAt = data.refreshExpiresAt,
                user = data.user,
            )
            tokenStore.saveSession(session)
            LoginResult.Success(session)
        } catch (ex: AuthApiException.Unauthorized) {
            LoginResult.Failure(ex.message, isUnauthorized = true)
        } catch (ex: AuthApiException) {
            LoginResult.Failure(ex.message)
        } catch (ex: SecureStorageException) {
            LoginResult.Failure(ex.message ?: "无法保存登录凭据")
        }
    }

    suspend fun refreshSession(): RefreshResult {
        val stored = tokenStore.readSession()
            ?: return RefreshResult.SessionExpired("登录已过期，请重新登录")
        val validated = ServerUrlPolicy.validate(stored.serverUrl, allowDebugLoopbackHttp)
        val serverUrl = validated.normalizedUrl
        if (!validated.valid || serverUrl == null) {
            tokenStore.clearSession()
            return RefreshResult.SessionExpired("服务器地址无效，请重新登录")
        }
        return refreshInternal(stored, serverUrl)
    }

    private suspend fun refreshInternal(
        initialSession: StoredAuthSession,
        serverUrl: String,
    ): RefreshResult = withContext(NonCancellable) {
        // Keep refresh-and-persist atomic against UI-scope cancellation so a completed
        // server-side rotation is never discarded (which would trigger replay revocation).
        refreshMutex.withLock {
            val latest = tokenStore.readSession()
                ?: return@withLock RefreshResult.SessionExpired("登录已过期，请重新登录")
            // If another caller already rotated the token while we waited on the mutex, reuse it.
            if (latest.refreshToken != initialSession.refreshToken) {
                return@withLock RefreshResult.Success(latest)
            }
            try {
                val data = api.refresh(
                    serverUrl = serverUrl,
                    refreshToken = latest.refreshToken,
                    clientVersion = clientVersion,
                )
                val updated = StoredAuthSession(
                    serverUrl = serverUrl,
                    accessToken = data.accessToken,
                    accessExpiresAt = data.accessExpiresAt,
                    refreshToken = data.refreshToken,
                    refreshExpiresAt = data.refreshExpiresAt,
                    user = data.user,
                )
                tokenStore.saveSession(updated)
                RefreshResult.Success(updated)
            } catch (ex: AuthApiException.Unauthorized) {
                tokenStore.clearSession()
                RefreshResult.SessionExpired(ex.message)
            } catch (ex: AuthApiException) {
                RefreshResult.Failure(ex.message)
            } catch (ex: SecureStorageException) {
                RefreshResult.Failure(ex.message ?: "无法更新本机安全存储中的凭据")
            }
        }
    }

    suspend fun logout(revokeAllDevices: Boolean = false): LogoutResult {
        val stored = tokenStore.readSession()
        if (stored == null) {
            tokenStore.clearSession()
            return LogoutResult(serverRevoked = true)
        }
        return try {
            api.logout(
                serverUrl = stored.serverUrl,
                accessToken = stored.accessToken,
                revokeAllDevices = revokeAllDevices,
            )
            LogoutResult(serverRevoked = true)
        } catch (_: AuthApiException.Unauthorized) {
            // Access token may have expired (30m TTL) while the 90d refresh token is still active.
            // Attempt one refresh and retry /logout so the server revokes the token family.
            when (val refreshed = refreshInternal(stored, stored.serverUrl)) {
                is RefreshResult.Success -> {
                    try {
                        api.logout(
                            serverUrl = refreshed.session.serverUrl,
                            accessToken = refreshed.session.accessToken,
                            revokeAllDevices = revokeAllDevices,
                        )
                        LogoutResult(serverRevoked = true)
                    } catch (_: AuthApiException) {
                        LogoutResult(
                            serverRevoked = false,
                            warningMessage = LOGOUT_SERVER_WARNING,
                        )
                    }
                }
                is RefreshResult.SessionExpired -> {
                    // Refresh token itself was rejected (401), so the session is already invalid.
                    LogoutResult(serverRevoked = true)
                }
                is RefreshResult.Failure -> {
                    LogoutResult(
                        serverRevoked = false,
                        warningMessage = LOGOUT_SERVER_WARNING,
                    )
                }
            }
        } catch (_: AuthApiException) {
            LogoutResult(
                serverRevoked = false,
                warningMessage = LOGOUT_SERVER_WARNING,
            )
        } finally {
            tokenStore.clearSession()
        }
    }

    fun clearLocalSession() {
        tokenStore.clearSession()
    }

    companion object {
        const val PASSWORD_MIN_LENGTH = 12
        const val PASSWORD_MAX_LENGTH = 128
        private const val LOGOUT_SERVER_WARNING = "已清除本机登录状态，但未能通知服务器注销"
        private val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}
