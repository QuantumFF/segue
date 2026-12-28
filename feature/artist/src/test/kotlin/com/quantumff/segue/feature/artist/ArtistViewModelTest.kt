package com.quantumff.segue.feature.artist

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.AlbumPlayRequest
import com.quantumff.segue.core.model.AlbumSource
import com.quantumff.segue.core.model.ArtistInfo
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.InstantMixSeed
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.PlayTarget
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.SongDownload
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.play.FakePlayerStateSource
import com.quantumff.segue.core.testing.play.RecordingPlayIntents
import com.quantumff.segue.core.testing.play.RecordingPlayerTransport
import com.quantumff.segue.core.testing.play.mediaActionHandler
import com.quantumff.segue.core.testing.repository.FakeArtistRepository
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakeStarRatingRepository
import com.quantumff.segue.core.testing.repository.offlineLibraryView
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class ArtistViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val artists = FakeArtistRepository()
    private val stars = FakeStarRatingRepository()
    private val play = RecordingPlayIntents()
    private val player = FakePlayerStateSource()
    private val transport = RecordingPlayerTransport()
    private val snackbars = Snackbars()

    private val ownAlbum = TestData.album("own", artistId = "artist-1", songCount = 10)
    private val guestAlbum = TestData.album("guest", artistId = "someone-else", songCount = 12)

    private fun viewModel() = ArtistViewModel(
        savedStateHandle = SavedStateHandle(mapOf(ArtistViewModel.ARTIST_ID_KEY to "artist-1")),
        artistRepository = artists,
        starRatingRepository = stars,
        downloadRepository = downloads,
        offlineView = offlineLibraryView(offlineMode, downloads),
        playIntents = play,
        playerState = player,
        transport = transport,
        mediaActions = mediaActionHandler(play, downloads, stars, artists = artists),
        snackbars = snackbars,
    )

    private val downloads = FakeDownloadRepository()
    private val offlineMode = FakeOfflineModeRepository()

    private fun completed(id: String) = SongDownload(id, DownloadState.Completed, progress = 1f)

    private fun seed() {
        artists.artistsState.value = listOf(TestData.artist("artist-1", albumCount = 1))
        artists.albumsByArtist.value = mapOf("artist-1" to listOf(ownAlbum, guestAlbum))
    }

    @Test
    fun withoutTopSongsTheLibrarysMostPlayedStandInAndPlayFromATap() = runTest {
        seed()
        val library = persistentListOf(TestData.song("played"), TestData.song("unplayed"))
        artists.songsByArtist.value = mapOf("artist-1" to library)
        val viewModel = viewModel()
        viewModel.uiState.test {
            val state = expectMostRecentItem() as ArtistUiState.Success
            assertThat(state.areTopSongsFromLibrary).isTrue()
            assertThat(state.topSongs).containsExactlyElementsIn(library).inOrder()

            viewModel.playTopSong(index = 1)
            assertThat(play.plays.single().target).isEqualTo(PlayTarget.Songs(library, 1))
        }
    }

    @Test
    fun offlineDownloadedLibrarySongsStandInOnceNoTopSongShownCanPlay() = runTest {
        seed()
        artists.topSongs = List(6) { TestData.song("t$it") }
        artists.songsByArtist.value =
            mapOf("artist-1" to persistentListOf(TestData.song("streamed"), TestData.song("kept")))
        // The sixth top song is downloaded, but the page only shows five.
        downloads.songDownloads.value = persistentMapOf("kept" to completed("kept"), "t5" to completed("t5"))
        viewModel().uiState.test {
            assertThat((expectMostRecentItem() as ArtistUiState.Success).areTopSongsFromLibrary).isFalse()

            offlineMode.isOffline.value = true
            val offline = expectMostRecentItem() as ArtistUiState.Success
            assertThat(offline.areTopSongsFromLibrary).isTrue()
            assertThat(offline.topSongs.map { it.id }).containsExactly("kept")

            downloads.songDownloads.value = persistentMapOf("t0" to completed("t0"))
            val playable = expectMostRecentItem() as ArtistUiState.Success
            assertThat(playable.areTopSongsFromLibrary).isFalse()
            assertThat(playable.topSongs).hasSize(6)
        }
    }

    @Test
    fun aTopSongShowsTheHeartTheLibraryHasForIt() = runTest {
        seed()
        artists.topSongs = listOf(TestData.song("t1"), TestData.song("t2"))
        viewModel().uiState.test {
            fun hearts(state: ArtistUiState) = (state as ArtistUiState.Success).topSongs.map { it.isStarred }
            assertThat(hearts(expectMostRecentItem())).containsExactly(false, false).inOrder()

            // Favorited elsewhere, such as from the player.
            artists.songsByArtist.value =
                mapOf("artist-1" to persistentListOf(TestData.song("t2").copy(starredAt = 1L)))
            assertThat(hearts(expectMostRecentItem())).containsExactly(false, true).inOrder()
        }
    }

    @Test
    fun whileTheTopSongsLoadNothingStandsInForThem() = runTest {
        seed()
        artists.topSongs = listOf(TestData.song("hit"))
        artists.topSongsDelay = 1.seconds
        artists.songsByArtist.value = mapOf("artist-1" to persistentListOf(TestData.song("played")))
        viewModel().uiState.test {
            assertThat((expectMostRecentItem() as ArtistUiState.Success).topSongs).isEmpty()
            assertThat((awaitItem() as ArtistUiState.Success).topSongs.map { it.id }).containsExactly("hit")
        }
    }

    @Test
    fun remoteFailuresHideOptionalSectionsAndMarkOffline() = runTest {
        seed()
        artists.info = ArtistInfo("Bio", persistentListOf(TestData.artist("artist-2")))
        artists.error = RemoteException.Unreachable(IOException("offline"))
        viewModel().uiState.test {
            val state = awaitItem() as ArtistUiState.Success
            assertThat(state.offlineStatus).isEqualTo(OfflineStatus.ShowingCachedLibrary)
            assertThat(state.similarArtists).isEmpty()
            assertThat(state.biography).isNull()
            assertThat(state.topSongs).isEmpty()
        }
    }

    @Test
    fun offlineTheArtistAndTheirSectionsAreFetchedOnceTheDeviceIsBackOnline() = runTest {
        seed()
        artists.info = ArtistInfo("Bio", persistentListOf(TestData.artist("artist-2")))
        artists.topSongs = listOf(TestData.song("hit"))
        artists.songsByArtist.value = mapOf("artist-1" to listOf(TestData.song("kept")))
        downloads.songDownloads.value = persistentMapOf("kept" to completed("kept"))
        offlineMode.setOfflineMode(true)
        viewModel().uiState.test {
            val offline = awaitItem() as ArtistUiState.Success
            assertThat(offline.offlineStatus).isEqualTo(OfflineStatus.ShowingDownloadsInOfflineMode)
            assertThat(offline.topSongs.map { it.id }).containsExactly("kept")
            assertThat(offline.biography).isNull()
            assertThat(artists.refreshed).isEmpty()

            offlineMode.setOfflineMode(false)
            val online = expectMostRecentItem() as ArtistUiState.Success
            assertThat(online.topSongs.map { it.id }).containsExactly("hit")
            assertThat(online.biography).isEqualTo("Bio")
            assertThat(artists.refreshed).containsExactly("artist-1")
        }
    }

    @Test
    fun offlineAnArtistWhoIsNotCachedIsAnError() = runTest {
        offlineMode.isOffline.value = true
        viewModel().uiState.test { assertThat(awaitItem()).isEqualTo(ArtistUiState.Error) }
    }

    @Test
    fun noCachedArtistAndFailedRefreshIsError() = runTest {
        artists.error = RemoteException.Unreachable(IOException("offline"))
        viewModel().uiState.test { assertThat(awaitItem()).isEqualTo(ArtistUiState.Error) }
    }

    @Test
    fun playIsTheArtistTopSongsPlayFromATapAndShuffleAlbumsUsesTheArtist() = runTest {
        seed()
        val top = listOf(TestData.song("t1"), TestData.song("t2"))
        artists.topSongs = top
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.play(shuffle = true)
        viewModel.playTopSong(index = 1)
        viewModel.shuffleAlbums()

        val source = QueueSource.Artist("artist-1", "Artist artist-1")
        assertThat(play.plays).containsExactly(
            RecordingPlayIntents.Play(PlayTarget.Artist("artist-1"), QueuePlacement.Replace, shuffle = true, source),
            RecordingPlayIntents.Play(PlayTarget.Songs(top, 1), QueuePlacement.Replace, shuffle = false, source),
        ).inOrder()
        assertThat(play.albumPlays).containsExactly(
            RecordingPlayIntents.AlbumPlay(
                AlbumPlayRequest(AlbumSource.Artist("artist-1"), AlbumOrder.Shuffled),
                source,
            ),
        )
    }

    @Test
    fun instantMixIsSeededByTheArtist() = runTest {
        seed()
        val viewModel = viewModel()

        viewModel.startInstantMix()

        assertThat(play.mixes).containsExactly(InstantMixSeed.OfArtist("artist-1", "Artist artist-1"))
        viewModel.uiState.test {
            assertThat((awaitItem() as ArtistUiState.Success).isPreparingPlayback).isFalse()
        }
    }

    @Test
    fun playIsBusyWhileItsIntentResolvesAndIgnoresMoreTaps() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        val gate = CompletableDeferred<Unit>().also { play.gate = it }

        viewModel.play(shuffle = false)

        assertThat(success(viewModel).preparing).isEqualTo(PreparingPlayback.Play)
        assertThat(success(viewModel).isPreparingPlayback).isTrue()
        viewModel.play(shuffle = true)
        viewModel.play(shuffle = false)
        viewModel.startInstantMix()
        assertThat(play.intents).hasSize(1)

        gate.complete(Unit)

        assertThat(success(viewModel).preparing).isEqualTo(PreparingPlayback.None)
        assertThat(success(viewModel).isPreparingPlayback).isFalse()
        viewModel.play(shuffle = true)
        assertThat(play.plays.map { it.shuffle }).containsExactly(false, true).inOrder()
    }

    @Test
    fun toggleStarStarsTheArtist() = runTest {
        seed()
        val viewModel = viewModel()
        viewModel.uiState.test {
            awaitItem()
            viewModel.toggleArtistStar()
            assertThat(stars.starred[MediaKind.Artist to "artist-1"]).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun success(viewModel: ArtistViewModel) = viewModel.uiState.value as ArtistUiState.Success
}
