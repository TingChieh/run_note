package com.tingchieh.runnote.ui.daily

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tingchieh.runnote.health.HealthAvailability
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.health.HealthDayWindow
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.ui.health.HealthUiState
import com.tingchieh.runnote.ui.health.HealthViewModel
import com.tingchieh.runnote.ui.health.rememberHealthSystemActions
import java.time.LocalDate

/** Stands in when this build has no Health Connect client: the summary shows "unsupported". */
private object NoHealthSource : HealthDataSource {
    override fun availability() = HealthAvailability.UNSUPPORTED
    override suspend fun grantedPermissions(): Set<String> = emptySet()
    override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? = null
}

/**
 * Binds the daily screen to the foreground lifecycle. Tab switches save this navigation entry so
 * both view models survive across tabs; leaving the Health tab or backgrounding the app fires
 * `ON_STOP`, which drops every Health Connect value in memory (after writing any wellbeing draft
 * to the account's local store).
 */
@Composable
fun DailyHealthRoute(
    support: DailyHealthSupport,
    accountKey: String,
    healthSource: HealthDataSource?,
    onOpenMedications: ((LocalDate) -> Unit)? = null,
    onOpenTrends: (() -> Unit)? = null,
    onOpenReport: (() -> Unit)? = null,
    scrollToTopTrigger: Int = 0,
) {
    val healthViewModel: HealthViewModel = viewModel(factory = HealthViewModel.factory(healthSource ?: NoHealthSource))
    val dailyViewModel: DailyHealthViewModel = viewModel(
        key = "daily_health_$accountKey",
        factory = DailyHealthViewModel.factory(accountKey, support),
    )
    val health by healthViewModel.uiState.collectAsStateWithLifecycle()
    val state by dailyViewModel.uiState.collectAsStateWithLifecycle()
    val system = rememberHealthSystemActions(healthViewModel)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        healthViewModel.onVisible()
        dailyViewModel.onVisible()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        healthViewModel.onHidden()
        dailyViewModel.onHidden()
    }
    LaunchedEffect(state.date) { healthViewModel.showDate(state.date) }

    DailyHealthScreen(
        state = state,
        health = health,
        actions = DailyHealthActions(
            onPreviousDay = dailyViewModel::previousDay,
            onNextDay = dailyViewModel::nextDay,
            onToday = dailyViewModel::showToday,
            onRequestHealthPermissions = system.requestPermissions,
            onManageHealthPermissions = system.managePermissions,
            onInstallHealthProvider = system.installProvider,
            onRetryHealth = healthViewModel::refresh,
            onRating = dailyViewModel::setRating,
            onSleepHours = dailyViewModel::setSleepHours,
            onSleepWakeups = dailyViewModel::setSleepWakeups,
            onApplyHealthSleep = dailyViewModel::applyHealthConnectSleep,
            onNote = dailyViewModel::setNote,
            onSave = dailyViewModel::save,
            onDiscard = dailyViewModel::discardChanges,
            onRequestDelete = dailyViewModel::requestDelete,
            onConfirmDelete = dailyViewModel::confirmDelete,
            onCancelDelete = dailyViewModel::cancelDelete,
            onOverwrite = dailyViewModel::overwrite,
            onUseServerVersion = dailyViewModel::useServerVersion,
            onRetryWellbeing = dailyViewModel::retryWellbeing,
            onRequestEnableUpload = dailyViewModel::requestEnable,
            onConfirmEnableUpload = dailyViewModel::confirmEnable,
            onDisableUpload = dailyViewModel::disableUpload,
            onUpload = {
                (health as? HealthUiState.Ready)?.let { ready -> dailyViewModel.upload(ready.date, ready.zone, readingsOnScreen(ready, ready.date)) }
            },
            onRequestDeleteCloudDay = dailyViewModel::requestDeleteDay,
            onConfirmDeleteCloudDay = dailyViewModel::confirmDeleteDay,
            onRequestDeleteAllCloud = dailyViewModel::requestDeleteAll,
            onConfirmDeleteAllCloud = dailyViewModel::confirmDeleteAll,
            onDismissCloudConfirm = dailyViewModel::dismissConfirm,
            onRetryCloud = dailyViewModel::retryCloud,
            onOpenMedications = onOpenMedications?.let { open -> { open(state.date) } },
            onOpenTrends = onOpenTrends,
            onOpenReport = onOpenReport,
        ),
        scrollToTopTrigger = scrollToTopTrigger,
    )
}
