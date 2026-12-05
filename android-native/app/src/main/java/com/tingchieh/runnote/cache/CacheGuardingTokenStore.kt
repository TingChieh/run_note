package com.tingchieh.runnote.cache

import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.auth.TokenStore

/**
 * Ties the offline cache to the credential vault. Every way a session ends (logout, rejected
 * refresh, cancelled restore, unreadable vault) goes through [TokenStore], so purging here covers
 * them all; saving a session for a different account drops the previous account's rows first.
 */
class CacheGuardingTokenStore(
    private val delegate: TokenStore,
    private val cache: AccountCacheStore,
    private val onClearExports: () -> Unit = {},
) : TokenStore {
    private var lastAccountKey: String? = null

    @Synchronized
    override fun readSession(): StoredAuthSession? {
        val session = delegate.readSession()
        if (session == null) {
            lastAccountKey = null
            cache.purge()
            runCatching { onClearExports() }
        } else {
            val key = accountKeyOf(session)
            if (lastAccountKey != null && lastAccountKey != key) {
                runCatching { onClearExports() }
            }
            lastAccountKey = key
            cache.activate(key)
        }
        return session
    }

    @Synchronized
    override fun saveSession(session: StoredAuthSession) {
        val key = accountKeyOf(session)
        if (lastAccountKey != null && lastAccountKey != key) {
            runCatching { onClearExports() }
        }
        lastAccountKey = key
        cache.activate(key)
        delegate.saveSession(session)
    }

    @Synchronized
    override fun clearSession() {
        lastAccountKey = null
        cache.purge()
        runCatching { onClearExports() }
        delegate.clearSession()
    }

    /** Server switch: both stores are always attempted; a failure of either is rethrown. */
    @Synchronized
    override fun clearAll() {
        lastAccountKey = null
        val purged = runCatching { cache.purgeOrThrow() }
        runCatching { onClearExports() }
        delegate.clearAll()
        purged.getOrThrow()
    }

    override fun readLastServerUrl(): String? = delegate.readLastServerUrl()

    override fun saveLastServerUrl(serverUrl: String) = delegate.saveLastServerUrl(serverUrl)
}
