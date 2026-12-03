package com.tingchieh.runnote.sync

import com.tingchieh.runnote.cache.AccountCacheStore
import com.tingchieh.runnote.cache.CacheLease
import com.tingchieh.runnote.cache.DeltaResult
import com.tingchieh.runnote.cache.SyncStateEntity
import com.tingchieh.runnote.data.ActivitySyncPage
import com.tingchieh.runnote.data.ActivitySyncSource
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.SyncedActivity
import com.tingchieh.runnote.data.isTransient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.OffsetDateTime

sealed interface SyncOutcome {
    /** [changed] means cached activities differ from before; [initial] that there were none. */
    data class Success(val changed: Boolean, val initial: Boolean, val lastSuccessAtMs: Long?) : SyncOutcome
    data class Offline(val lastSuccessAtMs: Long?) : SyncOutcome
    data class Failed(val message: String, val lastSuccessAtMs: Long?) : SyncOutcome
    /** Signed out or switched account while running: nothing was written. */
    data object Superseded : SyncOutcome
}

interface ActivitySync {
    suspend fun sync(): SyncOutcome
}

/**
 * Pulls the server's activities into the cache. Read-only: there is no local write queue, and on
 * any disagreement the server wins. Changes are applied in one transaction after every page has
 * arrived, so an interrupted sync leaves the previous cache and watermark untouched.
 */
class ActivitySyncEngine(
    private val source: ActivitySyncSource,
    private val cache: AccountCacheStore,
    private val retry: RetryPolicy = RetryPolicy(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ActivitySync {

    private val mutex = Mutex()

    override suspend fun sync(): SyncOutcome = mutex.withLock {
        val lease = cache.currentLease() ?: return@withLock SyncOutcome.Superseded
        var before: SyncStateEntity? = null
        try {
            before = io { cache.syncState(lease) }
            val state = before
            val changed = if (state == null) fullSync(lease) else incrementalSync(lease, state)
            val after = io { cache.syncState(lease) }
            if (!cache.isCurrent(lease)) {
                SyncOutcome.Superseded
            } else {
                SyncOutcome.Success(changed, initial = state == null, lastSuccessAtMs = after?.lastSuccessMs)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: LeaseLost) {
            SyncOutcome.Superseded
        } catch (_: CompanionApiException.Unauthorized) {
            SyncOutcome.Superseded
        } catch (ex: CompanionApiException) {
            if (ex is CompanionApiException.NetworkError) {
                SyncOutcome.Offline(before?.lastSuccessMs)
            } else {
                SyncOutcome.Failed(ex.message, before?.lastSuccessMs)
            }
        } catch (_: Exception) {
            SyncOutcome.Failed("无法更新本机离线缓存", before?.lastSuccessMs)
        }
    }

    private suspend fun incrementalSync(lease: CacheLease, state: SyncStateEntity): Boolean {
        // `updated_at` is stamped when a server write starts, not when it commits, so re-read a
        // window before the watermark. Upserts by id make the redelivery harmless.
        val since = runCatching { OffsetDateTime.parse(state.serverTime).minus(WATERMARK_OVERLAP).toString() }
            .getOrNull() ?: return fullSync(lease)
        val first = fetch(lease, sinceVersion = state.dataVersion, updatedSince = since)
        if (first.unchanged) {
            if (io { cache.activityCount(lease) } != first.totalCount) return fullSync(lease)
            io { cache.markSynced(lease) }
            return false
        }
        val activeIds = first.activeIds
        if (first.fullResyncRequired || activeIds == null) return fullSync(lease)
        val changed = collectPages(lease, first, updatedSince = since)
        val result = io {
            cache.applyDelta(lease, changed, activeIds, first.dataVersion, first.serverTime)
        }
        return when (result) {
            DeltaResult.APPLIED -> true
            DeltaResult.NEEDS_FULL_SYNC -> fullSync(lease)
            DeltaResult.STALE_LEASE -> throw LeaseLost()
        }
    }

    private suspend fun fullSync(lease: CacheLease): Boolean {
        val first = fetch(lease)
        val all = collectPages(lease, first, updatedSince = null)
        // The first page's version and time: anything that moved while paging is picked up next run.
        if (!io { cache.replaceActivities(lease, all, first.dataVersion, first.serverTime) }) {
            throw LeaseLost()
        }
        return true
    }

    private suspend fun collectPages(
        lease: CacheLease,
        first: ActivitySyncPage,
        updatedSince: String?,
    ): Collection<SyncedActivity> {
        val byId = LinkedHashMap<String, SyncedActivity>()
        val seenCursors = HashSet<String>()
        var page = first
        var pages = 1
        while (true) {
            page.items.forEach { byId[it.item.id] = it }
            if (!page.hasMore) return byId.values
            val cursor = page.nextCursor
            if (cursor == null || !seenCursors.add(cursor) || pages >= MAX_PAGES) {
                throw CompanionApiException.InvalidResponse()
            }
            page = fetch(lease, updatedSince = updatedSince, cursor = cursor)
            pages++
        }
    }

    private suspend fun fetch(
        lease: CacheLease,
        sinceVersion: Long? = null,
        updatedSince: String? = null,
        cursor: String? = null,
    ): ActivitySyncPage = retry.run {
        if (!cache.isCurrent(lease)) throw LeaseLost()
        source.fetchSyncPage(PAGE_SIZE, sinceVersion, updatedSince, cursor)
    }

    private suspend fun <T> io(block: () -> T): T = withContext(ioDispatcher) { block() }

    private class LeaseLost : Exception()

    companion object {
        const val PAGE_SIZE = 100
        const val MAX_PAGES = 1_000
        val WATERMARK_OVERLAP: Duration = Duration.ofMinutes(5)
    }
}
