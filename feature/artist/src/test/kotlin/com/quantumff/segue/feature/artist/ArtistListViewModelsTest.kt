package com.quantumff.segue.feature.artist

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.AlbumPlayRequest
import com.quantumff.segue.core.model.AlbumSource
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.DownloadedLibrary
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.PlayTarget
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.ScreenState
import com.quantumff.segue.core.model.SongAvailability
import com.quantumff.segue.core.model.SongDownload
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.play.FakePlayerStateSource
import com.quantumff.segue.core.testing.play.RecordingPlayIntents
import com.quantumff.segue.core.testing.play.mediaActionHandler
import com.quantumff.segue.core.testing.repository.FakeArtistRepository
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakeStarRatingRepository
import com.quantumff.segue.core.testing.repository.offlineLibraryView
import java.io.IOException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** The full lists the artist page's headers open: all albums, and all songs. */
class ArtistListViewModelsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val artists = FakeArtistRepository().apply {
        artistsState.value = listOf(TestData.artist("artist-1", name = "Radiohead"))
    }
    private val stars = FakeStarRatingRepository()
    private val play = RecordingPlayIntents()
    private val downloads = FakeDownloadRepository()
    private val offline = FakeOfflineModeRepository()
    private val snackbars = Snackbars()
    private val source = QueueSource.Artist("artist-1", "Radiohead")
    private val actions = mediaActionHandler(play, downloads, stars, artists = artists)

    private fun albumsViewModel(group: ArtistAlbumGroup = ArtistAlbumGroup.Albums) = ArtistAlbumsViewModel(
        SavedStateHandle(
            mapOf(ArtistViewModel.ARTIST_ID_KEY to "artist-1", ArtistAlbumsViewModel.GROUP_KEY to group.name),
        ),
        artists,
        offlineLibraryView(offline, downloads),
        play,
        actions,
        snackbars,
    )

    private fun songsViewModel() = ArtistSongsViewModel(
        SavedStateHandle(mapOf(ArtistViewModel.ARTIST_ID_KEY to "artist-1")),
        artists,
        offlineLibraryView(offline, downloads),
        play,
        FakePlayerStateSource(),
        actions,
        snackbars,
    )

    /** Songs of the artist in the library, most played first. */
    private fun listInLibrary(vararg ids: String) {
        artists.songsByArtist.value = mapOf("artist-1" to ids.map { TestData.song(it) })
    }

    private fun completed(id: String) = SongDownload(id, DownloadState.Completed, progress = 1f)

    private fun seedAlbums() {
        artists.albumsByArtist.value = mapOf(
            "artist-1" to listOf(
                TestData.album("ep", year = 2020, releaseTypes = listOf("ep")),
                TestData.album("old", year = 1997),
                TestData.album("new", year = 2007),
                TestData.album("guest", artistId = "someone-else"),
            ),
        )
    }

    @Test
    fun `the albums come in the page's groups, and start at the one that was opened`() = runTest {
        seedAlbums()

        albumsViewModel(ArtistAlbumGroup.AppearsOn).uiState.test {
            val state = expectMostRecentItem()
            assertThat(state.sections.map { section -> section.group to section.albums.map { it.id } })
                .containsExactly(
                    ArtistAlbumGroup.Albums to listOf("new", "old"),
                    ArtistAlbumGroup.EpsAndSingles to listOf("ep"),
                    ArtistAlbumGroup.AppearsOn to listOf("guest"),
                ).inOrder()
            assertThat(state.startGroup).isEqualTo(ArtistAlbumGroup.AppearsOn)
            assertThat(state.albumCount).isEqualTo(4)
            assertThat(state.screen).isEqualTo(ScreenState.Content)
        }
    }

    @Test
    fun `offline only downloaded albums are listed, and the server is not asked`() = runTest {
        seedAlbums()
        offline.isOffline.value = true
        downloads.downloadedLibrary.value = DownloadedLibrary(albumIds = setOf("old"))

        albumsViewModel().uiState.test {
            assertThat(expectMostRecentItem().sections.single().albums.map { it.id }).containsExactly("old")
        }
        assertThat(artists.refreshed).isEmpty()
    }

    @Test
    fun `albums that never loaded are an error, and none downloaded offline is an empty state`() = runTest {
        artists.error = RemoteException.Unreachable(IOException())
        albumsViewModel().uiState.test {
            assertThat(expectMostRecentItem().screen).isEqualTo(ScreenState.Error(ScreenState.Cause.Server))
        }

        seedAlbums()
        offline.isOffline.value = true
        albumsViewModel().uiState.test { assertThat(expectMostRecentItem().screen).isEqualTo(ScreenState.Empty) }
    }

    @Test
    fun `playing the albums makes the artist the queue source`() = runTest {
        albumsViewModel().playAlbums(AlbumOrder.Shuffled, QueuePlacement.Next)

        val request = AlbumPlayRequest(AlbumSource.Artist("artist-1"), AlbumOrder.Shuffled, QueuePlacement.Next)
        assertThat(play.albumPlays).containsExactly(RecordingPlayIntents.AlbumPlay(request, source))
    }

    @Test
    fun `the songs are all the server names, and play from a row or by the buttons`() = runTest {
        artists.topSongs = List(70) { TestData.song("t$it") }
        val viewModel = songsViewModel()

        viewModel.uiState.test { assertThat(expectMostRecentItem().songs).hasSize(70) }
        viewModel.playFrom(3)
        viewModel.play(QueuePlacement.Replace, shuffle = true)
        viewModel.play(QueuePlacement.End)

        val songs = artists.topSongs
        assertThat(play.plays).containsExactly(
            RecordingPlayIntents.Play(PlayTarget.Songs(songs, 3), QueuePlacement.Replace, shuffle = false, source),
            RecordingPlayIntents.Play(PlayTarget.Songs(songs), QueuePlacement.Replace, shuffle = true, source),
            RecordingPlayIntents.Play(PlayTarget.Songs(songs), QueuePlacement.End, shuffle = false, source),
        ).inOrder()
    }

    @Test
    fun `the top songs lead, then the artist's others by plays, each once`() = runTest {
        artists.topSongs = listOf(TestData.song("hit"), TestData.song("classic"))
        listInLibrary("played", "classic", "hit", "unplayed")

        songsViewModel().uiState.test {
            val state = expectMostRecentItem()
            assertThat(state.songs.map { it.id }).containsExactly("hit", "classic", "played", "unplayed").inOrder()
            assertThat(state.startsWithTopSongs).isTrue()
        }
    }

    @Test
    fun `the list waits for the top songs, but not for a slow server`() = runTest {
        artists.topSongs = listOf(TestData.song("hit"))
        listInLibrary("played", "hit")
        artists.topSongsDelay = 2.seconds
        songsViewModel().uiState.test {
            assertThat(expectMostRecentItem().screen).isEqualTo(ScreenState.Loading)
            assertThat(awaitItem().songs.map { it.id }).containsExactly("hit", "played").inOrder()
        }

        artists.topSongsDelay = 1.minutes
        songsViewModel().uiState.test {
            assertThat(expectMostRecentItem().screen).isEqualTo(ScreenState.Loading)
            val byPlays = awaitItem()
            assertThat(byPlays.songs.map { it.id }).containsExactly("played", "hit").inOrder()
            assertThat(byPlays.startsWithTopSongs).isFalse()
        }
    }

    @Test
    fun `offline only downloaded songs are listed and played, and the server is not asked`() = runTest {
        artists.topSongs = listOf(TestData.song("hit"))
        listInLibrary("played", "hit", "unplayed")
        offline.isOffline.value = true
        downloads.songDownloads.value = persistentMapOf("hit" to completed("hit"), "unplayed" to completed("unplayed"))
        val viewModel = songsViewModel()

        viewModel.uiState.test {
            assertThat(expectMostRecentItem().songs.map { it.id }).containsExactly("hit", "unplayed").inOrder()
            viewModel.play(QueuePlacement.Next)
            assertThat((play.plays.single().target as PlayTarget.Songs).songs.map { it.id })
                .containsExactly("hit", "unplayed").inOrder()

            // Back online the top songs come after all, and go first.
            offline.isOffline.value = false
            assertThat(expectMostRecentItem().songs.map { it.id })
                .containsExactly("hit", "played", "unplayed").inOrder()
        }
    }

    @Test
    fun `nothing downloaded offline is empty, not an error`() = runTest {
        listInLibrary("played")
        offline.isOffline.value = true

        songsViewModel().uiState.test {
            val state = expectMostRecentItem()
            assertThat(state.screen).isEqualTo(ScreenState.Empty)
            assertThat(state.offlineStatus.isShowingDownloads).isTrue()
        }
    }

    @Test
    fun `the library's songs show when the server fails, which is an error only without any`() = runTest {
        songsViewModel().uiState.test { assertThat(expectMostRecentItem().screen).isEqualTo(ScreenState.Empty) }

        artists.error = RemoteException.Unreachable(IOException())
        songsViewModel().uiState.test {
            assertThat(expectMostRecentItem().screen).isEqualTo(ScreenState.Error(ScreenState.Cause.Server))
            listInLibrary("played")
            assertThat(expectMostRecentItem().screen).isEqualTo(ScreenState.Content)
        }
    }

    @Test
    fun `a top song the library has shows as it is there`() {
        val starred = TestData.song("hit", starredAt = 1L)

        val songs = artistSongs(listOf(TestData.song("hit")), listOf(starred), SongAvailability())

        assertThat(songs).containsExactly(starred)
    }

    @Test
    fun `a favorited song shows its heart`() = runTest {
        artists.topSongs = listOf(TestData.song("t1"), TestData.song("t2"))
        val viewModel = songsViewModel()

        viewModel.uiState.test {
            viewModel.onSongAction(expectMostRecentItem().songs[1], MediaAction.Favorite, MediaActionHost())
            assertThat(expectMostRecentItem().songs.map { it.isStarred }).containsExactly(false, true).inOrder()
        }
    }
}
