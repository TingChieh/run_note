package com.tingchieh.runnote

import android.app.Application
import android.os.Build
import com.tingchieh.runnote.auth.KeystoreTokenStore
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.OkHttpMobileAuthApi

class RunNoteApplication : Application() {

    val authRepository: MobileAuthRepository by lazy {
        val deviceLabel = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { !it.isNullOrBlank() }
            .joinToString(" ")
            .ifBlank { "Android" }
        MobileAuthRepository(
            api = OkHttpMobileAuthApi(),
            tokenStore = KeystoreTokenStore(this),
            deviceLabel = deviceLabel,
            clientVersion = BuildConfig.VERSION_NAME,
            allowDebugLoopbackHttp = BuildConfig.DEBUG,
        )
    }
}
