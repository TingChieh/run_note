package com.tingchieh.runnote.ui.trends

import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.testing.ACCOUNT_A
import com.tingchieh.runnote.testing.ACCOUNT_B
import com.tingchieh.runnote.testing.FakeWellbeingRemote
import com.tingchieh.runnote.testing.recordId
import com.tingchieh.runnote.wellbeing.Symptom
import com.tingchieh.runnote.wellbeing.WellbeingPayload
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingSaver
import com.tingchieh.runnote.wellbeing.WellbeingTrendRange
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class WellbeingTrendsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val today = LocalDate.parse("2026-12-03")
    private val remote = FakeWellbeingRemote()
    private var online = true

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        remote.today = today
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(account: String = ACCOUNT_A): WellbeingTrendsViewModel =
        WellbeingTrendsViewModel(account, remote) { online }.also { advanceUntilIdle() }

    private fun symptom(id: Int, day: LocalDate, name: String) = Symptom(
        id = recordId(id),
        entryDate = day,
        doseId = recordId(100 + id),
        symptom = name,
        severity = null,
        onsetAt = null,
        durationMinutes = null,
        affectsDailyLife = null,
    )

    @Test
    fun loadsDefault7DaysAndSelectsTodaySideEffects() = runTest(dispatcher) {
        remote.store(today, WellbeingPayload(mapOf(WellbeingRating.MOOD to 8), BigDecimal("7.5"), 1, null))
        remote.symptomsByDay[today] = listOf(
            symptom(1, today, "头晕"),
            symptom(2, today, "恶心"),
            symptom(3, today, "头晕"),
        )

        val vm = viewModel()
        val state = vm.uiState.value

        assertEquals(WellbeingTrendRange.SEVEN, state.selectedRange)
        assertFalse(state.loading)
        assertEquals(7, state.trends?.days)
        assertEquals(1, state.trends?.recordedDays)
        assertEquals(today, state.sideEffectDay)
        assertFalse(state.sideEffectLoading)
        assertEquals(listOf("头晕", "恶心"), state.sideEffectNames)
        assertEquals(listOf(7), remote.trendsReads)
        assertEquals(listOf(today), remote.dayReads)
    }

    @Test
    fun switchingRangeKeepsOldDataVisibleWhileLoading() = runTest(dispatcher) {
        val gate14 = CompletableDeferred<Unit>()
        remote.store(today, WellbeingPayload(mapOf(WellbeingRating.MOOD to 6), null, null, null))
        val vm = viewModel()
        assertEquals(7, vm.uiState.value.trends?.days)

        remote.onGetTrends = { days ->
            if (days == 14) gate14.await()
            null
        }
        vm.selectRange(WellbeingTrendRange.FOURTEEN)
        dispatcher.scheduler.runCurrent()

        val midState = vm.uiState.value
        assertEquals(WellbeingTrendRange.FOURTEEN, midState.selectedRange)
        assertTrue(midState.loading)
        assertEquals(7, midState.trends?.days)

        gate14.complete(Unit)
        advanceUntilIdle()

        val done = vm.uiState.value
        assertFalse(done.loading)
        assertEquals(14, done.trends?.days)
    }

    @Test
    fun staleRangeResponseNeverOverwritesANewerRangeSelection() = runTest(dispatcher) {
        val gate7 = CompletableDeferred<Unit>()
        val vm = viewModel()

        remote.onGetTrends = { days ->
            if (days == 7) gate7.await()
            null
        }
        // Trigger a reload of 7 that hangs, then switch to 30 which resolves immediately.
        vm.retry()
        dispatcher.scheduler.runCurrent()
        vm.selectRange(WellbeingTrendRange.THIRTY)
        advanceUntilIdle()

        assertEquals(WellbeingTrendRange.THIRTY, vm.uiState.value.selectedRange)
        assertEquals(30, vm.uiState.value.trends?.days)
        assertFalse(vm.uiState.value.loading)

        // Now complete the older 7-day request; it must be ignored.
        gate7.complete(Unit)
        advanceUntilIdle()

        assertEquals(WellbeingTrendRange.THIRTY, vm.uiState.value.selectedRange)
        assertEquals(30, vm.uiState.value.trends?.days)
        assertFalse(vm.uiState.value.loading)
    }

    @Test
    fun initialFailureCanRetryAnd404ShowsUnavailable() = runTest(dispatcher) {
        online = false
        remote.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        val vm = viewModel()

        val failed = vm.uiState.value
        assertNull(failed.trends)
        assertTrue(failed.offline)
        assertNotNull(failed.errorMessage)

        online = true
        vm.retry()
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.trends)
        assertNull(vm.uiState.value.errorMessage)

        remote.failures += CompanionApiException.NotFound(message = "资源不存在")
        vm.selectRange(WellbeingTrendRange.FOURTEEN)
        advanceUntilIdle()
        assertEquals(WellbeingSaver.UNAVAILABLE_MESSAGE, vm.uiState.value.unavailableMessage)
        assertNull(vm.uiState.value.trends)
    }

    @Test
    fun rangeSwitchErrorKeepsPreviousTrendsAnd401Message() = runTest(dispatcher) {
        val vm = viewModel()
        assertEquals(7, vm.uiState.value.trends?.days)

        remote.failures += CompanionApiException.Unauthorized(message = "登录已过期，请重新登录")
        vm.selectRange(WellbeingTrendRange.THIRTY)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(7, state.trends?.days)
        assertEquals("登录已过期，请重新登录", state.errorMessage)
        assertFalse(state.loading)
    }

    @Test
    fun sideEffectDayLoadsEmptyMessageErrorsAndRetries() = runTest(dispatcher) {
        val yesterday = today.minusDays(1)
        val twoDaysAgo = today.minusDays(2)
        remote.symptomsByDay[twoDaysAgo] = listOf(symptom(1, twoDaysAgo, "心悸"), symptom(2, twoDaysAgo, "心悸"))

        val vm = viewModel()
        assertEquals(emptyList<String>(), vm.uiState.value.sideEffectNames)

        remote.dayFailures += CompanionApiException.Unauthorized(message = "登录已过期，请重新登录")
        vm.selectSideEffectDay(yesterday)
        advanceUntilIdle()
        assertEquals("登录已过期，请重新登录", vm.uiState.value.sideEffectError)
        assertNull(vm.uiState.value.sideEffectNames)

        vm.retrySideEffectDay()
        advanceUntilIdle()
        assertNull(vm.uiState.value.sideEffectError)
        assertEquals(emptyList<String>(), vm.uiState.value.sideEffectNames)

        vm.selectSideEffectDay(twoDaysAgo)
        advanceUntilIdle()
        assertEquals(listOf("心悸"), vm.uiState.value.sideEffectNames)
    }

    @Test
    fun mismatchedAccountIsRefused() = runTest(dispatcher) {
        remote.signedIn = ACCOUNT_B
        val vm = viewModel(account = ACCOUNT_A)

        assertNull(vm.uiState.value.trends)
        assertTrue(vm.uiState.value.errorMessage!!.contains("账号已变更"))
        assertTrue(remote.trendsReads.isEmpty())
    }
}
