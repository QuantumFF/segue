package com.quantumff.segue.core.playback.browse

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaConstants
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.Genre
import com.quantumff.segue.core.model.SearchResult
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BrowseTreeTest {
    private val repo = FakeMediaBrowseRepository()
    private val tree = BrowseTree(
        repository = repo,
        labels = BrowseLabels(
            home = "Home",
            library = "Library",
            downloads = "Downloads",
            shuffleAlbums = "Shuffle albums",
            recentlyPlayed = "Recently played",
            recentlyAdded = "Recently added",
            starred = "Starred",
            albums = "Albums",
            artists = "Artists",
            playlists = "Playlists",
            genres = "Genres",
        ),
        artwork = object : BrowseArtwork {
            override fun cover(coverArtId: String): Uri = Uri.parse("content://art/cover/$coverArtId")

            override fun icon(icon: BrowseIcon): Uri = Uri.parse("android.resource://pkg/${icon.name}")
        },
    )

    private suspend fun ids(parent: BrowseId, page: Int = 0, pageSize: Int = 100) =
        tree.children(parent.encode(), page, pageSize)!!.map { BrowseId.parse(it.mediaId) }

    private val MediaItem.extras get() = mediaMetadata.extras!!

    @Test
    fun `root children are the browsable tabs, then shuffle albums, with icons`() = runTest {
        val children = tree.children(BrowseId.Root.encode(), 0, 100)!!

        assertThat(children.map { BrowseId.parse(it.mediaId) })
            .containsExactly(BrowseId.Home, BrowseId.Library, BrowseId.Downloads, BrowseId.ShuffleAlbums).inOrder()
        assertThat(
            children.dropLast(1).all { it.mediaMetadata.isBrowsable == true && it.mediaMetadata.isPlayable == false },
        ).isTrue()
        assertThat(children.last().mediaMetadata.isPlayable).isTrue()
        assertThat(children.all { it.mediaMetadata.artworkUri != null }).isTrue()
    }

    @Test
    fun `albums are paged in the database with page and page size`() = runTest {
        repo.albums = (1..5).map { TestData.album("al-$it") }

        assertThat(ids(BrowseId.Albums, page = 1, pageSize = 2))
            .containsExactly(BrowseId.Album("al-3"), BrowseId.Album("al-4")).inOrder()
        assertThat(repo.pagedReads.last()).isEqualTo(Triple("albums", 2, 2))
        assertThat(ids(BrowseId.Albums, page = 2, pageSize = 2)).containsExactly(BrowseId.Album("al-5"))
        assertThat(ids(BrowseId.Albums, page = 3, pageSize = 2)).isEmpty()
    }

    @Test
    fun `a bad page request reads nothing`() = runTest {
        repo.albums = listOf(TestData.album("al-1"))

        assertThat(tree.children(BrowseId.Albums.encode(), page = -1, pageSize = 10)).isEmpty()
        assertThat(tree.children(BrowseId.Albums.encode(), page = 0, pageSize = 0)).isEmpty()
        assertThat(repo.pagedReads).isEmpty()
    }

    @Test
    fun `album tracks carry the album and their position`() = runTest {
        repo.songs = listOf(
            TestData.song("b", albumId = "al-1", track = 2),
            TestData.song("a", albumId = "al-1", track = 1),
        )

        assertThat(ids(BrowseId.Album("al-1"), page = 0, pageSize = 1))
            .containsExactly(BrowseId.Track("a", BrowseId.Album("al-1"), 0))
        assertThat(ids(BrowseId.Album("al-1"), page = 1, pageSize = 1))
            .containsExactly(BrowseId.Track("b", BrowseId.Album("al-1"), 1))
    }

    @Test
    fun `artists open their albums, genres open albums in the genre`() = runTest {
        repo.artists = listOf(TestData.artist("ar-1"))
        repo.albums = listOf(TestData.album("al-1", artistId = "ar-1"), TestData.album("al-2", artistId = "other"))
        repo.genres = listOf(Genre("Rock", songCount = 10, albumCount = 1))
        repo.genreAlbumIds = mapOf("Rock" to listOf("al-2"))

        assertThat(ids(BrowseId.Artists)).containsExactly(BrowseId.Artist("ar-1"))
        assertThat(ids(BrowseId.Artist("ar-1"))).containsExactly(BrowseId.Album("al-1"))
        assertThat(ids(BrowseId.Genres)).containsExactly(BrowseId.Genre("Rock"))
        assertThat(ids(BrowseId.Genre("Rock"))).containsExactly(BrowseId.Album("al-2"))
    }

    @Test
    fun `playlists are browsable and playable and list their tracks`() = runTest {
        repo.playlists = listOf(TestData.playlist("pl-1"))
        repo.songs = listOf(TestData.song("a"), TestData.song("b"))
        repo.playlistSongIds = mapOf("pl-1" to listOf("b", "a", "b"))

        val playlist = tree.children(BrowseId.Playlists.encode(), 0, 10)!!.single()
        assertThat(playlist.mediaMetadata.isPlayable).isTrue()
        assertThat(playlist.mediaMetadata.isBrowsable).isTrue()
        // A song twice in a playlist still gets two distinct IDs.
        assertThat(ids(BrowseId.Playlist("pl-1"))).containsExactly(
            BrowseId.Track("b", BrowseId.Playlist("pl-1"), 0),
            BrowseId.Track("a", BrowseId.Playlist("pl-1"), 1),
            BrowseId.Track("b", BrowseId.Playlist("pl-1"), 2),
        ).inOrder()
    }

    @Test
    fun `downloads list completed downloads`() = runTest {
        repo.songs = listOf(TestData.song("a"), TestData.song("b"))
        repo.downloadedIds = listOf("b")

        assertThat(ids(BrowseId.Downloads)).containsExactly(BrowseId.Track("b", BrowseId.Downloads, 0))
    }

    @Test
    fun `search results list artists, albums, then songs under group titles`() {
        val result = SearchResult(
            persistentListOf(TestData.artist("ar-1")),
            persistentListOf(TestData.album("al-1")),
            persistentListOf(TestData.song("so-1")),
            includesServerResults = true,
        )

        val items = tree.searchResults(result, SearchLabels(artists = "Artists", albums = "Albums", songs = "Songs"))

        assertThat(items.map { BrowseId.parse(it.mediaId) }).containsExactly(
            BrowseId.Artist("ar-1"),
            BrowseId.Album("al-1"),
            BrowseId.Track("so-1", null, 0),
        ).inOrder()
        assertThat(items.map { it.extras.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE) })
            .containsExactly("Artists", "Albums", "Songs").inOrder()
    }

    // --- Playback ---------------------------------------------------------------------------------

    @Test
    fun `a track whose position moved still starts on that track`() = runTest {
        repo.songs = listOf(TestData.song("a"), TestData.song("b"))
        repo.playlistSongIds = mapOf("pl-1" to listOf("a", "b"))

        val request = tree.playRequest(BrowseId.Track("b", BrowseId.Playlist("pl-1"), 0).encode())!!

        assertThat(request.startIndex).isEqualTo(1)
    }

    @Test
    fun `a track deep in a long list plays with the songs around it`() = runTest {
        repo.songs = (0 until 700).map { TestData.song("s$it", starredAt = (1000 - it).toLong()) }

        val request = tree.playRequest(BrowseId.Track("s600", BrowseId.Starred, 600).encode())!!

        assertThat(request.songs.size).isAtMost(BrowseTree.MAX_QUEUE)
        assertThat(request.songs[request.startIndex].id).isEqualTo("s600")
        assertThat(request.songs.last().id).isEqualTo("s699")
    }

    @Test
    fun `a track without a list plays alone`() = runTest {
        repo.songs = listOf(TestData.song("a"))

        val request = tree.playRequest(BrowseId.Track("a", null, 0).encode())!!

        assertThat(request.songs.map { it.id }).containsExactly("a")
    }
}
