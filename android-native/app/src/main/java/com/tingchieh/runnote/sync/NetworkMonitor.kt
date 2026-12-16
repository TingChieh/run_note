package com.tingchieh.runnote.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow

/** Emits on a new default network, optionally also on loss. Collect only while in the foreground. */
fun networkAvailableEvents(context: Context, includeLoss: Boolean = false): Flow<Unit> {
    val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java)
        ?: return emptyFlow()
    return callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(Unit)
            }

            override fun onLost(network: Network) {
                if (includeLoss) trySend(Unit)
            }
        }
        val registered = runCatching { manager.registerDefaultNetworkCallback(callback) }.isSuccess
        awaitClose { if (registered) runCatching { manager.unregisterNetworkCallback(callback) } }
    }
}

/** Whether the default network claims internet access right now (a hint; requests still decide). */
fun isNetworkAvailable(context: Context): Boolean {
    val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return false
    return runCatching {
        manager.getNetworkCapabilities(manager.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(false)
}
