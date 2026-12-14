package com.tingchieh.runnote.ui.daily

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.cache.HealthSyncSettingsCache
import com.tingchieh.runnote.cache.WellbeingDraft
import com.tingchieh.runnote.cache.WellbeingDraftStore
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.HealthSyncRemote
import com.tingchieh.runnote.data.MedicationRemote
import com.tingchieh.runnote.data.OwnerAccountMismatchException
import com.tingchieh.runnote.data.WellbeingRemote
import com.tingchieh.runnote.data.conflictCode
import com.tingchieh.runnote.data.isTransient
import com.tingchieh.runnote.healthsync.HealthDailyAggregate
import com.tingchieh.runnote.health.HealthPolicy
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingDay
import com.tingchieh.runnote.wellbeing.WellbeingDeleteOutcome
import com.tingchieh.runnote.wellbeing.WellbeingEntry
import com.tingchieh.runnote.wellbeing.WellbeingForm
import com.tingchieh.runnote.wellbeing.WellbeingTrendRange
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingRetryEvent
import com.tingchieh.runnote.wellbeing.WellbeingSaveOutcome
import com.tingchieh.runnote.wellbeing.WellbeingSaver
import com.tingchieh.runnote.wellbeing.WellbeingValidation
import com.tingchieh.runnote.wellbeing.WellbeingValidationResult
import com.tingchieh.runnote.wellbeing.toBase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

/** What the daily health screen needs from the app graph, shared by every screen of one session. */
class DailyHealthSupport(
    val wellbeing: WellbeingRemote,
    val healthSync: HealthSyncRemote,
    val saver: WellbeingSaver,
    val drafts: WellbeingDraftStore,
    val settingsCache: HealthSyncSettingsCache,
    val isOnline: () -> Boolean,
    val networkAvailable: Flow<Unit>,
    /** Medicines, doses and stock; null where the medications screen is not offered. */
    val medications: MedicationRemote? = null,
    /**
     * Fixed clock for tests. Null in the app: the device's current time zone is read on every use, so
     * "today" and the day bounds follow a time-zone change without recreating the screen.
     */
    val clock: Clock? = null,
)

/**
 * One local day: the owner's wellbeing answers (server-synced, with a local draft so nothing typed
 * is lost) and the optional cloud copy of that day's health summary.
 *
 * Health Connect values are not held here. The route passes the readings currently on screen into
 * [upload] when the owner asks, or plain sleep values into [applyHealthConnectSleep] when the owner
 * explicitly taps to fill sleep fields; nothing is copied automatically or kept afterwards.
 */
