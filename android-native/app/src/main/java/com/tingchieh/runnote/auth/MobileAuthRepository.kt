package com.tingchieh.runnote.auth

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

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
    // Monotonic epoch fenced with storeLock so any refresh started before logout/clear/login
    // cannot write stale rotated credentials back or clear a newer session.
    private val sessionEpoch = AtomicLong(0L)
    private val storeLock = Any()
    // Coordinates server revocation scope and rotated-token handoff if logout races an in-flight refresh.
    private var activeLogoutForEpoch: Pair<Long, Boolean>? = null
    private var lastLogoutScopeForEpoch: Pair<Long, Boolean>? = null
    private var handedOffAccessTokenForEpoch: Pair<Long, String>? = null

    fun defaultServerUrl(buildDefaultUrl: String): String =
        synchronized(storeLock) {
            tokenStore.readLastServerUrl()?.takeIf { it.isNotBlank() } ?: buildDefaultUrl
        }

    suspend fun restoreSession(): RestoreResult {
        val (startEpoch, stored) = synchronized(storeLock) {
            sessionEpoch.get() to tokenStore.readSession()
        }
        if (stored == null) {
            return RestoreResult.Unauthenticated(
                synchronized(storeLock) { tokenStore.readLastServerUrl() },
            )
        }

        val validatedUrl = ServerUrlPolicy.validate(stored.serverUrl, allowDebugLoopbackHttp)
        if (!validatedUrl.valid || validatedUrl.normalizedUrl == null) {
            clearSessionIfEpochMatches(startEpoch)
            return RestoreResult.SessionExpired("已保存的服务器地址无效，请重新登录", null)
        }

        return when (val refreshed = refreshInternal(stored, validatedUrl.normalizedUrl, startEpoch)) {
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
        val passwordCodePoints = password.codePointCount(0, password.length)
        if (passwordCodePoints !in PASSWORD_MIN_LENGTH..PASSWORD_MAX_LENGTH) {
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
            synchronized(storeLock) {
                sessionEpoch.incrementAndGet()
                tokenStore.saveSession(session)
            }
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
        val (startEpoch, stored) = synchronized(storeLock) {
            sessionEpoch.get() to tokenStore.readSession()
        }
        if (stored == null) {
            return RefreshResult.SessionExpired("登录已过期，请重新登录")
        }
        val validated = ServerUrlPolicy.validate(stored.serverUrl, allowDebugLoopbackHttp)
        val serverUrl = validated.normalizedUrl
        if (!validated.valid || serverUrl == null) {
            clearSessionIfEpochMatches(startEpoch)
            return RefreshResult.SessionExpired("服务器地址无效，请重新登录")
        }
        return refreshInternal(stored, serverUrl, startEpoch)
    }

    private suspend fun refreshInternal(
        initialSession: StoredAuthSession,
        serverUrl: String,
        startEpoch: Long,
    ): RefreshResult = withContext(NonCancellable) {
        // Keep refresh-and-persist atomic against UI-scope cancellation while fencing writes
        // with sessionEpoch so a refresh started before logout cannot write credentials back.
        refreshMutex.withLock {
            val latest = synchronized(storeLock) {
                if (sessionEpoch.get() != startEpoch) {
                    return@withLock RefreshResult.SessionExpired("登录已过期，请重新登录")
                }
                tokenStore.readSession()
            } ?: return@withLock RefreshResult.SessionExpired("登录已过期，请重新登录")

            // If another caller already rotated the token within the same epoch, reuse it.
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
                var compensateScope: Boolean? = null
                val persisted = synchronized(storeLock) {
                    if (sessionEpoch.get() != startEpoch) {
                        val activeLogout = activeLogoutForEpoch
                        if (activeLogout != null && activeLogout.first == startEpoch) {
                            // Hand the rotated access token to the active logout call so it can
                            // revoke with the caller's exact revokeAllDevices scope without replay.
                            handedOffAccessTokenForEpoch = startEpoch to updated.accessToken
                        } else {
                            // Logout already finished (e.g., after 503) or session was cleared;
                            // compensate using the recorded scope (defaulting to current device).
                            val recorded = lastLogoutScopeForEpoch
                            compensateScope = if (recorded != null && recorded.first == startEpoch) {
                                recorded.second
                            } else {
                                false
                            }
                        }
                        false
                    } else {
                        tokenStore.saveSession(updated)
                        true
                    }
                }
                if (!persisted) {
                    compensateScope?.let { revokeAll ->
                        runCatching {
                            api.logout(
                                serverUrl = serverUrl,
                                accessToken = updated.accessToken,
                                revokeAllDevices = revokeAll,
                            )
                        }
                    }
                    RefreshResult.SessionExpired("登录已过期，请重新登录")
                } else {
                    RefreshResult.Success(updated)
                }
            } catch (ex: AuthApiException.Unauthorized) {
                clearSessionIfEpochMatches(startEpoch)
                RefreshResult.SessionExpired(ex.message)
            } catch (ex: AuthApiException) {
                RefreshResult.Failure(ex.message)
            } catch (ex: SecureStorageException) {
                RefreshResult.Failure(ex.message ?: "无法更新本机安全存储中的凭据")
            }
        }
    }

    suspend fun logout(revokeAllDevices: Boolean = false): LogoutResult = withContext(NonCancellable) {
        // Immediately bump sessionEpoch and clear local storage so no in-flight refresh
        // started before logout can ever persist rotated credentials back to disk.
        val (targetEpoch, stored) = synchronized(storeLock) {
            val epochBeforeLogout = sessionEpoch.getAndIncrement()
            val snapshot = tokenStore.readSession()
            tokenStore.clearSession()
            if (snapshot != null) {
                activeLogoutForEpoch = epochBeforeLogout to revokeAllDevices
                lastLogoutScopeForEpoch = epochBeforeLogout to revokeAllDevices
                handedOffAccessTokenForEpoch = null
            }
            epochBeforeLogout to snapshot
        }
        if (stored == null) {
            return@withContext LogoutResult(serverRevoked = true)
        }
        val failureWarning = if (revokeAllDevices) {
            LOGOUT_ALL_DEVICES_WARNING
        } else {
            LOGOUT_SERVER_WARNING
        }
        try {
            try {
                api.logout(
                    serverUrl = stored.serverUrl,
                    accessToken = stored.accessToken,
                    revokeAllDevices = revokeAllDevices,
                )
                return@withContext LogoutResult(serverRevoked = true)
            } catch (_: AuthApiException.Unauthorized) {
                // Access token may have expired (30m TTL) or been rotated by a racing refresh.
            } catch (_: AuthApiException) {
                return@withContext LogoutResult(
                    serverRevoked = false,
                    warningMessage = failureWarning,
                )
            }

            // Wait for any in-flight refresh (which may hand off a rotated access token for
            // targetEpoch), or perform an in-memory refresh without writing back to tokenStore.
            val retryAccessToken = try {
                refreshMutex.withLock {
                    val handedOff = synchronized(storeLock) {
                        val candidate = handedOffAccessTokenForEpoch
                        if (candidate != null && candidate.first == targetEpoch) {
                            handedOffAccessTokenForEpoch = null
                            candidate.second
                        } else {
                            null
                        }
                    }
                    handedOff ?: api.refresh(
                        serverUrl = stored.serverUrl,
                        refreshToken = stored.refreshToken,
                        clientVersion = clientVersion,
                    ).accessToken
                }
            } catch (ex: AuthApiException.Unauthorized) {
                // Only treat 401 from /refresh as confirmed revocation when:
                // 1) the caller only requested revoking the current device (not all devices), AND
                // 2) the backend specifically returned INVALID_REFRESH_TOKEN.
                if (!revokeAllDevices && ex.code == CODE_INVALID_REFRESH_TOKEN) {
                    return@withContext LogoutResult(serverRevoked = true)
                }
                return@withContext LogoutResult(
                    serverRevoked = false,
                    warningMessage = failureWarning,
                )
            } catch (_: AuthApiException) {
                return@withContext LogoutResult(
                    serverRevoked = false,
                    warningMessage = failureWarning,
                )
            }

            // Retry /logout with the fresh access token in its own try/catch so a 401 from the
            // retried /logout is never misclassified as confirmed revocation.
            try {
                api.logout(
                    serverUrl = stored.serverUrl,
                    accessToken = retryAccessToken,
                    revokeAllDevices = revokeAllDevices,
                )
                LogoutResult(serverRevoked = true)
            } catch (_: AuthApiException) {
                LogoutResult(
                    serverRevoked = false,
                    warningMessage = failureWarning,
                )
            }
        } finally {
            val unusedHandedOff = synchronized(storeLock) {
                if (activeLogoutForEpoch?.first == targetEpoch) {
                    activeLogoutForEpoch = null
                }
                val leftover = handedOffAccessTokenForEpoch
                if (leftover != null && leftover.first == targetEpoch) {
                    handedOffAccessTokenForEpoch = null
                    leftover.second
                } else {
                    null
                }
            }
            if (unusedHandedOff != null) {
                runCatching {
                    api.logout(
                        serverUrl = stored.serverUrl,
                        accessToken = unusedHandedOff,
                        revokeAllDevices = revokeAllDevices,
                    )
                }
            }
        }
    }

    fun clearLocalSession() {
        synchronized(storeLock) {
            sessionEpoch.incrementAndGet()
            tokenStore.clearSession()
        }
    }

    private fun clearSessionIfEpochMatches(expectedEpoch: Long) {
        synchronized(storeLock) {
            if (sessionEpoch.get() == expectedEpoch) {
                sessionEpoch.incrementAndGet()
                tokenStore.clearSession()
            }
        }
    }

    companion object {
        const val PASSWORD_MIN_LENGTH = 12
        const val PASSWORD_MAX_LENGTH = 128
        private const val CODE_INVALID_REFRESH_TOKEN = "INVALID_REFRESH_TOKEN"
        private const val LOGOUT_SERVER_WARNING = "已清除本机登录状态，但未能通知服务器注销"
        private const val LOGOUT_ALL_DEVICES_WARNING = "已清除本机登录状态，但未能确认所有设备均已注销"
        private val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}
