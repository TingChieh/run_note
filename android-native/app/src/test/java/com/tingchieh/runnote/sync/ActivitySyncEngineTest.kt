package com.tingchieh.runnote.sync

import com.tingchieh.runnote.cache.AccountCacheStore
import com.tingchieh.runnote.data.ActivitySyncPage
import com.tingchieh.runnote.data.ActivitySyncSource
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.SyncedActivity
import com.tingchieh.runnote.testing.inMemoryCache
import com.tingchieh.runnote.testing.synced
import com.tingchieh.runnote.testing.uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A tiny in-memory model of GET /api/v1/activities/sync (keyset pages, version, active ids). */
private class FakeSyncServer : ActivitySyncSource {
    val rows = LinkedHashMap<String, SyncedActivity>()
    var version = 1L
    var serverTime = "2026-11-01T00:00:00Z"
    val calls = mutableListOf<String>()
    val failures = ArrayDeque<CompanionApiException>()
    var onFetch: (() -> Unit)? = null
    var loopCursor = false

    fun put(vararg items: SyncedActivity) {
        items.forEach { rows[it.item.id] = it }
        version++
    }

    fun delete(id: String) {
        rows.remove(id)
        version++
    }

    override suspend fun fetchSyncPage(
        limit: Int,
        sinceVersion: Long?,
        updatedSince: String?,
        cursor: String?,
    ): ActivitySyncPage {
        calls += "since=$sinceVersion updated=${updatedSince != null} cursor=$cursor"
        onFetch?.invoke()
        failures.removeFirstOrNull()?.let { throw it }
        if (sinceVersion == version && cursor == null) {
            return ActivitySyncPage(version, true, serverTime, rows.size, emptyList(), null, false, null, false)
        }
        val ordered = rows.values.sortedWith(compareBy({ it.updatedAt }, { it.item.id }))
            .filter { updatedSince == null || it.updatedAt >= updatedSince }
        val start = cursor?.toInt() ?: 0
        val page = ordered.drop(start).take(PAGE)
        val more = start + PAGE < ordered.size
        return ActivitySyncPage(
            dataVersion = version,
            unchanged = false,
            serverTime = serverTime,
            totalCount = rows.size,
            items = page,
            nextCursor = if (more) (if (loopCursor) "0" else (start + PAGE).toString()) else null,
            hasMore = more,
            activeIds = if (sinceVersion != null && cursor == null) rows.keys.toList() else null,
            fullResyncRequired = false,
        )
    }

    companion object {
        // The engine asks for 100; pages of 2 exercise pagination with small fixtures.
        const val PAGE = 2
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ActivitySyncEngineTest {

    private lateinit var cache: AccountCacheStore
    private val server = FakeSyncServer()
    private val sleeps = mutableListOf<Long>()
    private lateinit var engine: ActivitySyncEngine

    @Before
    fun setUp() {
        cache = inMemoryCache().first
        cache.activate("account-a")
        engine = ActivitySyncEngine(
            source = server,
            cache = cache,
            retry = RetryPolicy(sleep = { sleeps += it }),
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    private fun cachedIds(): List<String> =
        cache.readActivityPage(cache.currentLease()!!, null, 500, 0)!!.value.items.map { it.id }.sorted()

    @Test
    fun firstSyncPaginatesAndRepeatedSyncsNeverDuplicate() = runTest {
        server.put(*(1..5).map { synced(it, updatedAt = "2026-11-01T00:00:0${it}Z") }.toTypedArray())

        val first = engine.sync()
        assertEquals(SyncOutcome.Success(changed = true, initial = true, lastSuccessAtMs = 1_000L), first)
        assertEquals((1..5).map { uuid(it) }, cachedIds())
        assertEquals("three pages of two", 3, server.calls.size)

        repeat(3) { engine.sync() }
        assertEquals((1..5).map { uuid(it) }, cachedIds())
        assertTrue("unchanged syncs send since_version", server.calls.drop(3).all { it.startsWith("since=") && !it.startsWith("since=null") })
    }

    @Test
    fun incrementalSyncAppliesEditsAndDeletionsWithServerWinning() = runTest {
        server.put(synced(1), synced(2), synced(3))
        engine.sync()

        server.serverTime = "2026-11-02T00:00:00Z"
        server.put(synced(2, "服务端新标题", updatedAt = "2026-11-02T00:00:00Z"), synced(4, updatedAt = "2026-11-02T00:00:00Z"))
        server.delete(uuid(3))

        val outcome = engine.sync() as SyncOutcome.Success
        assertTrue(outcome.changed)
        assertEquals(listOf(uuid(1), uuid(2), uuid(4)), cachedIds())
        val page = cache.readActivityPage(cache.currentLease()!!, null, 20, 0)!!.value
        assertEquals("服务端新标题", page.items.first { it.id == uuid(2) }.title)
        assertTrue(server.calls.last().contains("updated=true"))
    }

    @Test
    fun transientFailuresRetryWithBackoffThenSucceed() = runTest {
        server.put(synced(1))
        server.failures += CompanionApiException.NetworkError("断网")
        server.failures += CompanionApiException.ServerError(503, null, "维护")

        val outcome = engine.sync()
        assertTrue(outcome is SyncOutcome.Success)
        assertEquals(listOf(500L, 1_000L), sleeps)
    }

    @Test
    fun offlineKeepsPreviousCacheAndWatermark() = runTest {
        server.put(synced(1), synced(2))
        engine.sync()
        val before = cache.syncState(cache.currentLease()!!)

        server.put(synced(3))
        repeat(4) { server.failures += CompanionApiException.NetworkError("断网") }
        val outcome = engine.sync()

        assertEquals(SyncOutcome.Offline(lastSuccessAtMs = 1_000L), outcome)
        assertEquals(listOf(uuid(1), uuid(2)), cachedIds())
        assertEquals(before, cache.syncState(cache.currentLease()!!))
    }

    @Test
    fun clientErrorsAreNotRetried() = runTest {
        server.failures += CompanionApiException.Validation(message = "同步游标无效")
        val outcome = engine.sync()
        assertEquals(SyncOutcome.Failed("同步游标无效", null), outcome)
        assertTrue(sleeps.isEmpty())
    }

    @Test
    fun accountSwitchDuringSyncWritesNothing() = runTest {
        server.put(*(1..5).map { synced(it) }.toTypedArray())
        var fetches = 0
        server.onFetch = { if (++fetches == 2) cache.activate("account-b") }

        assertEquals(SyncOutcome.Superseded, engine.sync())
        val leaseB = cache.currentLease()!!
        assertEquals(0, cache.activityCount(leaseB))
        assertNull(cache.syncState(leaseB))
    }

    @Test
    fun repeatedCursorIsRejectedInsteadOfLoopingForever() = runTest {
        server.put(*(1..5).map { synced(it) }.toTypedArray())
        server.loopCursor = true
        assertTrue(engine.sync() is SyncOutcome.Failed)
        assertNull(cache.syncState(cache.currentLease()!!))
    }

    @Test
    fun countMismatchOnUnchangedTriggersFullResync() = runTest {
        server.put(synced(1), synced(2))
        engine.sync()
        cache.removeActivity(cache.currentLease()!!, uuid(2))

        engine.sync()
        assertEquals(listOf(uuid(1), uuid(2)), cachedIds())
        assertEquals("since=null updated=false cursor=null", server.calls.last())
    }

    @Test
    fun noActiveSessionMeansNoRequest() = runTest {
        cache.purge()
        assertEquals(SyncOutcome.Superseded, engine.sync())
        assertTrue(server.calls.isEmpty())
    }
}
