package com.tingchieh.runnote

import android.app.Application
import android.os.Build
import com.tingchieh.runnote.auth.KeystoreTokenStore
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import com.tingchieh.runnote.cache.AccountCacheStore
import com.tingchieh.runnote.cache.CacheGuardingTokenStore
import com.tingchieh.runnote.cache.PrivateHealthLocalStore
import com.tingchieh.runnote.data.OkHttpCompanionApi
import com.tingchieh.runnote.healthsync.OkHttpHealthSyncApi
import com.tingchieh.runnote.recording.OkHttpRecordingUploadApi
import com.tingchieh.runnote.recording.OkHttpTreadmillUploadApi
import com.tingchieh.runnote.recording.RecordingController
import com.tingchieh.runnote.recording.RecordingStateDatabase
import com.tingchieh.runnote.recording.RecordingStore
import com.tingchieh.runnote.recording.TreadmillController
import com.tingchieh.runnote.recording.TreadmillStore
import com.tingchieh.runnote.strength.OkHttpStrengthApi
import com.tingchieh.runnote.strength.StrengthSessionStore
import com.tingchieh.runnote.strength.StrengthStore
import com.tingchieh.runnote.server.OkHttpServerHealthChecker
import com.tingchieh.runnote.server.ServerConfigStore
import com.tingchieh.runnote.server.ServerHealthChecker
import com.tingchieh.runnote.server.ServerSwitcher
import com.tingchieh.runnote.server.SharedPreferencesServerConfigStore
import com.tingchieh.runnote.server.runNoteHttpClient
import com.tingchieh.runnote.ui.theme.AppearancePreferenceStore
import com.tingchieh.runnote.ui.theme.SharedPreferencesAppearanceStore
import com.tingchieh.runnote.ui.report.WellbeingCsvShare
import com.tingchieh.runnote.wellbeing.OkHttpMedicationApi
import com.tingchieh.runnote.wellbeing.OkHttpWellbeingApi

class RunNoteApplication : Application() {

    /**
     * Device-local appearance preferences (theme mode + Material You system color).
     * Stored per device, never synced, and isolated from [cacheStore] and [KeystoreTokenStore].
     */
    val appearanceStore: AppearancePreferenceStore by lazy {
        SharedPreferencesAppearanceStore(this)
    }

    override fun onCreate() {
        super.onCreate()
        // A server switch interrupted by a process kill, or whose clean-up failed, is retried before
        // any credentials or cached rows can be read for the wrong server. Clearing everything is
        // safe here: login is refused while the marker is set (AuthViewModel.submitLogin), so the
        // only data on the device is the previous server's.
        serverSwitcher.finishPendingSwitch()
    }

    private val tokenVault: KeystoreTokenStore by lazy { KeystoreTokenStore(this) }

    /**
     * The effective server URL: the official one compiled into this build unless the user set a
     * self-hosted one in server settings. Every RunNote request is checked against it.
     */
    val serverConfigStore: ServerConfigStore by lazy {
        SharedPreferencesServerConfigStore(
            context = this,
            officialUrl = BuildConfig.RUNNOTE_SERVER_URL,
            allowLoopbackHttp = BuildConfig.DEBUG,
            legacyServerUrl = { tokenVault.readLastServerUrl() },
        )
    }

    /** The one HTTP client for RunNote API traffic; it refuses any origin but the effective server. */
    private val sharedHttpClient by lazy {
        runNoteHttpClient { serverConfigStore.config.value.url }
    }

    val serverHealthChecker: ServerHealthChecker by lazy {
        OkHttpServerHealthChecker(sharedHttpClient)
    }

    /**
     * Clears what one server leaves on this device: credentials (whole vault) and, through the
     * cache-guarding token store, the offline cache. Local recordings and their upload queue are
     * kept on purpose: they are the user's unsent runs, already keyed to (server, account) so no
     * other server's account can see or upload them (see RecordingStore and docs/109).
     */
    val serverSwitcher: ServerSwitcher by lazy {
        ServerSwitcher(
            store = serverConfigStore,
            localDataClearers = listOf(
                { authRepository.clearAllLocalData() },
                { cacheStore.purgeOrThrow() },
                { strengthStore.clearServerCache() },
                { check(WellbeingCsvShare.clearAll(cacheDir)) { "无法清理临时导出文件" } },
            ),
        )
    }

    /** Account-scoped offline cache; its lifetime is bound to the token vault. */
    val cacheStore: AccountCacheStore by lazy {
        AccountCacheStore(AccountCacheStore.openDatabase(this))
    }

    val authRepository: MobileAuthRepository by lazy {
        val deviceLabel = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { !it.isNullOrBlank() }
            .joinToString(" ")
            .ifBlank { "Android" }
        MobileAuthRepository(
            api = OkHttpMobileAuthApi(httpClient = sharedHttpClient),
            tokenStore = CacheGuardingTokenStore(tokenVault, cacheStore) {
                runCatching { strengthStore.clearServerCache() }
                WellbeingCsvShare.clearAll(cacheDir)
            },
            deviceLabel = deviceLabel,
            clientVersion = BuildConfig.VERSION_NAME,
            allowDebugLoopbackHttp = BuildConfig.DEBUG,
            effectiveServerUrl = { serverConfigStore.config.value.url },
        )
    }

    val companionApi: OkHttpCompanionApi by lazy {
        OkHttpCompanionApi(httpClient = sharedHttpClient)
    }

    /** Local recordings and their upload queue; not tied to the token vault (see RecordingStore). */
    val recordingStore: RecordingStore by lazy {
        RecordingStateDatabase.open(this).let { state -> RecordingStore(RecordingStore.openDatabase(this, state), state) }
    }

    /** One recording engine per process, shared by the foreground service and the UI. */
    val recordingController: RecordingController by lazy {
        RecordingController(recordingStore, creatorVersion = BuildConfig.VERSION_NAME)
    }

    val recordingUploadApi: OkHttpRecordingUploadApi by lazy {
        OkHttpRecordingUploadApi(httpClient = sharedHttpClient)
    }

    /** Indoor treadmill sessions, preferences and manual upload queue (outside RecordingDatabase v1). */
    val treadmillStore: TreadmillStore by lazy { TreadmillStore.open(this) }

    val treadmillController: TreadmillController by lazy { TreadmillController(treadmillStore) }

    val treadmillUploadApi: OkHttpTreadmillUploadApi by lazy {
        OkHttpTreadmillUploadApi(httpClient = sharedHttpClient)
    }

    val strengthStore: StrengthStore by lazy { StrengthStore.open(this) }
    val strengthSessions: StrengthSessionStore by lazy { StrengthSessionStore.open(this) }

    val strengthApi: OkHttpStrengthApi by lazy { OkHttpStrengthApi(httpClient = sharedHttpClient) }

    val wellbeingApi: OkHttpWellbeingApi by lazy { OkHttpWellbeingApi(httpClient = sharedHttpClient) }

    val medicationApi: OkHttpMedicationApi by lazy { OkHttpMedicationApi(httpClient = sharedHttpClient) }

    val healthSyncApi: OkHttpHealthSyncApi by lazy { OkHttpHealthSyncApi(httpClient = sharedHttpClient) }

    /**
     * Wellbeing drafts and the cloud-upload setting, inside [cacheStore]: per (server, account) and
     * cleared with it on logout, session end and server switch. No Health Connect value is stored.
     */
    val privateHealthStore: PrivateHealthLocalStore by lazy { PrivateHealthLocalStore(cacheStore) }
}
