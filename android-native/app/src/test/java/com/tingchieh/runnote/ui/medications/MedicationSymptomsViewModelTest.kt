package com.tingchieh.runnote.ui.medications

import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.testing.ACCOUNT_A
import com.tingchieh.runnote.testing.ACCOUNT_B
import com.tingchieh.runnote.testing.FakeMedicationRemote
import com.tingchieh.runnote.testing.medication
import com.tingchieh.runnote.testing.recordId
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DoseField
import com.tingchieh.runnote.wellbeing.Regimen
import com.tingchieh.runnote.wellbeing.SymptomName
import com.tingchieh.runnote.wellbeing.SymptomPayload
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
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** Side effects on doses (item 272 phase 2B): save order, reconciliation, failures and deletes. */
@OptIn(ExperimentalCoroutinesApi::class)
class MedicationSymptomsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val today = LocalDate.parse("2026-12-03")
    private val clock = Clock.fixed(Instant.parse("2026-12-03T02:00:00Z"), ZoneOffset.UTC) // 10:00 in Shanghai
    private val remote = FakeMedicationRemote()
    private var online = true
    private val medA = medication(id = recordId(1), name = "合成药A", defaultPills = BigDecimal.ONE, sideEffects = listOf("手抖", "头晕"))

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        remote.add(medA)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(account: String = ACCOUNT_A) =
        MedicationsViewModel(account, today, "Asia/Shanghai", remote, { online }, clock).also { advanceUntilIdle() }

    private val MedicationsViewModel.state get() = uiState.value
    private val MedicationsViewModel.editor get() = state.editor as MedicationEditor.EditDose
    private val MedicationsViewModel.day get() = state.doses as DoseListState.Ready

    private fun seedDose(id: Int = 50) = Dose(
        id = recordId(id),
        entryDate = today,
        medicationName = medA.name,
        medicationId = medA.id,
        pills = BigDecimal.ONE,
        doseAmount = null,
        doseUnit = null,
        takenAt = OffsetDateTime.parse("2026-12-03T00:30:00Z"),
        regimen = Regimen.SCHEDULED,
        note = null,
    ).also { remote.doses += it }

    private fun namesOn(doseId: String) = remote.symptoms.filter { it.doseId == doseId }.map { it.symptom }

    private fun TestScope.newDoseWith(vm: MedicationsViewModel, vararg ticked: String, other: String = "") {
        vm.openAddDose()
        vm.pickDoseMedication(medA.id)
        ticked.forEach(vm::toggleDoseEffect)
        vm.updateDoseForm(vm.editor.form.copy(otherEffect = other))
        vm.submitDose()
        advanceUntilIdle()
    }

    @Test
    fun aNewDoseIsSavedFirstThenEachSideEffectOnIt() = runTest(dispatcher) {
        val vm = viewModel()
        newDoseWith(vm, "头晕", other = "  口干 ")

        val dose = remote.doses.single()
        assertEquals(listOf("头晕", "口干"), namesOn(dose.id))
        assertEquals(listOf(SymptomPayload(today, dose.id, "头晕"), SymptomPayload(today, dose.id, "口干")), remote.symptomPayloads)
        val order = remote.calls.filter { it == "dose" || it.startsWith("symptom:") }
        assertEquals(listOf("dose", "symptom:头晕", "symptom:口干"), order)
        assertNull(vm.state.editor)
        assertEquals("已记录 合成药A，记下 2 条副作用", vm.state.notice)
        assertEquals(listOf("头晕", "口干"), vm.day.symptomsOf(dose.id).map { it.symptom })
        // The new names come back as choices.
        assertEquals(listOf("头晕", "口干"), vm.state.symptomNames.map { it.name })
    }

    @Test
    fun aFailedDoseSaveWritesNoSideEffect() = runTest(dispatcher) {
        val vm = viewModel()
        remote.failures += CompanionApiException.Validation("VALIDATION_ERROR", "服药时间不能晚于现在")
        newDoseWith(vm, "头晕", "恶心")

        assertTrue(remote.doses.isEmpty())
        assertTrue(remote.symptomPayloads.isEmpty())
        assertTrue(remote.calls.none { it.startsWith("symptom:") })
        assertEquals("服药时间不能晚于现在", vm.editor.error)
        assertEquals(listOf("头晕", "恶心"), vm.editor.form.effects)
        assertNull(vm.editor.original)
    }

    @Test
    fun aLostDoseAnswerWritesNoSideEffectAndSaysItIsUncertain() = runTest(dispatcher) {
        val vm = viewModel()
        remote.loseNextResponse = CompanionApiException.NetworkError("连接服务器超时，请检查网络后重试")
        newDoseWith(vm, "头晕")

        assertTrue(remote.symptomPayloads.isEmpty())
        assertTrue(vm.editor.error!!.contains("无法确认是否已保存"))
    }

    @Test
    fun editingAddsAndRemovesOnlyWhatChanged() = runTest(dispatcher) {
        val dose = seedDose()
        val kept = remote.symptom(60, "头晕", dose.id)
        remote.symptom(61, "恶心", dose.id)
        val vm = viewModel()

        vm.openEditDose(dose.id)
        assertEquals(listOf("头晕", "恶心"), vm.editor.form.effects)
        vm.toggleDoseEffect("恶心")
        vm.toggleDoseEffect("失眠")
        vm.submitDose()
        advanceUntilIdle()

        assertFalse("the dose itself is unchanged", remote.calls.contains("update_dose"))
        assertEquals(listOf("delete_symptom", "symptom:失眠"), remote.calls.filter { it == "delete_symptom" || it.startsWith("symptom:") })
        assertEquals(listOf("头晕", "失眠"), namesOn(dose.id))
        assertTrue("the unchanged row keeps its id", remote.symptoms.contains(kept))
        assertNull(vm.state.editor)
        assertEquals("已保存 合成药A 的服药记录，记下 1 条副作用，去掉 1 条副作用", vm.state.notice)
    }

    @Test
    fun aCaseOnlyDifferenceIsNoChange() = runTest(dispatcher) {
        val dose = seedDose()
        remote.symptom(60, "Nausea", dose.id)
        val vm = viewModel()
        vm.openEditDose(dose.id)
        vm.updateDoseForm(vm.editor.form.copy(effects = emptyList(), otherEffect = "NAUSEA"))
        remote.calls.clear()

        vm.submitDose()
        advanceUntilIdle()

        assertEquals("没有需要保存的修改", vm.state.notice)
        assertTrue(remote.calls.isEmpty())
    }

    @Test
    fun aDoseEditAndASideEffectChangeAreBothSaved() = runTest(dispatcher) {
        val dose = seedDose()
        val vm = viewModel()
        vm.openEditDose(dose.id)
        vm.updateDoseForm(vm.editor.form.copy(note = "饭后"))
        vm.toggleDoseEffect("手抖")
        vm.submitDose()
        advanceUntilIdle()

        assertEquals(listOf("update_dose", "symptom:手抖"), remote.calls.filter { it == "update_dose" || it.startsWith("symptom:") })
        assertEquals("饭后", remote.doses.single().note)
        assertEquals(listOf("手抖"), namesOn(dose.id))
    }

    @Test
    fun aFailedSideEffectKeepsTheEditorReloadsAndARetryNeverDuplicates() = runTest(dispatcher) {
        val vm = viewModel()
        // The server stores 头晕 but the answer is lost; 恶心 is never attempted.
        remote.loseNextSymptomResponse = CompanionApiException.NetworkError("连接服务器超时，请检查网络后重试")
        newDoseWith(vm, "头晕", "恶心")

        val dose = remote.doses.single()
        val editor = vm.editor
        assertTrue(editor.error!!.startsWith("服药记录已保存，但副作用没有全部保存（连接服务器超时，请检查网络后重试）。"))
        assertTrue(editor.error!!.endsWith(MedicationsViewModel.EFFECTS_REREAD_MESSAGE))
        assertEquals(listOf("头晕", "恶心"), editor.form.effects)
        assertEquals("a retry edits the saved dose", dose.id, editor.original?.id)
        assertFalse(editor.effectsUncertain)
        assertEquals("the day was read again", listOf("头晕"), vm.day.symptomsOf(dose.id).map { it.symptom })
        assertEquals("nothing is resent automatically", 1, remote.symptomPayloads.size)

        vm.submitDose()
        advanceUntilIdle()

        assertEquals(1, remote.doses.size)
        assertEquals(listOf("头晕", "恶心"), namesOn(dose.id))
        assertNull(vm.state.editor)
    }

    @Test
    fun aRetryAfterATypedMedicineKeepsTheLinkTheServerMade() = runTest(dispatcher) {
        val vm = viewModel()
        remote.symptomFailures += CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        vm.openAddDose()
        vm.pickDoseMedication(null)
        vm.updateDoseForm(vm.editor.form.copy(name = "合成药新", pills = "1"))
        vm.toggleDoseEffect("头晕")
        vm.submitDose()
        advanceUntilIdle()

        val dose = remote.doses.single()
        assertNotNull("the server linked the typed name to a medicine", dose.medicationId)
        assertEquals(dose.medicationId, vm.editor.form.medicationId)
        assertFalse(vm.editor.form.custom)

        remote.calls.clear()
        vm.submitDose()
        advanceUntilIdle()

        assertFalse("only the side effects are retried", remote.calls.contains("update_dose"))
        assertEquals(dose.medicationId, remote.doses.single().medicationId)
        assertEquals(listOf("头晕"), namesOn(dose.id))
        assertNull(vm.state.editor)
    }

    @Test
    fun whenTheDayCannotBeReadTheRetryReadsItFirst() = runTest(dispatcher) {
        val vm = viewModel()
        remote.loseNextSymptomResponse = CompanionApiException.NetworkError("连接服务器超时，请检查网络后重试")
        remote.dayFailure = CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        newDoseWith(vm, "头晕")

        val dose = remote.doses.single()
        assertTrue(vm.editor.effectsUncertain)
        assertTrue(vm.editor.error!!.endsWith(MedicationsViewModel.EFFECTS_NOT_REREAD_MESSAGE))
        assertTrue("the screen does not know about the stored row", vm.day.symptomsOf(dose.id).isEmpty())

        remote.dayFailure = null
        remote.calls.clear()
        vm.submitDose()
        advanceUntilIdle()

        assertEquals("day:$today", remote.calls.first())
        assertEquals(listOf("头晕"), namesOn(dose.id))
        assertTrue(remote.calls.none { it.startsWith("symptom:") })
        assertNull(vm.state.editor)
    }

    @Test
    fun aRejectedSideEffectShowsTheServerReason() = runTest(dispatcher) {
        val vm = viewModel()
        remote.symptomFailures += CompanionApiException.Validation("SYMPTOM_DOSE_DAY", "副作用需记在对应服药的当天")
        newDoseWith(vm, "头晕")

        assertTrue(vm.editor.error!!.contains("副作用需记在对应服药的当天"))
        assertEquals(1, remote.doses.size)
        assertTrue(remote.symptoms.isEmpty())
    }

    @Test
    fun aDoseDeletedElsewhereWhileAddingSideEffectsIsReported() = runTest(dispatcher) {
        val dose = seedDose()
        val vm = viewModel()
        vm.openEditDose(dose.id)
        vm.toggleDoseEffect("头晕")
        remote.symptomFailures += CompanionApiException.NotFound(message = "记录不存在")
        vm.submitDose()
        advanceUntilIdle()

        assertTrue(vm.editor.error!!.contains("这条记录已不存在"))
    }

    @Test
    fun anExpiredSessionDuringSideEffectsKeepsTheEditor() = runTest(dispatcher) {
        val vm = viewModel()
        remote.symptomFailures += CompanionApiException.Unauthorized(message = "登录已过期，请重新登录")
        newDoseWith(vm, "头晕")
        assertTrue(vm.editor.error!!.contains("登录已过期，请重新登录"))
        assertEquals(listOf("头晕"), vm.editor.form.effects)
    }

    @Test
    fun offlineNothingIsSentAndTheFormStays() = runTest(dispatcher) {
        val vm = viewModel()
        online = false
        remote.calls.clear()
        newDoseWith(vm, "头晕")

        assertEquals(MedicationsViewModel.OFFLINE_MESSAGE, vm.editor.error)
        assertEquals(listOf("头晕"), vm.editor.form.effects)
        assertTrue(remote.calls.isEmpty())
    }

    @Test
    fun aTooLongTypedNameIsAnInlineErrorAndNothingIsSaved() = runTest(dispatcher) {
        val vm = viewModel()
        remote.calls.clear()
        newDoseWith(vm, "头晕", other = "长".repeat(41))

        assertEquals("副作用名称最多 40 字", vm.editor.errors[DoseField.EFFECTS])
        assertTrue(remote.calls.isEmpty())
        vm.updateDoseForm(vm.editor.form.copy(otherEffect = "手抖"))
        vm.addOtherDoseEffect()
        assertEquals(listOf("头晕", "手抖"), vm.editor.form.effects)
        assertNull(vm.editor.errors[DoseField.EFFECTS])
    }

    @Test
    fun togglingIgnoresCase() = runTest(dispatcher) {
        val vm = viewModel()
        vm.openAddDose()
        vm.toggleDoseEffect("Tremor")
        vm.toggleDoseEffect("tremor")
        assertTrue(vm.editor.form.effects.isEmpty())
    }

    @Test
    fun deletingADoseDropsItsSideEffects() = runTest(dispatcher) {
        val dose = seedDose()
        remote.symptom(60, "头晕", dose.id)
        val loose = remote.symptom(61, "恶心", null)
        val vm = viewModel()
        assertEquals(2, vm.day.symptoms.size)

        vm.requestDeleteDose(dose.id)
        vm.confirm()
        advanceUntilIdle()

        assertTrue(vm.day.doses.isEmpty())
        assertEquals(listOf(loose), vm.day.symptoms)
        assertEquals(listOf(loose), remote.symptoms)
    }

    @Test
    fun aLostDeleteAnswerReloadsTheDay() = runTest(dispatcher) {
        val dose = seedDose()
        remote.symptom(60, "头晕", dose.id)
        val vm = viewModel()
        remote.failures += CompanionApiException.NetworkError("连接服务器超时，请检查网络后重试")
        vm.requestDeleteDose(dose.id)
        remote.calls.clear()
        vm.confirm()
        advanceUntilIdle()

        assertTrue(vm.state.error!!.contains("无法确认是否已删除"))
        assertTrue(remote.calls.contains("day:$today"))
        assertEquals(1, vm.day.symptoms.size)
    }

    @Test
    fun looseSideEffectsAreListedAndDeletedAfterConfirming() = runTest(dispatcher) {
        val dose = seedDose()
        remote.symptom(60, "头晕", dose.id)
        val unlinked = remote.symptom(61, "恶心", null)
        val elsewhere = remote.symptom(62, "失眠", recordId(99))
        val vm = viewModel()
        assertEquals(listOf(unlinked, elsewhere), vm.day.loose)

        vm.requestDeleteSymptom(unlinked.id)
        assertEquals(MedicationConfirm.DeleteSymptom(unlinked), vm.state.confirm)
        assertTrue("nothing is deleted before the second step", remote.symptoms.contains(unlinked))
        vm.confirm()
        advanceUntilIdle()

        assertFalse(remote.symptoms.contains(unlinked))
        assertEquals(listOf(elsewhere), vm.day.loose)
        assertEquals("已删除副作用记录：恶心", vm.state.notice)
        assertNull(vm.state.confirm)
    }

    @Test
    fun aLooseSideEffectGoneElsewhereIsReportedAndReloaded() = runTest(dispatcher) {
        val unlinked = remote.symptom(61, "恶心", null)
        val vm = viewModel()
        remote.symptoms.clear()
        vm.requestDeleteSymptom(unlinked.id)
        vm.confirm()
        advanceUntilIdle()

        assertEquals(MedicationsViewModel.NOT_FOUND_MESSAGE, vm.state.error)
        assertTrue(vm.day.symptoms.isEmpty())
    }

    @Test
    fun symptomNamesAreOptional() = runTest(dispatcher) {
        remote.namesFailure = CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试")
        val vm = viewModel()
        assertTrue(vm.state.symptomNames.isEmpty())
        assertTrue(vm.state.doses is DoseListState.Ready)
        newDoseWith(vm, "头晕")
        assertNull(vm.state.editor)
        assertEquals(listOf("头晕"), namesOn(remote.doses.single().id))
    }

    @Test
    fun symptomNamesAreLoadedForTheChoices() = runTest(dispatcher) {
        remote.symptomNames += SymptomName(recordId(70), "口干", 2)
        val vm = viewModel()
        assertEquals(listOf("口干"), vm.state.symptomNames.map { it.name })
    }

    @Test
    fun anotherAccountsSessionGetsNothing() = runTest(dispatcher) {
        remote.signedIn = ACCOUNT_B
        seedDose().also { remote.symptom(60, "头晕", it.id) }
        val vm = viewModel(ACCOUNT_A)

        assertTrue(vm.state.doses is DoseListState.Failed)
        assertTrue(vm.state.symptomNames.isEmpty())
        assertTrue(remote.calls.isEmpty())
        assertEquals(0, remote.namesCalls)
    }

    @Test
    fun theDayKnowsWhetherAnythingWasRecorded() = runTest(dispatcher) {
        val vm = viewModel()
        assertTrue(vm.day.isEmpty)

        remote.entryDays += today
        vm.retry()
        advanceUntilIdle()
        assertFalse("state answers alone are not an empty day", vm.day.isEmpty)
        assertNotNull(vm.day)
    }
}
