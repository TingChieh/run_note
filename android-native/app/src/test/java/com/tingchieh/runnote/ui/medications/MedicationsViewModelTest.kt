package com.tingchieh.runnote.ui.medications

import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.testing.ACCOUNT_A
import com.tingchieh.runnote.testing.ACCOUNT_B
import com.tingchieh.runnote.testing.FakeMedicationRemote
import com.tingchieh.runnote.testing.medication
import com.tingchieh.runnote.testing.recordId
import com.tingchieh.runnote.wellbeing.BatchForm
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DoseField
import com.tingchieh.runnote.wellbeing.MedicationField
import com.tingchieh.runnote.wellbeing.MedicationForm
import com.tingchieh.runnote.wellbeing.Regimen
import com.tingchieh.runnote.wellbeing.StockAction
import com.tingchieh.runnote.wellbeing.StockForm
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
class MedicationsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val today = LocalDate.parse("2026-12-03")
    private val shanghai: ZoneId = ZoneId.of("Asia/Shanghai")
    // 10:00 in Shanghai on the 3rd; still the 2nd in UTC-10.
    private val clock = Clock.fixed(Instant.parse("2026-12-03T02:00:00Z"), ZoneOffset.UTC)
    private val remote = FakeMedicationRemote()
    private var online = true
    private val medA = medication(id = recordId(1), name = "合成药A", pillsPerBox = 28, defaultPills = BigDecimal.ONE)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(account: String = ACCOUNT_A, date: LocalDate = today, timezone: String? = "Asia/Shanghai") =
        MedicationsViewModel(account, date, timezone, remote, { online }, clock).also { advanceUntilIdle() }

    private val MedicationsViewModel.state get() = uiState.value

    private fun MedicationsViewModel.stockOf(id: String) = state.items.first { it.id == id }.stock

    private fun dose(id: Int, pills: String = "1", at: String = "2026-12-03T00:30:00Z") = Dose(
        id = recordId(id),
        entryDate = OffsetDateTime.parse(at).atZoneSameInstant(shanghai).toLocalDate(),
        medicationName = medA.name,
        medicationId = medA.id,
        pills = BigDecimal(pills),
        doseAmount = null,
        doseUnit = null,
        takenAt = OffsetDateTime.parse(at),
        regimen = Regimen.SCHEDULED,
        note = null,
    )

    /** A clock the test can move; [withZone] views share its time. */
    private class MovingClock(private val time: Array<Instant>, private val zone: ZoneId = ZoneOffset.UTC) : Clock() {
        constructor(start: Instant) : this(arrayOf(start))
        override fun getZone(): ZoneId = zone
        override fun withZone(zone: ZoneId): Clock = MovingClock(time, zone)
        override fun instant(): Instant = time[0]
        fun moveTo(instant: Instant) {
            time[0] = instant
        }
    }

    @Test
    fun theDayTurnsAtTheAccountMidnightWithoutLeavingTheScreen() = runTest(dispatcher) {
        val moving = MovingClock(Instant.parse("2026-12-03T15:30:00Z")) // 23:30 in Shanghai
        val vm = MedicationsViewModel(ACCOUNT_A, LocalDate.parse("2026-12-03"), "Asia/Shanghai", remote, { online }, moving)
        advanceUntilIdle()
        assertTrue(vm.state.isToday)

        moving.moveTo(Instant.parse("2026-12-03T16:10:00Z")) // 00:10 on 12/4
        remote.today = LocalDate.parse("2026-12-04")
        vm.reconcileToday()
        advanceUntilIdle()
        assertEquals(LocalDate.parse("2026-12-04"), vm.state.today)
        assertEquals(LocalDate.parse("2026-12-04"), vm.state.date)
        assertTrue(remote.calls.contains("day:2026-12-04"))
        vm.openAddDose()
        assertEquals("00:10", (vm.state.editor as MedicationEditor.EditDose).form.time)
    }

    @Test
    fun aChosenEarlierDayStaysWhenTheDayTurns() = runTest(dispatcher) {
        val moving = MovingClock(Instant.parse("2026-12-03T15:30:00Z"))
        val vm = MedicationsViewModel(ACCOUNT_A, LocalDate.parse("2026-12-03"), "Asia/Shanghai", remote, { online }, moving)
        advanceUntilIdle()
        vm.previousDay()
        advanceUntilIdle()

        moving.moveTo(Instant.parse("2026-12-03T16:10:00Z"))
        vm.openAddDose()
        assertEquals(LocalDate.parse("2026-12-04"), vm.state.today)
        assertEquals(LocalDate.parse("2026-12-02"), vm.state.date)
        // Not today, so a new dose does not borrow the current clock time.
        assertEquals("08:00", (vm.state.editor as MedicationEditor.EditDose).form.time)
        vm.closeEditor()
        vm.nextDay()
        vm.nextDay()
        advanceUntilIdle()
        assertEquals(LocalDate.parse("2026-12-04"), vm.state.date)
    }

    @Test
    fun loadsTheListAndTheDayInTheAccountZone() = runTest(dispatcher) {
        remote.add(medA, BigDecimal(30))
        remote.doses += dose(50)

        val vm = viewModel()

        assertEquals(today, vm.state.date)
        assertEquals(shanghai, vm.state.zone)
        assertEquals(listOf(recordId(50)), (vm.state.doses as DoseListState.Ready).doses.map { it.id })
        assertEquals(0, BigDecimal(29).compareTo(vm.stockOf(medA.id)!!.pills))
        assertEquals(setOf("list", "day:$today"), remote.calls.toSet())
    }

    @Test
    fun aFutureStartingDayIsClampedToTheAccountsToday() = runTest(dispatcher) {
        val vm = viewModel(date = today.plusDays(1))
        assertEquals(today, vm.state.date)
        assertFalse(vm.state.canGoNext)
    }

    @Test
    fun aDisabledJournalShowsUnavailable() = runTest(dispatcher) {
        remote.failures += CompanionApiException.NotFound(message = "资源不存在")
        remote.failures += CompanionApiException.NotFound(message = "资源不存在")

        val vm = viewModel()

        assertTrue(vm.state.medications is MedicationListState.Unavailable)
    }

    @Test
    fun anOfflineLoadSaysSoAndRetriesOnlyOnRequest() = runTest(dispatcher) {
        remote.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        remote.failures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")

        val vm = viewModel()
        val failed = vm.state.medications as MedicationListState.Failed
        assertTrue(failed.offline)
        assertEquals(2, remote.calls.size)

        vm.retry()
        advanceUntilIdle()
        assertTrue(vm.state.medications is MedicationListState.Ready)
        assertEquals(4, remote.calls.size)
    }

    @Test
    fun quickLogUsesTheUsualPillsNowAndStockComesFromTheServer() = runTest(dispatcher) {
        remote.add(medA.copy(defaultPills = BigDecimal("1.5")), BigDecimal(10))
        val vm = viewModel()

        vm.quickLog(medA.id)
        advanceUntilIdle()

        val logged = remote.doses.single()
        assertEquals(0, BigDecimal("1.5").compareTo(logged.pills))
        assertEquals(OffsetDateTime.parse("2026-12-03T10:00+08:00"), logged.takenAt)
        assertEquals("已记录：合成药A 1.5 颗（10:00）", vm.state.undo!!.text)
        assertEquals(0, BigDecimal("8.5").compareTo(vm.stockOf(medA.id)!!.pills))
        assertEquals(1, (vm.state.doses as DoseListState.Ready).doses.size)

        vm.undoQuickLog()
        advanceUntilIdle()
        assertTrue(remote.doses.isEmpty())
        assertNull(vm.state.undo)
        assertEquals("已撤销这条记录，库存已恢复", vm.state.notice)
        assertEquals(0, BigDecimal(10).compareTo(vm.stockOf(medA.id)!!.pills))
    }

    @Test
    fun editingAndDeletingADoseCorrectsStockThroughTheServer() = runTest(dispatcher) {
        remote.add(medA, BigDecimal(10))
        remote.doses += dose(50, pills = "1")
        val vm = viewModel()

        vm.openEditDose(recordId(50))
        val editor = vm.state.editor as MedicationEditor.EditDose
        assertEquals("08:30", editor.form.time)
        vm.updateDoseForm(editor.form.copy(pills = "3"))
        vm.submitDose()
        advanceUntilIdle()

        assertNull(vm.state.editor)
        assertEquals("update_dose", remote.calls.first { it.startsWith("update") })
        assertEquals(0, BigDecimal(7).compareTo(vm.stockOf(medA.id)!!.pills))

        vm.requestDeleteDose(recordId(50))
        assertTrue(vm.state.confirm is MedicationConfirm.DeleteDose)
        vm.confirm()
        advanceUntilIdle()
        assertNull(vm.state.confirm)
        assertTrue((vm.state.doses as DoseListState.Ready).doses.isEmpty())
        assertEquals(0, BigDecimal(10).compareTo(vm.stockOf(medA.id)!!.pills))
    }

    @Test
    fun anUnchangedDoseEditSendsNothing() = runTest(dispatcher) {
        remote.add(medA, BigDecimal(10))
        remote.doses += dose(50)
        val vm = viewModel()
        val before = remote.calls.size

        vm.openEditDose(recordId(50))
        vm.submitDose()
        advanceUntilIdle()

        assertEquals(before, remote.calls.size)
        assertEquals("没有需要保存的修改", vm.state.notice)
    }

    @Test
    fun aLinkedDoseStaysLinkedWhenTheMedicineListCannotLoad() = runTest(dispatcher) {
        remote.add(medA, BigDecimal(10))
        remote.doses += dose(50, pills = "1")
        remote.listFailure = CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        val vm = viewModel()
        advanceUntilIdle()
        assertTrue(vm.state.medications is MedicationListState.Failed)

        vm.openEditDose(recordId(50))
        val editor = vm.state.editor as MedicationEditor.EditDose
        assertFalse(editor.form.custom)
        assertEquals(medA.id, editor.form.medicationId)
        vm.updateDoseForm(editor.form.copy(note = "饭后"))
        vm.submitDose()
        advanceUntilIdle()

        assertNull(vm.state.editor)
        val saved = remote.doses.single()
        assertEquals(medA.id, saved.medicationId)
        assertEquals("饭后", saved.note)
        // Still counted against the medicine's stock: 10 - 1.
        assertEquals(0, BigDecimal(9).compareTo(remote.view(medA.id).stock!!.pills))
    }

    @Test
    fun aNewDoseIsWrittenForTheShownDayInTheAccountZone() = runTest(dispatcher) {
        remote.add(medA, BigDecimal(10))
        val vm = viewModel()
        vm.previousDay()
        advanceUntilIdle()

        vm.openAddDose()
        assertEquals("08:00", (vm.state.editor as MedicationEditor.EditDose).form.time)
        vm.pickDoseMedication(medA.id)
        vm.submitDose()
        advanceUntilIdle()

        val logged = remote.doses.single()
        assertEquals(OffsetDateTime.parse("2026-12-02T08:00+08:00"), logged.takenAt)
        assertEquals(today.minusDays(1), logged.entryDate)
        assertEquals("已记录 合成药A", vm.state.notice)
    }

    @Test
    fun aFutureDoseTimeIsRefusedBeforeSending() = runTest(dispatcher) {
        remote.add(medA)
        val vm = viewModel()
        vm.openAddDose()
        vm.pickDoseMedication(medA.id)
        vm.updateDoseForm((vm.state.editor as MedicationEditor.EditDose).form.copy(time = "23:00"))
        val before = remote.calls.size

        vm.submitDose()
        advanceUntilIdle()

        assertEquals(before, remote.calls.size)
        assertEquals("服药时间不能晚于现在", (vm.state.editor as MedicationEditor.EditDose).errors[DoseField.TIME])
    }

    @Test
    fun offlineChangesAreNotSentAndKeepTheForm() = runTest(dispatcher) {
        val vm = viewModel()
        online = false
        vm.openAddMedication()
        vm.updateMedicationForm(MedicationForm(name = "合成药B"))
        val before = remote.calls.size

        vm.submitMedication()
        advanceUntilIdle()

        assertEquals(before, remote.calls.size)
        val editor = vm.state.editor as MedicationEditor.EditMedication
        assertEquals("合成药B", editor.form.name)
        assertEquals(MedicationsViewModel.OFFLINE_MESSAGE, editor.error)
    }

    @Test
    fun aLostAnswerToANewDoseIsReportedAsUncertainAndReloaded() = runTest(dispatcher) {
        remote.add(medA, BigDecimal(10))
        val vm = viewModel()
        remote.loseNextResponse = CompanionApiException.NetworkError("连接服务器超时，请检查网络后重试")

        vm.quickLog(medA.id)
        advanceUntilIdle()

        assertTrue(vm.state.error!!.contains("无法确认是否已保存"))
        assertFalse(vm.state.busy)
        // The reload shows what the server actually has: the dose did land.
        assertEquals(0, BigDecimal(9).compareTo(vm.stockOf(medA.id)!!.pills))
        assertEquals(1, remote.doses.size)
    }

    @Test
    fun aDuplicateNameIsShownOnTheNameField() = runTest(dispatcher) {
        remote.add(medA)
        val vm = viewModel()
        vm.openAddMedication()
        vm.updateMedicationForm(MedicationForm(name = "合成药a"))

        vm.submitMedication()
        advanceUntilIdle()

        val editor = vm.state.editor as MedicationEditor.EditMedication
        assertTrue(editor.errors.getValue(MedicationField.NAME).contains("冲突"))
        assertEquals(1, vm.state.items.size)
    }

    @Test
    fun addingAMedicineWithStockRecordsAFirstCount() = runTest(dispatcher) {
        val vm = viewModel()
        vm.openAddMedication()
        vm.updateMedicationForm(MedicationForm(name = "合成药B", pillsPerBox = "10", initialBoxes = "2", initialLoose = "3"))

        vm.submitMedication()
        advanceUntilIdle()

        assertNull(vm.state.editor)
        assertEquals("已添加 合成药B", vm.state.notice)
        val added = vm.state.items.single()
        assertEquals(0, BigDecimal(23).compareTo(added.stock!!.pills))
        assertEquals(listOf("create", "count"), remote.calls.filter { it == "create" || it == "count" })
    }

    @Test
    fun restockWithoutABoxSizeKeepsTheFormAndShowsTheServerReason() = runTest(dispatcher) {
        remote.add(medA.copy(pillsPerBox = null), BigDecimal(5))
        val vm = viewModel()
        vm.openStock(medA.id, StockAction.RESTOCK)
        vm.updateStockForm(StockForm(boxes = "1"))

        vm.submitStock()
        advanceUntilIdle()
        // Caught on the device first; nothing was sent.
        assertTrue((vm.state.editor as MedicationEditor.Stock).errors.values.single().contains("每盒几颗"))
        assertTrue(remote.calls.none { it == "restock" })
    }

    @Test
    fun restockAndCountReportBeforeAndAfter() = runTest(dispatcher) {
        remote.add(medA, BigDecimal(30))
        val vm = viewModel()

        vm.openStock(medA.id, StockAction.RESTOCK)
        vm.updateStockForm(StockForm(boxes = "1", pills = "2"))
        vm.submitStock()
        advanceUntilIdle()
        assertEquals("已补货：合成药A 原有 1 盒 2 颗（共 30 颗），现有 2 盒 4 颗（共 60 颗）", vm.state.notice)

        vm.openStock(medA.id, StockAction.COUNT)
        assertEquals(StockForm("2", "4"), (vm.state.editor as MedicationEditor.Stock).form)
        vm.updateStockForm(StockForm(boxes = "0", pills = "0"))
        vm.submitStock()
        advanceUntilIdle()
        assertEquals("已盘点：合成药A 原有 2 盒 4 颗（共 60 颗），现有 已用完（0 颗）", vm.state.notice)
    }

    @Test
    fun aServerValidationErrorStaysInTheEditor() = runTest(dispatcher) {
        remote.add(medA, BigDecimal(30))
        val vm = viewModel()
        vm.openStock(medA.id, StockAction.RESTOCK)
        vm.updateStockForm(StockForm(pills = "2"))
        remote.failures += CompanionApiException.Validation("VALIDATION_ERROR", "请求参数不合法")

        vm.submitStock()
        advanceUntilIdle()

        val editor = vm.state.editor as MedicationEditor.Stock
        assertEquals("请求参数不合法", editor.error)
        assertEquals("2", editor.form.pills)
    }

    @Test
    fun batchBackfillReportsCreatedAndSkipped() = runTest(dispatcher) {
        remote.add(medA, BigDecimal(100))
        remote.doses += dose(50, at = "2026-12-03T00:00:00Z") // 08:00 on the 3rd already logged
        val vm = viewModel()

        vm.openBatch(medA.id)
        val form = (vm.state.editor as MedicationEditor.Batch).form
        assertEquals(BatchForm("2026-11-27", "2026-12-03", listOf("08:00", "20:00"), "1"), form)
        vm.submitBatch()
        advanceUntilIdle()

        assertEquals("合成药A：已补录 13 条，1 条已存在已跳过", vm.state.notice)
        assertEquals(0, BigDecimal(86).compareTo(vm.stockOf(medA.id)!!.pills))
    }

    @Test
    fun aRecordDeletedElsewhereSaysSoAndReloads() = runTest(dispatcher) {
        remote.add(medA, BigDecimal(10))
        remote.doses += dose(50)
        val vm = viewModel()
        vm.requestDeleteDose(recordId(50))
        remote.doses.clear()

        vm.confirm()
        advanceUntilIdle()

        assertEquals(MedicationsViewModel.NOT_FOUND_MESSAGE, vm.state.error)
        assertTrue((vm.state.doses as DoseListState.Ready).doses.isEmpty())
    }

    @Test
    fun anotherAccountsSessionIsRefusedWithoutSendingAnything() = runTest(dispatcher) {
        remote.add(medA)
        remote.signedIn = ACCOUNT_B

        val vm = viewModel(account = ACCOUNT_A)

        assertTrue(vm.state.medications is MedicationListState.Failed)
        assertTrue(remote.calls.isEmpty())
        vm.quickLog(medA.id)
        advanceUntilIdle()
        assertTrue(remote.doses.isEmpty())
    }

    @Test
    fun removingAMedicineKeepsItsDoses() = runTest(dispatcher) {
        remote.add(medA, BigDecimal(10))
        remote.doses += dose(50)
        val vm = viewModel()

        vm.requestDeleteMedication(medA.id)
        vm.confirm()
        advanceUntilIdle()

        assertTrue(vm.state.items.isEmpty())
        assertEquals("已移除 合成药A（已记录的服药保留）", vm.state.notice)
        assertNull((vm.state.doses as DoseListState.Ready).doses.single().medicationId)
    }

    @Test
    fun theDayCannotChangeWhileEditing() = runTest(dispatcher) {
        val vm = viewModel()
        vm.openAddDose()
        vm.previousDay()
        assertEquals(today, vm.state.date)
        vm.closeEditor()
        vm.previousDay()
        advanceUntilIdle()
        assertEquals(today.minusDays(1), vm.state.date)
        assertTrue(vm.state.canGoNext)
    }
}
