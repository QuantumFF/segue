package com.quantumff.segue.core.data.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.annotation.MainThread
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.quantumff.segue.core.common.ApplicationScope
import com.quantumff.segue.core.database.dao.DownloadDao
import com.quantumff.segue.core.datastore.DownloadPreferencesDataSource
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Gets waiting downloads, and covers and lyrics still missing from finished ones, going when there is a new reason to hope: the app comes to the front, or
 * the device joins another network. Without it they could sit out a backoff of hours while the user
 * is on Wi-Fi for twenty minutes. Event-driven, and only while the process is alive; otherwise
 * WorkManager's own backoff goes on. Call [start] once from `Application.onCreate`.
 */
@Singleton
class DownloadWaker @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val dao: DownloadDao,
    private val scheduler: DownloadScheduler,
    private val extras: DownloadExtrasScheduler,
    private val preferences: DownloadPreferencesDataSource,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private var started = false

    @MainThread
    fun start() {
        if (started) return
        started = true
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    scope.launch { wake() }
                }
            },
        )
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val active = connectivity.activeNetwork
        val usable = MutableStateFlow(usableNetwork(active, connectivity.getNetworkCapabilities(active)))
        // The network the process started with is no news: the work may have started it for that.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            usable.drop(1).filterNotNull().collect { network ->
                if (network.unmetered || !preferences.preferences.first().wifiOnly) wake()
            }
        }
        connectivity.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    usable.value = usableNetwork(network, capabilities)
                }

                override fun onLost(network: Network) {
                    usable.value = null
                }
            },
        )
    }

    private suspend fun wake() {
        if (dao.queuedCount() + dao.downloadingCount() > 0) scheduler.retryNow(preferences.preferences.first())
        extras.schedule(DownloadExtrasScheduler.Urgency.Now)
    }

    /** A network WorkManager would run the downloads on; null without validated internet. */
    private fun usableNetwork(network: Network?, capabilities: NetworkCapabilities?): UsableNetwork? =
        if (network != null && capabilities != null &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        ) {
            UsableNetwork(network, capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
        } else {
            null
        }

    private data class UsableNetwork(val network: Network, val unmetered: Boolean)
}
