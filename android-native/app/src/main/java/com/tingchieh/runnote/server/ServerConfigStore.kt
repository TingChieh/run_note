package com.tingchieh.runnote.server

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import com.tingchieh.runnote.auth.ServerUrlPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException

enum class ServerSource { OFFICIAL, CUSTOM }

/** The server every request of this app goes to, and whether it is the build's official one. */
data class ServerConfig(val url: String, val source: ServerSource) {
    val isOfficial: Boolean get() = source == ServerSource.OFFICIAL
    val cleartext: Boolean get() = url.startsWith("http://")
}

/**
 * The single source of truth for the effective RunNote server URL.
 *
 * The official URL is the one compiled into the build (`BuildConfig.RUNNOTE_SERVER_URL`); a custom
 * URL overrides it until the user restores the default. Changing the server is a two-step,
 * crash-safe operation: [beginSwitch] durably records the new URL together with a "local data must
 * be cleared" marker, and [completeSwitch] removes the marker once every trace of the previous
 * server is gone (see [ServerSwitcher]). A marker still present at the next launch means the clean
 * up was interrupted and runs again before anything is read.
 */
interface ServerConfigStore {
    val officialUrl: String
    val config: StateFlow<ServerConfig>
    val switchPending: Boolean

    /**
     * Makes [normalizedUrl] (already validated and normalized; null or the official URL means the
     * official default) the effective server and marks the previous server's local data for
     * clearing. Throws [IOException] if it could not be persisted, in which case nothing changed.
     */
    fun beginSwitch(normalizedUrl: String?)

    /**
     * Removes the pending marker once every trace of the previous server is gone. Throws
     * [IOException] if that could not be persisted; the switch then stays pending (in this process
     * and at the next launch) so no new session is created that the next launch would wipe.
     */
    fun completeSwitch()
}

/**
 * [ServerConfigStore] in device-local SharedPreferences, the same mechanism as the appearance
 * settings. The URL is not a secret (it is shown on screen), so it is not kept in the token vault.
 * Writes use `commit()` so the switch marker is on disk before any data is deleted (and so a
 * failed write is seen); the KTX `edit {}` helper would hide that result.
 */
