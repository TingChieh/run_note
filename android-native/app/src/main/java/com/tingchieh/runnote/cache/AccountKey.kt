package com.tingchieh.runnote.cache

import com.tingchieh.runnote.auth.StoredAuthSession
import java.security.MessageDigest

/**
 * Stable, non-reversible cache owner id for one account on one server. The same user id on two
 * servers must never share rows, and neither the email nor any token is written to the cache.
 */
fun accountKeyOf(session: StoredAuthSession): String {
    val raw = "${session.serverUrl.trimEnd('/')}\n${session.user.id}"
    return MessageDigest.getInstance("SHA-256")
        .digest(raw.encodeToByteArray())
        .joinToString("") { "%02x".format(it) }
}
