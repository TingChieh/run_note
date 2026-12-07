package com.tingchieh.runnote.data

import com.tingchieh.runnote.auth.MobileUser
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Authenticated user's editable profile (`GET /api/v1/me`, `PATCH /api/v1/me`,
 * `PATCH /api/v1/me/username`). Never written to offline disk caches.
 */
@Serializable
data class UserProfile(
    val id: String,
    val email: String,
    val username: String,
    val usernameChangedAt: String? = null,
    val displayName: String,
    val timezone: String,
    val bio: String = "",
    val profileIsPublic: Boolean = false,
    val isAdmin: Boolean = false,
    val avatarUrl: String? = null,
    val createdAt: String = "",
) {
    fun toMobileUser(): MobileUser = MobileUser(
        id = id,
        email = email,
        username = username,
        displayName = displayName,
        timezone = timezone,
        isAdmin = isAdmin,
        avatarUrl = avatarUrl,
    )
}

/** Response from `PUT /api/v1/me/avatar` and `DELETE /api/v1/me/avatar`. */
@Serializable
data class Avatar(
    val avatarUrl: String? = null,
)

/**
 * Resolves [avatarUrl] against [serverUrl] while enforcing same-origin safety so Bearer tokens are
 * never attached to a third-party host. Returns null if [avatarUrl] is blank, malformed, or points
 * to a different origin than [serverUrl].
 */
fun resolveAvatarUrl(serverUrl: String, avatarUrl: String?): String? {
    val raw = avatarUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val base = serverUrl.trim().trimEnd('/').toHttpUrlOrNull() ?: return null
    val resolved = if (raw.startsWith("/")) {
        if (raw.startsWith("//")) return null
        base.resolve(raw)
    } else {
        raw.toHttpUrlOrNull()
    } ?: return null
    val sameOrigin = resolved.scheme == base.scheme &&
        resolved.host == base.host &&
        resolved.port == base.port
    return if (sameOrigin) resolved.toString() else null
}
