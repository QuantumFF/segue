package com.quantumff.segue.core.playback.cache

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** The default network's type, from connectivity callbacks (no polling). */
@Singleton
class NetworkMonitor @Inject constructor(@ApplicationContext context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val type = MutableStateFlow(typeOf(connectivity.getNetworkCapabilities(connectivity.activeNetwork)))

    val networkType: StateFlow<NetworkType> = type.asStateFlow()

    private val changes =
        MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /**
     * The default network became another one, or its routes or DNS changed: a server that could not be
     * reached may be reachable now. A VPN connecting does this without the device ever being offline.
     */
    val networkChanges: Flow<Unit> = changes.asSharedFlow()

    init {
        connectivity.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    type.value = typeOf(capabilities)
                }

                // Also called once for every new default network.
                override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                    changes.tryEmit(Unit)
                }

                override fun onLost(network: Network) {
                    type.value = NetworkType.None
                }
            },
        )
    }

    fun current(): NetworkType = type.value

    private fun typeOf(capabilities: NetworkCapabilities?): NetworkType = when {
        capabilities == null || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ->
            NetworkType.None

        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED) ->
            NetworkType.Unmetered

        else -> NetworkType.Metered
    }
}
