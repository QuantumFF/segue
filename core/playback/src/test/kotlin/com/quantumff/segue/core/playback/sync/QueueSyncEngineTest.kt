package com.quantumff.segue.core.playback.sync

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.model.RemotePlayQueue
import com.quantumff.segue.core.model.RemoteQueueOffer
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.playback.testing.FakePlayQueueRemoteRepository
import com.quantumff.segue.core.playback.testing.FakeQueueSnapshotRepository
import com.quantumff.segue.core.testing.repository.FakeUserPreferencesRepository
import java.io.IOException
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class QueueSyncEngineTest {
    private val remote = FakePlayQueueRemoteRepository(clientName = "Segue-own")
    private val snapshots = FakeQueueSnapshotRepository()
    private val preferences = FakeUserPreferencesRepository()

    private fun TestScope.engine() = QueueSyncEngine(remote, snapshots, preferences, backgroundScope)

    private val state = QueueState(listOf("s3", "s1", "s2"), currentIndex = 1, positionMillis = 42_000)

    private fun remoteQueue(by: String = "Feishin", changedAt: Long = 5_000) = RemotePlayQueue(
        songs = listOf("r1", "r2").map {
            Song(id = it, title = "Title $it", albumId = null, album = null, artist = "Artist $it", artistId = null)
        }.toImmutableList(),
        currentIndex = 1,
        positionMillis = 3_000,
        changedAt = changedAt,
        changedBy = by,
    )

    /** What [remoteQueue] is offered as. */
    private val offer = RemoteQueueOffer(
        "Feishin",
        trackCount = 2,
        currentTitle = "Title r2",
        positionMillis = 3_000,
        changedAt = 5_000,
        currentArtist = "Artist r2",
    )

    // --- Upload and snapshot ----------------------------------------------------------------

    @Test
    fun `queue events are debounced into one snapshot and one upload of the effective order`() = runTest {
        val engine = engine()
        engine.onQueueEvent(QueueEvent.TrackTransition, state.copy(positionMillis = 0))
        engine.onQueueEvent(QueueEvent.Seek, state.copy(positionMillis = 30_000))
        engine.onQueueEvent(QueueEvent.Seek, state)
        advanceTimeBy(QueueSyncEngine.DEBOUNCE_MILLIS + 1)

        assertThat(remote.saves).containsExactly(state)
        assertThat(snapshots.saves).containsExactly(state)
    }

    @Test
    fun `going to the background flushes at once`() = runTest {
        val engine = engine()
        engine.onQueueEvent(QueueEvent.Pause, state.copy(positionMillis = 1))
        engine.flush(state)
        runCurrent()

        assertThat(remote.saves).containsExactly(state)
        assertThat(snapshots.saves).containsExactly(state)
        advanceTimeBy(60_000)
        assertThat(remote.saves).hasSize(1)
    }

    @Test
    fun `with queue sync off the snapshot is still saved but nothing is uploaded`() = runTest {
        preferences.preferences.update { it.copy(queueSyncEnabled = false) }
        val engine = engine()
        engine.onQueueEvent(QueueEvent.QueueEdit, state)
        advanceTimeBy(QueueSyncEngine.DEBOUNCE_MILLIS + 1)

        assertThat(snapshots.saves).containsExactly(state)
        assertThat(remote.saves).isEmpty()
    }

    @Test
    fun `offline the snapshot is saved and the upload is retried on the next flush`() = runTest {
        remote.saveError = RemoteException.Unreachable(IOException("offline"))
        val engine = engine()
        engine.onQueueEvent(QueueEvent.Pause, state)
        advanceTimeBy(QueueSyncEngine.DEBOUNCE_MILLIS + 1)
        assertThat(snapshots.saves).containsExactly(state)
        assertThat(remote.saves).isEmpty()

        remote.saveError = null
        engine.flush(state)
        runCurrent()
        assertThat(remote.saves).containsExactly(state)
    }

    @Test
    fun `an empty queue is neither saved nor uploaded`() = runTest {
        val engine = engine()
        engine.onQueueEvent(QueueEvent.QueueEdit, QueueState(emptyList(), -1, 0))
        engine.flush(null)
        advanceTimeBy(10_000)
        assertThat(snapshots.saves).isEmpty()
        assertThat(remote.saves).isEmpty()
    }

    @Test
    fun `a cleared queue leaves this device's saved queue at once, and the server's after the quiet period`() =
        runTest {
            val engine = engine()
            engine.onQueueEvent(QueueEvent.QueueEdit, state)
            advanceTimeBy(QueueSyncEngine.DEBOUNCE_MILLIS + 1)
            engine.onQueueCleared()
            runCurrent()

            // The empty widget reads the saved queue to decide what its tap does.
            val cleared = QueueState(emptyList(), -1, 0)
            assertThat(snapshots.saves).containsExactly(state, cleared).inOrder()
            assertThat(remote.saves).containsExactly(state)

            advanceTimeBy(QueueSyncEngine.DEBOUNCE_MILLIS + 1)
            assertThat(remote.saves).containsExactly(state, cleared).inOrder()
        }

    // --- Download and conflicts -------------------------------------------------------------

    @Test
    fun `a newer queue from another device is offered for the banner`() = runTest {
        snapshots.save(listOf("x"), 0, 0) // updatedAt 0 in the fake
        remote.queue = remoteQueue()
        val engine = engine()
        engine.checkRemote(isPlayingLocally = false)

        assertThat(engine.remoteOffer.value).isEqualTo(offer)
    }

    @Test
    fun `with auto adopt on the queue is handed over for adoption instead of offered`() = runTest {
        preferences.preferences.update { it.copy(adoptRemoteQueueAutomatically = true) }
        remote.queue = remoteQueue()
        val engine = engine()
        engine.adoptions.test {
            engine.checkRemote(isPlayingLocally = false)
            assertThat(awaitItem().queue).isEqualTo(remoteQueue())
        }
        assertThat(engine.remoteOffer.value).isNull()
        assertThat(engine.takeAdoption()?.queue).isEqualTo(remoteQueue())
        assertThat(engine.takeAdoption()).isNull()
    }

    @Test
    fun `auto adopt over an empty local queue has nothing to undo`() = runTest {
        preferences.preferences.update { it.copy(adoptRemoteQueueAutomatically = true) }
        remote.queue = remoteQueue()
        val engine = engine()
        engine.adoptions.test {
            engine.checkRemote(isPlayingLocally = false)
            assertThat(awaitItem().undo).isNull()
        }
        assertThat(engine.takeAdoptionUndo()).isNull()
    }

    @Test
    fun `playing something else drops the undo`() = runTest {
        preferences.preferences.update { it.copy(adoptRemoteQueueAutomatically = true) }
        snapshots.save(listOf("x"), 0, 0)
        remote.queue = remoteQueue()
        val engine = engine()
        engine.adoptions.test {
            engine.checkRemote(isPlayingLocally = false)
            awaitItem()
        }

        engine.onLocalPlaybackStarted()

        assertThat(engine.takeAdoptionUndo()).isNull()
    }

    @Test
    fun `a dismissed queue is not offered again`() = runTest {
        remote.queue = remoteQueue()
        val engine = engine()
        engine.checkRemote(isPlayingLocally = false)
        engine.dismissOffer()
        assertThat(engine.remoteOffer.value).isNull()

        engine.checkRemote(isPlayingLocally = false)
        assertThat(engine.remoteOffer.value).isNull()
    }

    @Test
    fun `a dismissed queue stays dismissed after a restart`() = runTest {
        snapshots.save(listOf("x"), 0, 0)
        remote.queue = remoteQueue(changedAt = 5_000)
        val engine = engine()
        engine.checkRemote(isPlayingLocally = false)
        engine.dismissOffer()
        runCurrent()
        assertThat(snapshots.seen).isEqualTo(5_000)

        val afterRestart = engine()
        afterRestart.checkRemote(isPlayingLocally = false)
        assertThat(afterRestart.remoteOffer.value).isNull()
        assertThat(snapshots.snapshot.value!!.songIds).containsExactly("x")
    }

    @Test
    fun `accepting the offer stages the offered queue for the player, without undo`() = runTest {
        remote.queue = remoteQueue()
        val engine = engine()
        assertThat(engine.acceptOffer()).isNull()
        engine.checkRemote(isPlayingLocally = false)

        assertThat(engine.acceptOffer()).isEqualTo(RemoteAdoption(remoteQueue(), undo = null))
        assertThat(engine.remoteOffer.value).isNull()
        assertThat(engine.takeAdoption()).isEqualTo(RemoteAdoption(remoteQueue(), undo = null))
        assertThat(engine.acceptOffer()).isNull()
    }

    @Test
    fun `an adoption that never reached the player is unstaged, undo and all`() = runTest {
        preferences.preferences.update { it.copy(adoptRemoteQueueAutomatically = true) }
        snapshots.save(listOf("x"), 0, 0)
        remote.queue = remoteQueue()
        val engine = engine()
        lateinit var adoption: RemoteAdoption
        engine.adoptions.test {
            engine.checkRemote(isPlayingLocally = false)
            adoption = awaitItem()
        }

        engine.abandonAdoption(adoption)

        assertThat(engine.takeAdoption()).isNull()
        assertThat(engine.takeAdoptionUndo()).isNull()
    }

    @Test
    fun `an adoption the player took is not the controller's to abandon`() = runTest {
        preferences.preferences.update { it.copy(adoptRemoteQueueAutomatically = true) }
        snapshots.save(listOf("x"), 0, 0)
        remote.queue = remoteQueue()
        val engine = engine()
        lateinit var adoption: RemoteAdoption
        engine.adoptions.test {
            engine.checkRemote(isPlayingLocally = false)
            adoption = awaitItem()
        }
        assertThat(engine.takeAdoption()).isSameInstanceAs(adoption)

        // The player adopted it, and the answer was lost on the way back.
        engine.abandonAdoption(adoption)

        assertThat(engine.takeAdoptionUndo()?.songIds).containsExactly("x")
    }

    @Test
    fun `with queue sync off the server is not asked`() = runTest {
        preferences.preferences.update { it.copy(queueSyncEnabled = false) }
        remote.queue = remoteQueue()
        val engine = engine()
        engine.checkRemote(isPlayingLocally = false)
        assertThat(engine.remoteOffer.value).isNull()
        assertThat(remote.fetches).isEqualTo(0)
    }

    // --- Play pressed outside the app ---------------------------------------------------------

    @Test
    fun `with auto adopt on, play outside the app stages a newer queue to play, with nothing to undo`() = runTest {
        preferences.preferences.update { it.copy(adoptRemoteQueueAutomatically = true) }
        snapshots.save(listOf("x"), 0, 0)
        remote.queue = remoteQueue(changedAt = 5_000)
        val engine = engine()
        engine.adoptions.test {
            assertThat(engine.syncForResume(canNotify = true)).isTrue()
            expectNoEvents() // No "Continued from" snackbar: it plays at once.
        }
        runCurrent()

        val adoption = RemoteAdoption(remoteQueue(changedAt = 5_000), undo = null)
        assertThat(engine.takeAdoption()).isEqualTo(adoption)
        assertThat(engine.takeAdoptionUndo()).isNull()
        assertThat(engine.remoteOffer.value).isNull()
        engine.markAdopted(adoption, state)
        runCurrent()
        assertThat(snapshots.seen).isEqualTo(5_000)
    }

    @Test
    fun `with auto adopt off, play outside the app plays on and offers a newer queue in a notification`() = runTest {
        remote.queue = remoteQueue(changedAt = 5_000)
        val engine = engine()
        assertThat(engine.syncForResume(canNotify = true)).isFalse()
        runCurrent()

        assertThat(engine.remoteOffer.value).isEqualTo(offer)
        assertThat(engine.notificationOffer.value).isEqualTo(offer)
        assertThat(engine.takeAdoption()).isNull()
    }

    @Test
    fun `playing on keeps the notification's offer, and play does not ask the server again`() = runTest {
        remote.queue = remoteQueue()
        val engine = engine()
        engine.syncForResume(canNotify = true)
        runCurrent()

        engine.onLocalPlaybackStarted()
        engine.syncForResume(canNotify = true)
        runCurrent()

        assertThat(engine.notificationOffer.value).isNotNull()
        assertThat(remote.fetches).isEqualTo(1)
        assertThat(engine.acceptOffer()?.queue).isEqualTo(remoteQueue())
    }

    @Test
    fun `the notification's offer outlives this device's own saves and moves to the banner`() = runTest {
        remote.queue = remoteQueue(changedAt = 5_000)
        val engine = engine()
        engine.syncForResume(canNotify = true)
        runCurrent()

        // Playing on uploaded this device's queue over it.
        remote.queue = remoteQueue(by = "Segue-own", changedAt = 6_000)
        engine.checkRemote(isPlayingLocally = true)

        assertThat(engine.remoteOffer.value?.deviceName).isEqualTo("Feishin")
        assertThat(engine.notificationOffer.value).isNull()
        assertThat(engine.acceptOffer()?.queue).isEqualTo(remoteQueue(changedAt = 5_000))
    }

    @Test
    fun `without notifications, or with the notification turned off, play outside the app does not ask the server`() =
        runTest {
            remote.queue = remoteQueue()
            val engine = engine()
            assertThat(engine.syncForResume(canNotify = false)).isFalse()
            preferences.preferences.update { it.copy(offerRemoteQueueInNotification = false) }
            assertThat(engine.syncForResume(canNotify = true)).isFalse()
            runCurrent()

            assertThat(remote.fetches).isEqualTo(0)
            assertThat(engine.notificationOffer.value).isNull()
        }

    @Test
    fun `play outside the app plays on when the server is slow or unreachable`() = runTest {
        preferences.preferences.update { it.copy(adoptRemoteQueueAutomatically = true) }
        remote.queue = remoteQueue()
        remote.fetchDelayMillis = QueueSyncEngine.RESUME_CHECK_TIMEOUT_MILLIS + 1
        val engine = engine()
        assertThat(engine.syncForResume(canNotify = true)).isFalse()
        assertThat(currentTime).isEqualTo(QueueSyncEngine.RESUME_CHECK_TIMEOUT_MILLIS)

        remote.fetchDelayMillis = 0
        remote.fetchError = RemoteException.Unreachable(IOException("offline"))
        assertThat(engine.syncForResume(canNotify = true)).isFalse()
        assertThat(engine.takeAdoption()).isNull()
    }

    // --- A check the server missed --------------------------------------------------------------

    private val unreachable = RemoteException.Unreachable(IOException("no VPN"))

    /** The app started while the server could not be reached, with another client's queue saved there. */
    private suspend fun TestScope.engineAfterMissedCheck(): QueueSyncEngine {
        remote.queue = remoteQueue(changedAt = 5_000)
        remote.fetchError = unreachable
        remote.saveError = unreachable
        return engine().also { it.checkRemote(isPlayingLocally = false) }
    }

    private fun serverIsBack() {
        remote.fetchError = null
        remote.saveError = null
    }

    private fun TestScope.songChange(engine: QueueSyncEngine, state: QueueState = this@QueueSyncEngineTest.state) {
        engine.onQueueEvent(QueueEvent.TrackTransition, state)
        advanceTimeBy(QueueSyncEngine.DEBOUNCE_MILLIS + 1)
    }

    @Test
    fun `after a missed check another device's queue is offered instead of overwritten`() = runTest {
        val engine = engineAfterMissedCheck()
        engine.onLocalPlaybackStarted()
        songChange(engine)

        serverIsBack()
        songChange(engine, state.copy(currentIndex = 2))

        assertThat(remote.saves).isEmpty()
        assertThat(engine.remoteOffer.value).isEqualTo(offer)
        assertThat(engine.notificationOffer.value).isEqualTo(offer)
        assertThat(engine.fetchNow()).isEqualTo(remoteQueue(changedAt = 5_000))
    }

    /** The network is back during the first song, or Offline mode is on: nothing was uploaded, nor failed to. */
    @Test
    fun `the first upload after play outside the app while offline asks the server first`() = runTest {
        remote.queue = remoteQueue(changedAt = 5_000)
        val engine = engine()
        engine.putOffCheck()
        engine.onLocalPlaybackStarted()

        engine.onNetworkRestored(state)
        runCurrent()

        assertThat(remote.saves).isEmpty()
        assertThat(engine.remoteOffer.value).isEqualTo(offer)
    }

    /** The headset, a widget or Bluetooth started the process offline: the app never showed, so nothing checked. */
    @Test
    fun `playing in a process started offline outside the app does not overwrite another device's queue`() = runTest {
        remote.queue = remoteQueue(changedAt = 5_000)
        remote.fetchError = unreachable
        remote.saveError = unreachable
        val engine = engine()
        engine.onLocalPlaybackStarted()
        songChange(engine)

        serverIsBack()
        engine.onNetworkRestored(state)
        runCurrent()

        assertThat(remote.saves).isEmpty()
        assertThat(engine.remoteOffer.value).isEqualTo(offer)
    }

    @Test
    fun `an offer found after a missed check outlives playing on and leaving the app, and is not overwritten`() =
        runTest {
            val engine = engineAfterMissedCheck()
            serverIsBack()
            engine.checkRemote(isPlayingLocally = true)
            engine.onLocalPlaybackStarted()
            songChange(engine)
            engine.flush(state)
            runCurrent()
            engine.checkRemote(isPlayingLocally = true)
            songChange(engine, state.copy(currentIndex = 2))

            assertThat(engine.remoteOffer.value).isEqualTo(offer)
            assertThat(remote.saves).isEmpty()
        }

    @Test
    fun `an offer found while playing outlives a pause, a return to the app and playing on`() = runTest {
        val engine = engineAfterMissedCheck()
        serverIsBack()
        songChange(engine)
        engine.checkRemote(isPlayingLocally = false)
        engine.onLocalPlaybackStarted()
        songChange(engine, state.copy(currentIndex = 2))

        assertThat(engine.remoteOffer.value).isEqualTo(offer)
        assertThat(remote.saves).isEmpty()
    }

    @Test
    fun `dismissing the offer found after a missed check lets this device's queue upload again`() = runTest {
        val engine = engineAfterMissedCheck()
        serverIsBack()
        songChange(engine)
        engine.dismissOffer()
        songChange(engine)

        assertThat(remote.saves).containsExactly(state)
        assertThat(engine.remoteOffer.value).isNull()
    }

    @Test
    fun `playing the local queue declines an offer found after a missed check while nothing played`() = runTest {
        val engine = engineAfterMissedCheck()
        serverIsBack()
        engine.checkRemote(isPlayingLocally = false)
        engine.flush(state)
        runCurrent()
        assertThat(remote.saves).isEmpty()

        engine.onLocalPlaybackStarted()
        songChange(engine)

        assertThat(engine.remoteOffer.value).isNull()
        assertThat(remote.saves).containsExactly(state)
    }

    @Test
    fun `accepting the offer uploads nothing before the player has the adopted queue`() = runTest {
        val engine = engineAfterMissedCheck()
        serverIsBack()
        songChange(engine)
        assertThat(engine.acceptOffer()).isNotNull()
        engine.flush(state)
        runCurrent()

        assertThat(remote.saves).isEmpty()
    }

    @Test
    fun `after a missed check this device's own queue is uploaded, asking the server only once`() = runTest {
        val engine = engineAfterMissedCheck()
        remote.queue = remoteQueue(by = "Segue-own")
        serverIsBack()
        val moved = state.copy(currentIndex = 2)
        songChange(engine)
        songChange(engine, moved)

        assertThat(remote.saves).containsExactly(state, moved).inOrder()
        assertThat(remote.fetches).isEqualTo(2) // The missed check and its retry.
    }

    @Test
    fun `play outside the app that gave up on a slow server does not overwrite its queue`() = runTest {
        preferences.preferences.update { it.copy(adoptRemoteQueueAutomatically = true) }
        remote.queue = remoteQueue()
        remote.fetchDelayMillis = QueueSyncEngine.RESUME_CHECK_TIMEOUT_MILLIS + 1
        val engine = engine()
        assertThat(engine.syncForResume(canNotify = true)).isFalse()

        remote.fetchDelayMillis = 0
        songChange(engine)

        assertThat(remote.saves).isEmpty()
        assertThat(engine.remoteOffer.value).isEqualTo(offer)
    }

    @Test
    fun `with the notification turned off, a queue found after a missed check is offered only in the app`() = runTest {
        preferences.preferences.update { it.copy(offerRemoteQueueInNotification = false) }
        val engine = engineAfterMissedCheck()
        serverIsBack()
        songChange(engine)
        engine.onLocalPlaybackStarted()

        assertThat(engine.remoteOffer.value).isEqualTo(offer)
        assertThat(engine.notificationOffer.value).isNull()
    }

    @Test
    fun `a changed network asks the server again only after a missed check`() = runTest {
        val engine = engineAfterMissedCheck()
        serverIsBack()
        engine.retryMissedCheck { false }
        engine.retryMissedCheck { false }

        assertThat(engine.remoteOffer.value).isEqualTo(offer)
        assertThat(remote.fetches).isEqualTo(2)
    }

    // --- By hand ------------------------------------------------------------------------------

    @Test
    fun `uploading by hand saves at once, even with queue sync off, and is not uploaded again`() = runTest {
        preferences.preferences.update { it.copy(queueSyncEnabled = false) }
        val engine = engine()
        engine.uploadNow(state)
        assertThat(remote.saves).containsExactly(state)

        preferences.preferences.update { it.copy(queueSyncEnabled = true) }
        engine.onQueueEvent(QueueEvent.Pause, state)
        advanceTimeBy(QueueSyncEngine.DEBOUNCE_MILLIS + 1)
        assertThat(remote.saves).containsExactly(state)
    }

    @Test
    fun `uploading by hand declines the offered queue`() = runTest {
        remote.queue = remoteQueue(changedAt = 5_000)
        val engine = engine()
        engine.checkRemote(isPlayingLocally = false)
        engine.uploadNow(state)
        runCurrent()
        assertThat(engine.remoteOffer.value).isNull()
        assertThat(snapshots.seen).isEqualTo(5_000)
    }

    @Test
    fun `a failed upload by hand throws and is retried by the next event`() = runTest {
        remote.saveError = RemoteException.Unreachable(IOException("offline"))
        val engine = engine()
        val error = runCatching { engine.uploadNow(state) }.exceptionOrNull()
        assertThat(error).isInstanceOf(RemoteException::class.java)

        remote.saveError = null
        engine.onQueueEvent(QueueEvent.Pause, state)
        advanceTimeBy(QueueSyncEngine.DEBOUNCE_MILLIS + 1)
        assertThat(remote.saves).containsExactly(state)
    }

    @Test
    fun `downloading by hand returns any saved queue, our own and with queue sync off included`() = runTest {
        preferences.preferences.update { it.copy(queueSyncEnabled = false) }
        remote.queue = remoteQueue(by = "Segue-own")
        assertThat(engine().fetchNow()).isEqualTo(remoteQueue(by = "Segue-own"))
    }

    // --- Clock skew ---------------------------------------------------------------------------

    @Test
    fun `our own save read back from the server is remembered by its server time`() = runTest {
        remote.queue = remoteQueue(by = "Segue-own", changedAt = 8_000)
        val engine = engine()
        engine.checkRemote(isPlayingLocally = false)
        assertThat(snapshots.seen).isEqualTo(8_000)

        // Another client saves later by the server clock: offered whatever this device's clock says.
        snapshots.now = Long.MAX_VALUE / 2
        snapshots.save(listOf("x"), 0, 0)
        remote.queue = remoteQueue(changedAt = 9_000)
        engine.checkRemote(isPlayingLocally = false)
        assertThat(engine.remoteOffer.value?.deviceName).isEqualTo("Feishin")
    }

    @Test
    fun `starting local playback retires the offer`() = runTest {
        remote.queue = remoteQueue(changedAt = 5_000)
        val engine = engine()
        engine.checkRemote(isPlayingLocally = false)
        assertThat(engine.remoteOffer.value).isNotNull()

        engine.onLocalPlaybackStarted()
        runCurrent()
        assertThat(engine.remoteOffer.value).isNull()
        assertThat(snapshots.seen).isEqualTo(5_000)
    }

    @Test
    fun `an offer is withdrawn when our own save has replaced it on the server`() = runTest {
        remote.queue = remoteQueue(changedAt = 5_000)
        val engine = engine()
        engine.checkRemote(isPlayingLocally = false)
        remote.queue = remoteQueue(by = "Segue-own", changedAt = 6_000)
        engine.checkRemote(isPlayingLocally = false)
        assertThat(engine.remoteOffer.value).isNull()
    }
}
