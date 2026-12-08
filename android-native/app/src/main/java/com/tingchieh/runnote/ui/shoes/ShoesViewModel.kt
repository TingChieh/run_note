package com.tingchieh.runnote.ui.shoes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.ui.companion.Loadable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

data class ShoeLists(
    val active: List<ShoeItem> = emptyList(),
    val retired: List<ShoeItem> = emptyList(),
) {
    val isEmpty: Boolean
        get() = active.isEmpty() && retired.isEmpty()

    /** Places a server-confirmed shoe in the list its status belongs to. */
    fun with(shoe: ShoeItem): ShoeLists {
        val target = if (shoe.isRetired) retired else active
        val index = target.indexOfFirst { it.id == shoe.id }
        val placed = if (index >= 0) {
            target.toMutableList().apply { set(index, shoe) }
        } else {
            listOf(shoe) + target
        }
        return if (shoe.isRetired) {
            ShoeLists(active = active.filterNot { it.id == shoe.id }, retired = placed)
        } else {
            ShoeLists(active = placed, retired = retired.filterNot { it.id == shoe.id })
        }
    }

    fun without(shoeId: String): ShoeLists =
        ShoeLists(active.filterNot { it.id == shoeId }, retired.filterNot { it.id == shoeId })
}

data class ShoeDetailState(
    val shoeId: String,
    val shoe: Loadable<ShoeItem> = Loadable.Loading,
    val refreshError: String? = null,
    val isChangingStatus: Boolean = false,
    val isDeleting: Boolean = false,
    val actionError: String? = null,
    val isDeleted: Boolean = false,
) {
    val isBusy: Boolean
        get() = isChangingStatus || isDeleting
}

data class ShoeEditorState(
    /** Null while adding a new shoe. */
    val shoeId: String? = null,
    val form: ShoeForm = ShoeForm(),
    val original: ShoeForm = form,
    val errors: Map<ShoeField, String> = emptyMap(),
    val isSaving: Boolean = false,
    val saveError: String? = null,
) {
    val hasChanges: Boolean
        get() = form != original
}

data class ShoesUiState(
    val lists: Loadable<ShoeLists> = Loadable.Loading,
    val refreshError: String? = null,
    val detail: ShoeDetailState? = null,
    val editor: ShoeEditorState? = null,
)

/**
 * List, detail and editor share one session-scoped model so a confirmed write shows up everywhere.
 * Nothing is applied before the server answers.
 */