class DailyHealthViewModel(
    private val accountKey: String,
    private val support: DailyHealthSupport,
) : ViewModel() {

    private val clock: Clock get() = support.clock ?: Clock.systemDefaultZone()
    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<DailyUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var persistJob: Job? = null
    private var cloudDayJob: Job? = null
    private var overviewJob: Job? = null

    init {
        loadWellbeing()
        loadSettings()
        loadOverview()
        viewModelScope.launch {
            support.saver.retryEvents.collect { event ->
                if (event.accountKey != accountKey) return@collect
                if (event.date == _uiState.value.date) onRetried(event)
                if (event.outcome is WellbeingSaveOutcome.Saved) loadOverview()
            }
        }
    }

    private fun initialState(): DailyUiState {
        val today = LocalDate.now(clock)
        return DailyUiState(
            date = today,
            today = today,
            earliest = today.minusDays(HealthPolicy.HISTORY_DAYS),
            overview = WeekOverviewState.Loading,
        )
    }

    /**
     * Refreshes the last-7-days overview. A failed refresh keeps the last overview on screen, and
     * with none yet the card simply stays hidden (the trends screen reports errors in full).
     */
    private fun loadOverview() {
        overviewJob?.cancel()
        overviewJob = viewModelScope.launch {
            val trends = try {
                support.wellbeing.getWellbeingTrends(accountKey, WellbeingTrendRange.SEVEN.days)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            _uiState.update { state ->
                when {
                    trends != null -> state.copy(overview = WeekOverviewState.Ready(trends))
                    state.overview is WeekOverviewState.Ready -> state
                    else -> state.copy(overview = WeekOverviewState.Hidden)
                }
            }
        }
    }

    // region Day selection

    /** Back in front: the day may have rolled over, and a failed load deserves another try. */
    fun onVisible() {
        loadOverview()
        val today = LocalDate.now(clock)
        val current = _uiState.value
        if (today != current.today) {
            val earliest = today.minusDays(HealthPolicy.HISTORY_DAYS)
            val followedToday = current.date == current.today
            val nextDate = when {
                followedToday -> today
                current.date.isBefore(earliest) -> earliest
                current.date.isAfter(today) -> today
                else -> current.date
            }
            val busySaving = (current.wellbeing as? WellbeingSectionState.Editing)?.busy == true
            if (nextDate != current.date && !busySaving) {
                persistJob?.cancel()
                persistSurvivingClear(current)
                _uiState.update {
                    it.copy(
                        date = nextDate,
                        today = today,
                        earliest = earliest,
                        wellbeing = WellbeingSectionState.Loading,
                        doseCount = null,
                        cloud = it.cloud.copy(
                            day = CloudDayState.Unknown,
                            message = null,
                            error = null,
                            timezoneConflict = false,
                            confirm = null,
                        ),
                    )
                }
                loadWellbeing()
                loadCloudDay()
                return
            }
            _uiState.update { it.copy(today = today, earliest = earliest) }
        }
        if (current.wellbeing is WellbeingSectionState.LoadFailed) loadWellbeing()
        // Doses may have been logged on the medications screen since the day was loaded.
        if (current.wellbeing is WellbeingSectionState.Editing && support.medications != null) refreshDoseCount()
    }

    private fun refreshDoseCount() {
        val date = _uiState.value.date
        viewModelScope.launch {
            val count = try {
                support.wellbeing.getWellbeingDay(accountKey, date).doses.size
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            setDoseCount(date, count)
        }
    }

    private fun setDoseCount(date: LocalDate, count: Int?) {
        _uiState.update { if (it.date == date) it.copy(doseCount = count) else it }
    }

    fun onHidden() {
        persistJob?.cancel()
        persistSurvivingClear(_uiState.value)
    }

    /**
     * Writes the draft even if the screen is popped right now: the write starts although the
     * ViewModel may be cleared before it is dispatched, and is not cancelled with it.
     */
    private fun persistSurvivingClear(snapshot: DailyUiState) {
        viewModelScope.launch(start = CoroutineStart.ATOMIC) {
            withContext(NonCancellable) { persistDraft(snapshot) }
        }
    }

    fun previousDay() = selectDate(_uiState.value.date.minusDays(1))

    fun nextDay() = selectDate(_uiState.value.date.plusDays(1))

    fun showToday() = selectDate(_uiState.value.today)

    fun selectDate(target: LocalDate) {
        val current = _uiState.value
        if (target == current.date || target.isAfter(current.today) || target.isBefore(current.earliest)) return
        if ((current.wellbeing as? WellbeingSectionState.Editing)?.busy == true) return
        persistJob?.cancel()
        persistSurvivingClear(current)
        _uiState.update {
            it.copy(
                date = target,
                wellbeing = WellbeingSectionState.Loading,
                doseCount = null,
                cloud = it.cloud.copy(day = CloudDayState.Unknown, message = null, error = null, timezoneConflict = false, confirm = null),
            )
        }
        loadWellbeing()
        loadCloudDay()
    }

    // endregion

    // region Wellbeing

    fun retryWellbeing() = loadWellbeing()

    private fun loadWellbeing() {
        loadJob?.cancel()
        val date = _uiState.value.date
        loadJob = viewModelScope.launch {
            setWellbeing(date, WellbeingSectionState.Loading)
            val draft = support.drafts.read(accountKey, date)
            val section = try {
                val day = support.wellbeing.getWellbeingDay(accountKey, date)
                setDoseCount(date, day.doses.size)
                fromServer(date, day.entry, draft).copy(notYet = notYetMessage(day))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: CompanionApiException.NotFound) {
                WellbeingSectionState.Unavailable(WellbeingSaver.UNAVAILABLE_MESSAGE)
            } catch (error: CompanionApiException) {
                if (draft != null && error.isTransient) {
                    fromDraft(draft, saved = null).copy(offline = true)
                } else {
                    WellbeingSectionState.LoadFailed(error.message, offline = error.isTransient)
                }
            } catch (mismatch: OwnerAccountMismatchException) {
                WellbeingSectionState.LoadFailed(mismatch.message.orEmpty(), offline = false)
            }
            setWellbeing(date, section)
        }
    }

    private suspend fun fromServer(date: LocalDate, entry: WellbeingEntry?, draft: WellbeingDraft?): WellbeingSectionState.Editing {
        val serverForm = entry?.toForm() ?: WellbeingForm()
        if (draft == null || sameContent(draft.form, entry)) {
            if (draft != null) support.drafts.remove(accountKey, date)
            return WellbeingSectionState.Editing(form = serverForm, saved = entry, base = entry.toBase(), status = WellbeingStatus.Synced)
        }
        if (draft.base != entry.toBase()) {
            // The day changed on another device after this draft began: never apply it silently.
            return fromDraft(draft, entry).copy(status = WellbeingStatus.Conflict(STALE_DRAFT_MESSAGE, entry))
        }
        return fromDraft(draft, entry)
    }

    /**
     * Whether [form] would store exactly [entry] (or nothing, for an empty day), comparing what the
     * server keeps rather than raw text: "7.50" equals 7.5 and surrounding spaces in the note do not count.
     */
    private fun sameContent(form: WellbeingForm, entry: WellbeingEntry?): Boolean {
        if (entry == null) return form.isBlank
        val valid = WellbeingValidation.validate(form) as? WellbeingValidationResult.Valid ?: return false
        return entry.matches(valid.payload)
    }

    private fun notYetMessage(day: WellbeingDay): String? =
        if (day.date.isAfter(day.today)) {
            "按账号时区（${day.timezone}），这一天还没到（账号的今天是 ${day.today}），暂时不能保存。" +
                "内容会保留在本机；也可以在网页版设置中调整账号时区"
        } else {
            null
        }

    private fun fromDraft(draft: WellbeingDraft, saved: WellbeingEntry?) = WellbeingSectionState.Editing(
        form = draft.form,
        saved = saved,
        base = draft.base,
        status = when {
            draft.conflict -> WellbeingStatus.Conflict(WellbeingSaver.CONFLICT_MESSAGE, null)
            draft.blockedReason != null -> WellbeingStatus.Error(draft.blockedReason)
            draft.pendingSave -> WellbeingStatus.Queued(QUEUED_DRAFT_MESSAGE)
            else -> WellbeingStatus.Unsaved
        },
        restoredDraft = true,
    )

    fun setRating(rating: WellbeingRating, value: Int?) = edit { it.withRating(rating, value) }

    fun setSleepHours(text: String) = edit { it.copy(sleepHours = text) }

    fun setSleepWakeups(value: Int?) = edit { it.copy(sleepWakeups = value) }

    /**
     * Applies owner-confirmed sleep fields derived from Health Connect in one edit. Still stays a
     * local edit until the owner explicitly taps Save.
     */
    fun applyHealthConnectSleep(sleepHours: String?, sleepQuality: Int?, sleepWakeups: Int?) {
        if (sleepHours == null && sleepQuality == null && sleepWakeups == null) return
        edit { form ->
            var next = form
            if (sleepHours != null) next = next.copy(sleepHours = sleepHours)
            if (sleepQuality != null) next = next.withRating(WellbeingRating.SLEEP_QUALITY, sleepQuality)
            if (sleepWakeups != null) next = next.copy(sleepWakeups = sleepWakeups)
            next
        }
    }

    fun setNote(text: String) = edit { it.copy(note = text) }

    private fun edit(change: (WellbeingForm) -> WellbeingForm) {
        val date = _uiState.value.date
        updateEditing(date) { state ->
            if (state.busy) return@updateEditing state
            val next = state.copy(form = change(state.form), fieldErrors = emptyMap(), confirmingDelete = false)
            next.copy(
                status = when {
                    state.status is WellbeingStatus.Conflict -> state.status
                    next.dirty -> WellbeingStatus.Unsaved
                    else -> WellbeingStatus.Synced
                },
            )
        }
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            delay(PERSIST_DEBOUNCE_MS)
            persistDraft()
        }
    }

    /** Writes what the owner typed to this device, or drops the draft once it matches the server. */
    private suspend fun persistDraft(snapshot: DailyUiState = _uiState.value) {
        val state = snapshot.wellbeing as? WellbeingSectionState.Editing ?: return
        // The saver owns the draft while a request is in flight.
        if (state.busy) return
        val keep = state.dirty || state.status is WellbeingStatus.Queued || state.status is WellbeingStatus.Conflict
        if (!keep) {
            support.drafts.remove(accountKey, snapshot.date)
            return
        }
        val fresh = WellbeingDraft(
            form = state.form,
            base = state.base,
            pendingSave = state.status is WellbeingStatus.Queued,
            blockedReason = (state.status as? WellbeingStatus.Conflict)?.message,
            conflict = state.status is WellbeingStatus.Conflict,
            editedAtMs = clock.millis(),
        )
        support.drafts.update(accountKey, snapshot.date) { current ->
            // Unchanged content keeps what the saver recorded (attempt count, stop reason), so
            // leaving and reopening the screen never resets the retry limit or revives a refused save.
            val unchanged = current != null && current.form == state.form && current.base == state.base
            if (unchanged && state.status !is WellbeingStatus.Unsaved) current else fresh
        }
    }

    fun save() = submit(overwrite = false)

    /** After a conflict was shown: replace the server's version with the one on screen. */
    fun overwrite() = submit(overwrite = true)

    private fun submit(overwrite: Boolean) {
        val date = _uiState.value.date
        val state = _uiState.value.wellbeing as? WellbeingSectionState.Editing ?: return
        if (state.busy || state.notYet != null) return
        val payload = when (val result = WellbeingValidation.validate(state.form)) {
            is WellbeingValidationResult.Invalid -> {
                updateEditing(date) {
                    it.copy(fieldErrors = result.errors, status = WellbeingStatus.Error(result.errors.values.first()))
                }
                return
            }
            is WellbeingValidationResult.Valid -> result.payload
        }
        persistJob?.cancel()
        updateEditing(date) { it.copy(status = WellbeingStatus.Saving, fieldErrors = emptyMap(), confirmingDelete = false) }
        viewModelScope.launch {
            val outcome = support.saver.save(accountKey, date, state.form, payload, state.base, overwrite)
            updateEditing(date) { current ->
                when (outcome) {
                    is WellbeingSaveOutcome.Saved -> current.copy(
                        form = outcome.entry.toForm(),
                        saved = outcome.entry,
                        base = outcome.entry.toBase(),
                        status = WellbeingStatus.JustSaved,
                        restoredDraft = false,
                        offline = false,
                    )
                    is WellbeingSaveOutcome.Queued -> current.copy(status = WellbeingStatus.Queued(outcome.message))
                    is WellbeingSaveOutcome.Conflict -> current.copy(
                        saved = outcome.server ?: current.saved,
                        status = WellbeingStatus.Conflict(outcome.message, outcome.server),
                    )
                    is WellbeingSaveOutcome.Rejected -> current.copy(status = WellbeingStatus.Error(outcome.message))
                    is WellbeingSaveOutcome.GaveUp -> current.copy(status = WellbeingStatus.Error(outcome.message))
                    is WellbeingSaveOutcome.Failed -> current.copy(status = WellbeingStatus.Error(outcome.message))
                }
            }
            if (outcome is WellbeingSaveOutcome.Saved) loadOverview()
        }
    }

    /** A foreground retry of a queued save for the open day finished. */
    private fun onRetried(event: WellbeingRetryEvent) {
        updateEditing(event.date) { current ->
            if (current.busy) return@updateEditing current
            val showsSentForm = current.form == event.form
            when (val outcome = event.outcome) {
                is WellbeingSaveOutcome.Saved -> if (showsSentForm && sameContent(current.form, outcome.entry)) {
                    current.copy(
                        form = outcome.entry.toForm(),
                        saved = outcome.entry,
                        base = outcome.entry.toBase(),
                        status = WellbeingStatus.JustSaved,
                        restoredDraft = false,
                        offline = false,
                    )
                } else {
                    // Edited further meanwhile: those edits now build on the version just saved.
                    current.copy(saved = outcome.entry, base = outcome.entry.toBase(), status = WellbeingStatus.Unsaved)
                }
                // Edited since the retry was sent: the newer edit keeps its own state.
                else -> if (!showsSentForm) current else when (outcome) {
                    is WellbeingSaveOutcome.Queued -> current.copy(status = WellbeingStatus.Queued(outcome.message))
                    is WellbeingSaveOutcome.Conflict -> current.copy(
                        saved = outcome.server ?: current.saved,
                        status = WellbeingStatus.Conflict(outcome.message, outcome.server),
                    )
                    is WellbeingSaveOutcome.Rejected -> current.copy(status = WellbeingStatus.Error(outcome.message))
                    is WellbeingSaveOutcome.GaveUp -> current.copy(status = WellbeingStatus.Error(outcome.message))
                    is WellbeingSaveOutcome.Failed -> current.copy(status = WellbeingStatus.Error(outcome.message))
                    is WellbeingSaveOutcome.Saved -> current
                }
            }
        }
    }

    /** After a conflict: drop the local version and show what the server has. */
    fun useServerVersion() {
        val date = _uiState.value.date
        persistJob?.cancel()
        viewModelScope.launch {
            support.drafts.remove(accountKey, date)
            loadWellbeing()
        }
    }

    fun discardChanges() {
        val date = _uiState.value.date
        persistJob?.cancel()
        updateEditing(date) { state ->
            if (state.busy) return@updateEditing state
            state.copy(
                form = state.saved?.toForm() ?: WellbeingForm(),
                base = state.saved.toBase(),
                status = WellbeingStatus.Synced,
                fieldErrors = emptyMap(),
                restoredDraft = false,
                confirmingDelete = false,
            )
        }
        viewModelScope.launch { support.drafts.remove(accountKey, date) }
    }

    fun requestDelete() {
        val state = _uiState.value.wellbeing as? WellbeingSectionState.Editing ?: return
        if (state.saved == null) discardChanges() else updateEditing(_uiState.value.date) { it.copy(confirmingDelete = true) }
    }

    fun cancelDelete() = updateEditing(_uiState.value.date) { it.copy(confirmingDelete = false) }

    fun confirmDelete() {
        val date = _uiState.value.date
        val state = _uiState.value.wellbeing as? WellbeingSectionState.Editing ?: return
        if (state.busy) return
        persistJob?.cancel()
        updateEditing(date) { it.copy(status = WellbeingStatus.Deleting, confirmingDelete = false) }
        viewModelScope.launch {
            val outcome = support.saver.delete(accountKey, date)
            updateEditing(date) { current ->
                when (outcome) {
                    WellbeingDeleteOutcome.Deleted -> WellbeingSectionState.Editing(
                        form = WellbeingForm(),
                        saved = null,
                        base = WellbeingBase.EmptyDay,
                        status = WellbeingStatus.JustDeleted,
                    )
                    is WellbeingDeleteOutcome.Failed -> current.copy(status = WellbeingStatus.Error(outcome.message))
                }
            }
            if (outcome == WellbeingDeleteOutcome.Deleted) loadOverview()
        }
    }

    private fun setWellbeing(date: LocalDate, section: WellbeingSectionState) {
        _uiState.update { if (it.date == date) it.copy(wellbeing = section) else it }
    }

    private fun updateEditing(
        date: LocalDate,
        change: (WellbeingSectionState.Editing) -> WellbeingSectionState.Editing,
    ) {
        _uiState.update { state ->
            val editing = state.wellbeing as? WellbeingSectionState.Editing
            if (state.date != date || editing == null) state else state.copy(wellbeing = change(editing))
        }
    }

    // endregion

    // region Cloud health summary

    private fun loadSettings() {
        viewModelScope.launch {
            support.settingsCache.readSettings(accountKey)?.let { cached ->
                updateCloud { if (it.settings == null) it.copy(settings = cached) else it }
            }
            refreshSettings(showError = true)
            loadCloudDay()
        }
    }

    fun retryCloud() {
        updateCloud { it.copy(loading = true, loadError = null) }
        loadSettings()
    }

    private suspend fun refreshSettings(showError: Boolean) {
        try {
            val settings = support.healthSync.getHealthSyncSettings(accountKey)
            support.settingsCache.writeSettings(accountKey, settings)
            updateCloud { it.copy(settings = settings, loading = false, loadError = null) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            if (showError) updateCloud { it.copy(loading = false, loadError = messageFor(error)) }
        }
    }

    private fun loadCloudDay() {
        cloudDayJob?.cancel()
        val date = _uiState.value.date
        val settings = _uiState.value.cloud.settings
        if (settings == null || (!settings.enabled && settings.storedDays == 0)) {
            updateCloud { it.copy(day = if (settings == null) CloudDayState.Unknown else CloudDayState.None) }
            return
        }
        cloudDayJob = viewModelScope.launch {
            updateCloudFor(date) { it.copy(day = CloudDayState.Loading) }
            val day = try {
                support.healthSync.getCloudHealthDay(accountKey, date)?.let { CloudDayState.Stored(it) } ?: CloudDayState.None
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                CloudDayState.Failed(messageFor(error))
            }
            updateCloudFor(date) { it.copy(day = day) }
        }
    }

    fun requestEnable() = updateCloud { it.copy(confirm = CloudConfirm.ENABLE, message = null, error = null) }

    fun requestDeleteDay() = updateCloud {
        if (it.day is CloudDayState.Stored) it.copy(confirm = CloudConfirm.DELETE_DAY, message = null, error = null) else it
    }

    fun requestDeleteAll() = updateCloud { it.copy(confirm = CloudConfirm.DELETE_ALL, message = null, error = null) }

    fun dismissConfirm() = updateCloud { it.copy(confirm = null) }

    fun confirmEnable() = setUploadEnabled(true)

    /** Stops future uploads; summaries already stored stay until deleted below. */
    fun disableUpload() = setUploadEnabled(false)

    private fun setUploadEnabled(enabled: Boolean) = cloudAction(CloudAction.TOGGLE) {
        val settings = support.healthSync.setHealthSyncEnabled(accountKey, enabled)
        support.settingsCache.writeSettings(accountKey, settings)
        updateCloud {
            it.copy(
                settings = settings,
                loadError = null,
                message = if (enabled) {
                    "已开启。只有你点“上传这一天的汇总”时才会上传，不会在后台自动上传"
                } else {
                    "已关闭上传。云端已保存的 ${settings.storedDays} 天汇总仍然保留，可在下方删除"
                },
            )
        }
        loadCloudDay()
    }

    /**
     * Uploads one daily aggregate built from [readings] (the Health Connect values on screen, read for
     * the local day [readingsDate] in [readingsZone]). Only called from the owner's tap while the
     * screen is in front; there is no queue and no retry. Readings of any other day than the one
     * selected are refused, and the summary is labelled with the zone the readings were taken in,
     * so a time-zone change since the screen opened cannot mislabel it.
     */
    fun upload(readingsDate: LocalDate, readingsZone: ZoneId, readings: Collection<HealthReading>) {
        val date = _uiState.value.date
        if (!_uiState.value.cloud.enabled) return
        if (readingsDate != date) {
            updateCloud { it.copy(error = "健康数据还在读取这一天，请稍候再上传") }
            return
        }
        val timezone = HealthDailyAggregate.uploadTimezone(readingsZone)
        if (timezone == null) {
            updateCloud { it.copy(error = "设备时区不是标准地区时区（如 Asia/Shanghai），无法按日上传。请在系统设置中选择地区时区") }
            return
        }
        val aggregate = HealthDailyAggregate.from(date, timezone, readings)
        if (aggregate == null) {
            updateCloud { it.copy(error = "这一天没有可上传的健康汇总。请先在上方授权并读取 Health Connect 数据") }
            return
        }
        cloudAction(CloudAction.UPLOAD, date) {
            val result = support.healthSync.uploadHealthDay(accountKey, aggregate)
            val stored = result.days.first { it.date == date }
            updateCloudFor(date) {
                it.copy(
                    day = CloudDayState.Stored(stored),
                    timezoneConflict = false,
                    message = "已上传 $date 的每日汇总（${aggregate.fields().size} 项指标）",
                )
            }
            refreshSettings(showError = false)
        }
    }

    fun confirmDeleteDay() {
        val date = _uiState.value.date
        val stored = (_uiState.value.cloud.day as? CloudDayState.Stored)?.day ?: return
        cloudAction(CloudAction.DELETE_DAY, date) {
            try {
                support.healthSync.deleteCloudHealthDay(accountKey, date, stored.id)
            } catch (_: CompanionApiException.NotFound) {
                // Already deleted elsewhere: the day is gone either way.
            }
            updateCloudFor(date) {
                it.copy(day = CloudDayState.None, timezoneConflict = false, message = "已删除 $date 的云端健康汇总")
            }
            refreshSettings(showError = false)
        }
    }

    fun confirmDeleteAll() = cloudAction(CloudAction.DELETE_ALL) {
        val count = support.healthSync.deleteAllCloudHealth(accountKey, disable = true)
        refreshSettings(showError = false)
        updateCloud {
            val settings = it.settings?.copy(enabled = false, storedDays = 0, latestDate = null, lastSyncedAt = null)
            it.copy(
                settings = settings,
                day = CloudDayState.None,
                timezoneConflict = false,
                message = "已删除全部 $count 天云端健康汇总，并关闭上传",
            )
        }
        _uiState.value.cloud.settings?.let { support.settingsCache.writeSettings(accountKey, it) }
    }

    /**
     * Runs one cloud action at a time. [day] is the day the action is about (upload or delete of that
     * day): its outcome and errors are shown only on that day, never on another day selected while
     * the request was running. Account-wide actions pass null.
     */
    private fun cloudAction(action: CloudAction, day: LocalDate? = null, block: suspend () -> Unit) {
        if (_uiState.value.cloud.busy != null) return
        updateCloud { it.copy(busy = action, confirm = null, message = null, error = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                onCloudError(error, day)
            } finally {
                updateCloud { it.copy(busy = null) }
            }
        }
    }

    private suspend fun onCloudError(error: Exception, day: LocalDate?) {
        val show: (change: (CloudSectionState) -> CloudSectionState) -> Unit =
            if (day == null) ::updateCloud else { change -> updateCloudFor(day, change) }
        val code = (error as? CompanionApiException)?.conflictCode()
        when (code) {
            HEALTH_SYNC_DISABLED -> {
                show { it.copy(error = "云端保存已在其他设备或网页关闭，请重新开启后再上传") }
                refreshSettings(showError = false)
            }
            HEALTH_SYNC_TIMEZONE_CONFLICT -> show {
                it.copy(
                    timezoneConflict = true,
                    error = "这一天已按其他时区上传过，不能跨时区合并。可先删除这一天的云端汇总，再按当前时区上传",
                )
            }
            HEALTH_SYNC_DAY_STALE -> {
                show { it.copy(error = "这一天的云端汇总刚刚发生变化，已重新读取，请确认后再删除") }
                if (day == null || day == _uiState.value.date) loadCloudDay()
            }
            else -> show { it.copy(error = messageFor(error)) }
        }
    }

    private fun updateCloud(change: (CloudSectionState) -> CloudSectionState) {
        _uiState.update { it.copy(cloud = change(it.cloud)) }
    }

    private fun updateCloudFor(date: LocalDate, change: (CloudSectionState) -> CloudSectionState) {
        _uiState.update { if (it.date == date) it.copy(cloud = change(it.cloud)) else it }
    }

    // endregion

    companion object {
        const val PERSIST_DEBOUNCE_MS = 400L
        const val HEALTH_SYNC_DISABLED = "HEALTH_SYNC_DISABLED"
        const val HEALTH_SYNC_TIMEZONE_CONFLICT = "HEALTH_SYNC_TIMEZONE_CONFLICT"
        const val HEALTH_SYNC_DAY_STALE = "HEALTH_SYNC_DAY_STALE"
        const val STALE_DRAFT_MESSAGE = "已恢复本机草稿，但这一天的记录已在其他页面或设备更新，草稿不会自动覆盖它"
        const val QUEUED_DRAFT_MESSAGE = "上次保存未完成，内容保存在本机；联网后会自动重试"

        fun messageFor(error: Throwable): String = when (error) {
            is CompanionApiException -> error.message
            is OwnerAccountMismatchException -> error.message.orEmpty()
            else -> "操作失败，请稍后重试"
        }

        fun factory(accountKey: String, support: DailyHealthSupport): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    DailyHealthViewModel(accountKey, support) as T
            }
    }
}
