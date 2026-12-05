package com.josiskino.fieldops.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

class ConnectivityMonitor(context: Context, private val onRestored: () -> Unit) {
    private val manager = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
    private val mutableConnected = MutableStateFlow(hasInternet())
    val connected = mutableConnected.asStateFlow()

    init {
        manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                update(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
            }

            override fun onLost(network: Network) {
                update(hasInternet())
            }
        })
    }

    private fun update(online: Boolean) {
        val wasOnline = mutableConnected.getAndUpdate { online }
        if (online && !wasOnline) onRestored()
    }

    private fun hasInternet(): Boolean = manager.getNetworkCapabilities(manager.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
}
