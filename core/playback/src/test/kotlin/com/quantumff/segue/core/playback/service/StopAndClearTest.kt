package com.quantumff.segue.core.playback.service

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.model.DownloadedLibrary
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.SleepTimer
import com.quantumff.segue.core.playback.media.toMediaItem
import com.quantumff.segue.core.playback.sleep.SleepTimerController
import com.quantumff.segue.core.playback.sync.QueueState
import com.quantumff.segue.core.playback.sync.QueueSyncEngine
import com.quantumff.segue.core.playback.sync.QueueSyncListener
import com.quantumff.segue.core.playback.testing.FakePlayQueueRemoteRepository
import com.quantumff.segue.core.playback.testing.FakeQueueSnapshotRepository
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.repository.FakeUserPreferencesRepository
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Stop and clear, and its Undo, on a real player with queue sync listening to it as in the service. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StopAndClearTest {
    private val exo = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build()
    private val player = SeguePlayer(exo)
    private val remote = FakePlayQueueRemoteRepository(clientName = "Segue-own")
    private val snapshots = FakeQueueSnapshotRepository()

    /** Null online; offline the downloaded songs. */
    private var downloaded: Set<String>? = null
    private val editor = QueueEditor(player, offline = { downloaded?.let { DownloadedLibrary(songIds = it) } })

    private lateinit var queueSync: QueueSyncEngine
    private lateinit var sleepTimer: SleepTimerController
    private lateinit var stopAndClear: StopAndClear

    private val album = QueueSource.Album("al", "In Rainbows")
    private val cleared = QueueState(emptyList(), currentIndex = -1, positionMillis = 0)

    @After
    fun tearDown() = exo.release()

    private fun items(vararg ids: String) = ids.map { TestData.song(it).toMediaItem() }

    /** Wires everything as the service does, with a, b and c playing from b at 5 s, saved and uploaded. */
    private suspend fun TestScope.playing() {
        queueSync = QueueSyncEngine(remote, snapshots, FakeUserPreferencesRepository(), backgroundScope)
        exo.addListener(QueueSyncListener(player, queueSync))
        sleepTimer = SleepTimerController(exo, backgroundScope) {}
        exo.addListener(sleepTimer)
        stopAndClear = StopAndClear(player, editor, queueSync, sleepTimer)
        editor.queue(items("a", "b", "c"), QueuePlacement.Replace, source = album)
        player.seekTo(1, 5_000)
        settle()
        remote.saves.clear()
        snapshots.saves.clear()
    }

    /** Longer than queue sync's quiet period. */
    private fun TestScope.settle() = advanceTimeBy(QueueSyncEngine.DEBOUNCE_MILLIS + 1)

    private fun queueIds() = List(exo.mediaItemCount) { exo.getMediaItemAt(it).mediaId }

    @Test
    fun `it stops playback, empties the queue and ends the sleep timer`() = runTest {
        playing()
        sleepTimer.set(SleepTimer.EndOfAlbum)

        assertThat(stopAndClear.clear()).isGreaterThan(0)

        assertThat(queueIds()).isEmpty()
        assertThat(exo.playWhenReady).isFalse()
        assertThat(exo.playbackState).isEqualTo(Player.STATE_IDLE)
        assertThat(sleepTimer.timer).isNull()
    }

    @Test
    fun `undo brings back the whole queue as it was, paused`() = runTest {
        playing()
        player.repeatMode = Player.REPEAT_MODE_ALL
        sleepTimer.set(SleepTimer.EndOfAlbum)
        // Not downloaded: it was the user's own queue, so it comes back anyway.
        downloaded = emptySet()

        val number = stopAndClear.clear()
        player.repeatMode = Player.REPEAT_MODE_OFF
        assertThat(stopAndClear.undo(number)).isTrue()

        assertThat(player.queueState()).isEqualTo(QueueState(listOf("a", "b", "c"), 1, 5_000, album))
        assertThat(exo.repeatMode).isEqualTo(Player.REPEAT_MODE_ALL)
        assertThat(exo.playWhenReady).isFalse()
        assertThat(sleepTimer.timer).isEqualTo(SleepTimer.EndOfAlbum)
        // Once only.
        assertThat(stopAndClear.undo(number)).isFalse()
    }

    @Test
    fun `an empty queue has nothing to clear`() = runTest {
        playing()
        player.clearMediaItems()

        assertThat(stopAndClear.clear()).isEqualTo(0)
    }

    @Test
    fun `another queue change drops the pending undo`() = runTest {
        playing()
        val number = stopAndClear.clear()

        editor.queue(items("n"), QueuePlacement.End)

        assertThat(editor.replacedQueuesGone.value).isEqualTo(number)
        assertThat(stopAndClear.undo(number)).isFalse()
        assertThat(queueIds()).containsExactly("n")
    }

    @Test
    fun `an earlier clear's late answer leaves a later one alone`() = runTest {
        playing()
        val first = stopAndClear.clear()
        editor.queue(items("n"), QueuePlacement.Replace)
        val second = stopAndClear.clear()

        stopAndClear.keepCleared(first)
        assertThat(stopAndClear.undo(first)).isFalse()

        assertThat(stopAndClear.undo(second)).isTrue()
        assertThat(queueIds()).containsExactly("n")
    }

    // --- Queue sync ---------------------------------------------------------------------------

    @Test
    fun `nothing is uploaded during the Undo window, then the empty queue once`() = runTest {
        playing()
        val number = stopAndClear.clear()
        settle()
        // To the background, and the network comes back: the service reports no queue.
        queueSync.flush(null)
        queueSync.onNetworkRestored(null)
        settle()
        assertThat(remote.saves).isEmpty()
        // This device's saved queue does not wait.
        assertThat(snapshots.saves).containsExactly(cleared)

        stopAndClear.keepCleared(number)
        stopAndClear.keepCleared(number)
        stopAndClear.close()
        settle()

        assertThat(remote.saves).containsExactly(cleared)
        assertThat(stopAndClear.undo(number)).isFalse()
    }

    @Test
    fun `after undo neither the cleared nor the restored queue is uploaded`() = runTest {
        playing()
        val number = stopAndClear.clear()
        settle()

        stopAndClear.undo(number)
        runCurrent()
        assertThat(snapshots.saves.last()).isEqualTo(QueueState(listOf("a", "b", "c"), 1, 5_000, album))
        settle()
        queueSync.flush(player.queueState())
        stopAndClear.keepCleared(number)
        stopAndClear.close()
        settle()

        assertThat(remote.saves).isEmpty()
    }

    @Test
    fun `an edit from just before the clear is uploaded after undo, not during the window`() = runTest {
        playing()
        player.removeMediaItem(0)
        val number = stopAndClear.clear()
        settle()
        assertThat(remote.saves).isEmpty()

        stopAndClear.undo(number)
        settle()

        assertThat(remote.saves).containsExactly(QueueState(listOf("b", "c"), 0, 5_000))
    }

    @Test
    fun `an edit that failed to upload before the clear is uploaded after undo`() = runTest {
        playing()
        remote.saveError = RemoteException.Unreachable(IOException("offline"))
        player.removeMediaItem(0)
        settle()
        remote.saveError = null

        val number = stopAndClear.clear()
        queueSync.onNetworkRestored(null)
        settle()
        assertThat(remote.saves).isEmpty()

        stopAndClear.undo(number)
        settle()
        assertThat(remote.saves).containsExactly(QueueState(listOf("b", "c"), 0, 5_000))
    }

    @Test
    fun `an upload still waiting for the one before it does not start during the window`() = runTest {
        playing()
        remote.saveDelayMillis = 30_000
        player.removeMediaItem(0)
        settle()
        player.removeMediaItem(1)
        settle()

        stopAndClear.clear()
        advanceTimeBy(120_000)

        // The one that had started before the clear, and no other.
        assertThat(remote.saves).containsExactly(QueueState(listOf("b", "c"), 0, 5_000))
    }

    @Test
    fun `a queue change that ends the window uploads that queue, never the empty one`() = runTest {
        playing()
        val number = stopAndClear.clear()
        settle()

        editor.queue(items("n"), QueuePlacement.Replace)
        // The app takes the snackbar down, which reports it gone without Undo.
        stopAndClear.keepCleared(number)
        settle()

        assertThat(remote.saves).containsExactly(QueueState(listOf("n"), 0, 0))
    }

    @Test
    fun `the service stopping during the window uploads the empty queue at once`() = runTest {
        playing()
        stopAndClear.clear()

        stopAndClear.close()
        runCurrent()

        assertThat(remote.saves).containsExactly(cleared)
    }

    @Test
    fun `an empty queue that failed to upload is retried when the network comes back`() = runTest {
        playing()
        remote.saveError = RemoteException.Unreachable(IOException("offline"))
        stopAndClear.keepCleared(stopAndClear.clear())
        settle()
        remote.saveError = null

        queueSync.onNetworkRestored(null)
        settle()

        assertThat(remote.saves).containsExactly(cleared)
    }

    @Test
    fun `the plain clear of the menu is uploaded without a window`() = runTest {
        playing()

        player.clearMediaItems()
        settle()

        assertThat(remote.saves).containsExactly(cleared)
    }
}
