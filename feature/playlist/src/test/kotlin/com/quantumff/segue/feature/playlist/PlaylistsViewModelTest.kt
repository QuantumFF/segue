package com.quantumff.segue.feature.playlist

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.ScreenState
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.play.RecordingPlayIntents
import com.quantumff.segue.core.testing.play.mediaActionHandler
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakePlaylistRepository
import com.quantumff.segue.core.testing.repository.offlineLibraryView
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class PlaylistsViewModelTest {
    private val downloads = FakeDownloadRepository()
    private val offlineMode = FakeOfflineModeRepository()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val playlists = FakePlaylistRepository()
    private val play = RecordingPlayIntents()
    private val snackbars = Snackbars()

    private fun TestScope.viewModel() = PlaylistsViewModel(
        playlists,
        offlineLibraryView(offlineMode, downloads, playlists = playlists),
        mediaActionHandler(play, downloads, playlists = playlists),
        PlaylistRemovals(playlists, snackbars, backgroundScope),
        snackbars,
    )

    @Test
    fun createRenameAndDelete() = runTest {
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.create("Road trip")
        val created = viewModel.uiState.value.playlists.single()
        assertThat(created.name).isEqualTo("Road trip")

        viewModel.rename(created, "Night drive")
        assertThat(viewModel.uiState.value.playlists.single().name).isEqualTo("Night drive")

        viewModel.delete(viewModel.uiState.value.playlists.single())
        assertThat(playlists.deleted).containsExactly(created.id)
        assertThat(viewModel.uiState.value.playlists).isEmpty()
        assertThat(
            snackbars.current.value?.text,
        ).isEqualTo(SnackbarText.of(R.string.feature_playlist_deleted, "Night drive"))
    }

    @Test
    fun failedWriteShowsMessageUntilShown() = runTest {
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        playlists.error = RemoteException.Unreachable(IOException("offline"))

        viewModel.create("Road trip")
        assertThat(viewModel.uiState.value.message).isEqualTo(PlaylistMessage.Failed)

        viewModel.onMessageDismiss()
        assertThat(viewModel.uiState.value.message).isNull()
    }

    @Test
    fun silentEntryRefreshButPullToRefreshReportsFailure() = runTest {
        playlists.error = RemoteException.Unreachable(IOException("offline"))
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertThat(viewModel.uiState.value.message).isNull()

        viewModel.refresh()

        assertThat(viewModel.uiState.value.message).isEqualTo(PlaylistMessage.Failed)
        assertThat(viewModel.uiState.value.isRefreshing).isFalse()
    }

    @Test
    fun withNoPlaylistsCachedItLoadsUntilTheFirstFetchEnds() = runTest {
        val fetch = CompletableDeferred<Unit>()
        playlists.refreshGate = fetch
        val viewModel = viewModel()

        viewModel.uiState.test {
            assertThat(expectMostRecentItem().screenState).isEqualTo(ScreenState.Loading)

            fetch.complete(Unit)
            assertThat(expectMostRecentItem().screenState).isEqualTo(ScreenState.Empty)
        }
    }

    @Test
    fun aFailedFirstFetchWithNoPlaylistsIsAnErrorThatRetryClears() = runTest {
        playlists.error = RemoteException.Unreachable(IOException("server down"))
        val viewModel = viewModel()

        viewModel.uiState.test {
            assertThat(expectMostRecentItem().screenState).isEqualTo(ScreenState.Error(ScreenState.Cause.Server))

            playlists.error = null
            playlists.playlistsState.value = listOf(TestData.playlist("p1"))
            viewModel.retry()
            assertThat(expectMostRecentItem().screenState).isEqualTo(ScreenState.Content)
        }
        assertThat(playlists.refreshAllCount).isEqualTo(2)
    }

    @Test
    fun offlineWithNoPinnedPlaylistsIsEmptyNotAnError() = runTest {
        offlineMode.isOffline.value = true
        playlists.error = RemoteException.Unreachable(IOException("offline"))

        viewModel().uiState.test {
            val state = expectMostRecentItem()
            assertThat(state.isOffline).isTrue()
            assertThat(state.screenState).isEqualTo(ScreenState.Empty)
        }
    }

    @Test
    fun offlineTheServerIsNotAskedOnEntry() = runTest {
        offlineMode.isOffline.value = true

        val viewModel = viewModel()

        assertThat(playlists.refreshAllCount).isEqualTo(0)
        assertThat(viewModel.uiState.value.isFetching).isFalse()
        assertThat(snackbars.current.value).isNull()
    }
}
