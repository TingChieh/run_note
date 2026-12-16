package com.tingchieh.runnote.ui.strength

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.recording.FlushResult
import com.tingchieh.runnote.strength.ExerciseInput
import com.tingchieh.runnote.strength.SetField
import com.tingchieh.runnote.strength.SetInput
import com.tingchieh.runnote.strength.StrengthEditor
import com.tingchieh.runnote.strength.StrengthEditorState
import com.tingchieh.runnote.strength.StrengthExerciseOption
import com.tingchieh.runnote.strength.StrengthFormException
import com.tingchieh.runnote.strength.StrengthLastPerformance
import com.tingchieh.runnote.strength.StrengthMeasure
import com.tingchieh.runnote.strength.StrengthPeriodTotals
import com.tingchieh.runnote.strength.StrengthQueueState
import com.tingchieh.runnote.strength.StrengthRemote
import com.tingchieh.runnote.strength.StrengthSessionSnapshot
import com.tingchieh.runnote.strength.StrengthSessionStore
import com.tingchieh.runnote.strength.StrengthSetDraft
import com.tingchieh.runnote.strength.StrengthStore
import com.tingchieh.runnote.strength.StrengthTemplate
import com.tingchieh.runnote.strength.StrengthTemplateException
import com.tingchieh.runnote.strength.StrengthTemplateExercise
import com.tingchieh.runnote.strength.StrengthUploader
import com.tingchieh.runnote.strength.StrengthWorkoutDetail
import com.tingchieh.runnote.strength.StrengthWorkoutSummary
import com.tingchieh.runnote.strength.resolveIanaTimezone
import com.tingchieh.runnote.ui.companion.Loadable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** Everything the strength screens need from the app; tests pass fakes. */
class StrengthSupport(
    val remote: StrengthRemote,
    val uploader: StrengthUploader,
    val store: StrengthStore,
    val sessions: StrengthSessionStore,
    val isOnline: () -> Boolean,
    val networkAvailable: Flow<Unit>,
    /** Read on every use so "today" follows a time-zone change without recreating the screen. */
    val zone: () -> ZoneId = { ZoneId.systemDefault() },
    val wallClock: () -> Long = System::currentTimeMillis,
    val io: CoroutineDispatcher = Dispatchers.IO,
    /** Quiet time before an edit is written to disk; 0 writes at once (tests). */
    val persistDelayMs: Long = 500,
)

data class StrengthDetailState(
    val id: String? = null,
    val content: Loadable<StrengthWorkoutDetail> = Loadable.Loading,
    val deleting: Boolean = false,
    val confirmingDelete: Boolean = false,
    val actionError: String? = null,
)

/** The "存为模板" sheet. [overwriteId] is set once the server said the name is taken. */
data class TemplateSheetState(
    val name: String,
    val saving: Boolean = false,
    val error: String? = null,
    val overwriteId: String? = null,
)

enum class SessionLoad { LOADING, READY, FAILED }

data class StrengthUiState(
    val sessionLoad: SessionLoad = SessionLoad.READY,
    val recent: Loadable<List<StrengthWorkoutSummary>> = Loadable.Loading,
    val queue: StrengthQueueState = StrengthQueueState(),
    val library: List<StrengthExerciseOption> = emptyList(),
    /** The workout in progress, or null when none is. */
    val editor: StrengthEditorState? = null,
    /** When [editor] was last changed, for the "上次的训练未完成" wording after a long pause. */
    val editorUpdatedAtMs: Long = 0L,
    val saving: Boolean = false,
    val isOnline: Boolean = true,
    val templates: List<StrengthTemplate> = emptyList(),
    /** False when the server answered 404 for templates (older than Web 2.10.0). */
    val templatesSupported: Boolean = true,
    val lastPerformance: Map<String, StrengthLastPerformance> = emptyMap(),
    val month: StrengthPeriodTotals? = null,
    val detail: StrengthDetailState = StrengthDetailState(),
    val templateSheet: TemplateSheetState? = null,
    /** One-shot text for a Snackbar; cleared by [StrengthViewModel.consumeMessage]. */
    val message: String? = null,
) {
    val sessionActive: Boolean get() = editor?.hasContent == true
}

