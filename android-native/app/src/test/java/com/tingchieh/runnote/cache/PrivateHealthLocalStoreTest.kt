package com.tingchieh.runnote.cache

import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.auth.TokenStore
import com.tingchieh.runnote.healthsync.HealthSyncSettings
import com.tingchieh.runnote.testing.inMemoryCache
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingForm
import com.tingchieh.runnote.wellbeing.WellbeingRating
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PrivateHealthLocalStoreTest {

    private val day = LocalDate.parse("2026-12-03")
    private val cache = inMemoryCache().first
    private val store = PrivateHealthLocalStore(cache, Dispatchers.Unconfined)
    private val a = session("user-a")
    private val b = session("user-b")
    private val keyA = accountKeyOf(a)
    private val keyB = accountKeyOf(b)

    private fun draft(note: String, pending: Boolean = false, editedAt: Long = 1) = WellbeingDraft(
        form = WellbeingForm(note = note).withRating(WellbeingRating.MOOD, 4),
        base = WellbeingBase.Version("2026-12-03T10:00:00.000001Z"),
        pendingSave = pending,
        editedAtMs = editedAt,
    )

    private class Vault(var stored: StoredAuthSession?) : TokenStore {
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
    fun draftsRoundTripWithTheirWriteGuard() = runTest {
        cache.activate(keyA)
        store.write(keyA, day, draft("合成草稿", pending = true))

        val read = store.read(keyA, day)!!
        assertEquals("合成草稿", read.form.note)
        assertEquals(4, read.form.rating(WellbeingRating.MOOD))
        assertEquals(WellbeingBase.Version("2026-12-03T10:00:00.000001Z"), read.base)
        assertEquals(setOf(day), store.retryable(keyA).keys)

        store.write(keyA, day, read.copy(blockedReason = "冲突", conflict = true))
        assertTrue("blocked drafts are not retried", store.retryable(keyA).isEmpty())
        store.remove(keyA, day)
        assertNull(store.read(keyA, day))
    }

    @Test
    fun anotherAccountOrServerSeesNothingAndCannotWrite() = runTest {
        cache.activate(keyA)
        store.write(keyA, day, draft("A 的草稿"))
        store.writeSettings(keyA, HealthSyncSettings(true, 2, "2026-12-02", null))

        // Writes for an account that is not the active one are dropped.
        store.write(keyB, day, draft("B 的草稿"))
        assertNull(store.read(keyB, day))
        assertNull(store.readSettings(keyB))

        cache.activate(keyB)
        assertNull("switching account removes the previous account's rows", store.read(keyA, day))
        assertNull(store.read(keyB, day))
        assertNull(store.readSettings(keyA))

        val otherServer = accountKeyOf(session("user-b", server = "https://other.example.test"))
        store.write(keyB, day, draft("B 的草稿"))
        assertNull(store.read(otherServer, day))
    }

    @Test
    fun logoutAndServerSwitchClearDraftsAndSettings() = runTest {
        val guarded = CacheGuardingTokenStore(Vault(a), cache)
        guarded.readSession()
        store.write(keyA, day, draft("合成草稿", pending = true))
        store.writeSettings(keyA, HealthSyncSettings(true, 1, null, null))

        guarded.clearSession()
        guarded.saveSession(a)
        assertNull("logout clears drafts", store.read(keyA, day))
        assertNull(store.readSettings(keyA))

        store.write(keyA, day, draft("合成草稿"))
        guarded.clearAll()
        guarded.saveSession(a)
        assertNull("a server switch clears drafts", store.read(keyA, day))
    }

    @Test
    fun draftCountIsBoundedButPendingSavesSurvive() = runTest {
        cache.activate(keyA)
        store.write(keyA, day, draft("待上传", pending = true, editedAt = 0))
        (1..PrivateHealthLocalStore.MAX_DRAFTS + 5).forEach { n ->
            store.write(keyA, day.minusDays(n.toLong()), draft("草稿 $n", editedAt = n.toLong()))
        }
        assertEquals("待上传", store.read(keyA, day)!!.form.note)
        assertNull("the oldest plain draft is dropped first", store.read(keyA, day.minusDays(1)))
        assertEquals("草稿 ${PrivateHealthLocalStore.MAX_DRAFTS + 5}", store.read(keyA, day.minusDays(PrivateHealthLocalStore.MAX_DRAFTS + 5L))!!.form.note)
    }
}
