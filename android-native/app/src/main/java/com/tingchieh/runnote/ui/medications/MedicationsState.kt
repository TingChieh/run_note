package com.tingchieh.runnote.ui.medications

import com.tingchieh.runnote.wellbeing.BatchField
import com.tingchieh.runnote.wellbeing.BatchForm
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DoseField
import com.tingchieh.runnote.wellbeing.DoseForm
import com.tingchieh.runnote.wellbeing.Medication
import com.tingchieh.runnote.wellbeing.MedicationField
import com.tingchieh.runnote.wellbeing.MedicationForm
import com.tingchieh.runnote.wellbeing.MedicationLimits
import com.tingchieh.runnote.wellbeing.StockAction
import com.tingchieh.runnote.wellbeing.StockField
import com.tingchieh.runnote.wellbeing.StockForm
import java.time.LocalDate
import java.time.ZoneId

sealed interface MedicationListState {
    data object Loading : MedicationListState

    /** The journal is not switched on for this account (or the server predates it). */
    data class Unavailable(val message: String) : MedicationListState
    data class Failed(val message: String, val offline: Boolean) : MedicationListState
    data class Ready(val items: List<Medication>) : MedicationListState
}

sealed interface DoseListState {
    data object Loading : DoseListState
    data class Failed(val message: String, val offline: Boolean) : DoseListState
    data class Ready(val doses: List<Dose>) : DoseListState
}

/** The one editor open at a time. A failed save keeps everything typed and shows [error]. */
sealed interface MedicationEditor {
    val error: String?

    data class EditMedication(
        /** Null while adding a new medicine. */
        val original: Medication?,
        val form: MedicationForm,
        val errors: Map<MedicationField, String> = emptyMap(),
        override val error: String? = null,
    ) : MedicationEditor

    data class EditDose(
        /** Null while logging a new dose. */
        val original: Dose?,
        val form: DoseForm,
        val errors: Map<DoseField, String> = emptyMap(),
        override val error: String? = null,
    ) : MedicationEditor

    data class Stock(
        val medication: Medication,
        val action: StockAction,
        val form: StockForm,
        val errors: Map<StockField, String> = emptyMap(),
        override val error: String? = null,
    ) : MedicationEditor

    data class Batch(
        val medication: Medication,
        val form: BatchForm,
        val errors: Map<BatchField, String> = emptyMap(),
        override val error: String? = null,
    ) : MedicationEditor
}

sealed interface MedicationConfirm {
    data class DeleteMedication(val medication: Medication) : MedicationConfirm
    data class DeleteDose(val dose: Dose) : MedicationConfirm
}

/** The dose just logged with one tap, so it can be taken back. */
data class UndoDose(val doseId: String, val text: String)

data class MedicationsUiState(
    /** The account-local day whose doses are listed. */
    val date: LocalDate,
    /** Today in the account's time zone (from the server once a day has been read). */
    val today: LocalDate,
    /** The account's time zone: dose times are read and written in it. */
    val zone: ZoneId,
    val medications: MedicationListState = MedicationListState.Loading,
    val doses: DoseListState = DoseListState.Loading,
    val editor: MedicationEditor? = null,
    val confirm: MedicationConfirm? = null,
    /** A change is on its way to the server; every other change waits. */
    val busy: Boolean = false,
    val notice: String? = null,
    val error: String? = null,
    val undo: UndoDose? = null,
) {
    val canGoPrevious: Boolean get() = date.isAfter(MedicationLimits.EARLIEST)
    val canGoNext: Boolean get() = date.isBefore(today)
    val isToday: Boolean get() = date == today
    val items: List<Medication> get() = (medications as? MedicationListState.Ready)?.items.orEmpty()

    fun countUnitOf(medicationId: String?): String =
        items.firstOrNull { it.id == medicationId }?.countUnit ?: MedicationLimits.DEFAULT_COUNT_UNIT
}
