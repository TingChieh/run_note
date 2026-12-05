package com.tingchieh.runnote.ui.medications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.MedicationRemote
import com.tingchieh.runnote.data.OwnerAccountMismatchException
import com.tingchieh.runnote.data.conflictCode
import com.tingchieh.runnote.data.isTransient
import com.tingchieh.runnote.wellbeing.BatchForm
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DoseField
import com.tingchieh.runnote.wellbeing.DoseForm
import com.tingchieh.runnote.wellbeing.DosePatch
import com.tingchieh.runnote.wellbeing.DosePayload
import com.tingchieh.runnote.wellbeing.DoseQuantity
import com.tingchieh.runnote.wellbeing.FormCheck
import com.tingchieh.runnote.wellbeing.Medication
import com.tingchieh.runnote.wellbeing.MedicationField
import com.tingchieh.runnote.wellbeing.MedicationForm
import com.tingchieh.runnote.wellbeing.MedicationLimits
import com.tingchieh.runnote.wellbeing.MedicationText
import com.tingchieh.runnote.wellbeing.MedicationValidation
import com.tingchieh.runnote.wellbeing.QuantityMode
import com.tingchieh.runnote.wellbeing.StockAction
import com.tingchieh.runnote.wellbeing.SideEffects
import com.tingchieh.runnote.wellbeing.StockForm
import com.tingchieh.runnote.wellbeing.SymptomPayload
import com.tingchieh.runnote.wellbeing.WellbeingDay
import com.tingchieh.runnote.wellbeing.WellbeingSaver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Medicines, their stock, and the doses of one account-local day with the side effects noted on them.
 *
 * The server is the only source of truth: nothing here is cached or queued, every change needs a
 * reachable server, and stock is always the server's figure after the change (a dose edit or delete
 * corrects it through the server's ledger). A change that fails keeps the editor and what was typed;
 * nothing is retried automatically.
 */