@SuppressLint("ApplySharedPref", "UseKtx")
class SharedPreferencesServerConfigStore(
    private val prefs: SharedPreferences,
    officialUrl: String,
    private val allowLoopbackHttp: Boolean,
    legacyServerUrl: () -> String? = { null },
) : ServerConfigStore {

    constructor(
        context: Context,
        officialUrl: String,
        allowLoopbackHttp: Boolean,
        legacyServerUrl: () -> String? = { null },
    ) : this(
        prefs = context.applicationContext.getSharedPreferences(DEFAULT_PREFS_NAME, Context.MODE_PRIVATE),
        officialUrl = officialUrl,
        allowLoopbackHttp = allowLoopbackHttp,
        legacyServerUrl = legacyServerUrl,
    )

    override val officialUrl: String =
        ServerUrlPolicy.normalizeOrNull(officialUrl, allowLoopbackHttp) ?: officialUrl.trim().trimEnd('/')

    private val lock = Any()
    private val _config: MutableStateFlow<ServerConfig>

    init {
        if (!prefs.contains(KEY_SCHEMA)) adoptLegacyUrl(legacyServerUrl)
        _config = MutableStateFlow(readConfig())
    }

    override val config: StateFlow<ServerConfig> get() = _config.asStateFlow()

    override val switchPending: Boolean
        get() = synchronized(lock) { prefs.getBoolean(KEY_SWITCH_PENDING, false) }

    override fun beginSwitch(normalizedUrl: String?) {
        synchronized(lock) {
            val custom = normalizedUrl?.takeIf { it != officialUrl }
            if (custom != null) {
                require(ServerUrlPolicy.normalizeOrNull(custom, allowLoopbackHttp) == custom) {
                    "Server URL must be validated and normalized before switching"
                }
            }
            commitOrRollback { editor ->
                editor.putInt(KEY_SCHEMA, SCHEMA_VERSION).putBoolean(KEY_SWITCH_PENDING, true)
                if (custom == null) editor.remove(KEY_CUSTOM_URL) else editor.putString(KEY_CUSTOM_URL, custom)
            }
            _config.value = configFor(custom)
        }
    }

    override fun completeSwitch() {
        synchronized(lock) {
            commitOrRollback { it.remove(KEY_SWITCH_PENDING) }
        }
    }

    /**
     * `SharedPreferences.commit()` updates the in-memory values before it writes the file, and
     * returns false if the write failed: the process would then see a state the disk does not hold
     * (e.g. no pending marker in memory, marker still on disk). On failure the touched keys are put
     * back to what they were, so memory matches the disk again, and [IOException] is thrown.
     */
    private fun commitOrRollback(change: (SharedPreferences.Editor) -> Unit) {
        val before = TRANSACTION_KEYS.associateWith { prefs.all[it] }
        val editor = prefs.edit()
        change(editor)
        if (editor.commit()) return
        val restore = prefs.edit()
        for ((key, value) in before) {
            when (value) {
                null -> restore.remove(key)
                is Boolean -> restore.putBoolean(key, value)
                is Int -> restore.putInt(key, value)
                is String -> restore.putString(key, value)
            }
        }
        restore.commit()
        throw IOException("无法保存服务器设置")
    }

    private fun readConfig(): ServerConfig = synchronized(lock) {
        val stored = prefs.getString(KEY_CUSTOM_URL, null) ?: return@synchronized configFor(null)
        val normalized = ServerUrlPolicy.normalizeOrNull(stored, allowLoopbackHttp)
        if (normalized == null) {
            // A value this build no longer accepts (e.g. loopback HTTP saved by a debug build):
            // fall back to the official server and clear the old server's data before first use.
            prefs.edit().remove(KEY_CUSTOM_URL).putBoolean(KEY_SWITCH_PENDING, true).commit()
            return@synchronized configFor(null)
        }
        configFor(normalized.takeIf { it != officialUrl })
    }

    /**
     * Before this store existed the login screen took a free-form server URL and the token vault
     * remembered it. Carry a valid non-official one over once, so an existing self-hosted user is
     * neither signed out nor silently pointed at the official server by the update.
     */
    private fun adoptLegacyUrl(legacyServerUrl: () -> String?) {
        val legacy = runCatching { legacyServerUrl() }.getOrNull()
            ?.let { ServerUrlPolicy.normalizeOrNull(it, allowLoopbackHttp) }
            ?.takeIf { it != officialUrl }
        val editor = prefs.edit().putInt(KEY_SCHEMA, SCHEMA_VERSION)
        if (legacy != null) editor.putString(KEY_CUSTOM_URL, legacy)
        editor.commit()
    }

    private fun configFor(custom: String?): ServerConfig =
        if (custom == null) ServerConfig(officialUrl, ServerSource.OFFICIAL) else ServerConfig(custom, ServerSource.CUSTOM)

    companion object {
        const val DEFAULT_PREFS_NAME = "runnote_server_config"
        internal const val KEY_SCHEMA = "schema"
        internal const val KEY_CUSTOM_URL = "custom_url"
        internal const val KEY_SWITCH_PENDING = "switch_pending"
        private const val SCHEMA_VERSION = 1
        private val TRANSACTION_KEYS = listOf(KEY_SCHEMA, KEY_CUSTOM_URL, KEY_SWITCH_PENDING)
    }
}

/** In-memory [ServerConfigStore] for tests and previews. */
class InMemoryServerConfigStore(
    override val officialUrl: String,
    custom: String? = null,
    var failNextBegin: Boolean = false,
) : ServerConfigStore {
    private val _config = MutableStateFlow(configFor(custom))
    override val config: StateFlow<ServerConfig> = _config.asStateFlow()
    override var switchPending: Boolean = false
        private set

    override fun beginSwitch(normalizedUrl: String?) {
        if (failNextBegin) {
            failNextBegin = false
            throw IOException("无法保存服务器设置")
        }
        switchPending = true
        _config.value = configFor(normalizedUrl)
    }

    override fun completeSwitch() {
        switchPending = false
    }

    private fun configFor(url: String?): ServerConfig =
        if (url == null || url == officialUrl) {
            ServerConfig(officialUrl, ServerSource.OFFICIAL)
        } else {
            ServerConfig(url, ServerSource.CUSTOM)
        }
}
