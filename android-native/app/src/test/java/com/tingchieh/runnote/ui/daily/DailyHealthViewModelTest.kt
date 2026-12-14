package com.tingchieh.runnote.ui.daily

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.tingchieh.runnote.cache.WellbeingDraft
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.health.FakeHealthSource
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthPolicy
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.healthsync.CloudHealthDay
import com.tingchieh.runnote.testing.ACCOUNT_A
import com.tingchieh.runnote.testing.ACCOUNT_B
import com.tingchieh.runnote.testing.FakeHealthSyncRemote
import com.tingchieh.runnote.testing.FakeWellbeingRemote
import com.tingchieh.runnote.testing.MemoryPrivateHealthStore
import com.tingchieh.runnote.testing.MutableZoneClock
import com.tingchieh.runnote.ui.health.HealthUiState
import com.tingchieh.runnote.ui.health.HealthViewModel
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingField
import com.tingchieh.runnote.wellbeing.WellbeingForm
import com.tingchieh.runnote.wellbeing.WellbeingPayload
import com.tingchieh.runnote.testing.FakeMedicationRemote
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.Regimen
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class DailyHealthViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val today = LocalDate.parse("2026-12-03")
    private val shanghai: ZoneId = ZoneId.of("Asia/Shanghai")
    private val clock = Clock.fixed(Instant.parse("2026-12-03T02:00:00Z"), shanghai)
    private val wellbeing = FakeWellbeingRemote()
    private val healthSync = FakeHealthSyncRemote()
    private val store = MemoryPrivateHealthStore()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun support(zoneClock: Clock = clock) = DailyHealthSupport(
        wellbeing = wellbeing,
        healthSync = healthSync,
        saver = WellbeingSaver(wellbeing, store),
        drafts = store,
        settingsCache = store,
        isOnline = { true },
        networkAvailable = emptyFlow(),
        clock = zoneClock,
    )

    private fun TestScope.viewModel(account: String = ACCOUNT_A, zoneClock: Clock = clock): DailyHealthViewModel =
        DailyHealthViewModel(account, support(zoneClock)).also { advanceUntilIdle() }

    private val DailyHealthViewModel.editing: WellbeingSectionState.Editing
        get() = uiState.value.wellbeing as WellbeingSectionState.Editing

    private fun payload(note: String, mood: Int = 5) = WellbeingPayload(mapOf(WellbeingRating.MOOD to mood), null, null, note)

    @Test
    fun opensTodayWithTheServerEntry() = runTest(dispatcher) {
        wellbeing.store(today, payload("昨天睡得不错"))

        val vm = viewModel()

        val state = vm.uiState.value
        assertEquals(today, state.date)
        assertTrue(state.isToday)
        assertFalse(state.canGoNext)
        assertEquals("昨天睡得不错", vm.editing.form.note)
        assertEquals(WellbeingStatus.Synced, vm.editing.status)
        assertFalse(vm.editing.dirty)
    }

    @Test
    fun theWeekOverviewLoadsAndRefreshesAfterASave() = runTest(dispatcher) {
        wellbeing.store(today, payload("原文", mood = 5))
        val vm = viewModel()

        val first = (vm.uiState.value.overview as WeekOverviewState.Ready).trends
        assertEquals(listOf(7), wellbeing.trendsReads)
        assertEquals(1, first.recordedDays)
        assertEquals(5, first.series.last().rating(WellbeingRating.MOOD))

        vm.setRating(WellbeingRating.MOOD, 8)
        vm.save()
        advanceUntilIdle()

        val refreshed = (vm.uiState.value.overview as WeekOverviewState.Ready).trends
        assertEquals(listOf(7, 7), wellbeing.trendsReads)
        assertEquals(8, refreshed.series.last().rating(WellbeingRating.MOOD))
    }

    @Test
    fun theWeekOverviewRefreshesWhenAForegroundRetrySavesADraft() = runTest(dispatcher) {
        val support = support()
        val vm = DailyHealthViewModel(ACCOUNT_A, support)
        advanceUntilIdle()
        assertEquals(listOf(7), wellbeing.trendsReads)

        // 1. A queued save on the currently open day lands on retry.
        vm.setRating(WellbeingRating.MOOD, 7)
        wellbeing.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        vm.save()
        advanceUntilIdle()
        assertTrue(vm.editing.status is WellbeingStatus.Queued)
        assertEquals(listOf(7), wellbeing.trendsReads)

        support.saver.flushPending(ACCOUNT_A)
        advanceUntilIdle()
        assertEquals(WellbeingStatus.JustSaved, vm.editing.status)
        assertEquals(listOf(7, 7), wellbeing.trendsReads)
        assertEquals(7, (vm.uiState.value.overview as WeekOverviewState.Ready).trends.series.last().rating(WellbeingRating.MOOD))

        // 2. A queued save for a different day (within the 7-day window) lands while viewing today.
        val yesterday = today.minusDays(1)
        store.write(
            ACCOUNT_A,
            yesterday,
            WellbeingDraft(
                form = WellbeingForm().withRating(WellbeingRating.MOOD, 9),
                base = WellbeingBase.EmptyDay,
                pendingSave = true,
            ),
        )
        support.saver.flushPending(ACCOUNT_A)
        advanceUntilIdle()
        assertEquals(listOf(7, 7, 7), wellbeing.trendsReads)
        assertEquals(2, (vm.uiState.value.overview as WeekOverviewState.Ready).trends.recordedDays)
    }

    @Test
    fun anUnreadableOverviewStaysHiddenAndAFailedRefreshKeepsTheLastOne() = runTest(dispatcher) {
        wellbeing.onGetTrends = { throw java.io.IOException("offline") }
        val vm = viewModel()
        assertEquals(WeekOverviewState.Hidden, vm.uiState.value.overview)

        wellbeing.onGetTrends = null
        vm.onVisible()
        advanceUntilIdle()
        val ready = vm.uiState.value.overview
        assertTrue(ready is WeekOverviewState.Ready)

        wellbeing.onGetTrends = { throw java.io.IOException("offline") }
        vm.onVisible()
        advanceUntilIdle()
        assertEquals(ready, vm.uiState.value.overview)
    }

    @Test
    fun dateNavigationStaysInsideTheThirtyDayWindow() = runTest(dispatcher) {
        val vm = viewModel()
        vm.nextDay()
        assertEquals(today, vm.uiState.value.date)
        repeat(40) {
            vm.previousDay()
            advanceUntilIdle()
        }
        assertEquals(today.minusDays(29), vm.uiState.value.date)
        assertFalse(vm.uiState.value.canGoPrevious)
        assertTrue(vm.editing.form.isBlank)
    }

    @Test
    fun todayJumpsBackAndTheDoseCountFollowsTheSelectedDay() = runTest(dispatcher) {
        val dose = Dose("d1", today, "合成药物", null, null, null, null, OffsetDateTime.parse("2026-12-03T08:00:00+08:00"), Regimen.SCHEDULED, null)
        wellbeing.dosesByDay[today] = listOf(dose)
        val vm = DailyHealthViewModel(
            ACCOUNT_A,
            DailyHealthSupport(
                wellbeing = wellbeing,
                healthSync = healthSync,
                saver = WellbeingSaver(wellbeing, store),
                drafts = store,
                settingsCache = store,
                isOnline = { true },
                networkAvailable = emptyFlow(),
                medications = FakeMedicationRemote(),
                clock = clock,
            ),
        )
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.doseCount)

        vm.previousDay()
        assertEquals(null, vm.uiState.value.doseCount)
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.doseCount)

        vm.showToday()
        advanceUntilIdle()
        assertEquals(today, vm.uiState.value.date)
        assertEquals(1, vm.uiState.value.doseCount)

        // Back from the medications screen: only the count is re-read, typed answers stay.
        vm.setNote("还没保存")
        wellbeing.dosesByDay[today] = listOf(dose, dose.copy(id = "d2"))
        vm.onVisible()
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.doseCount)
        assertEquals("还没保存", vm.editing.form.note)
    }

    @Test
    fun editsAreKeptOnThisDeviceAndRestoredAfterAProcessKill() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setRating(WellbeingRating.ANXIETY, 3)
        vm.setNote("还没保存的想法")
        assertEquals(WellbeingStatus.Unsaved, vm.editing.status)
        advanceTimeBy(DailyHealthViewModel.PERSIST_DEBOUNCE_MS + 1)
        advanceUntilIdle()

        val draft = store.read(ACCOUNT_A, today)!!
        assertEquals("还没保存的想法", draft.form.note)
        assertFalse(draft.pendingSave)
        assertTrue("an unsaved draft is never sent by itself", wellbeing.saves.isEmpty())

        val restored = viewModel()
        assertEquals("还没保存的想法", restored.editing.form.note)
        assertTrue(restored.editing.restoredDraft)
        assertEquals(WellbeingStatus.Unsaved, restored.editing.status)
    }

    @Test
    fun hidingTheScreenWritesTheDraftImmediately() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setNote("切到后台前")
        vm.onHidden()
        advanceUntilIdle()
        assertEquals("切到后台前", store.read(ACCOUNT_A, today)!!.form.note)
    }

    @Test
    fun undoingAnEditDropsTheDraft() = runTest(dispatcher) {
        wellbeing.store(today, payload("原文"))
        val vm = viewModel()
        vm.setNote("改了")
        vm.onHidden()
        advanceUntilIdle()
        vm.discardChanges()
        advanceUntilIdle()
        assertEquals("原文", vm.editing.form.note)
        assertNull(store.read(ACCOUNT_A, today))
    }

    @Test
    fun saveSendsTheWriteGuardAndShowsSaved() = runTest(dispatcher) {
        wellbeing.store(today, payload("原文"))
        val loadedVersion = wellbeing.entries.getValue(today).updatedAt
        val vm = viewModel()
        vm.setNote("更新后的备注")

        vm.save()
        assertEquals(WellbeingStatus.Saving, vm.editing.status)
        advanceUntilIdle()

        assertEquals(WellbeingStatus.JustSaved, vm.editing.status)
        assertEquals(WellbeingBase.Version(loadedVersion), wellbeing.saves.single().second)
        assertEquals("更新后的备注", wellbeing.entries.getValue(today).note)
        assertNull(store.read(ACCOUNT_A, today))
        assertFalse(vm.editing.dirty)
    }

    @Test
    fun invalidInputIsShownPerFieldAndNotSent() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setSleepHours("25")
        vm.save()
        advanceUntilIdle()

        assertTrue(WellbeingField.SLEEP_HOURS in vm.editing.fieldErrors)
        assertTrue(vm.editing.status is WellbeingStatus.Error)
        assertTrue(wellbeing.saves.isEmpty())

        vm.setSleepHours("")
        vm.save()
        advanceUntilIdle()
        assertTrue(WellbeingField.FORM in vm.editing.fieldErrors)
    }

    @Test
    fun offlineSaveIsQueuedThenConfirmedByTheForegroundRetry() = runTest(dispatcher) {
        val support = support()
        val vm = DailyHealthViewModel(ACCOUNT_A, support)
        advanceUntilIdle()
        vm.setRating(WellbeingRating.ENERGY, 7)
        wellbeing.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")

        vm.save()
        advanceUntilIdle()
        assertTrue(vm.editing.status is WellbeingStatus.Queued)
        assertTrue(store.read(ACCOUNT_A, today)!!.pendingSave)

        support.saver.flushPending(ACCOUNT_A)
        advanceUntilIdle()
        assertEquals(WellbeingStatus.JustSaved, vm.editing.status)
        assertEquals(7, wellbeing.entries.getValue(today).ratings[WellbeingRating.ENERGY])
    }

    @Test
    fun aDraftOlderThanTheServerVersionIsShownAsAConflict() = runTest(dispatcher) {
        wellbeing.store(today, payload("其他设备的新版本"))
        store.write(
            ACCOUNT_A,
            today,
            WellbeingDraft(form = WellbeingForm(note = "本机旧草稿"), base = WellbeingBase.EmptyDay, editedAtMs = 1),
        )

        val vm = viewModel()

        assertEquals("本机旧草稿", vm.editing.form.note)
        assertTrue(vm.editing.status is WellbeingStatus.Conflict)

        vm.useServerVersion()
        advanceUntilIdle()
        assertEquals("其他设备的新版本", vm.editing.form.note)
        assertNull(store.read(ACCOUNT_A, today))
    }

    @Test
    fun conflictOnSaveOffersOverwrite() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setNote("我的版本")
        wellbeing.store(today, payload("别处刚保存"))

        vm.save()
        advanceUntilIdle()
        assertTrue(vm.editing.status is WellbeingStatus.Conflict)
        assertEquals("别处刚保存", wellbeing.entries.getValue(today).note)

        vm.overwrite()
        advanceUntilIdle()
        assertEquals(WellbeingStatus.JustSaved, vm.editing.status)
        assertEquals("我的版本", wellbeing.entries.getValue(today).note)
    }

    @Test
    fun offlineWithoutADraftShowsARetryableError() = runTest(dispatcher) {
        wellbeing.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        val vm = viewModel()
        val failed = vm.uiState.value.wellbeing as WellbeingSectionState.LoadFailed
        assertTrue(failed.offline)
        vm.retryWellbeing()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.wellbeing is WellbeingSectionState.Editing)
    }

    @Test
    fun offlineWithADraftKeepsEditing() = runTest(dispatcher) {
        store.write(ACCOUNT_A, today, WellbeingDraft(form = WellbeingForm(note = "离线草稿"), base = WellbeingBase.EmptyDay))
        wellbeing.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        val vm = viewModel()
        assertTrue(vm.editing.offline)
        assertEquals("离线草稿", vm.editing.form.note)
    }

    @Test
    fun journalSwitchedOffShowsUnavailable() = runTest(dispatcher) {
        wellbeing.failures += CompanionApiException.NotFound(message = "资源不存在")
        val vm = viewModel()
        assertTrue(vm.uiState.value.wellbeing is WellbeingSectionState.Unavailable)
    }

    @Test
    fun deleteAsksFirstThenClearsTheDay() = runTest(dispatcher) {
        wellbeing.store(today, payload("要删除"))
        val vm = viewModel()
        vm.requestDelete()
        assertTrue(vm.editing.confirmingDelete)
        assertTrue(wellbeing.entries.isNotEmpty())

        vm.confirmDelete()
        advanceUntilIdle()
        assertEquals(WellbeingStatus.JustDeleted, vm.editing.status)
        assertTrue(vm.editing.form.isBlank)
        assertTrue(wellbeing.entries.isEmpty())
    }

    @Test
    fun draftsAreIsolatedPerAccount() = runTest(dispatcher) {
        val a = viewModel(ACCOUNT_A)
        a.setNote("A 的私人备注")
        a.onHidden()
        advanceUntilIdle()

        wellbeing.signedIn = ACCOUNT_B
        healthSync.signedIn = ACCOUNT_B
        val b = viewModel(ACCOUNT_B)
        assertTrue(b.editing.form.isBlank)
        assertNull(store.read(ACCOUNT_B, today))
    }

    // region Cloud summary

    private val readings = listOf(HealthReading.Steps(8_000), HealthReading.RestingHeartRate(55))

    @Test
    fun uploadIsOffByDefaultAndNeedsExplicitConfirmation() = runTest(dispatcher) {
        val vm = viewModel()
        assertFalse(vm.uiState.value.cloud.enabled)
        assertFalse(vm.uiState.value.cloud.loading)

        vm.upload(today, shanghai, readings)
        advanceUntilIdle()
        assertTrue("nothing is sent while off", healthSync.uploads.isEmpty())

        vm.requestEnable()
        assertEquals(CloudConfirm.ENABLE, vm.uiState.value.cloud.confirm)
        assertFalse(healthSync.settings.enabled)
        vm.confirmEnable()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.cloud.enabled)
        assertTrue("enabling never uploads by itself", healthSync.uploads.isEmpty())
        assertEquals(true, store.settings[ACCOUNT_A]?.enabled)
    }

    @Test
    fun uploadSendsOnlyTheDailyAggregateInTheDeviceZone() = runTest(dispatcher) {
        healthSync.settings = healthSync.settings.copy(enabled = true)
        val vm = viewModel()

        vm.upload(today, shanghai, readings + HealthReading.Exercise(emptyList()))
        advanceUntilIdle()

        val sent = healthSync.uploads.single()
        assertEquals(today, sent.date)
        assertEquals("Asia/Shanghai", sent.timezone)
        assertEquals(listOf("steps" to 8_000L, "resting_heart_rate_bpm" to 55L), sent.fields())
        assertTrue(vm.uiState.value.cloud.day is CloudDayState.Stored)
        assertEquals(1, vm.uiState.value.cloud.settings!!.storedDays)
    }

    @Test
    fun uploadWithoutReadingsOrWithAnOffsetZoneExplainsWhy() = runTest(dispatcher) {
        healthSync.settings = healthSync.settings.copy(enabled = true)
        val vm = viewModel()
        vm.upload(today, shanghai, emptyList())
        assertTrue(vm.uiState.value.cloud.error!!.contains("没有可上传"))

        // Health Connect read the day in an offset-only zone: no IANA name to label the summary with.
        vm.upload(today, ZoneOffset.ofHours(8), readings)
        assertTrue(vm.uiState.value.cloud.error!!.contains("时区"))
        assertTrue(healthSync.uploads.isEmpty())
    }

    @Test
    fun timezoneConflictPointsToDeletingTheDay() = runTest(dispatcher) {
        healthSync.settings = healthSync.settings.copy(enabled = true)
        healthSync.days[today] = CloudHealthDay("00000000-0000-4000-8000-000000000009", today, "Europe/London", "2026-12-03T01:00:00Z")
        val vm = viewModel()
        assertTrue(vm.uiState.value.cloud.day is CloudDayState.Stored)

        vm.upload(today, shanghai, readings)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.cloud.timezoneConflict)
        assertTrue(vm.uiState.value.cloud.error!!.contains("时区"))

        vm.requestDeleteDay()
        vm.confirmDeleteDay()
        advanceUntilIdle()
        assertEquals(CloudDayState.None, vm.uiState.value.cloud.day)
        vm.upload(today, shanghai, readings)
        advanceUntilIdle()
        assertEquals("Asia/Shanghai", healthSync.days.getValue(today).timezone)
    }

    @Test
    fun disabledElsewhereRefreshesTheToggle() = runTest(dispatcher) {
        healthSync.settings = healthSync.settings.copy(enabled = true)
        val vm = viewModel()
        healthSync.settings = healthSync.settings.copy(enabled = false)

        vm.upload(today, shanghai, readings)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.cloud.enabled)
        assertTrue(vm.uiState.value.cloud.error!!.contains("重新开启"))
    }

    @Test
    fun staleDeleteRereadsTheDay() = runTest(dispatcher) {
        healthSync.settings = healthSync.settings.copy(enabled = true)
        healthSync.days[today] = CloudHealthDay("00000000-0000-4000-8000-000000000001", today, "Asia/Shanghai", "2026-12-03T01:00:00Z")
        val vm = viewModel()
        healthSync.days[today] = CloudHealthDay("00000000-0000-4000-8000-000000000002", today, "Asia/Shanghai", "2026-12-03T03:00:00Z")

        vm.requestDeleteDay()
        vm.confirmDeleteDay()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.cloud.error!!.contains("刚刚发生变化"))
        assertEquals("00000000-0000-4000-8000-000000000002", (vm.uiState.value.cloud.day as CloudDayState.Stored).day.id)
        assertTrue(healthSync.days.containsKey(today))
    }

    @Test
    fun deleteAllAlsoSwitchesUploadOff() = runTest(dispatcher) {
        healthSync.settings = healthSync.settings.copy(enabled = true)
        healthSync.days[today] = CloudHealthDay("00000000-0000-4000-8000-000000000001", today, "Asia/Shanghai", "2026-12-03T01:00:00Z")
        healthSync.days[today.minusDays(1)] = CloudHealthDay("00000000-0000-4000-8000-000000000003", today.minusDays(1), "Asia/Shanghai", "2026-12-02T01:00:00Z")
        val vm = viewModel()

        vm.requestDeleteAll()
        assertEquals(CloudConfirm.DELETE_ALL, vm.uiState.value.cloud.confirm)
        vm.confirmDeleteAll()
        advanceUntilIdle()

        assertEquals(listOf(true), healthSync.deleteAllCalls)
        assertTrue(healthSync.days.isEmpty())
        assertFalse(vm.uiState.value.cloud.enabled)
        assertEquals(0, vm.uiState.value.cloud.settings!!.storedDays)
        assertTrue(vm.uiState.value.cloud.message!!.contains("2 天"))
        assertEquals(false, store.settings[ACCOUNT_A]?.enabled)
    }

    @Test
    fun cachedSettingsShowWhileOffline() = runTest(dispatcher) {
        store.settings[ACCOUNT_A] = healthSync.settings.copy(enabled = true, storedDays = 4)
        healthSync.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        val vm = viewModel()
        val cloud = vm.uiState.value.cloud
        assertTrue(cloud.enabled)
        assertEquals(4, cloud.settings!!.storedDays)
        assertTrue(cloud.loadError!!.contains("无法连接"))
    }

    // endregion

    // Regressions from review of PR #220.

    @Test
    fun readingsOfAnotherDayAreNeverUploaded() = runTest(dispatcher) {
        healthSync.settings = healthSync.settings.copy(enabled = true)
        val vm = viewModel()
        vm.previousDay()
        advanceUntilIdle()

        // Health Connect still shows today while yesterday is selected.
        vm.upload(today, shanghai, readings)
        advanceUntilIdle()

        assertTrue(healthSync.uploads.isEmpty())
        assertTrue(vm.uiState.value.cloud.error!!.contains("还在读取"))
    }

    @Test
    fun reopeningKeepsTheRetryLimitAndStopReason() = runTest(dispatcher) {
        store.write(
            ACCOUNT_A,
            today,
            WellbeingDraft(form = WellbeingForm(note = "排队中"), base = WellbeingBase.EmptyDay, pendingSave = true, attempts = 3),
        )
        val queued = viewModel()
        assertTrue(queued.editing.status is WellbeingStatus.Queued)
        queued.onHidden()
        advanceUntilIdle()
        assertEquals(3, store.read(ACCOUNT_A, today)!!.attempts)

        store.write(
            ACCOUNT_A,
            today,
            WellbeingDraft(
                form = WellbeingForm(note = "排队中"),
                base = WellbeingBase.EmptyDay,
                pendingSave = true,
                attempts = WellbeingSaver.MAX_AUTOMATIC_ATTEMPTS,
                blockedReason = WellbeingSaver.GAVE_UP_MESSAGE,
            ),
        )
        val stopped = viewModel()
        assertEquals(WellbeingStatus.Error(WellbeingSaver.GAVE_UP_MESSAGE), stopped.editing.status)
        stopped.onHidden()
        advanceUntilIdle()
        assertEquals(WellbeingSaver.GAVE_UP_MESSAGE, store.read(ACCOUNT_A, today)!!.blockedReason)
        assertTrue("a stopped save is not revived by leaving the screen", store.retryable(ACCOUNT_A).isEmpty())
    }

    @Test
    fun aRetryRefusedInTheForegroundShowsOnTheOpenDay() = runTest(dispatcher) {
        val support = support()
        val vm = DailyHealthViewModel(ACCOUNT_A, support)
        advanceUntilIdle()
        vm.setNote("要保存")
        wellbeing.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        vm.save()
        advanceUntilIdle()
        assertTrue(vm.editing.status is WellbeingStatus.Queued)

        wellbeing.failures += CompanionApiException.Validation("FUTURE_DATE", "不能记录未来的日期")
        support.saver.flushPending(ACCOUNT_A)
        advanceUntilIdle()

        assertEquals(WellbeingStatus.Error("不能记录未来的日期"), vm.editing.status)
    }

    @Test
    fun aDayStillAheadInTheAccountTimezoneCannotBeSaved() = runTest(dispatcher) {
        wellbeing.today = today.minusDays(1)
        val vm = viewModel()
        assertTrue(vm.editing.notYet!!.contains("Asia/Shanghai"))

        vm.setNote("想先记下来")
        vm.save()
        advanceUntilIdle()
        assertTrue(wellbeing.saves.isEmpty())

        vm.previousDay()
        advanceUntilIdle()
        assertNull(vm.editing.notYet)
    }

    // Regressions from the independent review of PR #220 (34789d8).

    @Test
    fun aFailedUploadAfterADateSwitchStaysOnItsOwnDay() = runTest(dispatcher) {
        healthSync.settings = healthSync.settings.copy(enabled = true)
        healthSync.days[today] = CloudHealthDay("00000000-0000-4000-8000-000000000009", today, "Europe/London", "2026-12-03T01:00:00Z")
        val yesterday = today.minusDays(1)
        healthSync.days[yesterday] = CloudHealthDay("00000000-0000-4000-8000-000000000008", yesterday, "Asia/Shanghai", "2026-12-02T01:00:00Z")
        val vm = viewModel()

        vm.upload(today, shanghai, readings) // will meet HEALTH_SYNC_TIMEZONE_CONFLICT
        vm.previousDay()
        advanceUntilIdle()

        val cloud = vm.uiState.value.cloud
        assertEquals(yesterday, vm.uiState.value.date)
        assertNull(cloud.error)
        assertFalse(cloud.timezoneConflict)
        assertNull(cloud.busy)
        assertEquals(yesterday, (cloud.day as CloudDayState.Stored).day.date)
        assertTrue(healthSync.days.containsKey(yesterday))
    }

    @Test
    fun theUploadIsLabelledWithTheZoneHealthConnectReadIn() = runTest(dispatcher) {
        // The screen opened in Shanghai (support clock); the device then moved to London and Health
        // Connect read the day window there.
        healthSync.settings = healthSync.settings.copy(enabled = true)
        val daily = viewModel()
        val source = FakeHealthSource().apply {
            grant(HealthMetric.STEPS)
            readings[HealthMetric.STEPS] = HealthReading.Steps(4_321)
        }
        val london = ZoneId.of("Europe/London")
        val health = HealthViewModel(source, MutableZoneClock(clock.instant(), london))
        health.onVisible()
        advanceUntilIdle()
        val ready = health.uiState.value as HealthUiState.Ready
        assertEquals(london, ready.zone)
        assertEquals(london, source.windows.last().zone)

        daily.upload(ready.date, ready.zone, readingsOnScreen(ready, ready.date))
        advanceUntilIdle()

        assertEquals("Europe/London", healthSync.uploads.single().timezone)
    }

    @Test
    fun dayBoundsFollowATimeZoneChange() = runTest(dispatcher) {
        val zoneClock = MutableZoneClock(clock.instant(), shanghai) // 2026-12-03 10:00 in Shanghai
        val vm = viewModel(zoneClock = zoneClock)
        assertEquals(today, vm.uiState.value.today)

        zoneClock.zoneId = ZoneId.of("America/Los_Angeles") // 2026-12-02 18:00 there
        vm.onVisible()

        assertEquals(today.minusDays(1), vm.uiState.value.today)
        assertEquals(today.minusDays(1 + HealthPolicy.HISTORY_DAYS), vm.uiState.value.earliest)
    }

    @Test
    fun dayRolloverFollowsNewTodayAndRefetchesWellbeingWhilePreservingExplicitPastDay() = runTest(dispatcher) {
        val nextDay = today.plusDays(1)
        val mutableClock = MutableZoneClock(clock.instant(), shanghai)
        wellbeing.store(nextDay, WellbeingPayload(mapOf(WellbeingRating.ENERGY to 8), null, null, "新的一天"))
        val vm = viewModel(zoneClock = mutableClock)
        assertEquals(today, vm.uiState.value.date)

        // 1. Selected day was old today: crossing midnight follows new today and refetches wellbeing
        mutableClock.currentInstant = clock.instant().plusSeconds(86_400)
        vm.onVisible()
        advanceUntilIdle()
        assertEquals(nextDay, vm.uiState.value.today)
        assertEquals(nextDay, vm.uiState.value.date)
        assertEquals("新的一天", vm.editing.form.note)
        assertEquals(8, vm.editing.form.ratings[WellbeingRating.ENERGY])

        // 2. Selected day is an explicit past day within window: another day rollover keeps it selected
        vm.previousDay()
        advanceUntilIdle()
        assertEquals(today, vm.uiState.value.date)
        mutableClock.currentInstant = clock.instant().plusSeconds(2 * 86_400)
        vm.onVisible()
        advanceUntilIdle()
        assertEquals(today.plusDays(2), vm.uiState.value.today)
        assertEquals(today, vm.uiState.value.date)
    }

    @Test
    fun aDraftIsWrittenEvenWhenTheScreenIsClearedRightAfterHiding() = runTest(dispatcher) {
        val owner = ViewModelStore()
        val vm = ViewModelProvider(owner, DailyHealthViewModel.factory(ACCOUNT_A, support()))[DailyHealthViewModel::class.java]
        advanceUntilIdle()
        vm.setNote("返回前刚输入")

        vm.onHidden()
        owner.clear()
        advanceUntilIdle()

        assertEquals("返回前刚输入", store.read(ACCOUNT_A, today)!!.form.note)
    }

    @Test
    fun aQueuedSaveThatLandedIsNotMistakenForAConflictOverFormatting() = runTest(dispatcher) {
        // The server stored "7.5" and the trimmed note; the draft still holds what was typed.
        wellbeing.store(today, WellbeingPayload(mapOf(WellbeingRating.MOOD to 5), BigDecimal("7.5"), null, "睡得还行"))
        store.write(
            ACCOUNT_A,
            today,
            WellbeingDraft(
                form = WellbeingForm(sleepHours = "7.50", note = "  睡得还行 ").withRating(WellbeingRating.MOOD, 5),
                base = WellbeingBase.EmptyDay,
                pendingSave = true,
            ),
        )

        val vm = viewModel()

        assertEquals(WellbeingStatus.Synced, vm.editing.status)
        assertEquals("7.5", vm.editing.form.sleepHours)
        assertNull(store.read(ACCOUNT_A, today))
    }

    @Test
    fun applyHealthConnectSleepPopulatesProvidedFieldsAtomicallyWithoutAutoSaving() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setSleepWakeups(3)
        vm.applyHealthConnectSleep(sleepHours = "6.87", sleepQuality = 9, sleepWakeups = null)

        assertEquals("6.87", vm.editing.form.sleepHours)
        assertEquals(9, vm.editing.form.rating(WellbeingRating.SLEEP_QUALITY))
        assertEquals(3, vm.editing.form.sleepWakeups)
        assertEquals(WellbeingStatus.Unsaved, vm.editing.status)
        assertTrue("applying sleep never auto-saves to server", wellbeing.saves.isEmpty())

        vm.applyHealthConnectSleep(sleepHours = "7.5", sleepQuality = 8, sleepWakeups = 1)
        assertEquals("7.5", vm.editing.form.sleepHours)
        assertEquals(8, vm.editing.form.rating(WellbeingRating.SLEEP_QUALITY))
        assertEquals(1, vm.editing.form.sleepWakeups)

        vm.save()
        advanceUntilIdle()
        assertEquals(WellbeingStatus.JustSaved, vm.editing.status)
        assertEquals(BigDecimal("7.5"), wellbeing.entries.getValue(today).sleepHours)
        assertEquals(8, wellbeing.entries.getValue(today).ratings[WellbeingRating.SLEEP_QUALITY])
        assertEquals(1, wellbeing.entries.getValue(today).sleepWakeups)
    }
}
