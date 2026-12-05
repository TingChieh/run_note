package com.tingchieh.runnote.wellbeing

import com.tingchieh.runnote.cache.WellbeingDraft
import com.tingchieh.runnote.cache.WellbeingDraftStore
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.OwnerAccountMismatchException
import com.tingchieh.runnote.data.WellbeingRemote
import com.tingchieh.runnote.data.conflictCode
import com.tingchieh.runnote.data.isTransient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

sealed interface WellbeingSaveOutcome {
    data class Saved(val entry: WellbeingEntry) : WellbeingSaveOutcome

    /** Could not reach the server; the draft stays queued and is retried when the app is next in front. */
    data class Queued(val message: String) : WellbeingSaveOutcome

    /** Another device saved this day after the edit began; nothing was overwritten. */
    data class Conflict(val message: String, val server: WellbeingEntry?) : WellbeingSaveOutcome

    /** The server refused the content or date; sending it again would fail the same way. */
    data class Rejected(val message: String) : WellbeingSaveOutcome

    /** Automatic retries of this draft reached [WellbeingSaver.MAX_AUTOMATIC_ATTEMPTS]; it waits for a manual save. */
    data class GaveUp(val message: String) : WellbeingSaveOutcome

    /** Signed out, another account, or similar: nothing else can be sent until that changes. */
    data class Failed(val message: String) : WellbeingSaveOutcome
}

sealed interface WellbeingDeleteOutcome {
    data object Deleted : WellbeingDeleteOutcome
    data class Failed(val message: String) : WellbeingDeleteOutcome
}

/**
 * How a foreground retry of [form] for [date] ended, so a screen showing that day can follow it.
 * A screen whose form differs (edited since) keeps its own state.
 */
data class WellbeingRetryEvent(
    val accountKey: String,
    val date: LocalDate,
    val form: WellbeingForm,
    val outcome: WellbeingSaveOutcome,
)

/**
 * Saves and deletes daily entries, one at a time per process. A save first records the draft as
 * pending, so a process kill during the request loses nothing; the next foreground retry sends the
 * same full replacement again.
 *
 * Retrying is idempotent: the server keys entries by (account, day) and every save carries
 * `based_on`. If a retried save meets ENTRY_CHANGED because its own earlier attempt already
 * landed, the server copy matches the draft and counts as saved; a real conflict never overwrites.
 * Automatic retries stop after [MAX_AUTOMATIC_ATTEMPTS] transient failures, and only run when
 * [flushPending] is called (foreground start or network back), never on a timer.
 */
