package io.candy.tick.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** 统一网络状态探测接口（解耦 AppContainer 中的 ConnectivityManager 逻辑，便于单测）。 */
interface NetworkMonitor {
    fun isUnmetered(): Boolean
    fun isConnected(): Boolean
}

class AndroidNetworkMonitor(context: Context) : NetworkMonitor {
    private val appContext = context.applicationContext

    override fun isUnmetered(): Boolean {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            !cm.isActiveNetworkMetered
    }

    override fun isConnected(): Boolean {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