class ShoesViewModel(
    private val repository: CompanionRepository,
) : ViewModel() {

    private val listToken = AtomicLong(0L)
    private val detailToken = AtomicLong(0L)
    private val _uiState = MutableStateFlow(ShoesUiState())
    val uiState: StateFlow<ShoesUiState> = _uiState.asStateFlow()

    fun loadLists() {
        val token = listToken.incrementAndGet()
        _uiState.update {
            it.copy(
                lists = if (it.lists is Loadable.Content) it.lists else Loadable.Loading,
                refreshError = null,
            )
        }
        viewModelScope.launch {
            val result = runCatching {
                coroutineScope {
                    val active = async { fetchAll(ShoeStatus.ACTIVE) }
                    val retired = async { fetchAll(ShoeStatus.RETIRED) }
                    ShoeLists(active.await(), retired.await())
                }
            }
            if (listToken.get() != token) return@launch
            _uiState.update { state ->
                result.fold(
                    onSuccess = { state.copy(lists = Loadable.Content(it)) },
                    onFailure = { error ->
                        if (state.lists is Loadable.Content) {
                            state.copy(refreshError = error.userMessage())
                        } else {
                            state.copy(lists = Loadable.Error(error.userMessage()))
                        }
                    },
                )
            }
        }
    }

    private suspend fun fetchAll(status: ShoeStatus): List<ShoeItem> {
        val items = mutableListOf<ShoeItem>()
        while (true) {
            val page = repository.getShoes(status, limit = PAGE_SIZE, offset = items.size)
            items += page.items
            if (!page.hasMore || page.items.isEmpty()) return items
        }
    }

    /** Drops an abandoned form when the shoe pages are entered again. */
    fun resetForm() {
        _uiState.update { if (it.editor?.isSaving == true) it else it.copy(editor = null) }
    }

    fun openShoe(shoeId: String) {
        val current = _uiState.value.detail
        val same = current?.shoeId == shoeId && !current.isDeleted
        if (same && current?.isBusy == true) return
        val token = detailToken.incrementAndGet()
        _uiState.update {
            val detail = if (same && current?.shoe is Loadable.Content) {
                current.copy(refreshError = null, actionError = null)
            } else {
                ShoeDetailState(shoeId)
            }
            it.copy(detail = detail)
        }
        viewModelScope.launch {
            val result = runCatching { repository.getShoe(shoeId) }
            if (detailToken.get() != token) return@launch
            updateDetail(shoeId) { detail ->
                result.fold(
                    onSuccess = { detail.copy(shoe = Loadable.Content(it)) },
                    onFailure = { error ->
                        // A shoe that no longer exists must not stay on screen as if it did.
                        if (detail.shoe is Loadable.Content && error !is CompanionApiException.NotFound) {
                            detail.copy(refreshError = error.userMessage())
                        } else {
                            detail.copy(shoe = Loadable.Error(error.userMessage()))
                        }
                    },
                )
            }
        }
    }

    fun setRetired(retired: Boolean) {
        val detail = _uiState.value.detail ?: return
        if (detail.isBusy || detail.shoe !is Loadable.Content) return
        val shoeId = detail.shoeId
        detailToken.incrementAndGet()
        updateDetail(shoeId) { it.copy(isChangingStatus = true, actionError = null) }
        viewModelScope.launch {
            runCatching { repository.updateShoe(shoeId, retired = retired) }.fold(
                onSuccess = { shoe ->
                    applyConfirmed(shoe)
                    updateDetail(shoeId) { it.copy(isChangingStatus = false) }
                },
                onFailure = { error ->
                    updateDetail(shoeId) {
                        it.copy(
                            isChangingStatus = false,
                            actionError = "${if (retired) "退役" else "重新启用"}失败：${error.userMessage()}",
                        )
                    }
                },
            )
        }
    }

    fun deleteShoe() {
        val detail = _uiState.value.detail ?: return
        if (detail.isBusy || detail.shoe !is Loadable.Content) return
        val shoeId = detail.shoeId
        detailToken.incrementAndGet()
        updateDetail(shoeId) { it.copy(isDeleting = true, actionError = null) }
        viewModelScope.launch {
            runCatching { repository.deleteShoe(shoeId) }.fold(
                onSuccess = {
                    listToken.incrementAndGet()
                    _uiState.update { state ->
                        val lists = (state.lists as? Loadable.Content)?.data
                        state.copy(lists = lists?.let { Loadable.Content(it.without(shoeId)) } ?: state.lists)
                    }
                    updateDetail(shoeId) { it.copy(isDeleting = false, isDeleted = true) }
                    loadLists()
                },
                onFailure = { error ->
                    updateDetail(shoeId) {
                        it.copy(isDeleting = false, actionError = "删除失败：${error.userMessage()}")
                    }
                    // The refusal usually means the activity count on screen is out of date.
                    runCatching { repository.getShoe(shoeId) }.fold(
                        onSuccess = { shoe -> updateDetail(shoeId) { it.copy(shoe = Loadable.Content(shoe)) } },
                        onFailure = { reread ->
                            // Already gone, e.g. an earlier delete whose answer never arrived.
                            if (reread is CompanionApiException.NotFound) {
                                updateDetail(shoeId) { it.copy(shoe = Loadable.Error(reread.userMessage())) }
                                loadLists()
                            }
                        },
                    )
                },
            )
        }
    }

    fun startCreate() {
        _uiState.update { it.copy(editor = ShoeEditorState()) }
    }

    fun startEdit() {
        val shoe = (_uiState.value.detail?.shoe as? Loadable.Content)?.data ?: return
        _uiState.update { it.copy(editor = ShoeEditorState(shoeId = shoe.id, form = ShoeForm.from(shoe))) }
    }

    fun onFormChange(form: ShoeForm) {
        _uiState.update { state ->
            val editor = state.editor ?: return@update state
            if (editor.isSaving) return@update state
            // Once a field has been flagged, keep its message current while the user types.
            val errors = if (editor.errors.isEmpty()) emptyMap() else form.validate()
            state.copy(editor = editor.copy(form = form, errors = errors, saveError = null))
        }
    }

    fun closeEditor() {
        _uiState.update { if (it.editor?.isSaving == true) it else it.copy(editor = null) }
    }

    fun saveEditor() {
        val editor = _uiState.value.editor ?: return
        if (editor.isSaving) return
        val errors = editor.form.validate()
        if (errors.isNotEmpty()) {
            _uiState.update { it.copy(editor = editor.copy(errors = errors)) }
            return
        }
        val draft = editor.form.toDraft()
        _uiState.update { it.copy(editor = editor.copy(errors = emptyMap(), isSaving = true, saveError = null)) }
        viewModelScope.launch {
            runCatching {
                val shoeId = editor.shoeId
                if (shoeId == null) repository.createShoe(draft) else repository.updateShoe(shoeId, draft = draft)
            }.fold(
                onSuccess = { shoe ->
                    _uiState.update { it.copy(editor = null) }
                    applyConfirmed(shoe)
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        state.copy(editor = state.editor?.copy(isSaving = false, saveError = error.userMessage()))
                    }
                },
            )
        }
    }

    private fun applyConfirmed(shoe: ShoeItem) {
        _uiState.update { state ->
            val lists = (state.lists as? Loadable.Content)?.data
            state.copy(lists = lists?.let { Loadable.Content(it.with(shoe)) } ?: state.lists)
        }
        if (_uiState.value.detail?.shoeId == shoe.id) {
            detailToken.incrementAndGet()
            updateDetail(shoe.id) { it.copy(shoe = Loadable.Content(shoe), refreshError = null) }
        }
        // The server owns the ordering.
        loadLists()
    }

    private fun updateDetail(shoeId: String, transform: (ShoeDetailState) -> ShoeDetailState) {
        _uiState.update { state ->
            val detail = state.detail?.takeIf { it.shoeId == shoeId } ?: return@update state
            state.copy(detail = transform(detail))
        }
    }

    companion object {
        private const val PAGE_SIZE = 100

        fun factory(repository: CompanionRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = ShoesViewModel(repository) as T
            }
    }
}

private fun Throwable.userMessage(): String =
    (this as? CompanionApiException)?.message ?: "操作失败，请重试"
