package com.tingchieh.runnote

import android.app.Application
import android.os.Build
import com.tingchieh.runnote.auth.KeystoreTokenStore
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import com.tingchieh.runnote.cache.AccountCacheStore
import com.tingchieh.runnote.cache.CacheGuardingTokenStore
import com.tingchieh.runnote.data.OkHttpCompanionApi

class RunNoteApplication : Application() {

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
}
