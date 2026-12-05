package com.tingchieh.runnote.cache

import com.tingchieh.runnote.healthsync.HealthSyncSettings
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingForm
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.time.LocalDate

/**
 * One day's wellbeing answers that the server does not have yet: typed but not saved, or saved
 * while offline. [base] is the server version the edit started from, so a later save is still
 * guarded against overwriting another device's change.
 */
@Serializable
data class WellbeingDraft(
    val form: WellbeingForm,
    val base: WellbeingBase,
    /** The owner pressed save; foreground retries send it until the server confirms or refuses it. */
    val pendingSave: Boolean = false,
    /** Automatic attempts that failed transiently; capped so a broken server is not retried forever. */
    val attempts: Int = 0,
    /** Set when retrying cannot help (version conflict, rejected content); cleared by the next edit. */
    val blockedReason: String? = null,
    val conflict: Boolean = false,
    val editedAtMs: Long = 0,
)

@Serializable
internal data class WellbeingDraftBook(val drafts: Map<String, WellbeingDraft> = emptyMap())

interface WellbeingDraftStore {
    suspend fun read(accountKey: String, date: LocalDate): WellbeingDraft?

    suspend fun write(accountKey: String, date: LocalDate, draft: WellbeingDraft)

    suspend fun remove(accountKey: String, date: LocalDate)

    /**
     * Atomically replaces the draft of [date] with [transform] of the one stored now (null removes
     * it), so the saver and the editor never overwrite each other's newer state.
     */
    suspend fun update(accountKey: String, date: LocalDate, transform: (WellbeingDraft?) -> WellbeingDraft?)

    /** Drafts the owner asked to save and that may still be retried automatically. */
    suspend fun retryable(accountKey: String): Map<LocalDate, WellbeingDraft>
}

interface HealthSyncSettingsCache {
    suspend fun readSettings(accountKey: String): HealthSyncSettings?

    suspend fun writeSettings(accountKey: String, settings: HealthSyncSettings)
}

/**
 * Wellbeing drafts and the last known cloud-upload setting, stored as snapshots of the
 * account-scoped offline cache. That cache is keyed by (server, account), lives outside Android
 * backup with secure delete, and is purged on logout, session expiry, account change and server
 * switch ([CacheGuardingTokenStore], [com.tingchieh.runnote.server.ServerSwitcher]). A lease for
 * another account reads nothing and writes nothing.
 *
 * Health Connect values are never stored here: only the owner's own typed answers and settings.
 */
class PrivateHealthLocalStore(
    private val cache: AccountCacheStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : WellbeingDraftStore, HealthSyncSettingsCache {

    private val mutex = Mutex()

    private fun lease(accountKey: String): CacheLease? = cache.currentLease()?.takeIf { it.accountKey == accountKey }

    override suspend fun read(accountKey: String, date: LocalDate): WellbeingDraft? =
        withContext(io) { book(accountKey)?.drafts?.get(date.toString()) }

    override suspend fun write(accountKey: String, date: LocalDate, draft: WellbeingDraft) =
        update(accountKey) { drafts -> drafts + (date.toString() to draft) }

    override suspend fun remove(accountKey: String, date: LocalDate) =
        update(accountKey) { drafts -> drafts - date.toString() }

    override suspend fun update(accountKey: String, date: LocalDate, transform: (WellbeingDraft?) -> WellbeingDraft?) =
        update(accountKey) { drafts ->
            val key = date.toString()
            when (val next = transform(drafts[key])) {
                null -> drafts - key
                else -> drafts + (key to next)
            }
        }

    override suspend fun retryable(accountKey: String): Map<LocalDate, WellbeingDraft> = withContext(io) {
        book(accountKey)?.drafts.orEmpty()
            .filterValues { it.pendingSave && it.blockedReason == null }
            .mapNotNull { (day, draft) -> runCatching { LocalDate.parse(day) }.getOrNull()?.let { it to draft } }
            .toMap()
    }

    override suspend fun readSettings(accountKey: String): HealthSyncSettings? = withContext(io) {
        lease(accountKey)?.let { cache.readSnapshot(it, KEY_SETTINGS, HealthSyncSettings.serializer())?.value }
    }

    override suspend fun writeSettings(accountKey: String, settings: HealthSyncSettings) = withContext(io) {
        lease(accountKey)?.let { cache.writeSnapshot(it, KEY_SETTINGS, HealthSyncSettings.serializer(), settings) }
        Unit
    }

    private fun book(accountKey: String): WellbeingDraftBook? =
        lease(accountKey)?.let { cache.readSnapshot(it, KEY_DRAFTS, WellbeingDraftBook.serializer())?.value }

    private suspend fun update(
        accountKey: String,
        change: (Map<String, WellbeingDraft>) -> Map<String, WellbeingDraft>,
    ) = withContext(io) {
        mutex.withLock {
            val lease = lease(accountKey) ?: return@withLock
            val current = cache.readSnapshot(lease, KEY_DRAFTS, WellbeingDraftBook.serializer())?.value?.drafts.orEmpty()
            cache.writeSnapshot(lease, KEY_DRAFTS, WellbeingDraftBook.serializer(), WellbeingDraftBook(bounded(change(current))))
        }
    }

    /**
     * Keeps at most [MAX_DRAFTS] drafts: those waiting to be saved first, then the most recently
     * edited of the others. Pending drafts beyond the limit (not reachable within the 30-day
     * window) would be dropped oldest first.
     */
    private fun bounded(drafts: Map<String, WellbeingDraft>): Map<String, WellbeingDraft> {
        if (drafts.size <= MAX_DRAFTS) return drafts
        val keep = drafts.entries
            .sortedWith(compareByDescending<Map.Entry<String, WellbeingDraft>> { it.value.pendingSave }.thenByDescending { it.value.editedAtMs })
            .take(MAX_DRAFTS)
        return keep.associate { it.key to it.value }
    }

    companion object {
        private const val KEY_DRAFTS = "wellbeing_drafts_v1"
        private const val KEY_SETTINGS = "health_sync_settings_v1"
        const val MAX_DRAFTS = 31
    }
}
