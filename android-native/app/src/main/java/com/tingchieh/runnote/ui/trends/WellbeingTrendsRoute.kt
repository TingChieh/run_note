package com.tingchieh.runnote.ui.trends

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tingchieh.runnote.data.WellbeingRemote

/**
 * Binds the wellbeing trends screen to its navigation entry: the view model and all private
 * trend / side-effect data live only in memory and are discarded when popped or on account switch.
 */
@Composable
fun WellbeingTrendsRoute(
    remote: WellbeingRemote,
    isOnline: () -> Boolean,
    accountKey: String,
    onOpenReport: (() -> Unit)? = null,
) {
    val viewModel: WellbeingTrendsViewModel = viewModel(
        key = "wellbeing_trends_$accountKey",
        factory = WellbeingTrendsViewModel.factory(accountKey, remote, isOnline),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    WellbeingTrendsScreen(
        state = state,
        actions = WellbeingTrendsActions(
            onSelectRange = viewModel::selectRange,
            onRetry = viewModel::retry,
            onSelectSideEffectDay = viewModel::selectSideEffectDay,
            onRetrySideEffectDay = viewModel::retrySideEffectDay,
            onOpenReport = onOpenReport,
        ),
    )
}
