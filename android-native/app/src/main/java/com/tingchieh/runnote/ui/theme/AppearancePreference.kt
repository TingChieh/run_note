package com.tingchieh.runnote.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Device-local appearance theme mode.
 * Stored per device (never synced to the server, never tied to an account cache).
 */
enum class ThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    ;

    companion object {
        fun fromStorageValue(raw: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == raw } ?: SYSTEM
    }
}

/**
 * Local per-device appearance settings.
 *
 * Defaults follow design/specs/android/material-you.md:
 * - [themeMode] = [ThemeMode.SYSTEM]
 * - [useSystemColor] = true (active on Android 12 / API 31+ only; ignored on API <= 30)
 * - [useLiquidGlass] = true (live blur/refraction on API 31+, specular fallback on API 29-30, solid when off)
 */
data class AppearancePreference(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val useSystemColor: Boolean = true,
    val useLiquidGlass: Boolean = true,
) {
    fun resolveDarkTheme(systemDarkTheme: Boolean): Boolean = when (themeMode) {
        ThemeMode.SYSTEM -> systemDarkTheme
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
}

interface AppearancePreferenceStore {
    val preference: StateFlow<AppearancePreference>
    fun setThemeMode(mode: ThemeMode)
    fun setUseSystemColor(enabled: Boolean)
    fun setUseLiquidGlass(enabled: Boolean)
}

/**
 * Device-scoped SharedPreferences store for appearance settings.
 *
 * Intentionally isolated from [com.tingchieh.runnote.cache.AccountCacheStore] and
 * [com.tingchieh.runnote.auth.KeystoreTokenStore]: survives logout and never writes into
 * account-scoped caches or server sync state.
 */
class SharedPreferencesAppearanceStore(
    private val prefs: SharedPreferences,
) : AppearancePreferenceStore {

    constructor(
        context: Context,
        prefsName: String = DEFAULT_PREFS_NAME,
    ) : this(context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE))

    private val _preference = MutableStateFlow(readPreference())
    override val preference: StateFlow<AppearancePreference> = _preference.asStateFlow()

    override fun setThemeMode(mode: ThemeMode) {
        prefs.edit { putString(KEY_THEME_MODE, mode.storageValue) }
        _preference.value = _preference.value.copy(themeMode = mode)
    }

    override fun setUseSystemColor(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_USE_SYSTEM_COLOR, enabled) }
        _preference.value = _preference.value.copy(useSystemColor = enabled)
    }

    override fun setUseLiquidGlass(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_USE_LIQUID_GLASS, enabled) }
        _preference.value = _preference.value.copy(useLiquidGlass = enabled)
    }

    private fun readPreference(): AppearancePreference = AppearancePreference(
        themeMode = ThemeMode.fromStorageValue(prefs.getString(KEY_THEME_MODE, null)),
        useSystemColor = prefs.getBoolean(KEY_USE_SYSTEM_COLOR, true),
        useLiquidGlass = prefs.getBoolean(KEY_USE_LIQUID_GLASS, true),
    )

    companion object {
        const val DEFAULT_PREFS_NAME = "runnote_device_appearance"
        internal const val KEY_THEME_MODE = "theme_mode"
        internal const val KEY_USE_SYSTEM_COLOR = "use_system_color"
        internal const val KEY_USE_LIQUID_GLASS = "use_liquid_glass"
    }
}

/** Simple in-memory store for tests and Compose previews. */
class InMemoryAppearanceStore(
    initial: AppearancePreference = AppearancePreference(),
) : AppearancePreferenceStore {
    private val _preference = MutableStateFlow(initial)
    override val preference: StateFlow<AppearancePreference> = _preference.asStateFlow()

    override fun setThemeMode(mode: ThemeMode) {
        _preference.value = _preference.value.copy(themeMode = mode)
    }

    override fun setUseSystemColor(enabled: Boolean) {
        _preference.value = _preference.value.copy(useSystemColor = enabled)
    }

    override fun setUseLiquidGlass(enabled: Boolean) {
        _preference.value = _preference.value.copy(useLiquidGlass = enabled)
    }
}
