package com.tingchieh.runnote.ui.strength

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.recording.FlushResult
import com.tingchieh.runnote.strength.ExerciseInput
import com.tingchieh.runnote.strength.SetInput
import com.tingchieh.runnote.strength.StrengthEditor
import com.tingchieh.runnote.strength.StrengthEditorState
import com.tingchieh.runnote.strength.StrengthExerciseOption
import com.tingchieh.runnote.strength.StrengthFormException
import com.tingchieh.runnote.strength.StrengthMeasure
import com.tingchieh.runnote.strength.StrengthQueueState
import com.tingchieh.runnote.strength.StrengthRemote
import com.tingchieh.runnote.strength.StrengthStore
import com.tingchieh.runnote.strength.StrengthUploader
import com.tingchieh.runnote.strength.StrengthWorkoutSummary
import com.tingchieh.runnote.strength.resolveIanaTimezone
import com.tingchieh.runnote.ui.companion.Loadable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** Everything the strength screens need from the app; tests pass fakes. */
class StrengthSupport(
    val remote: StrengthRemote,
    val uploader: StrengthUploader,
    val store: StrengthStore,
    val isOnline: () -> Boolean,
    val networkAvailable: Flow<Unit>,
    /** Read on every use so "today" follows a time-zone change without recreating the screen. */
    val zone: () -> ZoneId = { ZoneId.systemDefault() },
    val wallClock: () -> Long = System::currentTimeMillis,
    val io: CoroutineDispatcher = Dispatchers.IO,
)

data class StrengthUiState(
    val recent: Loadable<List<StrengthWorkoutSummary>> = Loadable.Loading,
    val queue: StrengthQueueState = StrengthQueueState(),
    val library: List<StrengthExerciseOption> = emptyList(),
    val editor: StrengthEditorState,
    val saving: Boolean = false,
    val isOnline: Boolean = true,
)

/** Editor callbacks, grouped so the screen takes one parameter instead of nine. */
data class StrengthEditorActions(
    val onPreviousDay: () -> Unit = {},
    val onNextDay: () -> Unit = {},
    val onAddExercise: () -> Unit = {},
    val onRemoveExercise: (Long) -> Unit = {},
    val onName: (Long, String) -> Unit = { _, _ -> },
    val onMeasure: (Long, StrengthMeasure) -> Unit = { _, _ -> },
    val onAddSet: (Long) -> Unit = {},
    val onSet: (Long, Int, SetInput) -> Unit = { _, _, _ -> },
    val onRemoveSet: (Long, Int) -> Unit = { _, _ -> },
    val onSave: () -> Unit = {},
)

class StrengthViewModel(
    private val accountKey: String,
    private val support: StrengthSupport,
    private val fallbackTimezone: String = "UTC",
) : ViewModel() {
    private val today: LocalDate get() = LocalDate.now(support.zone())
    private val recentRequestId = AtomicLong(0L)

    private val _state = MutableStateFlow(
        StrengthUiState(editor = StrengthEditor.new(today), isOnline = support.isOnline()),
    )
    val state: StateFlow<StrengthUiState> = _state.asStateFlow()

    /** One-shot signal for the shell to leave the editor after a save was queued. */
    private val _saved = MutableStateFlow(0)
    val saved: StateFlow<Int> = _saved.asStateFlow()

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
            }
        }
        viewModelScope.launch {
            support.networkAvailable.collect {
                _state.update { it.copy(isOnline = support.isOnline()) }
                loadRecent()
                loadLibrary()
            }
        }
        viewModelScope.launch {
            val cached = withContext(support.io) { runCatching { support.store.library(accountKey) }.getOrDefault(emptyList()) }
            if (_state.value.library.isEmpty()) _state.update { it.copy(library = cached) }
            support.uploader.refresh(accountKey)
            refresh()
        }
    }

    fun refresh() {
        _state.update { it.copy(isOnline = support.isOnline()) }
        viewModelScope.launch {
            val result = support.uploader.flush(accountKey)
            if (result == FlushResult.UPLOADED || result == FlushResult.PARTIAL) {
                loadRecent()
                loadLibrary()
            }
        }
        viewModelScope.launch { loadRecent() }
        viewModelScope.launch { loadLibrary() }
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

    val editorActions = StrengthEditorActions(
        onPreviousDay = { edit { StrengthEditor.setDate(it, it.date.minusDays(1), today) } },
        onNextDay = { edit { StrengthEditor.setDate(it, it.date.plusDays(1), today) } },
        onAddExercise = { edit(StrengthEditor::addExercise) },
        onRemoveExercise = { key -> edit { StrengthEditor.removeExercise(it, key) } },
        onName = { key, name -> edit { StrengthEditor.setName(it, key, name, _state.value.library) } },
        onMeasure = { key, measure -> edit { StrengthEditor.setMeasure(it, key, measure) } },
        onAddSet = { key -> edit { StrengthEditor.addSet(it, key) } },
        onSet = { key, index, input -> edit { StrengthEditor.updateSet(it, key, index, input) } },
        onRemoveSet = { key, index -> edit { StrengthEditor.removeSet(it, key, index) } },
        onSave = ::save,
    )

    /** Opening the editor on a later day than the draft's leaves an untouched draft on today. */
    fun onEditorOpened() {
        val current = _state.value.editor
        if (!current.isDirty && current.date != today) _state.update { it.copy(editor = StrengthEditor.new(today)) }
    }

    private fun save() {
        if (_state.value.saving) return
        val timezone = resolveIanaTimezone(support.zone(), fallbackTimezone)
        val draft = StrengthEditor.toDraft(_state.value.editor, UUID.randomUUID().toString(), timezone).getOrElse { error ->
            if (error is StrengthFormException) edit { StrengthEditor.withErrors(it, error) }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val queued = support.uploader.enqueue(accountKey, draft)
            if (!queued) {
                _state.update { it.copy(saving = false, editor = it.editor.copy(formError = "无法在本机保存，请检查存储空间后重试")) }
                return@launch
            }
            _state.update { it.copy(saving = false, editor = StrengthEditor.new(today)) }
            _saved.update { it + 1 }
            val result = support.uploader.flush(accountKey)
            if (result == FlushResult.UPLOADED || result == FlushResult.PARTIAL) {
                loadRecent()
                loadLibrary()
            }
        }
    }

    private suspend fun loadRecent() {
        val online = support.isOnline()
        _state.update { it.copy(isOnline = online) }
        if (!online) {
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
            // Re-resolve typed names so a measure learned from the fresh library applies right away.
            val editor = current.editor.exercises.fold(current.editor) { acc, exercise: ExerciseInput ->
                if (exercise.name.isBlank()) acc else StrengthEditor.setName(acc, exercise.key, exercise.name, options)
            }
            current.copy(library = options, editor = editor.copy(formError = current.editor.formError))
        }
    }

    private inline fun edit(transform: (StrengthEditorState) -> StrengthEditorState) {
        _state.update { it.copy(editor = transform(it.editor)) }
    }

    companion object {
        const val RECENT_LIMIT = 20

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
    }
}
