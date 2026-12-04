package com.tingchieh.runnote.server

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import com.tingchieh.runnote.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ServerConfigStoreTest {

    private val official = "https://official.runnote.test"
    private lateinit var prefs: SharedPreferences

    @Before
    fun setUp() {
        prefs = ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("server_config_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    /** A new instance over the same file is what the next process sees after a restart. */
    private fun open(
        officialUrl: String = official,
        allowLoopbackHttp: Boolean = false,
        legacy: () -> String? = { null },
    ) = SharedPreferencesServerConfigStore(prefs, officialUrl, allowLoopbackHttp, legacy)

    @Test
    fun defaultsToTheOfficialUrlCompiledIntoTheBuild() {
        val store = open()
        assertEquals(ServerConfig(official, ServerSource.OFFICIAL), store.config.value)
        assertFalse(store.switchPending)

        // The app's official default is BuildConfig.RUNNOTE_SERVER_URL, unchanged by this feature.
        val app = SharedPreferencesServerConfigStore(prefs, BuildConfig.RUNNOTE_SERVER_URL, BuildConfig.DEBUG)
        assertEquals(BuildConfig.RUNNOTE_SERVER_URL.trimEnd('/'), app.officialUrl)
        assertEquals(BuildConfig.RUNNOTE_SERVER_URL.trimEnd('/'), app.config.value.url)
    }

    @Test
    fun customUrlSurvivesRestartAndRestoreDefaultSurvivesRestart() {
        val first = open()
        first.beginSwitch("https://self.example.test:8443")
        assertTrue(first.switchPending)
        first.completeSwitch()

        val afterRestart = open()
        assertEquals(ServerConfig("https://self.example.test:8443", ServerSource.CUSTOM), afterRestart.config.value)
        assertFalse(afterRestart.switchPending)

        afterRestart.beginSwitch(null)
        afterRestart.completeSwitch()
        val afterSecondRestart = open()
        assertEquals(ServerConfig(official, ServerSource.OFFICIAL), afterSecondRestart.config.value)
        assertNull(prefs.getString(SharedPreferencesServerConfigStore.KEY_CUSTOM_URL, null))
    }

    @Test
    fun choosingTheOfficialUrlExplicitlyIsTheDefaultNotACustomServer() {
        val store = open()
        store.beginSwitch(official)
        assertEquals(ServerSource.OFFICIAL, store.config.value.source)
        assertNull(prefs.getString(SharedPreferencesServerConfigStore.KEY_CUSTOM_URL, null))
    }

    @Test
    fun switchMarkerIsDurableUntilCompletedSoAnInterruptedSwitchResumesAtNextLaunch() {
        open().beginSwitch("https://self.example.test")
        // Process killed here: the next launch still sees the marker.
        val relaunched = open()
        assertTrue(relaunched.switchPending)
        assertEquals("https://self.example.test", relaunched.config.value.url)
        relaunched.completeSwitch()
        assertFalse(open().switchPending)
    }

    @Test
    fun refusesUnvalidatedOrUnsafeUrls() {
        val store = open()
        for (raw in listOf("http://self.example.test", "https://self.example.test/", "https://u:p@self.example.test", "not a url")) {
            assertThrows(IllegalArgumentException::class.java) { store.beginSwitch(raw) }
        }
        assertEquals(ServerSource.OFFICIAL, store.config.value.source)
        assertFalse(store.switchPending)
    }

    @Test
    fun storedValueThisBuildRejectsFallsBackToOfficialAndSchedulesCleanup() {
        // A debug build may save loopback HTTP; a release build must not use it.
        open(allowLoopbackHttp = true).apply {
            beginSwitch("http://10.0.2.2:8000")
            completeSwitch()
        }
        val release = open(allowLoopbackHttp = false)
        assertEquals(ServerConfig(official, ServerSource.OFFICIAL), release.config.value)
        assertTrue("old server's data must still be cleared", release.switchPending)
    }

    @Test
    fun adoptsALegacyLoginScreenServerOnceSoSelfHostedUsersStaySignedIn() {
        val store = open(legacy = { "https://Legacy.example.test/" })
        assertEquals(ServerConfig("https://legacy.example.test", ServerSource.CUSTOM), store.config.value)
        assertFalse(store.switchPending)

        // Only on first run: a later restore-default is not undone by the old vault value.
        store.beginSwitch(null)
        store.completeSwitch()
        assertEquals(ServerSource.OFFICIAL, open(legacy = { "https://legacy.example.test" }).config.value.source)
    }

    @Test
    fun legacyOfficialOrInvalidUrlIsNotAdopted() {
        assertEquals(ServerSource.OFFICIAL, open(legacy = { "$official/" }).config.value.source)
        prefs.edit().clear().commit()
        assertEquals(ServerSource.OFFICIAL, open(legacy = { "http://remote.example.test" }).config.value.source)
        prefs.edit().clear().commit()
        assertEquals(ServerSource.OFFICIAL, open(legacy = { error("vault unreadable") }).config.value.source)
    }
}
