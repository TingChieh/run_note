package com.tingchieh.runnote.ui.medications

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tingchieh.runnote.data.MedicationRemote
import java.time.Clock
import java.time.LocalDate

/**
 * Binds the medications screen to its navigation entry: the view model (and every value it holds)
 * goes when the screen is popped back to the daily page, and is keyed by account so a session
 * switch never shows another account's medicines.
 */
@Composable
fun MedicationsRoute(
    remote: MedicationRemote,
    isOnline: () -> Boolean,
    accountKey: String,
    initialDate: LocalDate,
    accountTimezone: String?,
    clock: Clock? = null,
    onEditorOpenChange: (Boolean) -> Unit = {},
    closeEditorTrigger: Int = 0,
) {
    val viewModel: MedicationsViewModel = viewModel(
        key = "medications_$accountKey",
        factory = MedicationsViewModel.factory(accountKey, initialDate, accountTimezone, remote, isOnline, clock),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val editorOpen = state.editor != null
    LaunchedEffect(editorOpen) {
        onEditorOpenChange(editorOpen)
    }
    var lastHandledClose by remember { mutableIntStateOf(closeEditorTrigger) }
    LaunchedEffect(closeEditorTrigger) {
        if (closeEditorTrigger > lastHandledClose) {
            lastHandledClose = closeEditorTrigger
            viewModel.closeEditor()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.reconcileToday() }
    MedicationsScreen(
        state = state,
        actions = MedicationsActions(
            onPreviousDay = viewModel::previousDay,
            onNextDay = viewModel::nextDay,
            onToday = { viewModel.selectDate(state.today) },
            onRetry = viewModel::retry,
            onDismissMessage = viewModel::dismissMessage,
            onAddMedication = viewModel::openAddMedication,
            onEditMedication = viewModel::openEditMedication,
            onDeleteMedication = viewModel::requestDeleteMedication,
            onQuickLog = viewModel::quickLog,
            onUndo = viewModel::undoQuickLog,
            onDismissUndo = viewModel::dismissUndo,
            onOpenStock = viewModel::openStock,
            onOpenBatch = viewModel::openBatch,
            onAddDose = viewModel::openAddDose,
            onEditDose = viewModel::openEditDose,
            onDeleteDose = viewModel::requestDeleteDose,
            onConfirm = viewModel::confirm,
            onCancelConfirm = viewModel::cancelConfirm,
            onCloseEditor = viewModel::closeEditor,
            onMedicationForm = viewModel::updateMedicationForm,
            onAddSideEffect = viewModel::addSideEffect,
            onRemoveSideEffect = viewModel::removeSideEffect,
            onSubmitMedication = viewModel::submitMedication,
            onDoseForm = viewModel::updateDoseForm,
            onPickDoseMedication = viewModel::pickDoseMedication,
            onSubmitDose = viewModel::submitDose,
            onToggleDoseEffect = viewModel::toggleDoseEffect,
            onAddOtherDoseEffect = viewModel::addOtherDoseEffect,
            onDeleteSymptom = viewModel::requestDeleteSymptom,
            onStockForm = viewModel::updateStockForm,
            onSubmitStock = viewModel::submitStock,
            onBatchForm = viewModel::updateBatchForm,
            onSubmitBatch = viewModel::submitBatch,
        ),
    )
}
