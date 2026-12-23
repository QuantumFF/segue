package com.quantumff.segue.feature.library

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.data.snackbar.offline
import com.quantumff.segue.core.model.AlbumFilter
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.AlbumPlayRequest
import com.quantumff.segue.core.model.AlbumSource
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.play.RecordingPlayIntents
import com.quantumff.segue.core.testing.play.mediaActionHandler
import com.quantumff.segue.core.testing.repository.FakeAlbumRepository
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.offlineLibraryView
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class GenreViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val albums = FakeAlbumRepository()
    private val downloads = FakeDownloadRepository()
    private val offline = FakeOfflineModeRepository()
    private val play = RecordingPlayIntents()
    private val snackbars = Snackbars()

    private fun viewModel() = GenreViewModel(
        SavedStateHandle(mapOf(GenreViewModel.KEY_GENRE to "Jazz")),
        albums,
        offlineLibraryView(offline, downloads),
        play,
        mediaActionHandler(play, downloads),
        snackbars,
    )

    @Test
    fun offlineTheGridShowsOnlyTheGenresDownloadedAlbums() = runTest {
        albums.albumsState.value = listOf(
            TestData.album("1", genre = "Jazz"),
            TestData.album("2", genre = "Rock"),
            TestData.album("3", genre = "Jazz"),
        )
        albums.downloadedAlbumIds = setOf("2", "3")
        offline.isOffline.value = true
        val viewModel = viewModel()

        viewModel.albums.first()
        assertThat(albums.lastFilter).isEqualTo(AlbumFilter(genre = "Jazz", downloaded = true))
        viewModel.uiState.test {
            assertThat(expectMostRecentItem().albumCount).isEqualTo(1)
        }
    }

    @Test
    fun theChipsRetryWhileOfflineSaysTheDeviceIsOffline() = runTest {
        offline.isOffline.value = true

        viewModel().retry()

        assertThat(snackbars.current.value?.text).isEqualTo(SnackbarText.offline)
    }

    @Test
    fun playAlbumsQueuesTheGenreGridInItsOrder() {
        val viewModel = viewModel()

        viewModel.playAlbums(AlbumOrder.Shuffled, QueuePlacement.End)

        assertThat(play.albumPlays).containsExactly(
            RecordingPlayIntents.AlbumPlay(
                AlbumPlayRequest(AlbumSource.Genre("Jazz"), AlbumOrder.Shuffled, QueuePlacement.End),
                QueueSource.Genre("Jazz"),
            ),
        )
    }
}
