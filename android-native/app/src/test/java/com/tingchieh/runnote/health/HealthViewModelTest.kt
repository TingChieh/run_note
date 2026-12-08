package com.tingchieh.runnote.health

import com.tingchieh.runnote.ui.health.HealthRowState
import com.tingchieh.runnote.ui.health.HealthUiState
import com.tingchieh.runnote.ui.health.HealthViewModel
import com.tingchieh.runnote.ui.health.PermissionPrompt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class FakeHealthSource : HealthDataSource {
    var availability = HealthAvailability.AVAILABLE
    var granted: Set<String> = emptySet()
    val readings = mutableMapOf<HealthMetric, HealthReading>()
    val failing = mutableSetOf<HealthMetric>()
    var revokeOnRead: HealthMetric? = null
    val windows = mutableListOf<HealthDayWindow>()

    fun grant(vararg metrics: HealthMetric) {
        granted = metrics.mapTo(HashSet()) { it.permission }
    }

    override fun availability() = availability
    override suspend fun grantedPermissions() = granted
    override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? {
        windows += window
        if (metric == revokeOnRead) {
            granted = emptySet()
            throw SecurityException("revoked")
        }
        if (metric in failing) throw IllegalStateException("provider exploded with details")
        return readings[metric]
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HealthViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val clock = Clock.fixed(Instant.parse("2026-12-03T02:00:00Z"), ZoneId.of("Asia/Shanghai"))
    private val source = FakeHealthSource()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = HealthViewModel(source, clock)

    @Test
    fun unsupportedAndProviderMissingAreDistinct() = runTest {
        source.availability = HealthAvailability.UNSUPPORTED
        val model = vm()
        model.onVisible()
        advanceUntilIdle()
        assertEquals(HealthUiState.Unsupported, model.uiState.value)

        source.availability = HealthAvailability.PROVIDER_UPDATE_REQUIRED
        model.refresh()
        advanceUntilIdle()
        assertEquals(HealthUiState.ProviderRequired, model.uiState.value)
    }

    @Test
    fun firstUseThenDenialThenGrant() = runTest {
        val model = vm()
        model.onVisible()
        advanceUntilIdle()
        assertEquals(HealthUiState.NeedsPermission(PermissionPrompt.FIRST_USE), model.uiState.value)

        model.onPermissionResult(emptySet())
        advanceUntilIdle()
        assertEquals(HealthUiState.NeedsPermission(PermissionPrompt.DENIED), model.uiState.value)

        source.grant(HealthMetric.STEPS)
        source.readings[HealthMetric.STEPS] = HealthReading.Steps(8_000)
        model.onPermissionResult(source.granted)
        advanceUntilIdle()
        val ready = model.uiState.value as HealthUiState.Ready
        assertEquals(HealthRowState.Value(HealthReading.Steps(8_000)), ready.rows[HealthMetric.STEPS])
        assertEquals(HealthRowState.NotAuthorized, ready.rows[HealthMetric.SLEEP])
        assertEquals(LocalDate.parse("2026-12-03"), ready.date)
        assertFalse(ready.canGoNext)
    }

    @Test
    fun partialGrantWithNoDataShowsEmptyState() = runTest {
        source.grant(HealthMetric.STEPS, HealthMetric.SLEEP)
        val model = vm()
        model.onVisible()
        advanceUntilIdle()
        val ready = model.uiState.value as HealthUiState.Ready
        assertTrue(ready.hasNoData)
        assertEquals(HealthRowState.NoData, ready.rows[HealthMetric.STEPS])
    }

    @Test
    fun revocationBetweenVisitsClearsValuesAndSaysSo() = runTest {
        source.grant(HealthMetric.STEPS)
        source.readings[HealthMetric.STEPS] = HealthReading.Steps(100)
        val model = vm()
        model.onVisible()
        advanceUntilIdle()

        model.onHidden()
        assertEquals("leaving drops every value", HealthUiState.Checking, model.uiState.value)
        source.granted = emptySet()
        model.onVisible()
        advanceUntilIdle()
        assertEquals(HealthUiState.NeedsPermission(PermissionPrompt.REVOKED), model.uiState.value)
    }

    @Test
    fun revocationDuringAReadIsDetected() = runTest {
        source.grant(HealthMetric.STEPS, HealthMetric.DISTANCE)
        source.revokeOnRead = HealthMetric.DISTANCE
        val model = vm()
        model.onVisible()
        advanceUntilIdle()
        assertEquals(HealthUiState.NeedsPermission(PermissionPrompt.REVOKED), model.uiState.value)
    }

    @Test
    fun aFailingMetricDoesNotHideTheOthersOrLeakItsMessage() = runTest {
        source.grant(HealthMetric.STEPS, HealthMetric.WEIGHT)
        source.readings[HealthMetric.STEPS] = HealthReading.Steps(5)
        source.failing += HealthMetric.WEIGHT
        val model = vm()
        model.onVisible()
        advanceUntilIdle()
        val ready = model.uiState.value as HealthUiState.Ready
        assertEquals(HealthRowState.Failed, ready.rows[HealthMetric.WEIGHT])
        assertEquals(HealthRowState.Value(HealthReading.Steps(5)), ready.rows[HealthMetric.STEPS])
    }

    @Test
    fun aNewDateShowsLoadingAtOnceAndNeverThePreviousDaysValues() = runTest {
        source.grant(HealthMetric.STEPS)
        source.readings[HealthMetric.STEPS] = HealthReading.Steps(8_000)
        val model = vm()
        model.onVisible()
        advanceUntilIdle()

        source.readings[HealthMetric.STEPS] = HealthReading.Steps(12)
        model.previousDay()
        // Before the read has had any chance to run.
        val loading = model.uiState.value as HealthUiState.Ready
        assertEquals(LocalDate.parse("2026-12-02"), loading.date)
        assertEquals(HealthRowState.Loading, loading.rows[HealthMetric.STEPS])
        assertEquals(HealthRowState.NotAuthorized, loading.rows[HealthMetric.SLEEP])
        assertTrue(loading.canGoNext)
        advanceUntilIdle()
        assertEquals(
            HealthRowState.Value(HealthReading.Steps(12)),
            (model.uiState.value as HealthUiState.Ready).rows[HealthMetric.STEPS],
        )

        model.showToday()
        val today = model.uiState.value as HealthUiState.Ready
        assertEquals(LocalDate.parse("2026-12-03"), today.date)
        assertEquals(today.date, today.today)
        assertEquals(HealthRowState.Loading, today.rows[HealthMetric.STEPS])
    }

    @Test
    fun nothingIsKeptBetweenVisits() = runTest {
        source.grant(HealthMetric.STEPS)
        source.readings[HealthMetric.STEPS] = HealthReading.Steps(8_000)
        val model = vm()
        model.onVisible()
        advanceUntilIdle()
        model.onHidden()
        assertEquals(HealthUiState.Checking, model.uiState.value)

        source.readings.clear()
        model.onVisible()
        advanceUntilIdle()
        assertEquals(HealthRowState.NoData, (model.uiState.value as HealthUiState.Ready).rows[HealthMetric.STEPS])
    }

    @Test
    fun partialRevocationIsReportedUntilAccessReturns() = runTest {
        source.grant(HealthMetric.STEPS, HealthMetric.SLEEP)
        val model = vm()
        model.onVisible()
        advanceUntilIdle()

        source.grant(HealthMetric.STEPS)
        model.onVisible()
        advanceUntilIdle()
        assertTrue((model.uiState.value as HealthUiState.Ready).permissionsRevoked)

        // Granted again in the settings app, without going through the permission sheet.
        source.grant(HealthMetric.STEPS, HealthMetric.SLEEP)
        model.onVisible()
        advanceUntilIdle()
        assertFalse((model.uiState.value as HealthUiState.Ready).permissionsRevoked)
    }

    @Test
    fun dayNavigationStaysWithinTheReadableHistory() = runTest {
        source.grant(HealthMetric.STEPS)
        val model = vm()
        model.onVisible()
        advanceUntilIdle()
        model.nextDay()
        advanceUntilIdle()
        assertEquals(LocalDate.parse("2026-12-03"), (model.uiState.value as HealthUiState.Ready).date)
        repeat(40) {
            model.previousDay()
            advanceUntilIdle()
        }
        val ready = model.uiState.value as HealthUiState.Ready
        assertEquals(LocalDate.parse("2026-12-03").minusDays(HealthPolicy.HISTORY_DAYS), ready.date)
        assertFalse(ready.canGoPrevious)
        assertEquals(ZoneId.of("Asia/Shanghai"), source.windows.last().zone)
    }
}