class WellbeingSaver(
    private val remote: WellbeingRemote,
    private val drafts: WellbeingDraftStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private val _retryEvents = MutableSharedFlow<WellbeingRetryEvent>(extraBufferCapacity = 8)
    val retryEvents: SharedFlow<WellbeingRetryEvent> = _retryEvents.asSharedFlow()

    /**
     * [overwrite] drops the write guard: only for the owner's explicit "keep my version" after a
     * conflict was shown.
     */
    suspend fun save(
        accountKey: String,
        date: LocalDate,
        form: WellbeingForm,
        payload: WellbeingPayload,
        base: WellbeingBase,
        overwrite: Boolean = false,
    ): WellbeingSaveOutcome = mutex.withLock {
        val draft = WellbeingDraft(form = form, base = base, pendingSave = true, editedAtMs = clock())
        saveLocked(accountKey, date, draft, payload, overwrite, automatic = false)
    }

    /**
     * Sends every queued save for [accountKey]. Skips the round if a save is already running and
     * stops at the first failure that would affect the rest (offline, signed out, other account); a
     * day that is refused, conflicting or out of retries does not hold back the days after it.
     */
    suspend fun flushPending(accountKey: String): Int {
        if (!mutex.tryLock()) return 0
        try {
            var saved = 0
            for (date in drafts.retryable(accountKey).keys.sorted()) {
                // Read again right before sending: the editor may have changed or dropped it since.
                val draft = drafts.read(accountKey, date)?.takeIf { it.pendingSave && it.blockedReason == null } ?: continue
                when (val valid = WellbeingValidation.validate(draft.form)) {
                    is WellbeingValidationResult.Invalid -> drafts.update(accountKey, date) { current ->
                        if (current.holds(draft)) draft.copy(blockedReason = valid.errors.values.first()) else current
                    }
                    is WellbeingValidationResult.Valid -> {
                        val outcome = saveLocked(accountKey, date, draft, valid.payload, overwrite = false, automatic = true)
                        _retryEvents.tryEmit(WellbeingRetryEvent(accountKey, date, draft.form, outcome))
                        when (outcome) {
                            is WellbeingSaveOutcome.Saved -> saved++
                            is WellbeingSaveOutcome.Queued, is WellbeingSaveOutcome.Failed -> return saved
                            is WellbeingSaveOutcome.Conflict, is WellbeingSaveOutcome.Rejected, is WellbeingSaveOutcome.GaveUp -> Unit
                        }
                    }
                }
            }
            return saved
        } finally {
            mutex.unlock()
        }
    }

    suspend fun delete(accountKey: String, date: LocalDate): WellbeingDeleteOutcome = mutex.withLock {
        try {
            remote.deleteWellbeingEntry(accountKey, date)
            drafts.remove(accountKey, date)
            WellbeingDeleteOutcome.Deleted
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (notFound: CompanionApiException.NotFound) {
            // Already gone (deleted elsewhere, or a retry after a lost response): the goal is met.
            drafts.remove(accountKey, date)
            WellbeingDeleteOutcome.Deleted
        } catch (error: Exception) {
            WellbeingDeleteOutcome.Failed(messageFor(error))
        }
    }

    private suspend fun saveLocked(
        accountKey: String,
        date: LocalDate,
        draft: WellbeingDraft,
        payload: WellbeingPayload,
        overwrite: Boolean,
        automatic: Boolean,
    ): WellbeingSaveOutcome {
        val pending = draft.copy(pendingSave = true, blockedReason = null, conflict = false)
        drafts.write(accountKey, date, pending)
        return try {
            val entry = remote.saveWellbeingEntry(accountKey, date, payload, if (overwrite) null else draft.base)
            markSaved(accountKey, date, pending, entry)
            WellbeingSaveOutcome.Saved(entry)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: CompanionApiException) {
            onApiError(accountKey, date, pending, payload, error, automatic)
        } catch (mismatch: OwnerAccountMismatchException) {
            // The draft belongs to an account that is no longer signed in; it is left for that account.
            WellbeingSaveOutcome.Failed(mismatch.message.orEmpty())
        }
    }

    private suspend fun onApiError(
        accountKey: String,
        date: LocalDate,
        pending: WellbeingDraft,
        payload: WellbeingPayload,
        error: CompanionApiException,
        automatic: Boolean,
    ): WellbeingSaveOutcome {
        if (error.conflictCode() == ENTRY_CHANGED) {
            val server = runCatching { remote.getWellbeingDay(accountKey, date).entry }.getOrNull()
            if (server != null && server.matches(payload)) {
                markSaved(accountKey, date, pending, server)
                return WellbeingSaveOutcome.Saved(server)
            }
            keepIfUnchanged(accountKey, date, pending, pending.copy(blockedReason = CONFLICT_MESSAGE, conflict = true))
            return WellbeingSaveOutcome.Conflict(CONFLICT_MESSAGE, server)
        }
        if (error is CompanionApiException.Unauthorized) {
            return WellbeingSaveOutcome.Failed(error.message)
        }
        if (error.isTransient || error is CompanionApiException.InvalidResponse) {
            val attempts = pending.attempts + if (automatic) 1 else 0
            if (attempts >= MAX_AUTOMATIC_ATTEMPTS) {
                keepIfUnchanged(accountKey, date, pending, pending.copy(attempts = attempts, blockedReason = GAVE_UP_MESSAGE))
                return WellbeingSaveOutcome.GaveUp(GAVE_UP_MESSAGE)
            }
            keepIfUnchanged(accountKey, date, pending, pending.copy(attempts = attempts))
            return WellbeingSaveOutcome.Queued("${messageFor(error)}。内容已保存在本机，回到前台且联网时会自动重试")
        }
        val message = messageFor(error)
        keepIfUnchanged(accountKey, date, pending, pending.copy(blockedReason = message))
        return WellbeingSaveOutcome.Rejected(message)
    }

    /**
     * The submitted draft is done. Edits made while the request was in flight are kept: they are
     * not confirmed (so not queued) and now build on the version just saved.
     */
    private suspend fun markSaved(accountKey: String, date: LocalDate, pending: WellbeingDraft, entry: WellbeingEntry) =
        drafts.update(accountKey, date) { current ->
            if (current == null || current.holds(pending)) {
                null
            } else {
                current.copy(base = entry.toBase(), pendingSave = false, attempts = 0, blockedReason = null, conflict = false)
            }
        }

    /** Records [next] for the submitted draft unless the owner has edited or discarded the day since. */
    private suspend fun keepIfUnchanged(accountKey: String, date: LocalDate, pending: WellbeingDraft, next: WellbeingDraft) =
        drafts.update(accountKey, date) { current -> if (current.holds(pending)) next else current }

    /** Still the same content on the same base as [submitted]. */
    private fun WellbeingDraft?.holds(submitted: WellbeingDraft) =
        this != null && form == submitted.form && base == submitted.base

    companion object {
        const val ENTRY_CHANGED = "ENTRY_CHANGED"
        const val MAX_AUTOMATIC_ATTEMPTS = 5
        const val CONFLICT_MESSAGE = "这一天的记录已在其他页面或设备更新，为避免覆盖，没有保存"
        const val GAVE_UP_MESSAGE = "多次自动重试仍未成功，已停止重试。内容保留在本机，请稍后手动保存"

        fun messageFor(error: Throwable): String = when (error) {
            is CompanionApiException.NotFound -> UNAVAILABLE_MESSAGE
            is CompanionApiException -> error.message
            is OwnerAccountMismatchException -> error.message.orEmpty()
            else -> "操作失败，请稍后重试"
        }

        const val UNAVAILABLE_MESSAGE = "身心记录未开启或服务器不支持。请在网页版“设置”中开启身心记录后再试"
    }
}
