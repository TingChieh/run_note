package com.tingchieh.runnote.auth

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.OffsetDateTime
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
    data class SessionExpired(
        val message: String,
        val superseded: Boolean = false,
    ) : RefreshResult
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
    private val now: () -> Instant = Instant::now,
    /**
     * The effective server ([com.tingchieh.runnote.server.ServerConfigStore]). When set, a stored
     * session for any other server is never restored, refreshed or used offline, and login only
     * goes to this server. Null keeps the per-session URL alone (tests of the token lifecycle).
     */
    private val effectiveServerUrl: (() -> String)? = null,
) {
    // Serialize token refreshes so rotated refresh tokens are never replayed concurrently.
    private val refreshMutex = Mutex()
    // Monotonic epoch fenced with storeLock so any refresh started before logout/clear/login
    // cannot write stale rotated credentials back or clear a newer session.
    private val sessionEpoch = AtomicLong(0L)
    private val storeLock = Any()
    // Monotonic version incremented by updateStoredUser under storeLock so an in-flight /refresh
    // that started before a profile edit cannot overwrite the newer user metadata with a stale copy.
    private var userMetadataVersion: Long = 0L
    // Preserves revocation scope, confirmation status, and in-memory credentials for the
    // logged-out epoch until all-device revocation is confirmed or a new login/clear occurs.
    private var logoutState: LogoutState? = null

    private data class LogoutState(
        val originEpoch: Long,
        val logoutEpoch: Long,
        val serverUrl: String,
        val session: StoredAuthSession?,
        val handedOffAccessToken: String? = null,
        val activeLogouts: Int = 0,
        val currentDeviceRevoked: Boolean = false,
        val allDevicesRevoked: Boolean = false,
    )

    private sealed interface LogoutAttempt {
        data object AlreadyConfirmed : LogoutAttempt
        data object Unavailable : LogoutAttempt
        data class Execute(
            val originEpoch: Long,
            val logoutEpoch: Long,
            val session: StoredAuthSession,
        ) : LogoutAttempt
    }

    private sealed interface RetryTokenResolution {
        data object Superseded : RetryTokenResolution
        data object AlreadyConfirmed : RetryTokenResolution
        data class UseToken(val accessToken: String) : RetryTokenResolution
        data object NeedRefresh : RetryTokenResolution
    }

    private sealed interface RetryTokenOutcome {
        data object AlreadyConfirmed : RetryTokenOutcome
        data object Failed : RetryTokenOutcome
        data class Ready(val accessToken: String) : RetryTokenOutcome
    }

    /** The stored session's normalized server, or null if it is invalid or not the effective server. */
    private fun usableServerUrl(session: StoredAuthSession): String? {
        val normalized = ServerUrlPolicy.normalizeOrNull(session.serverUrl, allowDebugLoopbackHttp) ?: return null
        return normalized.takeIf { isEffectiveServer(it) }
    }

    private fun isEffectiveServer(normalizedUrl: String): Boolean {
        val provider = effectiveServerUrl ?: return true
        return ServerUrlPolicy.normalizeOrNull(provider(), allowDebugLoopbackHttp) == normalizedUrl
    }

    fun currentSessionEpoch(): Long = sessionEpoch.get()

    fun currentSession(): StoredAuthSession? =
        synchronized(storeLock) {
            tokenStore.readSession()
        }

    fun currentSessionWithEpoch(): Pair<Long, StoredAuthSession?> =
        synchronized(storeLock) {
            sessionEpoch.get() to tokenStore.readSession()
        }

    /**
     * The stored session, if it may still be used to read this account's offline cache while the
     * server is unreachable: its refresh token must not have expired. The server remains the judge
     * once it can be reached again.
     */
    fun offlineSessionWithEpoch(): Pair<Long, StoredAuthSession>? {
        val (epoch, session) = currentSessionWithEpoch()
        if (session == null || usableServerUrl(session) == null) return null
        val expiresAt = runCatching { OffsetDateTime.parse(session.refreshExpiresAt).toInstant() }
            .getOrNull() ?: return null
        return if (expiresAt.isAfter(now())) epoch to session else null
    }

    suspend fun refreshSessionForAccessToken(
        failedAccessToken: String,
        expectedEpoch: Long? = null,
    ): RefreshResult {
        val (startEpoch, stored) = synchronized(storeLock) {
            sessionEpoch.get() to tokenStore.readSession()
        }
        if (expectedEpoch != null && startEpoch != expectedEpoch) {
            return RefreshResult.SessionExpired("登录已过期，请重新登录", superseded = true)
        }
        if (stored == null) {
            return RefreshResult.SessionExpired("登录已过期，请重新登录", superseded = expectedEpoch != null && sessionEpoch.get() != expectedEpoch)
        }
        if (stored.accessToken != failedAccessToken) {
            return RefreshResult.Success(stored)
        }
        val serverUrl = usableServerUrl(stored)
        if (serverUrl == null) {
            val matched = clearSessionIfEpochMatches(startEpoch)
            return RefreshResult.SessionExpired("服务器地址无效，请重新登录", superseded = !matched)
        }
        return refreshInternal(stored, serverUrl, startEpoch)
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
        if (!isEffectiveServer(validatedUrl.normalizedUrl)) {
            // Signed in to a server that is no longer the configured one (e.g. a switch that was
            // interrupted): never reuse those credentials.
            clearSessionIfEpochMatches(startEpoch)
            return RestoreResult.Unauthenticated(null)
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
        if (!isEffectiveServer(urlCheck.normalizedUrl)) {
            return LoginResult.Failure("服务器设置已变更，请重新登录")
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
            val saved = synchronized(storeLock) {
                // The server was switched while this login was in flight: drop its credentials.
                if (!isEffectiveServer(serverUrl)) return@synchronized false
                sessionEpoch.incrementAndGet()
                tokenStore.saveSession(session)
                logoutState = null
                true
            }
            if (saved) LoginResult.Success(session) else LoginResult.Failure("服务器设置已变更，请重新登录")
        } catch (ex: AuthApiException.Unauthorized) {
            LoginResult.Failure(ex.message, isUnauthorized = true)
        } catch (ex: AuthApiException) {
            LoginResult.Failure(ex.message)
        } catch (ex: SecureStorageException) {
            LoginResult.Failure(ex.message ?: "无法保存登录凭据")
        }
    }

    suspend fun refreshSession(forceRefresh: Boolean = false): RefreshResult {
        val (startEpoch, stored) = synchronized(storeLock) {
            sessionEpoch.get() to tokenStore.readSession()
        }
        if (stored == null) {
            return RefreshResult.SessionExpired("登录已过期，请重新登录")
        }
        val serverUrl = usableServerUrl(stored)
        if (serverUrl == null) {
            val matched = clearSessionIfEpochMatches(startEpoch)
            return RefreshResult.SessionExpired("服务器地址无效，请重新登录", superseded = !matched)
        }
        return refreshInternal(stored, serverUrl, startEpoch, forceRefresh = forceRefresh)
    }

    private suspend fun refreshInternal(
        initialSession: StoredAuthSession,
        serverUrl: String,
        startEpoch: Long,
        forceRefresh: Boolean = false,
    ): RefreshResult = withContext(NonCancellable) {
        // Keep refresh-and-persist atomic against UI-scope cancellation while fencing writes
        // with sessionEpoch so a refresh started before logout cannot write credentials back.
        refreshMutex.withLock {
            val (latest, userVersionAtStart) = synchronized(storeLock) {
                if (sessionEpoch.get() != startEpoch) {
                    return@withLock RefreshResult.SessionExpired("登录已过期，请重新登录", superseded = true)
                }
                tokenStore.readSession() to userMetadataVersion
            }
            if (latest == null) {
                return@withLock RefreshResult.SessionExpired(
                    "登录已过期，请重新登录",
                    superseded = sessionEpoch.get() != startEpoch,
                )
            }

            // If another caller already rotated the token within the same epoch, reuse it unless
            // the caller explicitly requested a fresh server user snapshot (e.g. after profile edits).
            if (!forceRefresh && latest.refreshToken != initialSession.refreshToken) {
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
                val persistedSession = synchronized(storeLock) {
                    if (sessionEpoch.get() != startEpoch) {
                        val state = logoutState
                        // Only update in-memory logout state if we are still in the exact
                        // logged-out epoch created from startEpoch (no fresh login/clear has
                        // happened) and all-device revocation is not already confirmed.
                        // Never trigger a post-return background api.logout() here so a logout
                        // that already returned can never later revoke newly created sessions.
                        if (
                            state != null &&
                            state.originEpoch == startEpoch &&
                            sessionEpoch.get() == state.logoutEpoch &&
                            !state.allDevicesRevoked
                        ) {
                            logoutState = state.copy(
                                session = updated,
                                handedOffAccessToken = if (state.activeLogouts > 0) {
                                    updated.accessToken
                                } else {
                                    state.handedOffAccessToken
                                },
                            )
                        }
                        null
                    } else {
                        val merged = if (userMetadataVersion != userVersionAtStart) {
                            val currentStored = tokenStore.readSession()
                            if (currentStored != null && currentStored.user.id == updated.user.id) {
                                updated.copy(user = currentStored.user)
                            } else {
                                updated
                            }
                        } else {
                            updated
                        }
                        tokenStore.saveSession(merged)
                        merged
                    }
                }
                if (persistedSession == null) {
                    RefreshResult.SessionExpired("登录已过期，请重新登录", superseded = true)
                } else {
                    RefreshResult.Success(persistedSession)
                }
            } catch (ex: AuthApiException.Unauthorized) {
                val matched = clearSessionIfEpochMatches(startEpoch)
                RefreshResult.SessionExpired(ex.message, superseded = !matched)
            } catch (ex: AuthApiException) {
                RefreshResult.Failure(ex.message)
            } catch (ex: SecureStorageException) {
                RefreshResult.Failure(ex.message ?: "无法更新本机安全存储中的凭据")
            }
        }
    }

    suspend fun logout(revokeAllDevices: Boolean = false): LogoutResult = withContext(NonCancellable) {
        val failureWarning = if (revokeAllDevices) {
            LOGOUT_ALL_DEVICES_WARNING
        } else {
            LOGOUT_SERVER_WARNING
        }

        // Immediately bump sessionEpoch and clear local storage so no in-flight refresh
        // started before logout can ever persist rotated credentials back to disk.
        // Preserve in-memory revocation scope and credentials for this session epoch so a
        // subsequent or concurrent logout(revokeAllDevices = true) still attempts HTTP and
        // never falsely reports serverRevoked = true without server confirmation.
        val attempt = synchronized(storeLock) {
            val stored = tokenStore.readSession()
            if (stored != null) {
                val originEpoch = sessionEpoch.getAndIncrement()
                val logoutEpoch = originEpoch + 1L
                tokenStore.clearSession()
                logoutState = LogoutState(
                    originEpoch = originEpoch,
                    logoutEpoch = logoutEpoch,
                    serverUrl = stored.serverUrl,
                    session = stored,
                    activeLogouts = 1,
                )
                LogoutAttempt.Execute(
                    originEpoch = originEpoch,
                    logoutEpoch = logoutEpoch,
                    session = stored,
                )
            } else {
                val state = logoutState
                val currentEpoch = sessionEpoch.get()
                if (state != null && currentEpoch == state.logoutEpoch) {
                    if (isScopeConfirmed(state, revokeAllDevices)) {
                        LogoutAttempt.AlreadyConfirmed
                    } else {
                        val retainedSession = state.session
                        if (retainedSession != null) {
                            logoutState = state.copy(activeLogouts = state.activeLogouts + 1)
                            LogoutAttempt.Execute(
                                originEpoch = state.originEpoch,
                                logoutEpoch = state.logoutEpoch,
                                session = retainedSession,
                            )
                        } else {
                            LogoutAttempt.Unavailable
                        }
                    }
                } else {
                    // No active session and no logout state for this epoch: never claim
                    // all-device revocation succeeded without a confirmed server response.
                    if (revokeAllDevices) LogoutAttempt.Unavailable else LogoutAttempt.AlreadyConfirmed
                }
            }
        }

        when (attempt) {
            LogoutAttempt.AlreadyConfirmed -> return@withContext LogoutResult(serverRevoked = true)
            LogoutAttempt.Unavailable -> return@withContext LogoutResult(
                serverRevoked = false,
                warningMessage = failureWarning,
            )
            is LogoutAttempt.Execute -> Unit
        }

        val targetEpoch = attempt.originEpoch
        val expectedLogoutEpoch = attempt.logoutEpoch
        val stored = attempt.session

        try {
            try {
                api.logout(
                    serverUrl = stored.serverUrl,
                    accessToken = stored.accessToken,
                    revokeAllDevices = revokeAllDevices,
                )
                recordLogoutConfirmed(targetEpoch, expectedLogoutEpoch, revokeAllDevices)
                return@withContext LogoutResult(serverRevoked = true)
            } catch (_: AuthApiException.Unauthorized) {
                // Access token may have expired (30m TTL), been rotated by a racing refresh,
                // or already been revoked by another concurrent logout.
            } catch (_: AuthApiException) {
                return@withContext LogoutResult(
                    serverRevoked = false,
                    warningMessage = failureWarning,
                )
            }

            // Wait for any in-flight refresh (which may hand off a rotated access token for
            // targetEpoch), or perform an in-memory refresh without writing back to tokenStore.
            val retryOutcome = try {
                refreshMutex.withLock {
                    val resolution = synchronized(storeLock) {
                        val currentEpoch = sessionEpoch.get()
                        val state = logoutState
                        when {
                            currentEpoch != expectedLogoutEpoch ||
                                state == null ||
                                state.originEpoch != targetEpoch -> {
                                // A fresh login or clearLocalSession superseded this logout epoch.
                                RetryTokenResolution.Superseded
                            }
                            isScopeConfirmed(state, revokeAllDevices) -> {
                                // Another concurrent logout already confirmed the requested scope.
                                RetryTokenResolution.AlreadyConfirmed
                            }
                            state.handedOffAccessToken != null -> {
                                val token = state.handedOffAccessToken
                                logoutState = state.copy(handedOffAccessToken = null)
                                RetryTokenResolution.UseToken(token)
                            }
                            state.session != null && state.session.refreshToken != stored.refreshToken -> {
                                // Another racing refresh/logout already rotated the session in memory.
                                RetryTokenResolution.UseToken(state.session.accessToken)
                            }
                            else -> RetryTokenResolution.NeedRefresh
                        }
                    }
                    when (resolution) {
                        RetryTokenResolution.Superseded -> RetryTokenOutcome.Failed
                        RetryTokenResolution.AlreadyConfirmed -> RetryTokenOutcome.AlreadyConfirmed
                        is RetryTokenResolution.UseToken -> RetryTokenOutcome.Ready(resolution.accessToken)
                        RetryTokenResolution.NeedRefresh -> {
                            val refreshed = api.refresh(
                                serverUrl = stored.serverUrl,
                                refreshToken = stored.refreshToken,
                                clientVersion = clientVersion,
                            )
                            val rotatedSession = StoredAuthSession(
                                serverUrl = stored.serverUrl,
                                accessToken = refreshed.accessToken,
                                accessExpiresAt = refreshed.accessExpiresAt,
                                refreshToken = refreshed.refreshToken,
                                refreshExpiresAt = refreshed.refreshExpiresAt,
                                user = refreshed.user,
                            )
                            val stillCurrent = synchronized(storeLock) {
                                val currentEpoch = sessionEpoch.get()
                                val state = logoutState
                                if (
                                    currentEpoch == expectedLogoutEpoch &&
                                    state != null &&
                                    state.originEpoch == targetEpoch
                                ) {
                                    if (!state.allDevicesRevoked) {
                                        logoutState = state.copy(session = rotatedSession)
                                    }
                                    true
                                } else {
                                    false
                                }
                            }
                            if (stillCurrent) {
                                RetryTokenOutcome.Ready(refreshed.accessToken)
                            } else {
                                RetryTokenOutcome.Failed
                            }
                        }
                    }
                }
            } catch (ex: AuthApiException.Unauthorized) {
                // Only treat 401 from /refresh as confirmed revocation when:
                // 1) the caller only requested revoking the current device (not all devices), AND
                // 2) the backend specifically returned INVALID_REFRESH_TOKEN.
                if (!revokeAllDevices && ex.code == CODE_INVALID_REFRESH_TOKEN) {
                    recordLogoutConfirmed(targetEpoch, expectedLogoutEpoch, revokeAllDevices = false)
                    RetryTokenOutcome.AlreadyConfirmed
                } else {
                    RetryTokenOutcome.Failed
                }
            } catch (_: AuthApiException) {
                RetryTokenOutcome.Failed
            }

            val retryAccessToken = when (retryOutcome) {
                RetryTokenOutcome.AlreadyConfirmed -> return@withContext LogoutResult(serverRevoked = true)
                RetryTokenOutcome.Failed -> return@withContext LogoutResult(
                    serverRevoked = false,
                    warningMessage = failureWarning,
                )
                is RetryTokenOutcome.Ready -> retryOutcome.accessToken
            }

            // Re-check epoch fence right before sending the retried /logout so a fresh login
            // that completed while waiting on refreshMutex cannot be revoked by a stale logout.
            val preRetryGate = synchronized(storeLock) {
                val state = logoutState
                when {
                    sessionEpoch.get() != expectedLogoutEpoch ||
                        state == null ||
                        state.originEpoch != targetEpoch -> RetryTokenOutcome.Failed
                    isScopeConfirmed(state, revokeAllDevices) -> RetryTokenOutcome.AlreadyConfirmed
                    else -> RetryTokenOutcome.Ready(retryAccessToken)
                }
            }
            when (preRetryGate) {
                RetryTokenOutcome.AlreadyConfirmed -> return@withContext LogoutResult(serverRevoked = true)
                RetryTokenOutcome.Failed -> return@withContext LogoutResult(
                    serverRevoked = false,
                    warningMessage = failureWarning,
                )
                is RetryTokenOutcome.Ready -> Unit
            }

            // Retry /logout with the fresh access token in its own try/catch so a 401 from the
            // retried /logout is never misclassified as confirmed revocation.
            try {
                api.logout(
                    serverUrl = stored.serverUrl,
                    accessToken = retryAccessToken,
                    revokeAllDevices = revokeAllDevices,
                )
                recordLogoutConfirmed(targetEpoch, expectedLogoutEpoch, revokeAllDevices)
                LogoutResult(serverRevoked = true)
            } catch (_: AuthApiException) {
                LogoutResult(
                    serverRevoked = false,
                    warningMessage = failureWarning,
                )
            }
        } finally {
            synchronized(storeLock) {
                val state = logoutState
                if (
                    state != null &&
                    state.originEpoch == targetEpoch &&
                    state.logoutEpoch == expectedLogoutEpoch
                ) {
                    val remaining = (state.activeLogouts - 1).coerceAtLeast(0)
                    logoutState = state.copy(
                        activeLogouts = remaining,
                        handedOffAccessToken = if (remaining == 0) null else state.handedOffAccessToken,
                    )
                }
            }
        }
    }

    /**
     * Server switch: fences every in-flight refresh/logout like [clearLocalSession] and deletes the
     * whole credential vault (and, through the cache-guarding store, the offline cache).
     */
    fun clearAllLocalData() {
        synchronized(storeLock) {
            sessionEpoch.incrementAndGet()
            logoutState = null
            tokenStore.clearAll()
        }
    }

    fun clearLocalSession() {
        synchronized(storeLock) {
            sessionEpoch.incrementAndGet()
            tokenStore.clearSession()
            logoutState = null
        }
    }

    /**
     * Updates the cached [MobileUser] metadata on the stored session after profile/avatar/username
     * edits so the My hub and headers reflect changes immediately. Fenced by [expectedEpoch] and
     * user ID so a stale edit cannot overwrite another account's session.
     */
    fun updateStoredUser(
        user: MobileUser,
        expectedEpoch: Long? = null,
    ): StoredAuthSession? = synchronized(storeLock) {
        if (expectedEpoch != null && sessionEpoch.get() != expectedEpoch) {
            return null
        }
        val current = tokenStore.readSession() ?: return null
        if (current.user.id != user.id) return null
        val updated = current.copy(user = user)
        runCatching { tokenStore.saveSession(updated) }.getOrNull() ?: return null
        userMetadataVersion++
        updated
    }

    fun clearSessionIfMatchingAccessToken(
        accessToken: String,
        expectedEpoch: Long? = null,
    ): Boolean =
        synchronized(storeLock) {
            if (expectedEpoch != null && sessionEpoch.get() != expectedEpoch) {
                return false
            }
            val current = tokenStore.readSession()
            if (current != null && current.accessToken == accessToken) {
                sessionEpoch.incrementAndGet()
                tokenStore.clearSession()
                logoutState = null
                true
            } else {
                false
            }
        }

    private fun clearSessionIfEpochMatches(expectedEpoch: Long): Boolean =
        synchronized(storeLock) {
            if (sessionEpoch.get() == expectedEpoch) {
                sessionEpoch.incrementAndGet()
                tokenStore.clearSession()
                logoutState = null
                true
            } else {
                false
            }
        }

    private fun isScopeConfirmed(state: LogoutState, revokeAllDevices: Boolean): Boolean =
        if (revokeAllDevices) state.allDevicesRevoked else state.currentDeviceRevoked

    private fun recordLogoutConfirmed(
        originEpoch: Long,
        logoutEpoch: Long,
        revokeAllDevices: Boolean,
    ) {
        synchronized(storeLock) {
            val state = logoutState
            if (
                state != null &&
                state.originEpoch == originEpoch &&
                state.logoutEpoch == logoutEpoch
            ) {
                val allConfirmed = state.allDevicesRevoked || revokeAllDevices
                logoutState = state.copy(
                    currentDeviceRevoked = true,
                    allDevicesRevoked = allConfirmed,
                    session = if (allConfirmed) null else state.session,
                    handedOffAccessToken = if (allConfirmed) null else state.handedOffAccessToken,
                )
            }
        }
    }

    companion object {
        const val PASSWORD_MIN_LENGTH = 12
        const val PASSWORD_MAX_LENGTH = 128
        private const val CODE_INVALID_REFRESH_TOKEN = "INVALID_REFRESH_TOKEN"
        internal const val LOGOUT_SERVER_WARNING = "已在本机退出登录，但暂未确认服务器完成退出"
        internal const val LOGOUT_ALL_DEVICES_WARNING = "已在本机退出登录，但暂未确认所有设备均已退出"
        private val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}
