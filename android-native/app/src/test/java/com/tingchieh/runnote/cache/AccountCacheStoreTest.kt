package com.tingchieh.runnote.cache

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.auth.TokenStore
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.testing.activity
import com.tingchieh.runnote.testing.inMemoryCache
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.testing.synced
import com.tingchieh.runnote.testing.uuid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccountCacheStoreTest {

    private val summary = SummaryData(3, 15_000.0, 3, 5_400.0, 3, 0, 3, 15_000.0, 360.0, 0)

    private class MemoryTokenStore : TokenStore {
        var stored: StoredAuthSession? = null
        override fun readSession() = stored
        override fun saveSession(session: StoredAuthSession) {
            stored = session
        }
        override fun clearSession() {
            stored = null
        }
        override fun readLastServerUrl(): String? = null
        override fun saveLastServerUrl(serverUrl: String) = Unit
    }

    @Test
    fun accountKeyIsStableAndSeparatesServersAndUsers() {
        val a = accountKeyOf(session("u1"))
        assertEquals(a, accountKeyOf(session("u1", access = "rotated", refresh = "rotated")))
        assertNotEquals(a, accountKeyOf(session("u2")))
        assertNotEquals(a, accountKeyOf(session("u1", server = "https://other.example.test")))
        assertFalse("key must not reveal the user id", a.contains("u1"))
    }

    @Test
    fun switchingAccountsDeletesThePreviousAccountsRowsAndKillsItsLease() {
        val (cache, _) = inMemoryCache()
        cache.activate("account-a")
        val leaseA = cache.currentLease()!!
        assertTrue(cache.replaceActivities(leaseA, listOf(synced(1), synced(2)), 7, "2026-11-01T00:00:00Z"))
        cache.writeSnapshot(leaseA, "summary", SummaryData.serializer(), summary)

        cache.activate("account-b")
        val leaseB = cache.currentLease()!!

        assertFalse(cache.isCurrent(leaseA))
        assertNull("old lease can no longer read", cache.readActivityPage(leaseA, null, 20, 0))
        assertNull(cache.readSnapshot(leaseB, "summary", SummaryData.serializer()))
        assertNull("B has never synced", cache.readActivityPage(leaseB, null, 20, 0))
        assertEquals(0, cache.activityCount(leaseB))

        // A stale writer from A cannot plant rows into B's cache.
        assertFalse(cache.replaceActivities(leaseA, listOf(synced(3)), 8, "2026-11-02T00:00:00Z"))
        assertEquals(0, cache.activityCount(leaseB))

        // Switching back to A does not resurrect anything.
        cache.activate("account-a")
        assertEquals(0, cache.activityCount(cache.currentLease()!!))
    }

    @Test
    fun purgeRemovesEverythingAndInvalidatesLeases() {
        val (cache, db) = inMemoryCache()
        cache.activate("account-a")
        val lease = cache.currentLease()!!
        cache.replaceActivities(lease, listOf(synced(1)), 1, "2026-11-01T00:00:00Z")
        cache.writeSnapshot(lease, "summary", SummaryData.serializer(), summary)

        cache.purge()

        assertNull(cache.currentLease())
        assertFalse(cache.isCurrent(lease))
        val raw = db.openHelper.readableDatabase
        listOf("cached_activities", "cached_snapshots", "sync_state").forEach { table ->
            raw.query("SELECT COUNT(*) FROM $table").use {
                it.moveToFirst()
                assertEquals("$table must be empty after purge", 0, it.getInt(0))
            }
        }
    }

    @Test
    fun deltaUpsertsByIdDeletesMissingAndRefusesGaps() {
        val (cache, _) = inMemoryCache()
        cache.activate("a")
        val lease = cache.currentLease()!!
        cache.replaceActivities(lease, listOf(synced(1), synced(2), synced(3)), 1, "2026-11-01T00:00:00Z")

        // 2 edited (delivered twice by overlapping pages), 3 deleted on the server.
        val result = cache.applyDelta(
            lease,
            changed = listOf(synced(2, "改过的标题"), synced(2, "改过的标题")),
            activeIds = listOf(uuid(1), uuid(2)),
            dataVersion = 2,
            serverTime = "2026-11-02T00:00:00Z",
        )
        assertEquals(DeltaResult.APPLIED, result)
        val page = cache.readActivityPage(lease, null, 20, 0)!!.value
        assertEquals(2, page.total)
        assertEquals(setOf(uuid(1), uuid(2)), page.items.map { it.id }.toSet())
        assertEquals("改过的标题", page.items.first { it.id == uuid(2) }.title)
        assertEquals(2L, cache.syncState(lease)!!.dataVersion)

        // The server lists an activity we never received: nothing is written.
        val gap = cache.applyDelta(lease, emptyList(), listOf(uuid(1), uuid(2), uuid(9)), 3, "2026-11-03T00:00:00Z")
        assertEquals(DeltaResult.NEEDS_FULL_SYNC, gap)
        assertEquals(2L, cache.syncState(lease)!!.dataVersion)
    }

    @Test
    fun offlinePagesFollowServerOrderAndFilterByCategory() {
        val (cache, _) = inMemoryCache()
        cache.activate("a")
        val lease = cache.currentLease()!!
        val rows = (1..5).map { n ->
            synced(n).copy(item = activity(n, date = "2026-10-0$n", category = if (n % 2 == 0) "间歇" else "有氧"))
        }
        cache.replaceActivities(lease, rows, 1, "2026-11-01T00:00:00Z")

        val first = cache.readActivityPage(lease, null, 2, 0)!!.value
        assertEquals(listOf(uuid(5), uuid(4)), first.items.map { it.id })
        assertEquals(5, first.total)
        assertTrue(first.hasMore)
        val filtered = cache.readActivityPage(lease, "间歇", 20, 0)!!.value
        assertEquals(listOf(uuid(4), uuid(2)), filtered.items.map { it.id })
        assertEquals(listOf("有氧", "间歇"), cache.readCategories(lease)!!.value)
        assertEquals(uuid(3), cache.readActivity(lease, uuid(3))!!.value.id)
    }

    @Test
    fun guardingTokenStoreClearsCacheOnEverySessionEndAndOnAccountSwitch() {
        val (cache, _) = inMemoryCache()
        val vault = MemoryTokenStore()
        var exportClears = 0
        val store = CacheGuardingTokenStore(vault, cache) { exportClears++ }

        store.saveSession(session("a"))
        val leaseA = cache.currentLease()!!
        cache.replaceActivities(leaseA, listOf(synced(1)), 1, "2026-11-01T00:00:00Z")

        // Token rotation for the same account keeps the cache and exports.
        store.saveSession(session("a", access = "new", refresh = "new"))
        assertTrue(cache.isCurrent(leaseA))
        assertEquals(0, exportClears)

        // Another account signs in: A's rows and exports are gone before B's session is stored.
        store.saveSession(session("b"))
        assertFalse(cache.isCurrent(leaseA))
        assertEquals(0, cache.activityCount(cache.currentLease()!!))
        assertEquals(1, exportClears)

        // Logout / rejected refresh / cancelled restore all clear the vault and exports.
        cache.replaceActivities(cache.currentLease()!!, listOf(synced(2)), 1, "2026-11-01T00:00:00Z")
        store.clearSession()
        assertNull(cache.currentLease())
        assertEquals(2, exportClears)

        // A vault that became unreadable (Keystore key invalidated) also purges on next read.
        store.saveSession(session("c"))
        vault.stored = null
        assertNull(store.readSession())
        assertNull(cache.currentLease())
        assertEquals(3, exportClears)
    }

    @Test
    fun databaseFileNeverContainsTokensOrEmail() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "token-audit-${System.nanoTime()}.db")
        val db = AccountCacheStore.openDatabase(context, file.absolutePath)
        val cache = AccountCacheStore(db)
        val vault = MemoryTokenStore()
        val store = CacheGuardingTokenStore(vault, cache)
        val signedIn = session("auditor")
        store.saveSession(signedIn)
        val lease = cache.currentLease()!!
        // Production reaches Room only from an IO thread; Room refuses the main thread.
        Executors.newSingleThreadExecutor().submit {
            cache.replaceActivities(lease, (1..20).map { synced(it) }, 4, "2026-11-01T00:00:00Z")
            cache.writeSnapshot(lease, "summary", SummaryData.serializer(), summary)
        }.get()
        db.close()

        val bytes = file.readBytes().toString(Charsets.ISO_8859_1)
        assertTrue("sanity: cached data is present", bytes.contains("合成跑步".toByteArray().toString(Charsets.ISO_8859_1)))
        for (secret in listOf(signedIn.accessToken, signedIn.refreshToken, signedIn.user.email)) {
            assertFalse("cache file must not contain $secret", bytes.contains(secret))
        }
        file.delete()
    }
}
