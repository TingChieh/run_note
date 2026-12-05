package com.tingchieh.runnote.ui.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.OwnerAccountMismatchException
import com.tingchieh.runnote.data.WellbeingRemote
import com.tingchieh.runnote.data.isTransient
import com.tingchieh.runnote.wellbeing.CustomRangeValidation
import com.tingchieh.runnote.wellbeing.WellbeingCsvKind
import com.tingchieh.runnote.wellbeing.WellbeingReport
import com.tingchieh.runnote.wellbeing.WellbeingReportLimits
import com.tingchieh.runnote.wellbeing.WellbeingReportMath
import com.tingchieh.runnote.wellbeing.WellbeingReportRangeMode
import com.tingchieh.runnote.wellbeing.WellbeingSaver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

/**
 * Loads the owner's wellbeing summary report for preset (7 / 14 / 30 days) or validated custom
 * ranges (≤ 366 days, up to today), compares against the immediately preceding stretch of the same
 * length, and coordinates single-flight CSV downloads.
 *
 * Stale responses never overwrite a newer range selection, and a failed range load preserves the
 * previously loaded report alongside an explicit error and retry action.
 */
class WellbeingReportViewModel(
    private val accountKey: String,
    accountTimezone: String?,
    private val remote: WellbeingRemote,
    private val isOnline: () -> Boolean,
    private val fixedClock: Clock? = null,
) : ViewModel() {

    private val clock: Clock get() = fixedClock ?: Clock.systemUTC()

    private val _uiState = MutableStateFlow(initialState(accountTimezone))
    val uiState: StateFlow<WellbeingReportUiState> = _uiState.asStateFlow()

    private var reportJob: Job? = null
    private var exportJob: Job? = null
    private var reportToken = 0L
    private var shareToken = 0L

    init {
        val current = _uiState.value
        loadRange(current.requestedStart, current.requestedEnd)
    }

    private fun initialState(timezone: String?): WellbeingReportUiState {
        val zone = zoneOf(timezone) ?: ZoneId.systemDefault()
        val today = LocalDate.now(clock.withZone(zone))
        val defaultStart = today.minusDays(6)
        return WellbeingReportUiState(
            selectedMode = WellbeingReportRangeMode.SEVEN,
            today = today,
            zone = zone,
            customStartText = today.minusDays(29).toString(),
            customEndText = today.toString(),
            requestedStart = defaultStart,
            requestedEnd = today,
        )
    }

    private fun zoneOf(name: String?): ZoneId? = name?.let { runCatching { ZoneId.of(it) }.getOrNull() }

    fun selectMode(mode: WellbeingReportRangeMode) {
        val current = _uiState.value
        if (mode == WellbeingReportRangeMode.CUSTOM) {
            _uiState.update {
                it.copy(
                    selectedMode = WellbeingReportRangeMode.CUSTOM,
                    customStartError = null,
                    customEndError = null,
                    customRangeError = null,
                )
            }
            return
        }
        val days = mode.days ?: return
        val end = current.today
        val start = end.minusDays((days - 1).toLong())
        if (current.selectedMode == mode &&
            current.report != null &&
            current.report.start == start &&
            current.report.end == end &&
            current.errorMessage == null &&
            !current.loading
        ) {
            return
        }
        _uiState.update {
            it.copy(
                selectedMode = mode,
                customStartError = null,
                customEndError = null,
                customRangeError = null,
            )
        }
        loadRange(start, end)
    }

    fun updateCustomStart(text: String) {
        _uiState.update {
            it.copy(customStartText = text, customStartError = null, customRangeError = null)
        }
    }

    fun updateCustomEnd(text: String) {
        _uiState.update {
            it.copy(customEndText = text, customEndError = null, customRangeError = null)
        }
    }

    fun applyCustomRange() {
        val current = _uiState.value
        when (val result = WellbeingReportMath.validateCustomRange(current.customStartText, current.customEndText, current.today)) {
            is CustomRangeValidation.Invalid -> {
                _uiState.update {
                    it.copy(
                        selectedMode = WellbeingReportRangeMode.CUSTOM,
                        customStartError = result.startError,
                        customEndError = result.endError,
                        customRangeError = result.rangeError,
                    )
                }
            }
            is CustomRangeValidation.Valid -> {
                _uiState.update {
                    it.copy(
                        selectedMode = WellbeingReportRangeMode.CUSTOM,
                        customStartError = null,
                        customEndError = null,
                        customRangeError = null,
                    )
                }
                loadRange(result.start, result.end)
            }
        }
    }

    fun regenerate() {
        val current = _uiState.value
        if (current.selectedMode == WellbeingReportRangeMode.CUSTOM) {
            applyCustomRange()
        } else {
            val days = current.selectedMode.days ?: return
            val end = current.today
            val start = end.minusDays((days - 1).toLong())
            loadRange(start, end)
        }
    }

    fun retry() {
        val current = _uiState.value
        if (current.selectedMode == WellbeingReportRangeMode.CUSTOM) {
            applyCustomRange()
        } else {
            loadRange(current.requestedStart, current.requestedEnd)
        }
    }

    fun exportCsv(kind: WellbeingCsvKind) {
        val current = _uiState.value
        val shown = current.report ?: return
        if (current.exportingKind != null) return

        exportJob?.cancel()
        _uiState.update {
            it.copy(
                exportingKind = kind,
                exportStatusMessage = null,
                exportError = null,
                failedExportKind = null,
                pendingShare = null,
            )
        }
        exportJob = viewModelScope.launch {
            try {
                val export = remote.downloadWellbeingReportCsv(accountKey, shown.start, shown.end, kind)
                val shareId = ++shareToken
                _uiState.update {
                    it.copy(
                        pendingShare = PendingCsvShare(id = shareId, export = export),
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        exportingKind = null,
                        exportError = messageFor(error),
                        failedExportKind = kind,
                        pendingShare = null,
                    )
                }
            }
        }
    }

    fun retryFailedExport() {
        val kind = _uiState.value.failedExportKind ?: return
        exportCsv(kind)
    }

    fun onShareSuccess(shareId: Long, filename: String) {
        _uiState.update { current ->
            if (current.pendingShare?.id != shareId) {
                current
            } else {
                val kind = current.pendingShare.export.kind
                current.copy(
                    exportingKind = null,
                    pendingShare = null,
                    exportStatusMessage = "已准备好${kind.label}（$filename），请在系统分享面板中保存或发送。",
                    exportError = null,
                    failedExportKind = null,
                )
            }
        }
    }

    fun onShareFailed(shareId: Long, message: String) {
        _uiState.update { current ->
            if (current.pendingShare?.id != shareId) {
                current
            } else {
                val kind = current.pendingShare.export.kind
                current.copy(
                    exportingKind = null,
                    pendingShare = null,
                    exportError = message,
                    failedExportKind = kind,
                )
            }
        }
    }

    private fun loadRange(start: LocalDate, end: LocalDate) {
        reportJob?.cancel()
        val requestId = ++reportToken
        _uiState.update {
            it.copy(
                requestedStart = start,
                requestedEnd = end,
                loading = true,
                unavailableMessage = null,
                errorMessage = null,
                failedRangeLabel = null,
                offline = false,
            )
        }
        reportJob = viewModelScope.launch {
            try {
                val (current, prior) = fetchWithPrevious(start, end)
                if (requestId != reportToken) return@launch
                _uiState.update { state ->
                    state.copy(
                        loading = false,
                        report = current,
                        previousReport = prior,
                        today = current.generatedOn,
                        unavailableMessage = null,
                        errorMessage = null,
                        failedRangeLabel = null,
                        offline = false,
                        exportStatusMessage = if (state.report?.start != current.start || state.report.end != current.end) {
                            null
                        } else {
                            state.exportStatusMessage
                        },
                        exportError = if (state.report?.start != current.start || state.report.end != current.end) {
                            null
                        } else {
                            state.exportError
                        },
                        failedExportKind = if (state.report?.start != current.start || state.report.end != current.end) {
                            null
                        } else {
                            state.failedExportKind
                        },
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: CompanionApiException.NotFound) {
                if (requestId != reportToken) return@launch
                exportJob?.cancel()
                _uiState.update {
                    it.copy(
                        loading = false,
                        report = null,
                        previousReport = null,
                        unavailableMessage = WellbeingSaver.UNAVAILABLE_MESSAGE,
                        errorMessage = null,
                        failedRangeLabel = null,
                        offline = false,
                        exportingKind = null,
                        pendingShare = null,
                    )
                }
            } catch (error: Exception) {
                if (requestId != reportToken) return@launch
                _uiState.update { state ->
                    val existing = state.report
                    state.copy(
                        loading = false,
                        errorMessage = messageFor(error),
                        failedRangeLabel = if (existing != null) "$start 至 $end" else null,
                        offline = !isOnline() || (error as? CompanionApiException)?.isTransient == true,
                    )
                }
            }
        }
    }

    private suspend fun fetchWithPrevious(
        start: LocalDate,
        end: LocalDate,
    ): Pair<WellbeingReport, WellbeingReport?> = coroutineScope {
        val currentDeferred = async { remote.getWellbeingReport(accountKey, start, end) }
        val (prevStart, prevEnd) = WellbeingReportMath.previousRange(start, end)
        val prevDeferred = if (prevStart.isBefore(WellbeingReportLimits.MIN_DATE)) {
            null
        } else {
            async {
                try {
                    remote.getWellbeingReport(accountKey, prevStart, prevEnd)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (unauth: CompanionApiException.Unauthorized) {
                    throw unauth
                } catch (mismatch: OwnerAccountMismatchException) {
                    throw mismatch
                } catch (_: Exception) {
                    null
                }
            }
        }
        currentDeferred.await() to prevDeferred?.await()
    }

    private fun messageFor(error: Exception): String = when (error) {
        is CompanionApiException -> error.message
        is OwnerAccountMismatchException -> error.message.orEmpty()
        else -> error.message?.takeIf { it.isNotBlank() } ?: "读取失败，请稍后重试"
    }

    companion object {
        fun factory(
            accountKey: String,
            accountTimezone: String?,
            remote: WellbeingRemote,
            isOnline: () -> Boolean,
            clock: Clock? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                WellbeingReportViewModel(accountKey, accountTimezone, remote, isOnline, clock) as T
        }
    }
}
