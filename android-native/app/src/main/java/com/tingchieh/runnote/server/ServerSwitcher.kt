package com.tingchieh.runnote.server

enum class SwitchOutcome {
    /** The new server is effective and every listed local store was cleared. */
    SWITCHED,

    /** The new server is effective but a clean-up step failed; it is retried at the next launch. */
    SWITCHED_CLEANUP_PENDING,

    /** The new URL could not be saved; nothing changed. */
    NOT_SAVED,
}

/**
 * Applies a server change: persist the new URL with a pending marker, clear everything the previous
 * server left on this device, then drop the marker. [localDataClearers] are the stores tied to one
 * server (credentials vault, offline cache, …); each must be safe to run again and must **throw**
 * when it could not clear everything: the marker is removed only if every clearer returned.
 *
 * While the marker is set the previous server's data may still be on disk, so no new session may
 * be created ([AuthViewModel][com.tingchieh.runnote.auth.AuthViewModel] retries the clean-up before
 * each login and refuses the login while it fails). That keeps every retry — at login and at the
 * next launch — limited to the previous server's data.
 *
 * Nothing in the app graph caches the server URL (every client takes it per request from the
 * session, which is cleared here, and [ServerOriginGuard] reads [ServerConfigStore] live), so no
 * process restart is needed. Requests already sent are not cancelled; their results are discarded
 * by the session epoch, and every later request is checked against the new server.
 */
class ServerSwitcher(
    private val store: ServerConfigStore,
    private val localDataClearers: List<() -> Unit>,
) {
    fun switchTo(normalizedUrl: String?): SwitchOutcome {
        try {
            store.beginSwitch(normalizedUrl)
        } catch (_: Exception) {
            return SwitchOutcome.NOT_SAVED
        }
        return if (finishPendingSwitch()) SwitchOutcome.SWITCHED else SwitchOutcome.SWITCHED_CLEANUP_PENDING
    }

    /**
     * Runs a pending clean-up (failed, or interrupted by a process kill). Called at startup before
     * any credentials or cached rows are read, and before every login. Returns true when nothing is
     * pending; false if a step failed, in which case the marker stays.
     */
    fun finishPendingSwitch(): Boolean {
        if (!store.switchPending) return true
        var ok = true
        for (clear in localDataClearers) {
            ok = runCatching { clear() }.isSuccess && ok
        }
        // Clearing the marker is part of the transaction: if it cannot be persisted the switch is
        // still pending, so login stays blocked instead of creating a session the next launch wipes.
        return ok && runCatching { store.completeSwitch() }.isSuccess
    }
}
