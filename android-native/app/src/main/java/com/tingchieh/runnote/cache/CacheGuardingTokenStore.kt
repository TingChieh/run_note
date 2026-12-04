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
) : TokenStore {

    @Synchronized
    override fun readSession(): StoredAuthSession? {
        val session = delegate.readSession()
        if (session == null) cache.purge() else cache.activate(accountKeyOf(session))
        return session
    }

    @Synchronized
    override fun saveSession(session: StoredAuthSession) {
        cache.activate(accountKeyOf(session))
        delegate.saveSession(session)
    }

    @Synchronized
    override fun clearSession() {
        cache.purge()
        delegate.clearSession()
    }

    /** Server switch: both stores are always attempted; a failure of either is rethrown. */
    @Synchronized
    override fun clearAll() {
        val purged = runCatching { cache.purgeOrThrow() }
        delegate.clearAll()
        purged.getOrThrow()
    }

    override fun readLastServerUrl(): String? = delegate.readLastServerUrl()

    override fun saveLastServerUrl(serverUrl: String) = delegate.saveLastServerUrl(serverUrl)
}
