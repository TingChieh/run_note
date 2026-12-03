package com.tingchieh.runnote

import android.app.Application
import android.os.Build
import com.tingchieh.runnote.auth.KeystoreTokenStore
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import com.tingchieh.runnote.cache.AccountCacheStore
import com.tingchieh.runnote.cache.CacheGuardingTokenStore
import com.tingchieh.runnote.data.OkHttpCompanionApi
import com.tingchieh.runnote.recording.OkHttpRecordingUploadApi
import com.tingchieh.runnote.recording.RecordingController
import com.tingchieh.runnote.recording.RecordingStateDatabase
import com.tingchieh.runnote.recording.RecordingStore
import com.tingchieh.runnote.ui.theme.AppearancePreferenceStore
import com.tingchieh.runnote.ui.theme.SharedPreferencesAppearanceStore

class RunNoteApplication : Application() {

    /**
     * Device-local appearance preferences (theme mode + Material You system color).
     * Stored per device, never synced, and isolated from [cacheStore] and [KeystoreTokenStore].
     */
    val appearanceStore: AppearancePreferenceStore by lazy {
        SharedPreferencesAppearanceStore(this)
    }

    private val sharedHttpClient by lazy {
        OkHttpMobileAuthApi.defaultHttpClient()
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
            tokenStore = CacheGuardingTokenStore(KeystoreTokenStore(this), cacheStore),
            deviceLabel = deviceLabel,
            clientVersion = BuildConfig.VERSION_NAME,
            allowDebugLoopbackHttp = BuildConfig.DEBUG,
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
}
