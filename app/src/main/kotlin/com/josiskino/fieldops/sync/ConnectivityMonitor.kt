package com.josiskino.fieldops.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class ConnectivityMonitor(context: Context, onRestored: () -> Unit) {
    private val manager = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
    private val mutableConnected = MutableStateFlow(hasInternet())
    val connected = mutableConnected.asStateFlow()

    init {
        manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                val online = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                val wasOnline = mutableConnected.value
                mutableConnected.value = online
                if (online && !wasOnline) onRestored()
            }

            override fun onLost(network: Network) {
                mutableConnected.value = hasInternet()
            }
        })
    }

    private fun hasInternet(): Boolean = manager.getNetworkCapabilities(manager.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}
