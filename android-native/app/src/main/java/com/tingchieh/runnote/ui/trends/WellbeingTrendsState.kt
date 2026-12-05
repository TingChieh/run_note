package com.tingchieh.runnote.ui.trends

import com.tingchieh.runnote.wellbeing.WellbeingTrendRange
import com.tingchieh.runnote.wellbeing.WellbeingTrends
import java.time.LocalDate

/**
 * In-memory state of the private wellbeing trends screen. Nothing here is saved to disk or
 * instance state; leaving the route discards all loaded data.
 */
data class WellbeingTrendsUiState(
    val selectedRange: WellbeingTrendRange = WellbeingTrendRange.SEVEN,
    val loading: Boolean = true,
    val trends: WellbeingTrends? = null,
    val unavailableMessage: String? = null,
    val errorMessage: String? = null,
    val offline: Boolean = false,
    val sideEffectDay: LocalDate? = null,
    val sideEffectLoading: Boolean = false,
    val sideEffectNames: List<String>? = null,
    val sideEffectError: String? = null,
)
