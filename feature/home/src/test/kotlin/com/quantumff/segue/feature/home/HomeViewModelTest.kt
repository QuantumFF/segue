package com.quantumff.segue.feature.home

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.AlbumListType
import com.quantumff.segue.core.model.DownloadOverview
import com.quantumff.segue.core.model.DownloadedLibrary
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActionFailure
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.PinnedDownload
import com.quantumff.segue.core.model.PlayTarget
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.ScreenState
import com.quantumff.segue.core.model.SyncPhase
import com.quantumff.segue.core.model.SyncProgress
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.play.RecordingPlayIntents
import com.quantumff.segue.core.testing.play.mediaActionHandler
import com.quantumff.segue.core.testing.repository.FakeAlbumRepository
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeLibraryRepository
import com.quantumff.segue.core.testing.repository.FakeLibrarySyncRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakePlaylistRepository
import com.quantumff.segue.core.testing.repository.FakeServerRepository
import com.quantumff.segue.core.testing.repository.FakeStarRatingRepository
import com.quantumff.segue.core.testing.repository.offlineLibraryView
import java.io.IOException
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class HomeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val albums = FakeAlbumRepository()
    private val playlists = FakePlaylistRepository()
    private val library = FakeLibraryRepository()
    private val servers = FakeServerRepository()
    private val sync = FakeLibrarySyncRepository()
    private val stars = FakeStarRatingRepository()
    private val downloads = FakeDownloadRepository()
    private val offline = FakeOfflineModeRepository()
    private val play = RecordingPlayIntents()
    private val snackbars = Snackbars()

    private fun viewModel() = HomeViewModel(
        albums,
        servers,
        sync,
        offlineLibraryView(offline, downloads, library = library, playlists = playlists),
        play,
        mediaActionHandler(play, downloads, stars, albums, snackbars = snackbars),
        snackbars,
    )

    @Test
    fun refreshesEveryServerListOnEntry() = runTest {
        viewModel()

        assertThat(albums.refreshedLists).containsExactly(
            AlbumListType.Recent,
            AlbumListType.Newest,
            AlbumListType.Frequent,
            AlbumListType.Random,
        )
    }

    @Test
    fun exploreRefreshKeepsFeaturedInPlace() = runTest {
        val first = (1..30).map { TestData.album("a$it") }
        albums.lists.value = mapOf(AlbumListType.Random to first)
        val viewModel = viewModel()

        viewModel.uiState.test {
            assertThat(expectMostRecentItem().featured.map { it.id }).isEqualTo(first.take(10).map { it.id })
            viewModel.refreshExplore()
            val reshuffled = (31..60).map { TestData.album("b$it") }
            albums.lists.value = mapOf(AlbumListType.Random to reshuffled)

            val state = expectMostRecentItem()
            assertThat(state.featured.map { it.id }).isEqualTo(first.take(10).map { it.id })
            assertThat(state.explore.map { it.id }).isEqualTo(reshuffled.take(20).map { it.id })
        }
    }

    @Test
    fun aFailedExploreRefreshSaysSoAndKeepsFeatured() = runTest {
        val random = (1..30).map { TestData.album("a$it") }
        albums.lists.value = mapOf(AlbumListType.Random to random)
        val viewModel = viewModel()
        albums.refreshError = RemoteException.Unreachable(IOException("timeout"))

        viewModel.uiState.test {
            viewModel.refreshExplore()

            val state = expectMostRecentItem()
            assertThat(state.isRefreshingExplore).isFalse()
            assertThat(state.featured.map { it.id }).isEqualTo(random.take(10).map { it.id })
            assertThat(state.explore.map { it.id }).isEqualTo(random.drop(10).map { it.id })
        }
        assertThat(
            snackbars.current.value?.text,
        ).isEqualTo(SnackbarText.of(R.string.feature_home_explore_refresh_failed))
    }

    @Test
    fun exploreRefreshIsDisabledOffline() = runTest {
        offline.isOffline.value = true
        val viewModel = viewModel()

        viewModel.refreshExplore()

        viewModel.uiState.test {
            val state = expectMostRecentItem()
            assertThat(state.canRefreshExplore).isFalse()
            assertThat(state.isRefreshingExplore).isFalse()
        }
        assertThat(albums.refreshedLists).isEmpty()
    }

    @Test
    fun sectionsComeFromTheirLists() = runTest {
        albums.lists.value = mapOf(
            AlbumListType.Recent to listOf(TestData.album("recent")),
            AlbumListType.Newest to listOf(TestData.album("new")),
            AlbumListType.Frequent to listOf(TestData.album("often")),
        )
        albums.albumsState.value = listOf(TestData.album("fav", starredAt = 1L), TestData.album("plain"))
        servers.serversState.value = listOf(TestData.server)
        servers.activeId.value = TestData.server.id

        viewModel().uiState.test {
            val state = expectMostRecentItem()
            assertThat(state.recentlyPlayed.single().id).isEqualTo("recent")
            assertThat(state.recentlyAdded.single().id).isEqualTo("new")
            assertThat(state.mostPlayed.single().id).isEqualTo("often")
            assertThat(state.favorites.single().id).isEqualTo("fav")
            assertThat(state.serverName).isEqualTo(TestData.server.name)
            assertThat(state.screenState).isEqualTo(ScreenState.Content)
        }
    }

    @Test
    fun aReallyEmptyLibraryIsEmptyOnlyOnceTheFirstRefreshIsDone() = runTest {
        val gate = CompletableDeferred<Unit>()
        albums.listRefreshGate = gate
        val viewModel = viewModel()
        val states = mutableListOf<ScreenState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { states += it.screenState }
        }

        assertThat(states).doesNotContain(ScreenState.Empty)
        assertThat(states.last()).isEqualTo(ScreenState.Loading)
        gate.complete(Unit)
        runCurrent()

        assertThat(states.last()).isEqualTo(ScreenState.Empty)
    }

    @Test
    fun anUnreachableServerWithNothingInRoomIsAServerError() = runTest {
        albums.refreshError = RemoteException.Unreachable(IOException("timeout"))

        viewModel().uiState.test {
            assertThat(expectMostRecentItem().screenState).isEqualTo(ScreenState.Error(ScreenState.Cause.Server))
        }
    }

    @Test
    fun theFirstSyncFillingAnEmptyLibraryIsLoading() = runTest {
        sync.progress.value = SyncProgress.Running(SyncPhase.Albums, 1, 10)

        viewModel().uiState.test {
            val state = expectMostRecentItem()
            assertThat(state.screenState).isEqualTo(ScreenState.Loading)
            assertThat(state.isSyncing).isTrue()
        }
    }

    @Test
    fun aSyncWaitingForTheNetworkWhileOfflineIsTheOfflineErrorNotEndlessSkeletons() = runTest {
        offline.isOffline.value = true
        sync.progress.value = SyncProgress.Pending

        viewModel().uiState.test {
            assertThat(expectMostRecentItem().screenState).isEqualTo(ScreenState.Error(ScreenState.Cause.Offline))
        }
    }

    @Test
    fun offlineWithDownloadsInNoneOfItsListsHomeKnowsThereAreDownloads() = runTest {
        offline.isOffline.value = true
        albums.lists.value = mapOf(AlbumListType.Recent to listOf(TestData.album("other")))

        viewModel().uiState.test {
            assertThat(expectMostRecentItem().hasDownloads).isFalse()

            downloads.downloadedLibrary.value = DownloadedLibrary(songIds = setOf("s"), albumIds = setOf("old"))
            val state = expectMostRecentItem()
            assertThat(state.screenState).isEqualTo(ScreenState.Error(ScreenState.Cause.Offline))
            assertThat(state.hasDownloads).isTrue()
        }
    }

    @Test
    fun offlineCarouselsShowDownloadedAlbumsAndPinnedPlaylistsOnly() = runTest {
        offline.isOffline.value = true
        downloads.downloadedLibrary.value = DownloadedLibrary(albumIds = setOf("r2", "recent"))
        downloads.overview.value = DownloadOverview(
            pins = persistentListOf(PinnedDownload(PinKind.Playlist, "p2", "p2", null, 1, 1, 0, 0, 1f, 1)),
        )
        albums.lists.value = mapOf(
            AlbumListType.Random to (1..3).map { TestData.album("r$it") },
            AlbumListType.Recent to listOf(TestData.album("recent"), TestData.album("other")),
        )
        playlists.playlistsState.value = listOf(TestData.playlist("p1"), TestData.playlist("p2"))

        viewModel().uiState.test {
            val state = expectMostRecentItem()
            assertThat(state.featured.map { it.id }).containsExactly("r2")
            assertThat(state.recentlyPlayed.map { it.id }).containsExactly("recent")
            assertThat(state.playlists.map { it.id }).containsExactly("p2")
            assertThat(state.offlineStatus.isShowingDownloads).isTrue()
        }
    }

    @Test
    fun offlineASectionWithTheAlbumsOfOneAboveItIsLeftOut() = runTest {
        downloads.downloadedLibrary.value = DownloadedLibrary(albumIds = setOf("a", "b"))
        val both = listOf(TestData.album("a"), TestData.album("b"))
        albums.lists.value = mapOf(
            AlbumListType.Recent to both,
            AlbumListType.Newest to both.reversed(),
            AlbumListType.Frequent to both.take(1) + TestData.album("online"),
        )

        viewModel().uiState.test {
            assertThat(expectMostRecentItem().recentlyAdded).hasSize(2)

            offline.isOffline.value = true
            val state = expectMostRecentItem()
            assertThat(state.recentlyPlayed.map { it.id }).containsExactly("a", "b").inOrder()
            assertThat(state.recentlyAdded).isEmpty()
            assertThat(state.mostPlayed.map { it.id }).containsExactly("a")
        }
    }

    @Test
    fun goingOfflineAfterAnUnreachableServerShowsDownloads() = runTest {
        albums.refreshError = RemoteException.Unreachable(IOException("timeout"))
        val viewModel = viewModel()

        viewModel.uiState.test {
            assertThat(expectMostRecentItem().offlineStatus).isEqualTo(OfflineStatus.ShowingCachedLibrary)
            offline.isOffline.value = true
            assertThat(expectMostRecentItem().offlineStatus).isEqualTo(OfflineStatus.ShowingDownloads)
        }
    }

    @Test
    fun aCardsPlayButtonPlaysTheAlbum() = runTest {
        viewModel().playAlbum(TestData.album("a1"))

        assertThat(play.plays.single().target).isEqualTo(PlayTarget.Album("a1"))
        assertThat(play.plays.single().source).isEqualTo(QueueSource.Album("a1", "Album a1"))
    }

    @Test
    fun menuFailuresShowAMessage() = runTest {
        val viewModel = viewModel()
        stars.error = RemoteException.Unreachable(IOException("offline"))
        viewModel.uiState.test {
            viewModel.onAlbumAction(TestData.album("a1"), MediaAction.Favorite, MediaActionHost())
            assertThat(expectMostRecentItem().message).isEqualTo(MediaActionFailure.FavoriteFailed)
            viewModel.messageShown()
            assertThat(awaitItem().message).isNull()
        }
    }
}
