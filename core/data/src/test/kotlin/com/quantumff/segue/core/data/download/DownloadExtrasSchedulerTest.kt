package com.quantumff.segue.core.data.download

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.repository.SubsonicLyricsRepository
import com.quantumff.segue.core.data.testing.FakeClientProvider
import com.quantumff.segue.core.data.testing.SERVER_ID
import com.quantumff.segue.core.data.testing.TestTransactionRunner
import com.quantumff.segue.core.data.testing.downloadedCovers
import com.quantumff.segue.core.data.testing.inMemoryDatabase
import com.quantumff.segue.core.database.model.AlbumEntity
import com.quantumff.segue.core.database.model.DownloadEntity
import com.quantumff.segue.core.database.model.SongEntity
import com.quantumff.segue.core.datastore.DownloadPreferencesDataSource
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.testing.repository.FakeServerCapabilitiesRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Requests for missing covers and lyrics against real unique work, whose constraints are never met here. */
@RunWith(RobolectricTestRunner::class)
class DownloadExtrasSchedulerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = inMemoryDatabase()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val process get() = ProcessLifecycleOwner.get().lifecycle as LifecycleRegistry
    private lateinit var preferences: DownloadPreferencesDataSource
    private lateinit var scheduler: DownloadExtrasScheduler

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        preferences = DownloadPreferencesDataSource(
            PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "prefs.preferences_pb") },
        )
        val clients = FakeClientProvider()
        val extras = DownloadExtras(
            db.downloadDao(),
            downloadedCovers(db, DownloadFiles(tmp.newFolder("downloads"))),
            SubsonicLyricsRepository(
                clients = clients,
                capabilities = FakeServerCapabilitiesRepository(),
                lyricsDao = db.lyricsDao(),
                downloads = db.downloadDao(),
                transactions = TestTransactionRunner(db),
                ioDispatcher = Dispatchers.IO,
            ),
        )
        scheduler = WorkManagerDownloadExtrasScheduler(WorkManager.getInstance(context), extras, preferences)
    }

    @After
    fun tearDown() {
        process.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        scope.cancel()
        db.close()
    }

    private suspend fun downloadWithoutCover() {
        db.albumDao().upsertAll(listOf(AlbumEntity(SERVER_ID, "a", "a", "a", coverArtId = "al-a_1")))
        db.songDao().upsertAll(listOf(SongEntity(SERVER_ID, "s", "s", "s", albumId = "a")))
        db.downloadDao().upsert(DownloadEntity(SERVER_ID, "s", DownloadState.Completed, updatedAt = 1))
    }

    private fun infos(): List<WorkInfo> = WorkManager.getInstance(context)
        .getWorkInfosForUniqueWork(WorkManagerDownloadExtrasScheduler.WORK_NAME).get()

    @Test
    fun `nothing is scheduled when nothing is missing`() = runBlocking<Unit> {
        scheduler.schedule()

        assertThat(infos()).isEmpty()
    }

    @Test
    fun `missing covers wait for a network that downloads may use`() = runBlocking<Unit> {
        downloadWithoutCover()
        preferences.setWifiOnly(true)
        scheduler.schedule()
        assertThat(infos().single().constraints.requiredNetworkType).isEqualTo(NetworkType.UNMETERED)

        preferences.setWifiOnly(false)
        scheduler.schedule(DownloadExtrasScheduler.Urgency.Restart)

        assertThat(infos().single().constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
    }

    @Test
    fun `a request in the background leaves waiting work alone, one from the app starts it over`() = runBlocking<Unit> {
        downloadWithoutCover()
        scheduler.schedule()
        val waiting = infos().single().id

        scheduler.schedule()
        assertThat(infos().single().id).isEqualTo(waiting)

        process.handleLifecycleEvent(Lifecycle.Event.ON_START)
        scheduler.schedule()
        assertThat(infos().single().id).isNotEqualTo(waiting)
    }
}