/** Editor callbacks, grouped so the screen takes one parameter. */
data class StrengthEditorActions(
    val onPreviousDay: () -> Unit = {},
    val onNextDay: () -> Unit = {},
    val onAddExercise: () -> Unit = {},
    val onRemoveExercise: (Long) -> Unit = {},
    val onMoveExercise: (Long, Int) -> Unit = { _, _ -> },
    val onName: (Long, String) -> Unit = { _, _ -> },
    val onMeasure: (Long, StrengthMeasure) -> Unit = { _, _ -> },
    val onAddSet: (Long) -> Unit = {},
    val onSet: (Long, Int, SetInput) -> Unit = { _, _, _ -> },
    val onStep: (Long, Int, SetField, Int) -> Unit = { _, _, _, _ -> },
    val onRemoveSet: (Long, Int) -> Unit = { _, _ -> },
    val onToggleDone: (Long, Int) -> Unit = { _, _ -> },
    val onToggleWarmup: (Long, Int) -> Unit = { _, _ -> },
    val onFillFromLast: (Long) -> Unit = {},
    val onEffort: (Int?) -> Unit = {},
    val onFinish: () -> Unit = {},
    val onRetrySession: () -> Unit = {},
)

class StrengthViewModel(
    private val accountKey: String,
    private val support: StrengthSupport,
    private val fallbackTimezone: String = "UTC",
) : ViewModel() {
    private val today: LocalDate get() = LocalDate.now(support.zone())
    private val recentRequestId = AtomicLong(0L)
    private val detailRequestId = AtomicLong(0L)
    private val requestedLast = mutableMapOf<String, Any>()
    private val historyWrites = Mutex()
    private var monthRequest = 0L
    private var sessionCreatedAtMs = 0L
    private var openAfterRestore = false
    private var persistJob: Job? = null

    private val _state = MutableStateFlow(StrengthUiState(isOnline = support.isOnline(), sessionLoad = SessionLoad.LOADING))
    val state: StateFlow<StrengthUiState> = _state.asStateFlow()

    /** One-shot signal for the shell to leave the editor after a save was queued. */
    private val _saved = MutableStateFlow(0)
    val saved: StateFlow<Int> = _saved.asStateFlow()

    /** One-shot signal for the shell to leave a detail page after the workout was deleted. */
    private val _deleted = MutableStateFlow(0)
    val deleted: StateFlow<Int> = _deleted.asStateFlow()

    init {
        viewModelScope.launch {
            support.uploader.state.collect { queue ->
                if (queue.accountKey == accountKey) _state.update { it.copy(queue = queue) }
            }
        }
        viewModelScope.launch {
            support.uploader.uploadedEvents.drop(1).collect {
                loadRecent()
                loadLibrary()
                loadMonth()
            }
        }
        viewModelScope.launch {
            support.networkAvailable.collect {
                updateConnectivity()
                if (_state.value.isOnline) launch { loadAll() }
            }
        }
        restoreSession()
    }

    private fun restoreSession() {
        _state.update { it.copy(sessionLoad = SessionLoad.LOADING) }
        viewModelScope.launch {
            val restored = withContext(support.io) {
                Restored(
                    library = runCatching { support.store.library(accountKey) }.getOrDefault(emptyList()),
                    templates = runCatching { support.store.templates(accountKey) }.getOrDefault(emptyList()),
                    last = runCatching { support.store.lastPerformance(accountKey) }.getOrDefault(emptyMap()),
                    session = runCatching { support.sessions.load(accountKey) },
                )
            }
            val snapshot = restored.session.getOrNull()
            val editor = snapshot?.toEditor()
            val failed = restored.session.isFailure || (snapshot != null && editor == null)
            sessionCreatedAtMs = snapshot?.createdAtMs ?: 0L
            _state.update { current ->
                current.copy(
                    library = current.library.ifEmpty { restored.library },
                    templates = current.templates.ifEmpty { restored.templates },
                    lastPerformance = restored.last + current.lastPerformance,
                    sessionLoad = if (failed) SessionLoad.FAILED else SessionLoad.READY,
                    editor = editor,
                    editorUpdatedAtMs = snapshot?.updatedAtMs ?: 0L,
                )
            }
            if (!failed && openAfterRestore) onEditorOpened()
            support.uploader.refresh(accountKey)
            refreshData()
        }
    }

    private class Restored(
        val library: List<StrengthExerciseOption>,
        val templates: List<StrengthTemplate>,
        val last: Map<String, StrengthLastPerformance>,
        val session: Result<StrengthSessionSnapshot?>,
    )

    fun refresh() {
        when (_state.value.sessionLoad) {
            SessionLoad.LOADING -> return
            SessionLoad.FAILED -> restoreSession()
            SessionLoad.READY -> refreshData()
        }
    }

    private fun updateConnectivity() {
        val online = support.isOnline()
        if (!online) monthRequest++
        _state.update { it.copy(isOnline = online, month = if (online) it.month else null) }
    }

    private fun refreshData() {
        updateConnectivity()
        viewModelScope.launch {
            val result = support.uploader.flush(accountKey)
            if (result == FlushResult.UPLOADED || result == FlushResult.PARTIAL) {
                loadRecent()
                loadLibrary()
                loadMonth()
            }
        }
        viewModelScope.launch { loadAll() }
    }

    private suspend fun loadAll() {
        loadRecent()
        loadLibrary()
        loadTemplates()
        loadMonth()
        requestLastPerformance()
    }

    fun retryUpload(key: String) {
        viewModelScope.launch {
            support.uploader.flush(accountKey, force = true, onlyKey = key)
            loadRecent()
        }
    }

    fun discardUpload(key: String) {
        viewModelScope.launch { support.uploader.discard(accountKey, key) }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    // --- the workout in progress ---------------------------------------------------------

    /** Starts an empty workout, replacing any in progress (the screen asks first). */
    fun startBlank() = start(StrengthEditor.new(today, UUID.randomUUID().toString()))

    fun startTemplate(template: StrengthTemplate) =
        start(StrengthEditor.fromTemplate(today, UUID.randomUUID().toString(), template))

    private fun start(editor: StrengthEditorState) {
        if (_state.value.sessionLoad != SessionLoad.READY || _state.value.saving) return
        sessionCreatedAtMs = support.wallClock()
        _state.update { it.copy(editor = editor, editorUpdatedAtMs = sessionCreatedAtMs) }
        onEditorChanged()
    }

    @Synchronized
    fun discardSession() {
        if (_state.value.sessionLoad != SessionLoad.READY) return
        persistJob?.cancel()
        _state.update { it.copy(editor = null) }
        runCatching { support.sessions.clear(accountKey) }
    }

    /** Opening the editor with nothing in progress starts a blank workout; an untouched one moves to today. */
    fun onEditorOpened() {
        // Navigation can restore this destination before the account snapshot has been read.
        openAfterRestore = _state.value.sessionLoad != SessionLoad.READY
        if (openAfterRestore) return
        val current = _state.value.editor
        when {
            current == null -> startBlank()
            !current.hasContent && current.date != today -> _state.update { it.copy(editor = current.copy(date = today)) }
        }
    }

    val editorActions = StrengthEditorActions(
        onPreviousDay = { edit { StrengthEditor.setDate(it, it.date.minusDays(1), today) } },
        onNextDay = { edit { StrengthEditor.setDate(it, it.date.plusDays(1), today) } },
        onAddExercise = { edit(StrengthEditor::addExercise) },
        onRemoveExercise = { key -> edit { StrengthEditor.removeExercise(it, key) } },
        onMoveExercise = { key, delta -> edit { StrengthEditor.moveExercise(it, key, delta) } },
        onName = { key, name -> edit { StrengthEditor.setName(it, key, name, _state.value.library) } },
        onMeasure = { key, measure -> edit { StrengthEditor.setMeasure(it, key, measure) } },
        onAddSet = { key -> edit { StrengthEditor.addSet(it, key) } },
        onSet = { key, index, input -> edit { StrengthEditor.updateSet(it, key, index, input) } },
        onStep = { key, index, field, steps -> edit { StrengthEditor.step(it, key, index, field, steps) } },
        onRemoveSet = { key, index -> edit { StrengthEditor.removeSet(it, key, index) } },
        onToggleDone = { key, index -> edit { StrengthEditor.toggleDone(it, key, index) } },
        onToggleWarmup = { key, index -> edit { StrengthEditor.toggleWarmup(it, key, index) } },
        onFillFromLast = { key -> fillFromLast(key) },
        onEffort = { value -> edit { StrengthEditor.setEffort(it, value) } },
        onFinish = ::finish,
        onRetrySession = ::refresh,
    )

    private fun fillFromLast(key: Long) {
        val exerciseId = _state.value.editor?.exercises?.firstOrNull { it.key == key }?.exerciseId ?: return
        val last = _state.value.lastPerformance[exerciseId] ?: return
        edit { StrengthEditor.fillFromLast(it, key, last) }
    }

    /** Writes the workout in progress now; the screen calls this when the app leaves the front. */
    fun persistNow() {
        persistJob?.cancel()
        persistSnapshot()
    }

    @Synchronized
    private fun persistSnapshot() {
        val state = _state.value
        if (state.sessionLoad != SessionLoad.READY) return
        val editor = state.editor
        runCatching {
            if (editor == null || !editor.hasContent) {
                support.sessions.clear(accountKey)
            } else {
                support.sessions.save(
                    StrengthSessionSnapshot.of(accountKey, editor, sessionCreatedAtMs, state.editorUpdatedAtMs),
                )
            }
        }
    }

    private fun finish() {
        if (_state.value.saving) return
        val editor = _state.value.editor ?: return
        val timezone = resolveIanaTimezone(support.zone(), fallbackTimezone)
        val draft = StrengthEditor.toDraft(editor, timezone).getOrElse { error ->
            if (error is StrengthFormException) edit { StrengthEditor.withErrors(it, error) }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val queued = support.uploader.enqueue(accountKey, draft)
            if (!queued) {
                _state.update { current ->
                    current.copy(saving = false, editor = current.editor?.copy(formError = "无法在本机保存，请检查存储空间后重试"))
                }
                return@launch
            }
            rememberAsLast(editor, draft.workoutDate)
            discardSession()
            _state.update { it.copy(saving = false) }
            _saved.update { it + 1 }
            val result = support.uploader.flush(accountKey)
            if (result == FlushResult.UPLOADED || result == FlushResult.PARTIAL) {
                loadRecent()
                loadLibrary()
                loadMonth()
            }
        }
    }

    /** This workout's ticked sets become "上次" for its library exercises, before the upload lands. */
    private suspend fun rememberAsLast(editor: StrengthEditorState, date: String) {
        val updates = editor.exercises.mapNotNull { exercise ->
            val id = exercise.exerciseId ?: return@mapNotNull null
            val sets = StrengthEditor.doneSets(exercise)
            if (sets.isEmpty()) null else id to StrengthLastPerformance(workoutDate = date, sets = sets)
        }
        if (updates.isEmpty()) return
        updates.forEach { (id, _) -> requestedLast[id] = Any() }
        _state.update { it.copy(lastPerformance = it.lastPerformance + updates) }
        historyWrites.withLock {
            withContext(support.io) {
                updates.forEach { (id, value) -> runCatching { support.store.saveLastPerformance(accountKey, id, value) } }
            }
        }
    }

    private inline fun edit(transform: (StrengthEditorState) -> StrengthEditorState) {
        val before = _state.value.editor ?: return
        val after = transform(before)
        if (after == before) return
        _state.update { it.copy(editor = after, editorUpdatedAtMs = support.wallClock()) }
        onEditorChanged()
    }

    private fun onEditorChanged() {
        schedulePersist()
        viewModelScope.launch { requestLastPerformance() }
    }

    private fun schedulePersist() {
        persistJob?.cancel()
        if (support.persistDelayMs <= 0) {
            persistNow()
            return
        }
        persistJob = viewModelScope.launch {
            delay(support.persistDelayMs)
            withContext(support.io) { persistSnapshot() }
        }
    }

    // --- templates ------------------------------------------------------------------------

    fun deleteTemplate(id: String) {
        viewModelScope.launch {
            try {
                support.remote.deleteStrengthTemplate(accountKey, id)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: CompanionApiException.NotFound) {
                // Already gone elsewhere: drop it here too.
            } catch (ex: Exception) {
                _state.update { it.copy(message = ex.message ?: "暂时无法删除模板") }
                return@launch
            }
            val remaining = _state.value.templates.filterNot { it.id == id }
            withContext(support.io) { runCatching { support.store.saveTemplates(accountKey, remaining) } }
            _state.update { it.copy(templates = remaining, message = "已删除模板") }
            loadTemplates()
        }
    }

    fun openTemplateSheet() {
        val detail = (_state.value.detail.content as? Loadable.Content)?.data ?: return
        _state.update { it.copy(templateSheet = TemplateSheetState(name = clipCodePoints(detail.title.trim(), TEMPLATE_NAME_MAX))) }
    }

    fun onTemplateName(name: String) {
        _state.update { current ->
            current.copy(templateSheet = current.templateSheet?.copy(name = clipCodePoints(name, TEMPLATE_NAME_MAX), error = null, overwriteId = null))
        }
    }

    fun dismissTemplateSheet() {
        _state.update { it.copy(templateSheet = null) }
    }

    fun saveTemplate() {
        val sheet = _state.value.templateSheet ?: return
        if (sheet.saving) return
        val detail = (_state.value.detail.content as? Loadable.Content)?.data ?: return
        val name = sheet.name.trim()
        if (name.isEmpty()) {
            _state.update { it.copy(templateSheet = sheet.copy(error = "请填写模板名称")) }
            return
        }
        val exercises = detail.exercises.map { exercise ->
            StrengthTemplateExercise(
                exerciseId = exercise.exerciseId,
                name = exercise.name,
                measure = exercise.measure,
                sets = exercise.sets.map { set ->
                    StrengthSetDraft(set.weightKg, set.reps, set.durationSeconds, set.isWarmup)
                },
            )
        }
        // This exact sheet belongs to one save attempt. Dismissing or reopening replaces it.
        val savingSheet = sheet.copy(saving = true, error = null)
        _state.update { it.copy(templateSheet = savingSheet) }
        viewModelScope.launch {
            val outcome = try {
                val saved = if (sheet.overwriteId != null) {
                    support.remote.replaceStrengthTemplate(accountKey, sheet.overwriteId, name, exercises)
                } else {
                    support.remote.createStrengthTemplate(accountKey, name, exercises)
                }
                Result.success(saved)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Result.failure(ex)
            }
            outcome.fold(
                onSuccess = { saved ->
                    val templates = (_state.value.templates.filterNot { it.id == saved.id } + saved)
                        .sortedBy { it.name.lowercase(Locale.ROOT) }
                    withContext(support.io) { runCatching { support.store.saveTemplates(accountKey, templates) } }
                    _state.update {
                        it.copy(
                            templates = templates,
                            templateSheet = it.templateSheet.takeUnless { active -> active === savingSheet },
                            message = if (sheet.overwriteId != null) "已覆盖模板「${saved.name}」" else "已存为模板「${saved.name}」",
                        )
                    }
                },
                onFailure = { error -> onTemplateSaveFailed(savingSheet, name, error) },
            )
        }
    }

    private suspend fun onTemplateSaveFailed(sheet: TemplateSheetState, name: String, error: Throwable) {
        if (_state.value.templateSheet !== sheet) return
        val code = (error as? StrengthTemplateException)?.code
        // POST checks the limit before checking names. PUT can still replace a template at capacity.
        val existing = if (code == TEMPLATE_NAME_TAKEN || code == TEMPLATE_LIMIT) {
            try {
                support.remote.strengthTemplates(accountKey).firstOrNull {
                    it.name.trim().lowercase(Locale.ROOT) == name.lowercase(Locale.ROOT)
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                null
            }
        } else null
        val message = when {
            existing != null -> "已有同名模板，覆盖后会替换它的全部动作"
            code == TEMPLATE_NAME_TAKEN -> "已有同名模板，请换个名称"
            code == TEMPLATE_LIMIT -> "模板已达 50 个上限，请先删除不用的模板"
            error is CompanionApiException.NotFound && sheet.overwriteId != null -> "要覆盖的模板已被删除，请重新保存"
            else -> error.message ?: "暂时无法保存模板"
        }
        val overwriteId = when {
            code == TEMPLATE_NAME_TAKEN || code == TEMPLATE_LIMIT -> existing?.id
            error is CompanionApiException.NotFound -> null
            else -> sheet.overwriteId
        }
        _state.update {
            if (it.templateSheet !== sheet) it
            else it.copy(templateSheet = sheet.copy(saving = false, error = message, overwriteId = overwriteId))
        }
    }

    // --- detail ---------------------------------------------------------------------------

    fun openDetail(id: String) {
        if (_state.value.detail.id == id && _state.value.detail.content is Loadable.Content) return
        _state.update { it.copy(detail = StrengthDetailState(id = id), templateSheet = null) }
        viewModelScope.launch { loadDetail(id) }
    }

    fun retryDetail() {
        val id = _state.value.detail.id ?: return
        _state.update { it.copy(detail = it.detail.copy(content = Loadable.Loading)) }
        viewModelScope.launch { loadDetail(id) }
    }

    private suspend fun loadDetail(id: String) {
        val requestId = detailRequestId.incrementAndGet()
        if (!support.isOnline()) {
            _state.update { it.copy(detail = it.detail.copy(content = Loadable.Error("离线中，连网后查看训练详情"))) }
            return
        }
        val result = try {
            Result.success(support.remote.strengthWorkout(accountKey, id))
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            Result.failure(ex)
        }
        if (detailRequestId.get() != requestId || _state.value.detail.id != id) return
        _state.update { current ->
            current.copy(
                detail = current.detail.copy(
                    content = result.fold(
                        onSuccess = { Loadable.Content(it) },
                        onFailure = { error ->
                            Loadable.Error(
                                if (error is CompanionApiException.NotFound) "这次训练不存在或已删除" else error.message ?: "暂时无法读取训练详情",
                            )
                        },
                    ),
                ),
            )
        }
    }

    fun requestDeleteWorkout() {
        if (_state.value.detail.content !is Loadable.Content) return
        _state.update { it.copy(detail = it.detail.copy(confirmingDelete = true, actionError = null)) }
    }

    fun cancelDeleteWorkout() {
        _state.update { it.copy(detail = it.detail.copy(confirmingDelete = false)) }
    }

    fun deleteWorkout() {
        val detail = _state.value.detail
        val id = detail.id ?: return
        val workout = (detail.content as? Loadable.Content)?.data ?: return
        if (detail.deleting || !detail.confirmingDelete) return
        _state.update { it.copy(detail = it.detail.copy(deleting = true, confirmingDelete = false, actionError = null)) }
        viewModelScope.launch {
            val error = try {
                support.remote.deleteStrengthWorkout(accountKey, id)
                null
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: CompanionApiException.NotFound) {
                null
            } catch (ex: Exception) {
                ex.message ?: "暂时无法删除，请稍后重试"
            }
            if (error != null) {
                _state.update {
                    if (it.detail.id != id) it
                    else it.copy(detail = it.detail.copy(deleting = false, actionError = error))
                }
                return@launch
            }
            val affected = workout.exercises.mapTo(mutableSetOf()) { it.exerciseId }
            requestedLast.keys.removeAll(affected)
            val stillViewing = _state.value.detail.id == id
            _state.update { current ->
                val recent = (current.recent as? Loadable.Content)?.data?.filterNot { it.id == id }
                current.copy(
                    detail = if (stillViewing) StrengthDetailState() else current.detail,
                    templateSheet = if (stillViewing) null else current.templateSheet,
                    lastPerformance = current.lastPerformance - affected,
                    recent = recent?.let { Loadable.Content(it) } ?: current.recent,
                    message = "已删除这次训练",
                )
            }
            if (stillViewing) _deleted.update { it + 1 }
            historyWrites.withLock {
                withContext(support.io) {
                    affected.forEach { id -> runCatching { support.store.saveLastPerformance(accountKey, id, null) } }
                }
            }
            requestLastPerformance()
            loadRecent()
            loadMonth()
        }
    }

    // --- loading --------------------------------------------------------------------------

    private suspend fun loadRecent() {
        updateConnectivity()
        if (!_state.value.isOnline) {
            if (_state.value.recent !is Loadable.Content) {
                _state.update { it.copy(recent = Loadable.Error("离线中，连网后显示最近训练")) }
            }
            return
        }
        val requestId = recentRequestId.incrementAndGet()
        val result = try {
            Result.success(support.remote.listStrengthWorkouts(accountKey, RECENT_LIMIT))
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            Result.failure(ex)
        }
        if (recentRequestId.get() != requestId) return
        _state.update { current ->
            result.fold(
                onSuccess = { current.copy(recent = Loadable.Content(it)) },
                onFailure = { error ->
                    if (current.recent is Loadable.Content) current
                    else current.copy(recent = Loadable.Error(error.message ?: "暂时无法读取最近训练"))
                },
            )
        }
    }

    private suspend fun loadLibrary() {
        if (!support.isOnline()) return
        val options = try {
            support.remote.strengthExerciseLibrary(accountKey)
        } catch (ex: CancellationException) {
            throw ex
        } catch (_: Exception) {
            return
        }
        withContext(support.io) { runCatching { support.store.saveLibrary(accountKey, options) } }
        _state.update { current ->
            // Re-resolve typed names so a measure (and id) learned from the fresh library applies right away.
            val editor = current.editor?.let { editor ->
                editor.exercises.fold(editor) { acc, exercise: ExerciseInput ->
                    if (exercise.name.isBlank() || exercise.fromTemplate) acc
                    else StrengthEditor.setName(acc, exercise.key, exercise.name, options)
                }.copy(formError = editor.formError, errors = editor.errors)
            }
            current.copy(library = options, editor = editor)
        }
        requestLastPerformance()
    }

    private suspend fun loadTemplates() {
        if (!support.isOnline()) return
        val templates = try {
            support.remote.strengthTemplates(accountKey)
        } catch (ex: CancellationException) {
            throw ex
        } catch (_: CompanionApiException.NotFound) {
            _state.update { it.copy(templatesSupported = false, templates = emptyList()) }
            return
        } catch (_: Exception) {
            return
        }
        withContext(support.io) { runCatching { support.store.saveTemplates(accountKey, templates) } }
        _state.update { it.copy(templates = templates, templatesSupported = true) }
    }

    private suspend fun loadMonth() {
        val request = ++monthRequest
        if (!support.isOnline()) {
            updateConnectivity()
            return
        }
        val end = today
        val totals = try {
            support.remote.strengthTotals(accountKey, end.withDayOfMonth(1), end)
        } catch (ex: CancellationException) {
            throw ex
        } catch (_: Exception) {
            null
        }
        if (request == monthRequest && support.isOnline()) _state.update { it.copy(month = totals) }
    }

    /** Each library exercise in the form is looked up once per screen; the cache answers offline. */
    private suspend fun requestLastPerformance() {
        if (!support.isOnline()) return
        val ids = _state.value.editor?.exercises?.mapNotNull { it.exerciseId }.orEmpty()
        for (id in ids.distinct()) {
            if (id in requestedLast) continue
            // Ignore replies that predate a save, deletion or a new lookup for this exercise.
            val token = Any()
            requestedLast[id] = token
            val value = try {
                support.remote.strengthLastPerformance(accountKey, id)
            } catch (ex: CancellationException) {
                requestedLast.remove(id, token)
                throw ex
            } catch (_: Exception) {
                requestedLast.remove(id, token)
                continue
            }
            historyWrites.withLock {
                if (requestedLast[id] !== token) return@withLock
                _state.update {
                    val history = if (value == null) it.lastPerformance - id else it.lastPerformance + (id to value)
                    it.copy(lastPerformance = history)
                }
                withContext(support.io) { runCatching { support.store.saveLastPerformance(accountKey, id, value) } }
            }
        }
    }

    override fun onCleared() {
        if (persistJob?.isActive == true) persistNow()
        super.onCleared()
    }

    companion object {
        const val RECENT_LIMIT = 20
        const val TEMPLATE_NAME_MAX = 60
        const val TEMPLATE_NAME_TAKEN = "STRENGTH_TEMPLATE_NAME_TAKEN"
        const val TEMPLATE_LIMIT = "STRENGTH_TEMPLATE_LIMIT"

        fun factory(
            accountKey: String,
            support: StrengthSupport,
            fallbackTimezone: String = "UTC",
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    StrengthViewModel(accountKey, support, fallbackTimezone) as T
            }

        private fun clipCodePoints(text: String, max: Int): String {
            if (text.codePointCount(0, text.length) <= max) return text
            return text.substring(0, text.offsetByCodePoints(0, max))
        }
    }
}
