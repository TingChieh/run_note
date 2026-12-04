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
 * server (credentials vault, offline cache, …); each must be safe to run again.
 *
 * Nothing in the app graph caches the server URL (every client takes it per request from the
 * session, which is cleared here, and [ServerOriginGuard] reads [ServerConfigStore] live), so no
 * process restart is needed.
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
     * Runs an interrupted clean-up (process killed mid-switch). Called at startup before any
     * credentials or cached rows are read. Returns false if a step failed; the marker then stays.
     */
    fun finishPendingSwitch(): Boolean {
        if (!store.switchPending) return true
        var ok = true
        for (clear in localDataClearers) {
            ok = runCatching { clear() }.isSuccess && ok
        }
        if (ok) store.completeSwitch()
        return ok
    }
}
