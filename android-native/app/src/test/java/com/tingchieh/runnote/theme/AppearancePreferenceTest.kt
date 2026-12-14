package com.tingchieh.runnote.theme

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.auth.TokenStore
import com.tingchieh.runnote.cache.AccountCacheStore
import com.tingchieh.runnote.cache.CacheGuardingTokenStore
import com.tingchieh.runnote.testing.inMemoryCache
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.ui.theme.AppearancePreference
import com.tingchieh.runnote.ui.theme.SharedPreferencesAppearanceStore
import com.tingchieh.runnote.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppearancePreferenceTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private class MemoryTokenStore : TokenStore {
        var stored: StoredAuthSession? = null
        var lastServer: String? = null
        override fun readSession(): StoredAuthSession? = stored
        override fun saveSession(session: StoredAuthSession) {
            stored = session
        }
        override fun clearSession() {
            stored = null
        }
        override fun readLastServerUrl(): String? = lastServer
        override fun saveLastServerUrl(serverUrl: String) {
            lastServer = serverUrl
        }
    }

    @Test
    fun defaultsMatchSpecAndResolveDarkThemeCorrectly() {
        val store = SharedPreferencesAppearanceStore(context(), prefsName = "test_appearance_defaults")
        val pref = store.preference.value
        assertEquals(ThemeMode.SYSTEM, pref.themeMode)
        assertTrue(pref.useSystemColor)
        assertTrue(pref.useLiquidGlass)

        assertFalse(pref.resolveDarkTheme(systemDarkTheme = false))
        assertTrue(pref.resolveDarkTheme(systemDarkTheme = true))

        assertFalse(AppearancePreference(themeMode = ThemeMode.LIGHT).resolveDarkTheme(systemDarkTheme = true))
        assertTrue(AppearancePreference(themeMode = ThemeMode.DARK).resolveDarkTheme(systemDarkTheme = false))
    }

    @Test
    fun persistsChangesAcrossStoreInstances() {
        val prefsName = "test_appearance_persist"
        val first = SharedPreferencesAppearanceStore(context(), prefsName = prefsName)
        first.setThemeMode(ThemeMode.DARK)
        first.setUseSystemColor(false)
        first.setUseLiquidGlass(false)

        assertEquals(
            AppearancePreference(ThemeMode.DARK, useSystemColor = false, useLiquidGlass = false),
            first.preference.value,
        )

        val reloaded = SharedPreferencesAppearanceStore(context(), prefsName = prefsName)
        assertEquals(
            AppearancePreference(ThemeMode.DARK, useSystemColor = false, useLiquidGlass = false),
            reloaded.preference.value,
        )

        reloaded.setThemeMode(ThemeMode.LIGHT)
        reloaded.setUseSystemColor(true)
        reloaded.setUseLiquidGlass(true)

        val reloadedAgain = SharedPreferencesAppearanceStore(context(), prefsName = prefsName)
        assertEquals(
            AppearancePreference(ThemeMode.LIGHT, useSystemColor = true, useLiquidGlass = true),
            reloadedAgain.preference.value,
        )
    }

    @Test
    fun survivesLogoutAndDoesNotCoupleWithAccountCache() {
        val ctx = context()
        val prefsName = "test_appearance_logout"
        val appearanceStore = SharedPreferencesAppearanceStore(ctx, prefsName = prefsName)
        appearanceStore.setThemeMode(ThemeMode.DARK)
        appearanceStore.setUseSystemColor(false)
        appearanceStore.setUseLiquidGlass(false)

        // Simulate authenticated account + logout purging account cache and token store.
        val (cacheStore, db) = inMemoryCache()
        try {
            val tokenStore = CacheGuardingTokenStore(
                delegate = MemoryTokenStore(),
                cache = cacheStore,
            )

            tokenStore.saveSession(session("user-1"))
            tokenStore.clearSession() // Logout purges account cache

            val afterLogout = SharedPreferencesAppearanceStore(ctx, prefsName = prefsName)
            assertEquals(
                AppearancePreference(themeMode = ThemeMode.DARK, useSystemColor = false, useLiquidGlass = false),
                afterLogout.preference.value,
            )

            // Verify appearance prefs live in their own SharedPreferences file, separate from cache DB.
            assertFalse(prefsName == AccountCacheStore.DATABASE_NAME)
            val rawPrefs = ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            assertEquals("dark", rawPrefs.getString(SharedPreferencesAppearanceStore.KEY_THEME_MODE, null))
            assertFalse(rawPrefs.getBoolean(SharedPreferencesAppearanceStore.KEY_USE_SYSTEM_COLOR, true))
            assertFalse(rawPrefs.getBoolean(SharedPreferencesAppearanceStore.KEY_USE_LIQUID_GLASS, true))
        } finally {
            db.close()
        }
    }
}
