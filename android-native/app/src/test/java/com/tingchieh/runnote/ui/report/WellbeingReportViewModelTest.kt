package com.tingchieh.runnote.ui.report

import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.testing.ACCOUNT_A
import com.tingchieh.runnote.testing.ACCOUNT_B
import com.tingchieh.runnote.testing.FakeWellbeingRemote
import com.tingchieh.runnote.wellbeing.WellbeingCsvExport
import com.tingchieh.runnote.wellbeing.WellbeingCsvKind
import com.tingchieh.runnote.wellbeing.WellbeingPayload
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingReportRangeMode
import com.tingchieh.runnote.wellbeing.WellbeingSaver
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
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class WellbeingReportViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.parse("2026-12-03")
    private val clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), zone)
    private val remote = FakeWellbeingRemote()
    private var online = true

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        remote.today = today
        remote.timezone = zone.id
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(account: String = ACCOUNT_A): WellbeingReportViewModel =
        WellbeingReportViewModel(account, zone.id, remote, { online }, clock).also { advanceUntilIdle() }

    @Test
    fun loadsDefault7DaysAndPrecedingComparisonRange() = runTest(dispatcher) {
        remote.store(today, WellbeingPayload(mapOf(WellbeingRating.MOOD to 8), BigDecimal("7.5"), 1, "今日良好"))
        remote.store(today.minusDays(7), WellbeingPayload(mapOf(WellbeingRating.MOOD to 6), BigDecimal("6.5"), 2, null))

        val vm = viewModel()
        val state = vm.uiState.value

        assertEquals(WellbeingReportRangeMode.SEVEN, state.selectedMode)
        assertFalse(state.loading)
        assertEquals(today.minusDays(6), state.report?.start)
        assertEquals(today, state.report?.end)
        assertEquals(today.minusDays(13), state.previousReport?.start)
        assertEquals(today.minusDays(7), state.previousReport?.end)
        assertEquals(
            listOf(today.minusDays(6) to today, today.minusDays(13) to today.minusDays(7)),
            remote.reportReads,
        )
    }

    @Test
    fun previousRangeFailureStillShowsCurrentReportWithoutDeltas() = runTest(dispatcher) {
        remote.store(today, WellbeingPayload(mapOf(WellbeingRating.MOOD to 8), null, null, null))
        remote.onGetReport = { start, _ ->
            if (start == today.minusDays(13)) {
                throw CompanionApiException.ServerError(500, "INTERNAL", "上一段读取失败")
            }
            null
        }

        val vm = viewModel()
        val state = vm.uiState.value

        assertFalse(state.loading)
        assertNull(state.errorMessage)
        assertNotNull(state.report)
        assertEquals(today.minusDays(6), state.report?.start)
        assertNull(state.previousReport)
    }

    @Test
    fun previousRange401PropagatesSessionExpiry() = runTest(dispatcher) {
        remote.onGetReport = { start, _ ->
            if (start == today.minusDays(13)) {
                throw CompanionApiException.Unauthorized()
            }
            null
        }

        val vm = viewModel()
        val state = vm.uiState.value

        assertNull(state.report)
        assertEquals("登录已过期，请重新登录", state.errorMessage)
    }

    @Test
    fun validatesCustomRangeClientSideBeforeSendingAnyRequest() = runTest(dispatcher) {
        val vm = viewModel()
        val initialReads = remote.reportReads.size

        vm.selectMode(WellbeingReportRangeMode.CUSTOM)
        // start > end
        vm.updateCustomStart("2026-12-03")
        vm.updateCustomEnd("2026-11-30")
        vm.applyCustomRange()
        assertNotNull(vm.uiState.value.customRangeError)
        assertEquals(initialReads, remote.reportReads.size)

        // > 366 days
        vm.updateCustomStart("2025-11-01")
        vm.updateCustomEnd("2026-12-03")
        vm.applyCustomRange()
        assertTrue(vm.uiState.value.customRangeError!!.contains("366"))
        assertEquals(initialReads, remote.reportReads.size)

        // end > today
        vm.updateCustomStart("2026-12-01")
        vm.updateCustomEnd("2026-12-04")
        vm.applyCustomRange()
        assertTrue(vm.uiState.value.customEndError!!.contains("不能晚于今天"))
        assertEquals(initialReads, remote.reportReads.size)

        // valid custom range sends request and regenerates using selected range
        vm.updateCustomStart("2026-11-01")
        vm.updateCustomEnd("2026-12-01")
        vm.applyCustomRange()
        advanceUntilIdle()
        assertEquals(LocalDate.parse("2026-11-01"), vm.uiState.value.report?.start)
        assertEquals(LocalDate.parse("2026-12-01"), vm.uiState.value.report?.end)

        val beforeRegen = remote.reportReads.size
        vm.regenerate()
        advanceUntilIdle()
        assertTrue(remote.reportReads.size > beforeRegen)
        assertEquals(LocalDate.parse("2026-11-01"), remote.reportReads[beforeRegen].first)
    }

    @Test
    fun failedRangeSwitchKeepsPreviousReportVisibleWithExplicitRangeAndRetryRecovers() = runTest(dispatcher) {
        val vm = viewModel()
        assertEquals(today.minusDays(6), vm.uiState.value.report?.start)

        online = false
        remote.onGetReport = { start, _ ->
            if (start == today.minusDays(29)) {
                throw CompanionApiException.NetworkError("连接超时")
            }
            null
        }
        vm.selectMode(WellbeingReportRangeMode.THIRTY)
        advanceUntilIdle()

        val failed = vm.uiState.value
        assertEquals(WellbeingReportRangeMode.THIRTY, failed.selectedMode)
        assertFalse(failed.loading)
        assertTrue(failed.offline)
        assertEquals("连接超时", failed.errorMessage)
        assertEquals("${today.minusDays(29)} 至 $today", failed.failedRangeLabel)
        // Old 7-day report remains visible
        assertEquals(today.minusDays(6), failed.report?.start)
        assertEquals(today, failed.report?.end)

        online = true
        remote.onGetReport = null
        vm.retry()
        advanceUntilIdle()

        val recovered = vm.uiState.value
        assertNull(recovered.errorMessage)
        assertNull(recovered.failedRangeLabel)
        assertEquals(today.minusDays(29), recovered.report?.start)
        assertEquals(today, recovered.report?.end)
    }

    @Test
    fun staleSlowResponseNeverOverwritesNewerRangeSelection() = runTest(dispatcher) {
        val gate14 = CompletableDeferred<Unit>()
        val vm = viewModel()

        remote.onGetReport = { start, _ ->
            if (start == today.minusDays(13)) gate14.await()
            null
        }
        vm.selectMode(WellbeingReportRangeMode.FOURTEEN)
        dispatcher.scheduler.runCurrent()

        vm.selectMode(WellbeingReportRangeMode.THIRTY)
        advanceUntilIdle()
        assertEquals(today.minusDays(29), vm.uiState.value.report?.start)

        gate14.complete(Unit)
        advanceUntilIdle()

        assertEquals(WellbeingReportRangeMode.THIRTY, vm.uiState.value.selectedMode)
        assertEquals(today.minusDays(29), vm.uiState.value.report?.start)
        assertFalse(vm.uiState.value.loading)
    }

    @Test
    fun notFoundShowsUnavailableState() = runTest(dispatcher) {
        remote.failures += CompanionApiException.NotFound(message = "资源不存在")
        val vm = viewModel()

        assertNull(vm.uiState.value.report)
        assertEquals(WellbeingSaver.UNAVAILABLE_MESSAGE, vm.uiState.value.unavailableMessage)
    }

    @Test
    fun csvExportDisablesOtherExportsWhileRunningAndSupportsErrorRetry() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val vm = viewModel()

        remote.onDownloadCsv = { _, _, kind ->
            if (kind == WellbeingCsvKind.ENTRIES) gate.await()
            null
        }

        vm.exportCsv(WellbeingCsvKind.ENTRIES)
        dispatcher.scheduler.runCurrent()

        assertEquals(WellbeingCsvKind.ENTRIES, vm.uiState.value.exportingKind)
        // Second click while exporting is ignored
        vm.exportCsv(WellbeingCsvKind.DOSES)
        dispatcher.scheduler.runCurrent()
        assertEquals(1, remote.csvReads.size)

        gate.complete(Unit)
        advanceUntilIdle()
        val pending = vm.uiState.value.pendingShare
        assertNotNull(pending)
        assertEquals(WellbeingCsvKind.ENTRIES, pending!!.export.kind)

        vm.onShareSuccess(pending.id, pending.export.suggestedFilename)
        assertNull(vm.uiState.value.exportingKind)
        assertNull(vm.uiState.value.pendingShare)
        assertTrue(vm.uiState.value.exportStatusMessage!!.contains(pending.export.suggestedFilename))

        // Failure & retry
        remote.onDownloadCsv = null
        remote.failures += CompanionApiException.NetworkError("导出超时")
        vm.exportCsv(WellbeingCsvKind.SYMPTOMS)
        advanceUntilIdle()

        val failed = vm.uiState.value
        assertNull(failed.exportingKind)
        assertEquals("导出超时", failed.exportError)
        assertEquals(WellbeingCsvKind.SYMPTOMS, failed.failedExportKind)

        vm.retryFailedExport()
        advanceUntilIdle()
        val retriedShare = vm.uiState.value.pendingShare
        assertNotNull(retriedShare)
        assertEquals(WellbeingCsvKind.SYMPTOMS, retriedShare!!.export.kind)
    }

    @Test
    fun mismatchedAccountIsRefusedBeforeSendingRequest() = runTest(dispatcher) {
        remote.signedIn = ACCOUNT_B
        val vm = viewModel(account = ACCOUNT_A)

        assertNull(vm.uiState.value.report)
        assertTrue(vm.uiState.value.errorMessage!!.contains("账号已变更"))
        assertTrue(remote.reportReads.isEmpty())
    }
}
