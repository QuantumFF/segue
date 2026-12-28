package com.quantumff.segue.core.data.play

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.model.PlayTarget
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.repository.FakeAlbumRepository
import com.quantumff.segue.core.testing.repository.FakeArtistRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakePlaylistRepository
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PlayTargetSongsTest {
    private val albums = FakeAlbumRepository()
    private val playlists = FakePlaylistRepository()
    private val artists = FakeArtistRepository()
    private val offlineMode = FakeOfflineModeRepository()
    private val targets = PlayTargetSongs(albums, playlists, artists, offlineMode)

    private val unreachable = RemoteException.Unreachable(IOException("offline"))
    private val songs = listOf(TestData.song("s1"), TestData.song("s2"))

    @Test
    fun `an artist plays their top songs`() = runTest {
        artists.topSongs = songs
        artists.albumsByArtist.value = mapOf("ar" to listOf(TestData.album("al", artistId = "ar")))
        albums.songsByAlbum.value = mapOf("al" to listOf(TestData.song("other")))

        assertThat(targets.songsFor(PlayTarget.Artist("ar"))).isEqualTo(songs)
    }

    @Test
    fun `an artist without top songs plays their albums in page order`() = runTest {
        artists.albumsByArtist.value = mapOf(
            "ar" to listOf(TestData.album("guest", artistId = "other"), TestData.album("own", artistId = "ar")),
        )
        albums.songsByAlbum.value = mapOf(
            "own" to listOf(TestData.song("o1")),
            "guest" to listOf(TestData.song("g1")),
        )

        assertThat(targets.songsFor(PlayTarget.Artist("ar")).map { it.id }).containsExactly("o1", "g1").inOrder()
    }

    @Test
    fun `an artist plays their albums when top songs cannot be fetched`() = runTest {
        artists.error = RemoteException.Unreachable(IOException("offline"))
        artists.albumsByArtist.value = mapOf("ar" to listOf(TestData.album("own", artistId = "ar")))
        albums.songsByAlbum.value = mapOf("own" to songs)

        assertThat(targets.songsFor(PlayTarget.Artist("ar"))).isEqualTo(songs)
    }

    @Test
    fun `an album that can't be fetched leaves the artist's others`() = runTest {
        artists.albumsByArtist.value = mapOf("ar" to listOf("a", "b", "c").map { TestData.album(it, artistId = "ar") })
        albums.songsByAlbum.value = mapOf("a" to listOf(TestData.song("a1")), "c" to listOf(TestData.song("c1")))
        albums.playbackErrors = mapOf("b" to RemoteException.NotFound(IOException("gone")))

        assertThat(targets.songsFor(PlayTarget.Artist("ar")).map { it.id }).containsExactly("a1", "c1").inOrder()
    }

    @Test
    fun `an artist fails only when none of their songs could be gathered`() = runTest {
        artists.error = unreachable
        albums.refreshError = unreachable
        artists.albumsByArtist.value = mapOf("ar" to listOf(TestData.album("a", artistId = "ar")))

        assertThat(runCatching { targets.songsFor(PlayTarget.Artist("ar")) }.exceptionOrNull()).isEqualTo(unreachable)

        artists.songsByArtist.value = mapOf("ar" to songs)
        assertThat(targets.songsFor(PlayTarget.Artist("ar"))).isEqualTo(songs)
    }

    @Test
    fun `once the server can't be reached the rest comes from the device`() = runTest {
        artists.albumsByArtist.value = mapOf("ar" to listOf("a", "b", "c").map { TestData.album(it, artistId = "ar") })
        albums.songsByAlbum.value = mapOf("c" to songs)
        albums.playbackErrors = mapOf("a" to unreachable)

        assertThat(targets.songsFor(PlayTarget.Artist("ar"))).isEqualTo(songs)
        assertThat(albums.playbackRequests).containsExactly("a")
    }

    @Test
    fun `Offline an artist plays the songs on the device, albums in page order first`() = runTest {
        offlineMode.setOfflineMode(true)
        artists.topSongs = listOf(TestData.song("top"))
        artists.albumsByArtist.value = mapOf(
            "ar" to listOf(
                TestData.album("guest", artistId = "other"),
                TestData.album("missing", artistId = "ar"),
                TestData.album("own", artistId = "ar"),
            ),
        )
        albums.songsByAlbum.value = mapOf(
            "own" to listOf(TestData.song("o1"), TestData.song("o2")),
            "guest" to listOf(TestData.song("g1")),
        )
        albums.refreshError = unreachable
        // "uncredited" is theirs, on an album that does not name them.
        artists.songsByArtist.value = mapOf("ar" to listOf("o2", "uncredited", "g1").map { TestData.song(it) })

        assertThat(targets.songsFor(PlayTarget.Artist("ar")).map { it.id })
            .containsExactly("o1", "o2", "g1", "uncredited").inOrder()
    }

    @Test
    fun `a target that can't be loaded leaves the others`() = runTest {
        albums.songsByAlbum.value = mapOf("a" to listOf(TestData.song("a1")), "c" to listOf(TestData.song("c1")))
        albums.playbackErrors = mapOf("b" to unreachable)
        val target = PlayTarget.Each(listOf("a", "b", "c").map { PlayTarget.Album(it) })

        assertThat(targets.songsFor(target).map { it.id }).containsExactly("a1", "c1").inOrder()
    }

    @Test
    fun `several targets fail when none gave songs`() = runTest {
        albums.playbackErrors = mapOf("b" to unreachable)
        val target = PlayTarget.Each(listOf("a", "b").map { PlayTarget.Album(it) })

        assertThat(runCatching { targets.songsFor(target) }.exceptionOrNull()).isEqualTo(unreachable)
    }

    @Test
    fun `several targets play each one's songs in turn`() = runTest {
        albums.songsByAlbum.value = mapOf("a" to listOf(TestData.song("a1")), "b" to listOf(TestData.song("b1")))
        val target = PlayTarget.Each(
            listOf(PlayTarget.Album("b"), PlayTarget.Songs(listOf(TestData.song("s"))), PlayTarget.Album("a")),
        )

        assertThat(targets.songsFor(target).map { it.id }).containsExactly("b1", "s", "a1").inOrder()
    }
}
