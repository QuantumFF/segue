package com.quantumff.segue.feature.album

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.R as DataR
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.AlbumPlayRequest
import com.quantumff.segue.core.model.AlbumSource
import com.quantumff.segue.core.model.DiscTitle
import com.quantumff.segue.core.model.DownloadStatus
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActionFailure
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.PinAction
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.PlayTarget
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.play.FakePlayerStateSource
import com.quantumff.segue.core.testing.play.RecordingPlayIntents
import com.quantumff.segue.core.testing.play.RecordingPlayerTransport
import com.quantumff.segue.core.testing.play.mediaActionHandler
import com.quantumff.segue.core.testing.repository.FakeAlbumRepository
import com.quantumff.segue.core.testing.repository.FakeArtistRepository
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakeStarRatingRepository
import com.quantumff.segue.core.testing.repository.offlineLibraryView
import java.io.IOException
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class AlbumViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val albums = FakeAlbumRepository()
    private val artists = FakeArtistRepository()
    private val stars = FakeStarRatingRepository()
    private val downloads = FakeDownloadRepository()
    private val offlineMode = FakeOfflineModeRepository()
    private val play = RecordingPlayIntents()
    private val player = FakePlayerStateSource()
    private val transport = RecordingPlayerTransport()
    private val snackbars = Snackbars()

    private val album = TestData.album("album-1", songCount = 3, genre = "Rock")
        .copy(discTitles = persistentListOf(DiscTitle(2, "Bonus")))
    private val songs = listOf(
        TestData.song("s1", track = 1, discNumber = 1),
        TestData.song("s2", track = 2, discNumber = 1),
        TestData.song("s3", track = 1, discNumber = 2),
    )

    private fun viewModel() = AlbumViewModel(
        savedStateHandle = SavedStateHandle(mapOf(AlbumViewModel.ALBUM_ID_KEY to "album-1")),
        albumRepository = albums,
        artistRepository = artists,
        starRatingRepository = stars,
        downloadRepository = downloads,
        offlineView = offlineLibraryView(offlineMode, downloads),
        playIntents = play,
        playerState = player,
        transport = transport,
        mediaActions = mediaActionHandler(play, downloads, stars, albums),
        snackbars = snackbars,
    )

    private fun seed() {
        albums.albumsState.value = listOf(album)
        albums.songsByAlbum.value = mapOf("album-1" to songs)
    }

    @Test
    fun multiDiscAlbumIsGroupedWithDiscTitles() = runTest {
        seed()
        viewModel().uiState.test {
            val state = awaitItem() as AlbumUiState.Success
            assertThat(state.showDiscHeaders).isTrue()
            assertThat(state.discs.map { it.number }).containsExactly(1, 2).inOrder()
            assertThat(state.discs[1].title).isEqualTo("Bonus")
            assertThat(state.discs[1].tracks.single().index).isEqualTo(2)
        }
    }

    @Test
    fun moreByArtistExcludesThisAlbum() = runTest {
        seed()
        artists.albumsByArtist.value = mapOf("artist-1" to listOf(album, TestData.album("album-2")))
        viewModel().uiState.test {
            val state = awaitItem() as AlbumUiState.Success
            assertThat(state.moreByArtist.map { it.id }).containsExactly("album-2")
        }
    }

    @Test
    fun refreshFailureWithoutDataIsErrorAndNotFoundIsNotFound() = runTest {
        albums.refreshError = RemoteException.Unreachable(IOException("offline"))
        viewModel().uiState.test { assertThat(awaitItem()).isEqualTo(AlbumUiState.Error) }

        albums.refreshError = RemoteException.NotFound(IOException("gone"))
        viewModel().uiState.test { assertThat(awaitItem()).isEqualTo(AlbumUiState.NotFound) }
    }

    @Test
    fun offlineTheAlbumIsRefreshedOnceTheDeviceIsBackOnline() = runTest {
        seed()
        offlineMode.setOfflineMode(true)
        viewModel().uiState.test {
            val state = awaitItem() as AlbumUiState.Success
            assertThat(state.songs).isEqualTo(songs)
            assertThat(state.offlineStatus).isEqualTo(OfflineStatus.ShowingDownloadsInOfflineMode)
            assertThat(albums.refreshedAlbums).isEmpty()

            offlineMode.setOfflineMode(false)
            assertThat(albums.refreshedAlbums).containsExactly("album-1")

            offlineMode.setOfflineMode(true)
            offlineMode.setOfflineMode(false)
            assertThat(albums.refreshedAlbums).hasSize(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun offlineAnAlbumThatIsNotCachedIsAnErrorUntilTheDeviceIsBackOnline() = runTest {
        offlineMode.isOffline.value = true
        viewModel().uiState.test {
            assertThat(awaitItem()).isEqualTo(AlbumUiState.Error)

            seed()
            offlineMode.isOffline.value = false
            assertThat(expectMostRecentItem()).isInstanceOf(AlbumUiState.Success::class.java)
        }
    }

    @Test
    fun playAndShuffleSendTheAlbumInTrackOrder() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.play(startIndex = 2)
        viewModel.play(shuffle = true)

        val source = QueueSource.Album("album-1", "Album album-1")
        assertThat(play.plays).containsExactly(
            RecordingPlayIntents.Play(PlayTarget.Songs(songs, 2), QueuePlacement.Replace, shuffle = false, source),
            RecordingPlayIntents.Play(PlayTarget.Songs(songs, 0), QueuePlacement.Replace, shuffle = true, source),
        ).inOrder()
    }

    @Test
    fun heroPlayPausesThePlayingAlbumResumesItWhenPausedAndOtherwiseReplacesTheQueue() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        val thisAlbum = QueueSource.Album("album-1", "Album album-1")

        player.state.value = playing(thisAlbum, isPlaying = true)
        viewModel.onHeroPlay()
        player.state.value = playing(thisAlbum, isPlaying = false)
        viewModel.onHeroPlay()

        assertThat(transport.commands).containsExactly(
            RecordingPlayerTransport.Command.Pause,
            RecordingPlayerTransport.Command.Play,
        ).inOrder()
        assertThat(play.intents).isEmpty()

        player.state.value = playing(QueueSource.Album("album-2", "Album album-2"), isPlaying = true)
        viewModel.onHeroPlay()

        assertThat(play.plays).containsExactly(
            RecordingPlayIntents.Play(PlayTarget.Songs(songs, 0), QueuePlacement.Replace, shuffle = false, thisAlbum),
        )
        assertThat(transport.commands).hasSize(2)
    }

    /** The player on a song of [source], which is the queue source. */
    private fun playing(source: QueueSource, isPlaying: Boolean) =
        TestData.playerOn("elsewhere", isPlaying).copy(queueSource = source)

    @Test
    fun shuffleAlbumsByArtist() = runTest {
        val viewModel = viewModel()
        viewModel.shuffleAlbums(ShuffleAlbumsOption.ByArtist("artist-1", "Artist 1"))
        viewModel.shuffleAlbums(ShuffleAlbumsOption.ByGenre("Rock"))

        assertThat(play.albumPlays).containsExactly(
            RecordingPlayIntents.AlbumPlay(
                AlbumPlayRequest(AlbumSource.Artist("artist-1"), AlbumOrder.Shuffled),
                QueueSource.Artist("artist-1", "Artist 1"),
            ),
            RecordingPlayIntents.AlbumPlay(
                AlbumPlayRequest(AlbumSource.Genre("Rock"), AlbumOrder.Shuffled),
                QueueSource.Genre("Rock"),
            ),
        ).inOrder()
    }

    @Test
    fun toggleStarStarsTheAlbumAndReportsFailure() = runTest {
        seed()
        val viewModel = viewModel()
        viewModel.uiState.test {
            awaitItem()
            viewModel.toggleAlbumStar()
            assertThat(stars.starred[MediaKind.Album to "album-1"]).isTrue()

            stars.error = RemoteException.Unreachable(IOException("offline"))
            viewModel.onSongAction(songs.first(), MediaAction.Favorite, MediaActionHost())
            assertThat(
                (awaitItem() as AlbumUiState.Success).message,
            ).isEqualTo(AlbumMessage.ActionFailed(MediaActionFailure.FavoriteFailed))

            viewModel.onMessageDismiss()
            assertThat((awaitItem() as AlbumUiState.Success).message).isNull()
        }
    }

    @Test
    fun downloadConfirmsWithTheAlbumNameAndRemoveDownloadOffersUndo() = runTest {
        seed()
        val viewModel = viewModel()
        viewModel.uiState.test {
            assertThat((awaitItem() as AlbumUiState.Success).download).isNull()

            viewModel.download()
            assertThat((awaitItem() as AlbumUiState.Success).download).isEqualTo(DownloadStatus.Queued)
            assertThat(downloads.pins.value.keys).containsExactly(PinKind.Album to "album-1")
            val downloading = checkNotNull(snackbars.current.value)
            assertThat(downloading.text).isEqualTo(SnackbarText.of(DataR.string.core_data_downloading_name, album.name))
            snackbars.onDismiss(downloading)

            viewModel.onPinAction(PinAction.Remove)
            assertThat((awaitItem() as AlbumUiState.Success).download).isNull()
            val removed = checkNotNull(snackbars.current.value)
            assertThat(removed.text).isEqualTo(SnackbarText.of(DataR.string.core_data_download_removed, album.name))

            snackbars.onAction(removed)
            assertThat((awaitItem() as AlbumUiState.Success).download).isEqualTo(DownloadStatus.Queued)
            assertThat(downloads.deleted).isEmpty()
        }
    }

    @Test
    fun retryAndResumePutThePinBackInTheQueueAndPauseHoldsIt() = runTest {
        seed()
        downloads.pins.value = mapOf((PinKind.Album to "album-1") to DownloadStatus.Failed)
        val viewModel = viewModel()
        viewModel.uiState.test {
            assertThat((awaitItem() as AlbumUiState.Success).download).isEqualTo(DownloadStatus.Failed)

            viewModel.onPinAction(PinAction.Retry)
            viewModel.onPinAction(PinAction.Resume)
            viewModel.onPinAction(PinAction.Pause)

            assertThat(downloads.resumed).containsExactly(PinKind.Album to "album-1", PinKind.Album to "album-1")
            assertThat(downloads.paused).containsExactly(PinKind.Album to "album-1")
        }
    }

    @Test
    fun aRowLeavesOutTheAlbumsOwnArtistAndKeepsAGuest() {
        val album = TestData.album("a1", artist = "Artist 1")
        val own = TestData.song("s1")
        val guest = own.copy(id = "s2", artist = "Artist 1 feat. Someone")
        val state = AlbumUiState.Success(
            album = album,
            songs = persistentListOf(own, guest),
            discs = persistentListOf(),
            moreByArtist = persistentListOf(),
        )

        assertThat(state.trackRow(own).artist).isEmpty()
        assertThat(state.trackRow(guest).artist).isEqualTo("Artist 1 feat. Someone")
    }
}
