package com.quantumff.segue.core.playback.service

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.repository.StarRatingRepository
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.playback.R
import com.quantumff.segue.core.playback.media.isStarred
import com.quantumff.segue.core.playback.media.toMediaItem
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.repository.FakeStarRatingRepository
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FavoriteToggleTest {
    private val exo = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build()
    private val player = SeguePlayer(exo)
    private val editor = QueueEditor(player, offline = { null })
    private val starRatings = FakeStarRatingRepository()
    private var changes = 0

    @After
    fun tearDown() = exo.release()

    private val snackbars = Snackbars()

    private fun TestScope.toggle(starRatings: StarRatingRepository = this@FavoriteToggleTest.starRatings) =
        FavoriteToggle(
            player,
            editor,
            starRatings,
            snackbars,
            callScope = backgroundScope,
            playerScope = backgroundScope,
        ) {
            changes++
        }

    private val couldNotSave = SnackbarText.of(R.string.playback_favorite_failed)

    /** a, b, a again; the first a plays. */
    private fun queue() = player.setMediaItems(listOf("a", "b", "a").map { TestData.song(it).toMediaItem() }, 0, 0)

    private fun hearts() = List(exo.mediaItemCount) { exo.getMediaItemAt(it).isStarred }

    @Test
    fun `the heart changes at once on every item of the song, and the server call follows`() = runTest {
        queue()

        toggle().toggle()

        assertThat(hearts()).containsExactly(true, false, true).inOrder()
        assertThat(changes).isEqualTo(1)
        runCurrent()
        assertThat(starRatings.starred[MediaKind.Song to "a"]).isTrue()
        assertThat(hearts()).containsExactly(true, false, true).inOrder()
    }

    @Test
    fun `toggling a favorite unstars it`() = runTest {
        queue()
        val favorite = toggle()
        favorite.toggle()
        runCurrent()

        favorite.toggle()
        runCurrent()

        assertThat(hearts()).containsExactly(false, false, false)
        assertThat(starRatings.starred[MediaKind.Song to "a"]).isFalse()
    }

    @Test
    fun `a failed server call puts the hearts back`() = runTest {
        queue()
        starRatings.error = RemoteException.Unreachable(IOException("offline"))

        toggle().toggle()
        assertThat(hearts()).containsExactly(true, false, true).inOrder()
        runCurrent()

        assertThat(hearts()).containsExactly(false, false, false)
        assertThat(changes).isEqualTo(2)
    }

    @Test
    fun `quick toggles that all fail put back the heart from before them`() = runTest {
        queue()
        starRatings.error = RemoteException.Unreachable(IOException("offline"))
        val favorite = toggle()

        favorite.toggle()
        favorite.toggle()
        runCurrent()

        assertThat(hearts()).containsExactly(false, false, false)
    }

    @Test
    fun `a later failed toggle goes back to what the server accepted`() = runTest {
        queue()
        val favorite = toggle()
        favorite.toggle()
        runCurrent()
        starRatings.error = RemoteException.Unreachable(IOException("offline"))

        favorite.toggle()
        favorite.toggle()
        favorite.toggle()
        runCurrent()

        assertThat(hearts()).containsExactly(true, false, true).inOrder()
    }

    @Test
    fun `playback carries on through a toggle`() = runTest {
        queue()
        player.seekTo(0, 1_234)

        toggle().toggle()

        assertThat(exo.currentMediaItemIndex).isEqualTo(0)
        assertThat(exo.currentPosition).isEqualTo(1_234)
    }

    @Test
    fun `a queued song that is not playing can be toggled by its ID`() = runTest {
        queue()

        toggle().toggle(songId = "b")

        assertThat(hearts()).containsExactly(false, true, false).inOrder()
        runCurrent()
        assertThat(starRatings.starred[MediaKind.Song to "b"]).isTrue()
        assertThat(exo.currentMediaItemIndex).isEqualTo(0)
    }

    @Test
    fun `a song that is not queued is not toggled`() = runTest {
        queue()

        toggle().toggle(songId = "z")
        runCurrent()

        assertThat(starRatings.starred).isEmpty()
        assertThat(changes).isEqualTo(0)
    }

    @Test
    fun `nothing queued, nothing to toggle`() = runTest {
        toggle().toggle()
        runCurrent()

        assertThat(starRatings.starred).isEmpty()
        assertThat(changes).isEqualTo(0)
    }

    @Test
    fun `favoriting stars the song`() = runTest {
        queue()

        toggle().favorite("a")

        assertThat(hearts()).containsExactly(true, false, true).inOrder()
        runCurrent()
        assertThat(starRatings.starred[MediaKind.Song to "a"]).isTrue()
    }

    @Test
    fun `favoriting a favorite keeps it`() = runTest {
        queue()
        val favorite = toggle()
        favorite.favorite("a")
        runCurrent()

        favorite.favorite("a")
        runCurrent()

        assertThat(hearts()).containsExactly(true, false, true).inOrder()
        assertThat(starRatings.starred[MediaKind.Song to "a"]).isTrue()
    }

    @Test
    fun `favoriting a song unfavorited on another screen asks the server, and says when that fails`() = runTest {
        // The queue still shows the heart from before.
        player.setMediaItem(TestData.song("a", starredAt = 1_000).toMediaItem())
        starRatings.error = RemoteException.Unreachable(IOException("offline"))
        val favorite = toggle()

        favorite.favorite("a")
        favorite.favorite("a")
        runCurrent()

        assertThat(starRatings.starCalls).isEqualTo(1)
        assertThat(hearts()).containsExactly(false)
        assertThat(snackbars.current.value?.text).isEqualTo(couldNotSave)
    }

    @Test
    fun `favoriting right after the heart button keeps the favorite`() = runTest {
        queue()
        val favorite = toggle()

        favorite.toggle()
        favorite.favorite("a")
        runCurrent()

        assertThat(hearts()).containsExactly(true, false, true).inOrder()
        assertThat(starRatings.starred[MediaKind.Song to "a"]).isTrue()
    }

    @Test
    fun `a favorite is saved after a slow unfavorite before it, so the server ends with the favorite`() = runTest {
        queue()
        val slow = SlowUnstar(starRatings)
        val favorite = toggle(slow)
        favorite.toggle()
        runCurrent()

        favorite.toggle()
        favorite.favorite("a")
        runCurrent()
        slow.unstarred.complete(Unit)
        runCurrent()

        assertThat(starRatings.starred[MediaKind.Song to "a"]).isTrue()
        assertThat(hearts()).containsExactly(true, false, true).inOrder()
    }

    @Test
    fun `a favorite that can't be saved reverts and says so once`() = runTest {
        queue()
        starRatings.error = RemoteException.Unreachable(IOException("offline"))
        val favorite = toggle()

        favorite.favorite("a")
        favorite.favorite("a")
        runCurrent()

        assertThat(hearts()).containsExactly(false, false, false)
        val message = checkNotNull(snackbars.current.value)
        assertThat(message.text).isEqualTo(couldNotSave)
        snackbars.onDismiss(message)
        assertThat(snackbars.current.value).isNull()
    }

    @Test
    fun `a favorite refused while the queue is cleared is gone when Undo brings the queue back`() = runTest {
        queue()
        starRatings.error = RemoteException.ServerError("nope", IOException())
        toggle().favorite("a")

        val number = editor.stopAndClear()
        runCurrent()

        assertThat(editor.restoreReplaced(number)).isTrue()
        assertThat(hearts()).containsExactly(false, false, false)
    }

    @Test
    fun `a favorite saved while the queue is cleared is there when Undo brings the queue back`() = runTest {
        queue()
        toggle().favorite("a")

        val number = editor.stopAndClear()
        runCurrent()

        assertThat(editor.restoreReplaced(number)).isTrue()
        assertThat(hearts()).containsExactly(true, false, true).inOrder()
    }

    @Test
    fun `a favorite refused after an Instant mix with the song is gone when Undo brings the old queue back`() =
        runTest {
            queue()
            starRatings.error = RemoteException.ServerError("nope", IOException())
            toggle().favorite("a")

            // Built before the answer, so it shows the favorite.
            val number = startMix(TestData.song("a", starredAt = 1_000), TestData.song("x"))
            runCurrent()

            assertThat(hearts()).containsExactly(false, false)
            assertThat(editor.restoreReplaced(number)).isTrue()
            assertThat(hearts()).containsExactly(false, false, false)
        }

    @Test
    fun `favoriting a song of an Instant mix keeps the mix's Undo, and the heart after it`() = runTest {
        queue()
        val number = startMix(TestData.song("a"), TestData.song("x"))

        toggle().toggle()
        runCurrent()

        assertThat(hearts()).containsExactly(true, false).inOrder()
        assertThat(editor.replacedQueuesGone.value).isLessThan(number)
        assertThat(editor.restoreReplaced(number)).isTrue()
        assertThat(hearts()).containsExactly(true, false, true).inOrder()
    }

    /** An Instant mix of [songs] replaces the queue. Returns the replaced queue's number, for Undo. */
    private suspend fun startMix(vararg songs: Song): Int {
        editor.queue(songs.map { it.toMediaItem() }, QueuePlacement.Replace, keepReplaced = true)
        return editor.replacedQueue
    }

    @Test
    fun `the heart button says when its change can't be saved`() = runTest {
        queue()
        starRatings.error = RemoteException.Unreachable(IOException("offline"))

        toggle().toggle()
        runCurrent()

        assertThat(snackbars.current.value?.text).isEqualTo(couldNotSave)
    }

    @Test
    fun `a saved favorite says nothing`() = runTest {
        queue()

        toggle().favorite("a")
        runCurrent()

        assertThat(snackbars.current.value).isNull()
    }

    /** A server that takes its time to unstar, until [unstarred] completes. */
    private class SlowUnstar(private val server: StarRatingRepository) : StarRatingRepository by server {
        val unstarred = CompletableDeferred<Unit>()

        override suspend fun setStarred(kind: MediaKind, id: String, starred: Boolean) {
            if (!starred) unstarred.await()
            server.setStarred(kind, id, starred)
        }
    }
}
