package com.tingchieh.runnote

import android.app.Application
import android.os.Build
import com.tingchieh.runnote.auth.KeystoreTokenStore
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import com.tingchieh.runnote.data.CompanionApi
import com.tingchieh.runnote.data.OkHttpCompanionApi

class RunNoteApplication : Application() {

    private val sharedHttpClient by lazy {
        OkHttpMobileAuthApi.defaultHttpClient()
    }

    val authRepository: MobileAuthRepository by lazy {
        val deviceLabel = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { !it.isNullOrBlank() }
            .joinToString(" ")
            .ifBlank { "Android" }
        MobileAuthRepository(
            api = OkHttpMobileAuthApi(httpClient = sharedHttpClient),
            tokenStore = KeystoreTokenStore(this),
            deviceLabel = deviceLabel,
            clientVersion = BuildConfig.VERSION_NAME,
            allowDebugLoopbackHttp = BuildConfig.DEBUG,
        )
    }

    val companionApi: CompanionApi by lazy {
        OkHttpCompanionApi(httpClient = sharedHttpClient)
    }
}
