package com.quantumff.segue.core.playback.service

import android.os.Bundle
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.AlbumFilter
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.AlbumPlayRequest
import com.quantumff.segue.core.model.AlbumSortOrder
import com.quantumff.segue.core.model.AlbumSource
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.playback.media.albumKey
import com.quantumff.segue.core.playback.media.toMediaItem
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SegueSessionCommandsTest {
    @Test
    fun `a favorite toggle names its song, or none for the current song`() {
        assertThat(SegueSessionCommands.favoriteSongId(SegueSessionCommands.favoriteArgs("s1"))).isEqualTo("s1")
        assertThat(SegueSessionCommands.favoriteSongId(SegueSessionCommands.favoriteArgs(null))).isNull()
        // The notification's heart sends no arguments.
        assertThat(SegueSessionCommands.favoriteSongId(Bundle.EMPTY)).isNull()
    }

    @Test
    fun `controllers may ask for a favorite`() {
        assertThat(SegueSessionCommands.all.map { it.customAction }).contains(SegueSessionCommands.FAVORITE)
    }

    @Test
    fun `album play requests survive the trip to the service`() {
        val requests = listOf(
            AlbumPlayRequest(
                AlbumSource.Albums(AlbumSortOrder.Artist, AlbumFilter(true, "Jazz", 1971, true)),
                AlbumOrder.InOrder,
                QueuePlacement.Next,
            ),
            AlbumPlayRequest(
                AlbumSource.Albums(AlbumSortOrder.Year, AlbumFilter(starred = false, downloaded = false)),
                AlbumOrder.Shuffled,
            ),
            AlbumPlayRequest(AlbumSource.Albums(AlbumSortOrder.Name), AlbumOrder.Shuffled, QueuePlacement.End),
            AlbumPlayRequest(AlbumSource.Library, AlbumOrder.Shuffled),
            AlbumPlayRequest(AlbumSource.Artist("ar1"), AlbumOrder.Shuffled),
            AlbumPlayRequest(AlbumSource.Genre("Rock"), AlbumOrder.Shuffled),
            AlbumPlayRequest(AlbumSource.Playlist("p1"), AlbumOrder.InOrder),
        )
        for (request in requests) {
            val args = SegueSessionCommands.playAlbumsArgs(request, QueueSource.Unknown)
            assertThat(SegueSessionCommands.playAlbums(args)).isEqualTo(request)
        }
        assertThat(SegueSessionCommands.playAlbums(Bundle.EMPTY)).isNull()
    }

    @Test
    fun `queued songs survive the trip to the service, metadata included`() {
        val songs = (1..3).map {
            Song(id = "s$it", title = "t$it", albumId = "al", album = "A", artist = null, artistId = null)
        }
        val request = SegueSessionCommands.QueueSongs(
            songs.map { it.toMediaItem() },
            QueuePlacement.Next,
            startIndex = 2,
            shuffle = true,
            source = QueueSource.Album("al", "A"),
            keepReplaced = true,
        )

        val received = SegueSessionCommands.queueSongs(SegueSessionCommands.queueSongsArgs(request))!!

        assertThat(received.items.map { it.mediaId }).containsExactly("s1", "s2", "s3").inOrder()
        assertThat(received.items.map { it.albumKey }).containsExactly("al", "al", "al")
        assertThat(received.copy(items = request.items)).isEqualTo(request)
        assertThat(SegueSessionCommands.queueSongs(Bundle.EMPTY)).isNull()
    }

    @Test
    fun `a removed item survives the trip back to the service, metadata included`() {
        val item = Song(id = "s1", title = "t1", albumId = "al", album = "A", artist = null, artistId = null)
            .toMediaItem()

        val received = SegueSessionCommands.undoRemove(
            SegueSessionCommands.undoRemoveArgs(SegueSessionCommands.Removed(item, 4)),
        )!!

        assertThat(received.item.mediaId).isEqualTo("s1")
        assertThat(received.item.albumKey).isEqualTo("al")
        assertThat(received.index).isEqualTo(4)
        assertThat(SegueSessionCommands.undoRemove(Bundle.EMPTY)).isNull()
    }

    @Test
    fun `a cleared queue's number survives the trip to the app and back`() {
        assertThat(SegueSessionCommands.replacedQueue(SegueSessionCommands.replacedQueueArgs(3))).isEqualTo(3)
        assertThat(SegueSessionCommands.replacedQueue(Bundle.EMPTY)).isEqualTo(0)
    }

    @Test
    fun `an album play's queue source goes to the service with it`() {
        val request = AlbumPlayRequest(AlbumSource.Genre("Rock"), AlbumOrder.Shuffled)

        val args = SegueSessionCommands.playAlbumsArgs(request, QueueSource.Genre("Rock"))

        assertThat(SegueSessionCommands.playAlbums(args)).isEqualTo(request)
        assertThat(SegueSessionCommands.queueSource(args)).isEqualTo(QueueSource.Genre("Rock"))
        assertThat(SegueSessionCommands.queueSource(Bundle.EMPTY)).isEqualTo(QueueSource.Unknown)
    }
}