class MedicationsViewModel(
    private val accountKey: String,
    initialDate: LocalDate,
    accountTimezone: String?,
    private val remote: MedicationRemote,
    private val isOnline: () -> Boolean,
    private val fixedClock: Clock? = null,
) : ViewModel() {

    private val clock: Clock get() = fixedClock ?: Clock.systemUTC()

    private val _uiState = MutableStateFlow(initialState(initialDate, accountTimezone))
    val uiState: StateFlow<MedicationsUiState> = _uiState.asStateFlow()

    private var medicationsJob: Job? = null
    private var dosesJob: Job? = null
    private var namesJob: Job? = null

    init {
        loadMedications()
        loadDoses()
        loadSymptomNames()
    }

    private fun initialState(initialDate: LocalDate, timezone: String?): MedicationsUiState {
        val zone = zoneOf(timezone) ?: ZoneId.systemDefault()
        val today = LocalDate.now(clock.withZone(zone))
        val date = if (initialDate.isAfter(today)) today else initialDate
        return MedicationsUiState(date = date, today = today, zone = zone)
    }

    private fun zoneOf(name: String?): ZoneId? = name?.let { runCatching { ZoneId.of(it) }.getOrNull() }

    private fun now(): Instant = clock.instant()

    private val state get() = _uiState.value

    // region Loading

    fun retry() {
        loadMedications()
        loadDoses()
        loadSymptomNames()
    }

    /**
     * [quiet]: a refresh after a change. If it fails the lists already on screen stay (the change
     * itself has reported its outcome); only a first load shows the failure in place of the list.
     */
    private fun loadMedications(quiet: Boolean = false) {
        medicationsJob?.cancel()
        medicationsJob = viewModelScope.launch {
            if (!quiet || state.medications !is MedicationListState.Ready) {
                _uiState.update { it.copy(medications = MedicationListState.Loading) }
            }
            val next = try {
                MedicationListState.Ready(remote.listMedications(accountKey))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: CompanionApiException.NotFound) {
                MedicationListState.Unavailable(WellbeingSaver.UNAVAILABLE_MESSAGE)
            } catch (error: Exception) {
                if (quiet && state.medications is MedicationListState.Ready) return@launch
                MedicationListState.Failed(loadMessage(error), offline = (error as? CompanionApiException)?.isTransient == true)
            }
            _uiState.update { it.copy(medications = next) }
        }
    }

    private fun loadDoses(quiet: Boolean = false) {
        dosesJob?.cancel()
        val date = state.date
        dosesJob = viewModelScope.launch {
            if (!quiet || state.doses !is DoseListState.Ready) {
                _uiState.update { it.copy(doses = DoseListState.Loading) }
            }
            try {
                showDay(date, remote.getDoseDay(accountKey, date))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (quiet && state.doses is DoseListState.Ready) return@launch
                val failed = when (error) {
                    is CompanionApiException.NotFound -> DoseListState.Failed(WellbeingSaver.UNAVAILABLE_MESSAGE, offline = false)
                    else -> DoseListState.Failed(loadMessage(error), offline = (error as? CompanionApiException)?.isTransient == true)
                }
                _uiState.update { if (it.date == date) it.copy(doses = failed) else it }
            }
        }
    }

    /** Shows a freshly read day, unless the screen has moved to another date meanwhile. */
    private fun showDay(date: LocalDate, day: WellbeingDay) {
        _uiState.update {
            if (it.date != date) return@update it
            it.copy(
                doses = DoseListState.Ready(day.doses, day.symptoms, hasEntry = day.entry != null),
                today = day.today,
                zone = zoneOf(day.timezone) ?: it.zone,
                // An open dose editor follows the server's copy of its dose.
                editor = when (val editor = it.editor) {
                    is MedicationEditor.EditDose -> editor.original
                        ?.let { dose -> day.doses.firstOrNull { d -> d.id == dose.id } }
                        ?.let { dose -> editor.copy(original = dose) }
                        ?: editor
                    else -> editor
                },
            )
        }
    }

    /** The earlier side-effect names are only shortcuts: a failure leaves the editor as it is. */
    private fun loadSymptomNames() {
        namesJob?.cancel()
        namesJob = viewModelScope.launch {
            try {
                val names = remote.listSymptomNames(accountKey)
                _uiState.update { it.copy(symptomNames = names) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Optional shortcuts: the built-in and per-medicine choices still work.
            }
        }
    }

    private fun refreshAfterChange() {
        loadMedications(quiet = true)
        loadDoses(quiet = true)
    }

    private fun loadMessage(error: Exception): String = when (error) {
        is CompanionApiException -> error.message
        is OwnerAccountMismatchException -> error.message.orEmpty()
        else -> "读取失败，请稍后重试"
    }

    // endregion

    // region Day

    fun previousDay() = selectDate(state.date.minusDays(1))

    fun nextDay() {
        reconcileToday()
        selectDate(state.date.plusDays(1))
    }

    /**
     * Moves "today" forward when the account-local day has turned since it was last read (the
     * screen stayed open, or came back from the background, across midnight). Someone looking at
     * the old today with no editor open follows to the new day; an explicitly chosen earlier date
     * stays. Called on resume and before a new dose takes its default time from the shown day.
     */
    fun reconcileToday() {
        val current = state
        val actual = LocalDate.now(clock.withZone(current.zone))
        if (!actual.isAfter(current.today)) return
        val follow = current.date == current.today && current.editor == null && !current.busy
        _uiState.update {
            if (follow) it.copy(today = actual, date = actual, doses = DoseListState.Loading, confirm = null) else it.copy(today = actual)
        }
        if (follow) loadDoses()
    }

    fun selectDate(target: LocalDate) {
        val current = state
        if (current.busy || current.editor != null) return
        if (target == current.date || target.isAfter(current.today) || target.isBefore(MedicationLimits.EARLIEST)) return
        _uiState.update { it.copy(date = target, doses = DoseListState.Loading, confirm = null) }
        loadDoses()
    }

    // endregion

    // region Writes

    private class Failure(val message: String, val refresh: Boolean, val nameTaken: Boolean = false)

    /**
     * [uncertain]: the write is not idempotent (a second send would log twice), so a lost answer
     * says so and reloads the lists for the owner to check before trying again. [reloadIfLost]: a
     * delete whose answer was lost may or may not have happened, so the lists are read again.
     */
    private fun describe(error: Throwable, uncertain: Boolean, reloadIfLost: Boolean = false): Failure = when (error) {
        is OwnerAccountMismatchException -> Failure(error.message.orEmpty(), refresh = false)
        is CompanionApiException.NotFound -> Failure(NOT_FOUND_MESSAGE, refresh = true)
        is CompanionApiException.NetworkError -> when {
            uncertain -> Failure("${error.message.trimEnd('。')}。无法确认是否已保存，已尝试重新读取，请核对后再重试。", refresh = true)
            reloadIfLost -> Failure("${error.message.trimEnd('。')}。无法确认是否已删除，已尝试重新读取，请核对后再重试。", refresh = true)
            else -> Failure(error.message, refresh = false)
        }
        is CompanionApiException -> Failure(
            error.message,
            refresh = false,
            nameTaken = error.conflictCode() == "MEDICATION_EXISTS",
        )
        is IllegalArgumentException -> Failure("记录标识无效，请刷新后重试", refresh = true)
        else -> Failure("保存失败，请重试", refresh = false)
    }

    private fun write(uncertain: Boolean, reloadIfLost: Boolean = false, block: suspend () -> Unit) {
        val current = state
        if (current.busy) return
        if (!isOnline()) {
            fail(Failure(OFFLINE_MESSAGE, refresh = false))
            return
        }
        _uiState.update {
            it.copy(
                busy = true,
                notice = null,
                error = null,
                editor = when (val editor = it.editor) {
                    is MedicationEditor.EditMedication -> editor.copy(error = null)
                    is MedicationEditor.EditDose -> editor.copy(error = null)
                    is MedicationEditor.Stock -> editor.copy(error = null)
                    is MedicationEditor.Batch -> editor.copy(error = null)
                    null -> null
                },
            )
        }
        viewModelScope.launch {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                val failure = describe(error, uncertain, reloadIfLost)
                fail(failure)
                if (failure.refresh) refreshAfterChange()
            } finally {
                _uiState.update { it.copy(busy = false) }
            }
        }
    }

    /** The message goes into the open editor (keeping what was typed), else above the lists. */
    private fun fail(failure: Failure) {
        _uiState.update { current ->
            when (val editor = current.editor) {
                is MedicationEditor.EditMedication -> current.copy(
                    editor = editor.copy(
                        error = failure.message,
                        errors = if (failure.nameTaken) editor.errors + (MedicationField.NAME to failure.message) else editor.errors,
                    ),
                )
                is MedicationEditor.EditDose -> current.copy(editor = editor.copy(error = failure.message))
                is MedicationEditor.Stock -> current.copy(editor = editor.copy(error = failure.message))
                is MedicationEditor.Batch -> current.copy(editor = editor.copy(error = failure.message))
                null -> current.copy(error = failure.message, confirm = null)
            }
        }
    }

    private fun replace(saved: Medication) {
        _uiState.update { current ->
            val items = current.items
            val next = if (items.any { it.id == saved.id }) items.map { if (it.id == saved.id) saved else it } else items + saved
            current.copy(medications = MedicationListState.Ready(next))
        }
    }

    private fun finish(notice: String) {
        _uiState.update { it.copy(editor = null, confirm = null, notice = notice) }
    }

    fun closeEditor() {
        if (state.busy) return
        _uiState.update { it.copy(editor = null) }
    }

    fun dismissMessage() {
        _uiState.update { it.copy(notice = null, error = null) }
    }

    fun cancelConfirm() {
        if (state.busy) return
        _uiState.update { it.copy(confirm = null) }
    }

    fun confirm() {
        when (val confirm = state.confirm) {
            is MedicationConfirm.DeleteMedication -> write(uncertain = false) {
                remote.deleteMedication(accountKey, confirm.medication.id)
                _uiState.update { current ->
                    current.copy(medications = MedicationListState.Ready(current.items.filterNot { it.id == confirm.medication.id }))
                }
                finish("已移除 ${confirm.medication.name}（已记录的服药保留）")
                loadDoses(quiet = true)
            }
            is MedicationConfirm.DeleteDose -> write(uncertain = false, reloadIfLost = true) {
                val id = confirm.dose.id
                remote.deleteDose(accountKey, id)
                // The server deletes the dose's side effects with it; the re-read below confirms.
                updateDay { day -> day.copy(doses = day.doses.filterNot { it.id == id }, symptoms = day.symptoms.filterNot { it.doseId == id }) }
                finish("已删除 ${confirm.dose.medicationName} 的这条服药记录，库存已按服务器记录更新")
                refreshAfterChange()
            }
            is MedicationConfirm.DeleteSymptom -> write(uncertain = false, reloadIfLost = true) {
                val row = confirm.symptom
                remote.deleteSymptom(accountKey, row.id)
                updateDay { day -> day.copy(symptoms = day.symptoms.filterNot { it.id == row.id }) }
                finish("已删除副作用记录：${row.symptom}")
                loadDoses(quiet = true)
            }
            null -> Unit
        }
    }

    // endregion

    // region Medicines

    private fun medication(id: String): Medication? = state.items.firstOrNull { it.id == id }

    fun openAddMedication() {
        if (state.busy) return
        _uiState.update { it.copy(editor = MedicationEditor.EditMedication(null, MedicationForm()), notice = null, error = null, undo = null) }
    }

    fun openEditMedication(id: String) {
        if (state.busy) return
        val med = medication(id) ?: return
        _uiState.update { it.copy(editor = MedicationEditor.EditMedication(med, MedicationForm.of(med)), notice = null, error = null, undo = null) }
    }

    fun updateMedicationForm(form: MedicationForm) = updateEditor<MedicationEditor.EditMedication> { it.copy(form = form) }

    fun addSideEffect(name: String? = null) = updateEditor<MedicationEditor.EditMedication> { editor ->
        val (form, problem) = MedicationValidation.addSideEffect(editor.form, name ?: editor.form.sideEffectText)
        val errors = if (problem == null) editor.errors - MedicationField.SIDE_EFFECTS else editor.errors + (MedicationField.SIDE_EFFECTS to problem)
        editor.copy(form = form, errors = errors)
    }

    fun removeSideEffect(name: String) = updateEditor<MedicationEditor.EditMedication> { editor ->
        editor.copy(form = editor.form.copy(sideEffects = editor.form.sideEffects - name), errors = editor.errors - MedicationField.SIDE_EFFECTS)
    }

    fun submitMedication() {
        val editor = state.editor as? MedicationEditor.EditMedication ?: return
        if (state.busy) return
        val original = editor.original
        if (original == null) {
            when (val check = MedicationValidation.validateNew(editor.form)) {
                is FormCheck.Invalid -> setEditor(editor.copy(errors = check.errors, error = null))
                is FormCheck.Valid -> {
                    setEditor(editor.copy(errors = emptyMap()))
                    write(uncertain = true) {
                        val created = remote.createMedication(accountKey, check.value.payload)
                        replace(created)
                        val stock = check.value.initialStock
                        if (stock == null) {
                            finish("已添加 ${created.name}")
                            return@write
                        }
                        // "How many do I have now" at set-up time is a first stocktake.
                        try {
                            replace(remote.changeStock(accountKey, created.id, StockAction.COUNT, stock))
                            finish("已添加 ${created.name}")
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (error: Exception) {
                            finish("已添加 ${created.name}，但库存没有保存（${describe(error, uncertain = false).message}），请稍后用“盘点”填写")
                        }
                    }
                }
            }
        } else {
            when (val check = MedicationValidation.validateEdit(editor.form, original)) {
                is FormCheck.Invalid -> setEditor(editor.copy(errors = check.errors, error = null))
                is FormCheck.Valid -> {
                    if (check.value.isEmpty) {
                        finish("没有需要保存的修改")
                        return
                    }
                    setEditor(editor.copy(errors = emptyMap()))
                    write(uncertain = false) {
                        replace(remote.updateMedication(accountKey, original.id, check.value))
                        finish("已保存 ${editor.form.name.trim()}")
                    }
                }
            }
        }
    }

    fun requestDeleteMedication(id: String) {
        if (state.busy) return
        val med = medication(id) ?: return
        _uiState.update { it.copy(confirm = MedicationConfirm.DeleteMedication(med)) }
    }

    // endregion

    // region One tap and undo

    /** "Taken now": the medicine's usual pills (1 when none is set), at the current time. */
    fun quickLog(id: String) {
        val med = medication(id) ?: return
        if (state.busy || state.editor != null) return
        val zone = state.zone
        val takenAt = now().truncatedTo(ChronoUnit.SECONDS).atZone(zone).toOffsetDateTime()
        val pills = med.defaultPills ?: BigDecimal.ONE
        write(uncertain = true) {
            val dose = remote.createDose(
                accountKey,
                DosePayload(
                    medicationName = med.name,
                    medicationId = med.id,
                    quantity = DoseQuantity.Pills(pills),
                    takenAt = takenAt,
                    regimen = med.regimen,
                    note = null,
                ),
            )
            val time = MedicationValidation.clockText(dose.takenAt.atZoneSameInstant(zone).toLocalTime())
            _uiState.update {
                it.copy(undo = UndoDose(dose.id, "已记录：${med.name} ${MedicationText.dose(dose, med.countUnit)}（$time）"))
            }
            refreshAfterChange()
        }
    }

    fun undoQuickLog() {
        val undo = state.undo ?: return
        write(uncertain = false) {
            try {
                remote.deleteDose(accountKey, undo.doseId)
            } catch (_: CompanionApiException.NotFound) {
                // Already gone (deleted elsewhere): the undo has nothing left to do.
            }
            _uiState.update { it.copy(undo = null, notice = "已撤销这条记录，库存已恢复") }
            refreshAfterChange()
        }
    }

    fun dismissUndo() {
        _uiState.update { it.copy(undo = null) }
    }

    // endregion

    // region Stock

    fun openStock(id: String, action: StockAction) {
        if (state.busy) return
        val med = medication(id) ?: return
        val stock = med.stock
        val form = if (action == StockAction.COUNT && stock != null) {
            StockForm(
                boxes = stock.boxes?.toString().orEmpty(),
                pills = MedicationText.number(stock.loosePills ?: stock.pills.max(BigDecimal.ZERO), 2),
            )
        } else {
            StockForm()
        }
        _uiState.update { it.copy(editor = MedicationEditor.Stock(med, action, form), notice = null, error = null, undo = null) }
    }

    fun updateStockForm(form: StockForm) = updateEditor<MedicationEditor.Stock> { it.copy(form = form) }

    fun submitStock() {
        val editor = state.editor as? MedicationEditor.Stock ?: return
        if (state.busy) return
        val before = medication(editor.medication.id) ?: editor.medication
        when (val check = MedicationValidation.validateStock(editor.form, editor.action, before)) {
            is FormCheck.Invalid -> setEditor(editor.copy(errors = check.errors, error = null))
            is FormCheck.Valid -> {
                setEditor(editor.copy(errors = emptyMap()))
                // A restock adds pills, so a lost answer must not be resent blindly; a count sets an absolute figure.
                write(uncertain = editor.action == StockAction.RESTOCK) {
                    val saved = remote.changeStock(accountKey, before.id, editor.action, check.value)
                    replace(saved)
                    val verb = if (editor.action == StockAction.RESTOCK) "已补货" else "已盘点"
                    finish("$verb：${before.name} 原有 ${MedicationText.stock(before)}，现有 ${MedicationText.stock(saved)}")
                }
            }
        }
    }

    // endregion

    // region Batch back-fill

    fun openBatch(id: String) {
        if (state.busy) return
        val med = medication(id) ?: return
        val today = state.today
        val form = BatchForm(
            start = today.minusDays(6).toString(),
            end = today.toString(),
            perDose = med.defaultPills?.let { MedicationText.number(it, 2) }.orEmpty(),
        )
        _uiState.update { it.copy(editor = MedicationEditor.Batch(med, form), notice = null, error = null, undo = null) }
    }

    fun updateBatchForm(form: BatchForm) = updateEditor<MedicationEditor.Batch> { it.copy(form = form) }

    fun submitBatch() {
        val editor = state.editor as? MedicationEditor.Batch ?: return
        if (state.busy) return
        when (val check = MedicationValidation.validateBatch(editor.form, editor.medication, state.today)) {
            is FormCheck.Invalid -> setEditor(editor.copy(errors = check.errors, error = null))
            is FormCheck.Valid -> {
                setEditor(editor.copy(errors = emptyMap()))
                // The server skips times already logged, so resending a batch never doubles it.
                write(uncertain = false) {
                    val result = remote.batchDoses(accountKey, check.value)
                    val parts = buildList {
                        add("已补录 ${result.created} 条")
                        if (result.skippedExisting > 0) add("${result.skippedExisting} 条已存在已跳过")
                        if (result.skippedFuture > 0) add("${result.skippedFuture} 条还没到时间已跳过")
                    }
                    finish("${editor.medication.name}：${parts.joinToString("，")}")
                    refreshAfterChange()
                }
            }
        }
    }

    // endregion

    // region Doses of the day

    private fun defaultTime(): String =
        if (state.isToday) MedicationValidation.clockText(now().atZone(state.zone).toLocalTime()) else "08:00"

    fun openAddDose() {
        if (state.busy) return
        reconcileToday()
        val form = DoseForm(custom = state.items.isEmpty(), time = defaultTime())
        _uiState.update { it.copy(editor = MedicationEditor.EditDose(null, form), notice = null, error = null, undo = null) }
    }

    fun openEditDose(id: String) {
        if (state.busy) return
        val dose = (state.doses as? DoseListState.Ready)?.doses?.firstOrNull { it.id == id } ?: return
        // A linked dose stays linked even when the medicine list is not (yet) loaded: only an
        // explicit "其他药物" unlinks it, or a note-only edit would silently send medication_id: null.
        val form = DoseForm(
            medicationId = dose.medicationId,
            name = dose.medicationName,
            custom = dose.medicationId == null,
            mode = if (dose.pills != null) QuantityMode.PILLS else QuantityMode.AMOUNT,
            pills = dose.pills?.let { MedicationText.number(it, 2) }.orEmpty(),
            amount = dose.doseAmount?.takeIf { dose.pills == null }?.let { MedicationText.number(it) }.orEmpty(),
            amountUnit = dose.doseUnit?.takeIf { dose.pills == null } ?: "mg",
            time = MedicationValidation.clockText(dose.takenAt.atZoneSameInstant(state.zone).toLocalTime()),
            regimen = dose.regimen,
            note = dose.note.orEmpty(),
            effects = SideEffects.distinct(state.day?.symptomsOf(dose.id).orEmpty().map { it.symptom }),
        )
        _uiState.update { it.copy(editor = MedicationEditor.EditDose(dose, form), notice = null, error = null, undo = null) }
    }

    /** Ticks or unticks one side effect (the same name in any case is one choice). */
    fun toggleDoseEffect(name: String) = updateEditor<MedicationEditor.EditDose> { editor ->
        val effects = editor.form.effects
        val next = if (effects.any { SideEffects.same(it, name) }) effects.filterNot { SideEffects.same(it, name) } else effects + name
        editor.copy(form = editor.form.copy(effects = next), errors = editor.errors - DoseField.EFFECTS)
    }

    /** Keyboard "done" in "其他副作用": the typed name becomes a ticked choice. */
    fun addOtherDoseEffect() = updateEditor<MedicationEditor.EditDose> { editor ->
        val (form, problem) = MedicationValidation.addOtherEffect(editor.form)
        editor.copy(form = form, errors = if (problem == null) editor.errors - DoseField.EFFECTS else editor.errors + (DoseField.EFFECTS to problem))
    }

    /** Choosing a listed medicine fills in its name, and for a new dose its usual pills and type. */
    fun pickDoseMedication(id: String?) = updateEditor<MedicationEditor.EditDose> { editor ->
        if (id == null) return@updateEditor editor.copy(form = editor.form.copy(custom = true, medicationId = null, name = ""))
        val med = medication(id) ?: return@updateEditor editor
        val form = editor.form.copy(custom = false, medicationId = med.id, name = med.name)
        editor.copy(
            form = if (editor.original == null) {
                form.copy(
                    pills = med.defaultPills?.let { MedicationText.number(it, 2) } ?: form.pills,
                    regimen = med.regimen,
                )
            } else {
                form
            },
        )
    }

    fun updateDoseForm(form: DoseForm) = updateEditor<MedicationEditor.EditDose> { it.copy(form = form) }

    fun submitDose() {
        val editor = state.editor as? MedicationEditor.EditDose ?: return
        if (state.busy) return
        val form = editor.form
        val unit = if (form.custom) MedicationLimits.DEFAULT_COUNT_UNIT else state.countUnitOf(form.medicationId)
        val original = editor.original
        val effects = MedicationValidation.validateEffects(form)
        val dose = if (original == null) {
            MedicationValidation.validateNewDose(form, state.date, state.zone, now(), unit)
        } else {
            MedicationValidation.validateDoseEdit(form, original, state.zone, now(), unit)
        }
        val errors = (dose as? FormCheck.Invalid)?.errors.orEmpty() + (effects as? FormCheck.Invalid)?.errors.orEmpty()
        if (dose !is FormCheck.Valid || effects !is FormCheck.Valid) {
            setEditor(editor.copy(errors = errors, error = null))
            return
        }
        val wanted = effects.value
        when (val value = dose.value) {
            is DosePayload -> {
                setEditor(editor.copy(errors = emptyMap()))
                // Nothing about side effects is written unless the dose itself was saved first.
                write(uncertain = true) {
                    val saved = remote.createDose(accountKey, value)
                    saveEffects(saved, wanted, "已记录 ${saved.medicationName}")
                }
            }
            is DosePatch -> {
                val id = original!!.id
                val unchanged = value.isEmpty && !editor.effectsUncertain &&
                    SideEffects.plan(state.day?.symptomsOf(id).orEmpty(), wanted).isEmpty
                if (unchanged) {
                    finish("没有需要保存的修改")
                    return
                }
                setEditor(editor.copy(errors = emptyMap()))
                write(uncertain = false) {
                    // After a failed side-effect write the screen may be stale: compare against the server's day.
                    if (editor.effectsUncertain) {
                        val date = state.date
                        showDay(date, remote.getDoseDay(accountKey, date))
                        updateDoseEditor { it.copy(effectsUncertain = false) }
                    }
                    val current = (state.editor as? MedicationEditor.EditDose)?.original ?: original
                    val saved = if (value.isEmpty) current else remote.updateDose(accountKey, id, value)
                    saveEffects(
                        saved,
                        wanted,
                        if (saved.entryDate != state.date) "已保存，这条记录已移到 ${saved.entryDate}" else "已保存 ${saved.medicationName} 的服药记录",
                    )
                }
            }
        }
    }

    /**
     * The dose is saved: now its side effects, deletions first, each on its own. If one fails the
     * editor stays open as typed (now editing the saved dose, so a retry never logs the dose again),
     * the day is read again, and nothing is resent automatically; the next save compares the wanted
     * names against what the server then has, so no name is written twice.
     */
    private suspend fun saveEffects(dose: Dose, wanted: List<String>, notice: String) {
        updateDay { day ->
            val others = day.doses.filterNot { it.id == dose.id }
            day.copy(doses = (if (dose.entryDate == state.date) others + dose else others).sortedBy { it.takenAt.toInstant() })
        }
        updateDoseEditor { editor ->
            if (editor.original == null) {
                // A new dose becomes an edit of the saved one. The server links (or creates) the
                // medicine and may keep its own spelling, so the form takes that identity: a retry
                // must not send medication_id: null and silently unlink the dose from its stock.
                editor.copy(
                    original = dose,
                    form = editor.form.copy(medicationId = dose.medicationId, custom = dose.medicationId == null, name = dose.medicationName),
                )
            } else {
                editor.copy(original = dose)
            }
        }
        val plan = SideEffects.plan(state.day?.symptomsOf(dose.id).orEmpty(), wanted)
        try {
            plan.remove.forEach { row ->
                try {
                    remote.deleteSymptom(accountKey, row.id)
                } catch (_: CompanionApiException.NotFound) {
                    // Already gone (an earlier answer was lost, or another device): nothing left to remove.
                }
                updateDay { day -> day.copy(symptoms = day.symptoms.filterNot { it.id == row.id }) }
            }
            plan.add.forEach { name ->
                val saved = remote.createSymptom(accountKey, SymptomPayload(dose.entryDate, dose.id, name))
                updateDay { day -> day.copy(symptoms = day.symptoms + saved) }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            val reason = describe(error, uncertain = false).message.trimEnd('。')
            val date = state.date
            val reread = try {
                showDay(date, remote.getDoseDay(accountKey, date))
                true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                false
            }
            updateDoseEditor {
                it.copy(
                    error = "服药记录已保存，但副作用没有全部保存（$reason）。" +
                        if (reread) EFFECTS_REREAD_MESSAGE else EFFECTS_NOT_REREAD_MESSAGE,
                    effectsUncertain = !reread,
                )
            }
            loadMedications(quiet = true)
            return
        }
        if (plan.add.isNotEmpty()) loadSymptomNames()
        val change = listOfNotNull(
            plan.add.takeIf { it.isNotEmpty() }?.let { "记下 ${it.size} 条副作用" },
            plan.remove.takeIf { it.isNotEmpty() }?.let { "去掉 ${it.size} 条副作用" },
        )
        finish(if (change.isEmpty()) notice else "$notice，${change.joinToString("，")}")
        refreshAfterChange()
    }

    fun requestDeleteSymptom(id: String) {
        if (state.busy) return
        val row = state.day?.symptoms?.firstOrNull { it.id == id } ?: return
        _uiState.update { it.copy(confirm = MedicationConfirm.DeleteSymptom(row)) }
    }

    fun requestDeleteDose(id: String) {
        if (state.busy) return
        val dose = (state.doses as? DoseListState.Ready)?.doses?.firstOrNull { it.id == id } ?: return
        _uiState.update { it.copy(confirm = MedicationConfirm.DeleteDose(dose)) }
    }

    // endregion

    private fun setEditor(editor: MedicationEditor) {
        _uiState.update { it.copy(editor = editor) }
    }

    private fun updateDay(transform: (DoseListState.Ready) -> DoseListState.Ready) {
        _uiState.update { current -> current.day?.let { current.copy(doses = transform(it)) } ?: current }
    }

    private fun updateDoseEditor(transform: (MedicationEditor.EditDose) -> MedicationEditor.EditDose) {
        _uiState.update { current -> (current.editor as? MedicationEditor.EditDose)?.let { current.copy(editor = transform(it)) } ?: current }
    }

    private inline fun <reified E : MedicationEditor> updateEditor(crossinline transform: (E) -> E) {
        if (state.busy) return
        _uiState.update { current ->
            val editor = current.editor as? E ?: return@update current
            current.copy(editor = transform(editor))
        }
    }

    companion object {
        const val OFFLINE_MESSAGE = "当前离线：用药记录需要联网才能保存，填写的内容已保留，联网后再试。"
        const val NOT_FOUND_MESSAGE = "这条记录已不存在（可能已在其他设备删除），已重新读取。"
        const val EFFECTS_REREAD_MESSAGE = "已重新读取这一天，请核对后再点“保存修改”。"
        const val EFFECTS_NOT_REREAD_MESSAGE = "暂时无法重新读取这一天，再次保存前会先重新读取。"

        fun factory(
            accountKey: String,
            initialDate: LocalDate,
            accountTimezone: String?,
            remote: MedicationRemote,
            isOnline: () -> Boolean,
            clock: Clock? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                MedicationsViewModel(accountKey, initialDate, accountTimezone, remote, isOnline, clock) as T
        }
    }
}
