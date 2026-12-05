package com.tingchieh.runnote.wellbeing

import com.tingchieh.runnote.cache.WellbeingDraft
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.testing.ACCOUNT_A
import com.tingchieh.runnote.testing.ACCOUNT_B
import com.tingchieh.runnote.testing.FakeWellbeingRemote
import com.tingchieh.runnote.testing.MemoryPrivateHealthStore
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class WellbeingSaverTest {

    private val day = LocalDate.parse("2026-12-03")
    private val remote = FakeWellbeingRemote()
    private val store = MemoryPrivateHealthStore()
    private val saver = WellbeingSaver(remote, store, clock = { 42L })
    private val form = WellbeingForm(note = "合成备注").withRating(WellbeingRating.MOOD, 6)
    private val payload = (WellbeingValidation.validate(form) as WellbeingValidationResult.Valid).payload

    @Test
    fun successfulSaveLeavesNoDraft() = runTest {
        val outcome = saver.save(ACCOUNT_A, day, form, payload, WellbeingBase.EmptyDay)

        assertTrue(outcome is WellbeingSaveOutcome.Saved)
        assertEquals(6, remote.entries.getValue(day).ratings[WellbeingRating.MOOD])
        assertNull(store.read(ACCOUNT_A, day))
        assertEquals(WellbeingBase.EmptyDay, remote.saves.single().second)
    }

    @Test
    fun offlineSaveIsQueuedAndSentOnTheNextForegroundFlush() = runTest {
        remote.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")

        val outcome = saver.save(ACCOUNT_A, day, form, payload, WellbeingBase.EmptyDay)

        assertTrue(outcome is WellbeingSaveOutcome.Queued)
        assertTrue((outcome as WellbeingSaveOutcome.Queued).message.contains("自动重试"))
        val draft = store.read(ACCOUNT_A, day)!!
        assertTrue(draft.pendingSave)
        assertEquals(form, draft.form)
        assertTrue(remote.entries.isEmpty())

        val events = mutableListOf<WellbeingRetryEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { saver.retryEvents.collect { events += it } }
        assertEquals(1, saver.flushPending(ACCOUNT_A))
        testScheduler.advanceUntilIdle()
        assertNull(store.read(ACCOUNT_A, day))
        assertEquals("合成备注", remote.entries.getValue(day).note)
        assertEquals(day, events.single().date)
        assertEquals(form, events.single().form)
        assertTrue(events.single().outcome is WellbeingSaveOutcome.Saved)
    }

    @Test
    fun aRetryWhoseFirstAttemptLandedCountsAsSaved() = runTest {
        // The first attempt reaches the server but the response is lost: the retry then meets the
        // write guard (the day is no longer empty) yet the server already holds exactly this draft.
        remote.loseNextResponse = CompanionApiException.NetworkError("读取服务器响应失败，请重试")
        assertTrue(saver.save(ACCOUNT_A, day, form, payload, WellbeingBase.EmptyDay) is WellbeingSaveOutcome.Queued)

        assertEquals(1, saver.flushPending(ACCOUNT_A))

        assertNull(store.read(ACCOUNT_A, day))
        assertEquals(1, remote.entries.size)
    }

    @Test
    fun aRealConflictIsNeverOverwrittenNorRetried() = runTest {
        val other = WellbeingPayload(mapOf(WellbeingRating.MOOD to 2), null, null, "另一台设备")
        remote.store(day, other)

        val outcome = saver.save(ACCOUNT_A, day, form, payload, WellbeingBase.EmptyDay)

        assertTrue(outcome is WellbeingSaveOutcome.Conflict)
        assertEquals("另一台设备", (outcome as WellbeingSaveOutcome.Conflict).server!!.note)
        assertEquals("另一台设备", remote.entries.getValue(day).note)
        val draft = store.read(ACCOUNT_A, day)!!
        assertTrue(draft.conflict)
        assertEquals(0, saver.flushPending(ACCOUNT_A))
        assertEquals(1, remote.saves.size)
    }

    @Test
    fun explicitOverwriteDropsTheWriteGuard() = runTest {
        remote.store(day, WellbeingPayload(mapOf(WellbeingRating.MOOD to 2), null, null, null))

        val outcome = saver.save(ACCOUNT_A, day, form, payload, WellbeingBase.EmptyDay, overwrite = true)

        assertTrue(outcome is WellbeingSaveOutcome.Saved)
        assertNull(remote.saves.last().second)
        assertEquals("合成备注", remote.entries.getValue(day).note)
    }

    @Test
    fun rejectedContentIsKeptButNotRetried() = runTest {
        remote.failures += CompanionApiException.Validation("FUTURE_DATE", "不能记录未来的日期")

        val outcome = saver.save(ACCOUNT_A, day, form, payload, WellbeingBase.EmptyDay)

        assertEquals(WellbeingSaveOutcome.Rejected("不能记录未来的日期"), outcome)
        assertEquals("不能记录未来的日期", store.read(ACCOUNT_A, day)!!.blockedReason)
        assertEquals(0, saver.flushPending(ACCOUNT_A))
    }

    @Test
    fun automaticRetriesStopAfterTheCap() = runTest {
        repeat(WellbeingSaver.MAX_AUTOMATIC_ATTEMPTS + 2) {
            remote.failures += CompanionApiException.ServerError(503, null, "服务器暂时无法处理请求（HTTP 503）")
        }
        saver.save(ACCOUNT_A, day, form, payload, WellbeingBase.EmptyDay)

        repeat(WellbeingSaver.MAX_AUTOMATIC_ATTEMPTS + 1) { saver.flushPending(ACCOUNT_A) }

        val draft = store.read(ACCOUNT_A, day)!!
        assertEquals(WellbeingSaver.GAVE_UP_MESSAGE, draft.blockedReason)
        assertEquals(WellbeingSaver.MAX_AUTOMATIC_ATTEMPTS, draft.attempts)
        // One manual attempt plus the capped automatic ones consumed a failure each; nothing after giving up.
        assertEquals(1, remote.failures.size)
    }

    @Test
    fun anotherAccountsDraftIsNeverSent() = runTest {
        remote.failures += CompanionApiException.NetworkError("offline")
        saver.save(ACCOUNT_A, day, form, payload, WellbeingBase.EmptyDay)
        remote.signedIn = ACCOUNT_B

        assertEquals(0, saver.flushPending(ACCOUNT_B))
        assertEquals(0, saver.flushPending(ACCOUNT_A))

        assertTrue(remote.entries.isEmpty())
        assertNotNull("A's draft stays for A", store.read(ACCOUNT_A, day))
        assertNull(store.read(ACCOUNT_B, day))
    }

    @Test
    fun deleteIsIdempotent() = runTest {
        remote.store(day, payload)
        assertEquals(WellbeingDeleteOutcome.Deleted, saver.delete(ACCOUNT_A, day))
        assertEquals(WellbeingDeleteOutcome.Deleted, saver.delete(ACCOUNT_A, day))

        remote.store(day, payload)
        remote.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        assertEquals(WellbeingDeleteOutcome.Failed("无法连接服务器，请检查网络后重试"), saver.delete(ACCOUNT_A, day))
        assertNotNull(remote.entries[day])
    }

    @Test
    fun expiredSessionIsReportedWithoutBlockingTheDraft() = runTest {
        remote.failures += CompanionApiException.Unauthorized(message = "登录已过期，请重新登录")
        val outcome = saver.save(ACCOUNT_A, day, form, payload, WellbeingBase.EmptyDay)
        assertEquals(WellbeingSaveOutcome.Failed("登录已过期，请重新登录"), outcome)
        assertTrue(store.read(ACCOUNT_A, day)!!.pendingSave)
    }

    // Regressions from review of PR #220: a retry in flight never clobbers newer local state.

    @Test
    fun editsMadeWhileARetryIsInFlightAreKeptAndNotSent() = runTest {
        remote.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        saver.save(ACCOUNT_A, day, form, payload, WellbeingBase.EmptyDay)
        val newer = form.copy(note = "重试途中又改了")
        remote.duringNextSave = { store.write(ACCOUNT_A, day, WellbeingDraft(form = newer, base = WellbeingBase.EmptyDay, editedAtMs = 50)) }

        assertEquals(1, saver.flushPending(ACCOUNT_A))

        val kept = store.read(ACCOUNT_A, day)!!
        assertEquals(newer, kept.form)
        assertFalse("an unconfirmed edit is never queued", kept.pendingSave)
        assertEquals("it now builds on the version just saved", WellbeingBase.Version(remote.entries.getValue(day).updatedAt), kept.base)
        assertEquals(0, saver.flushPending(ACCOUNT_A))
        assertEquals("合成备注", remote.entries.getValue(day).note)
    }

    @Test
    fun aFailedRetryDoesNotOverwriteAnEditMadeMeanwhile() = runTest {
        remote.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        saver.save(ACCOUNT_A, day, form, payload, WellbeingBase.EmptyDay)
        val newer = WellbeingDraft(form = form.copy(note = "新的内容"), base = WellbeingBase.EmptyDay, editedAtMs = 50)
        remote.duringNextSave = { store.write(ACCOUNT_A, day, newer) }
        remote.loseNextResponse = CompanionApiException.NetworkError("读取服务器响应失败，请重试")

        assertEquals(0, saver.flushPending(ACCOUNT_A))

        assertEquals(newer, store.read(ACCOUNT_A, day))
    }

    @Test
    fun aDraftDiscardedDuringARetryIsNotRevived() = runTest {
        remote.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        saver.save(ACCOUNT_A, day, form, payload, WellbeingBase.EmptyDay)
        remote.duringNextSave = { store.remove(ACCOUNT_A, day) }
        remote.loseNextResponse = CompanionApiException.NetworkError("读取服务器响应失败，请重试")

        saver.flushPending(ACCOUNT_A)

        assertNull(store.read(ACCOUNT_A, day))
    }

    @Test
    fun aDayOutOfRetriesDoesNotHoldBackLaterDays() = runTest {
        val earlier = day.minusDays(1)
        store.write(
            ACCOUNT_A,
            earlier,
            WellbeingDraft(form = form, base = WellbeingBase.EmptyDay, pendingSave = true, attempts = WellbeingSaver.MAX_AUTOMATIC_ATTEMPTS - 1),
        )
        store.write(ACCOUNT_A, day, WellbeingDraft(form = form, base = WellbeingBase.EmptyDay, pendingSave = true))
        remote.failures += CompanionApiException.ServerError(503, null, "服务器暂时无法处理请求（HTTP 503）")

        assertEquals(1, saver.flushPending(ACCOUNT_A))

        assertEquals(WellbeingSaver.GAVE_UP_MESSAGE, store.read(ACCOUNT_A, earlier)!!.blockedReason)
        assertNull(store.read(ACCOUNT_A, day))
        assertEquals("合成备注", remote.entries.getValue(day).note)
    }
}
