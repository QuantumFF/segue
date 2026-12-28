package com.quantumff.segue.core.data.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.testing.SERVER_ID
import com.quantumff.segue.core.data.testing.inMemoryDatabase
import com.quantumff.segue.core.database.model.DownloadEntity
import com.quantumff.segue.core.datastore.DownloadPreferencesDataSource
import com.quantumff.segue.core.model.DownloadPreferences
import com.quantumff.segue.core.model.DownloadState
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

/** Waiting downloads getting going again when the app is opened or another network is joined. */
@RunWith(RobolectricTestRunner::class)
class DownloadWakerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val process get() = ProcessLifecycleOwner.get().lifecycle as LifecycleRegistry
    private val scope = CoroutineScope(Dispatchers.Default)
    private val db = inMemoryDatabase()
    private val scheduler = object : DownloadScheduler {
        @Volatile var retries = 0

        override fun schedule(preferences: DownloadPreferences, restart: Boolean) = error("Not a retry")

        override fun retryNow(preferences: DownloadPreferences) {
            retries++
        }
    }
    private val extras = DownloadExtrasScheduler { urgency ->
        assertThat(urgency).isEqualTo(DownloadExtrasScheduler.Urgency.Now)
        extrasRequests++
    }

    @Volatile private var extrasRequests = 0
    private lateinit var preferences: DownloadPreferencesDataSource

    @Before
    fun setUp() {
        preferences = DownloadPreferencesDataSource(
            PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "prefs.preferences_pb") },
        )
    }

    @After
    fun tearDown() {
        process.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        scope.cancel()
        db.close()
    }

    private suspend fun queueOne() =
        db.downloadDao().upsert(DownloadEntity(SERVER_ID, "a", DownloadState.Queued, updatedAt = 0))

    /** The callback the waker registered. */
    private fun startWaker(): ConnectivityManager.NetworkCallback {
        val before = shadowOf(connectivity).networkCallbacks.toSet()
        DownloadWaker(context, db.downloadDao(), scheduler, extras, preferences, scope).start()
        return (shadowOf(connectivity).networkCallbacks - before).single()
    }

    private fun ConnectivityManager.NetworkCallback.joined(network: Network, metered: Boolean) {
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        if (metered) {
            shadowOf(capabilities).removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        } else {
            shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        }
        onCapabilitiesChanged(network, capabilities)
    }

    /** Waits for the background work the last event set off, if any. */
    private suspend fun retries(): Int {
        delay(300)
        return scheduler.retries
    }

    @Test
    fun `opening the app retries what is waiting, and does nothing with an empty queue`() = runBlocking<Unit> {
        startWaker()
        process.handleLifecycleEvent(Lifecycle.Event.ON_START)
        assertThat(retries()).isEqualTo(0)
        // Covers and lyrics may be missing though no song waits.
        assertThat(extrasRequests).isEqualTo(1)

        process.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        queueOne()
        process.handleLifecycleEvent(Lifecycle.Event.ON_START)

        assertThat(retries()).isEqualTo(1)
    }

    @Test
    fun `joining a network retries once if downloads may use it`() = runBlocking<Unit> {
        queueOne()
        preferences.setWifiOnly(true)
        val callback = startWaker()

        callback.joined(ShadowNetwork.newInstance(11), metered = true)
        assertThat(retries()).isEqualTo(0)

        val wifi = ShadowNetwork.newInstance(12)
        callback.joined(wifi, metered = false)
        // Signal strength and the like change all the time.
        callback.joined(wifi, metered = false)
        assertThat(retries()).isEqualTo(1)

        callback.onLost(wifi)
        delay(100)
        callback.joined(wifi, metered = false)
        assertThat(retries()).isEqualTo(2)
    }
}
