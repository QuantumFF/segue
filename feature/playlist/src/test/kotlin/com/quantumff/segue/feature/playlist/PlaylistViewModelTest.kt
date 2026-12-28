package com.quantumff.segue.feature.playlist

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.snackbar.SnackbarMessage
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.MediaAction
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
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakePlaylistRepository
import com.quantumff.segue.core.testing.repository.FakeStarRatingRepository
import com.quantumff.segue.core.testing.repository.offlineLibraryView
import java.io.IOException
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class PlaylistViewModelTest {
    private val downloads = FakeDownloadRepository()
    private val offlineMode = FakeOfflineModeRepository()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val playlists = FakePlaylistRepository().apply {
        playlistsState.value = listOf(TestData.playlist("p1", songCount = 3))
        songsByPlaylist.value = mapOf("p1" to listOf(TestData.song("a"), TestData.song("b"), TestData.song("c")))
    }
    private val stars = FakeStarRatingRepository()
    private val play = RecordingPlayIntents()
    private val player = FakePlayerStateSource()
    private val transport = RecordingPlayerTransport()
    private val snackbars = Snackbars()

    private fun TestScope.viewModel(): PlaylistViewModel {
        val viewModel = PlaylistViewModel(
            SavedStateHandle(mapOf("playlistId" to "p1")),
            playlists,
            downloads,
            offlineLibraryView(offlineMode, downloads, playlists = playlists),
            play,
            player,
            transport,
            mediaActionHandler(play, downloads, stars, playlists = playlists),
            PlaylistRemovals(playlists, snackbars, backgroundScope),
            snackbars,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        return viewModel
    }

    private val PlaylistViewModel.songIds get() = uiState.value.entries.map { it.song.id }

    private val PlaylistViewModel.marks
        get() = uiState.value.let { state ->
            state.entries.map { state.trackRow(it) }.map { it.isCurrent to it.isPlaying }
        }

    @Test
    fun theCurrentSongsRowsAreMarkedEvenWhenListedTwice() = runTest {
        playlists.songsByPlaylist.value =
            mapOf("p1" to listOf(TestData.song("a"), TestData.song("b"), TestData.song("a")))
        val viewModel = viewModel()
        assertThat(viewModel.marks).containsExactly(false to false, false to false, false to false).inOrder()

        player.state.value = TestData.playerOn("a", isPlaying = true)
        assertThat(viewModel.marks).containsExactly(true to true, false to false, true to true).inOrder()

        player.state.value = TestData.playerOn("a", isPlaying = false)
        assertThat(viewModel.marks).containsExactly(true to false, false to false, true to false).inOrder()

        player.state.value = TestData.playerOn("b", isPlaying = true)
        assertThat(viewModel.marks).containsExactly(false to false, true to true, false to false).inOrder()
    }

    @Test
    fun moveAndRemoveThenSaveSendsWorkingOrder() = runTest {
        val viewModel = viewModel()

        viewModel.startEditing()
        viewModel.move(from = 2, to = 0)
        viewModel.removeEntry(viewModel.uiState.value.entries[2].key)
        assertThat(viewModel.songIds).containsExactly("c", "a").inOrder()

        viewModel.save()

        assertThat(playlists.replaced).containsExactly("p1" to listOf("c", "a"))
        assertThat(viewModel.uiState.value.isEditing).isFalse()
        assertThat(viewModel.songIds).containsExactly("c", "a").inOrder()
    }

    @Test
    fun moveOutOfRangeOrInPlaceIsIgnored() = runTest {
        val viewModel = viewModel()
        viewModel.startEditing()

        viewModel.move(from = 0, to = -1)
        viewModel.move(from = 2, to = 3)
        viewModel.move(from = 3, to = 0)
        viewModel.move(from = 1, to = 1)

        assertThat(viewModel.songIds).containsExactly("a", "b", "c").inOrder()
        assertThat(viewModel.uiState.value.hasChanges).isFalse()
    }

    @Test
    fun removeEntryRemovesOnlyThatCopyOfADuplicateSong() = runTest {
        playlists.songsByPlaylist.value =
            mapOf("p1" to listOf(TestData.song("a"), TestData.song("b"), TestData.song("a")))
        val viewModel = viewModel()
        viewModel.startEditing()

        viewModel.removeEntry(viewModel.uiState.value.entries[2].key)

        assertThat(viewModel.songIds).containsExactly("a", "b").inOrder()
        assertThat(viewModel.uiState.value.hasChanges).isTrue()
    }

    @Test
    fun saveIsEnabledOnlyWhileTheWorkingOrderDiffersFromTheSavedOne() = runTest {
        val viewModel = viewModel()

        viewModel.startEditing()
        assertThat(viewModel.uiState.value.canSave).isFalse()

        viewModel.move(from = 0, to = 2)
        assertThat(viewModel.uiState.value.canSave).isTrue()

        viewModel.move(from = 2, to = 0)
        assertThat(viewModel.uiState.value.canSave).isFalse()

        viewModel.removeEntry(viewModel.uiState.value.entries[1].key)
        assertThat(viewModel.uiState.value.canSave).isTrue()
    }

    @Test
    fun backWithoutChangesLeavesEditModeWithoutAsking() = runTest {
        val viewModel = viewModel()
        viewModel.startEditing()
        viewModel.move(from = 0, to = 1)
        viewModel.move(from = 1, to = 0)

        viewModel.onEditBack()

        val state = viewModel.uiState.value
        assertThat(state.isEditing).isFalse()
        assertThat(state.isDiscardPromptShown).isFalse()
    }

    @Test
    fun backWithChangesAsksAndKeepEditingKeepsTheEdits() = runTest {
        val viewModel = viewModel()
        viewModel.startEditing()
        viewModel.move(from = 0, to = 2)

        viewModel.onEditBack()
        assertThat(viewModel.uiState.value.isDiscardPromptShown).isTrue()
        assertThat(viewModel.uiState.value.isEditing).isTrue()

        viewModel.keepEditing()

        val state = viewModel.uiState.value
        assertThat(state.isDiscardPromptShown).isFalse()
        assertThat(state.isEditing).isTrue()
        assertThat(viewModel.songIds).containsExactly("b", "c", "a").inOrder()
    }

    @Test
    fun backWithChangesThenDiscardLeavesEditModeWithoutSaving() = runTest {
        val viewModel = viewModel()
        viewModel.startEditing()
        viewModel.move(from = 0, to = 2)
        viewModel.onEditBack()

        viewModel.cancelEditing()

        val state = viewModel.uiState.value
        assertThat(state.isDiscardPromptShown).isFalse()
        assertThat(state.isEditing).isFalse()
        assertThat(viewModel.songIds).containsExactly("a", "b", "c").inOrder()
        assertThat(playlists.replaced).isEmpty()
    }

    @Test
    fun saveFailureKeepsEditModeAndEdits() = runTest {
        val viewModel = viewModel()
        viewModel.startEditing()
        viewModel.move(from = 0, to = 1)
        playlists.error = RemoteException.Unreachable(IOException("offline"))

        viewModel.save()

        val state = viewModel.uiState.value
        assertThat(state.isEditing).isTrue()
        assertThat(state.isSaving).isFalse()
        assertThat(state.message).isEqualTo(PlaylistMessage.SaveFailed)
        assertThat(viewModel.songIds).containsExactly("b", "a", "c").inOrder()
    }

    @Test
    fun readonlyPlaylistCannotBeEdited() = runTest {
        playlists.playlistsState.value = listOf(TestData.playlist("p1", readonly = true))
        val viewModel = viewModel()

        viewModel.startEditing()

        assertThat(viewModel.uiState.value.isEditable).isFalse()
        assertThat(viewModel.uiState.value.isEditing).isFalse()
    }

    @Test
    fun deleteMarksDeletedAndSaysSoInTheAppsSnackbars() = runTest {
        val viewModel = viewModel()

        viewModel.delete()

        assertThat(playlists.deleted).containsExactly("p1")
        assertThat(viewModel.uiState.value.isDeleted).isTrue()
        // Posted app-wide, so it outlives this screen closing; it has no Undo.
        assertThat(shown.text).isEqualTo(SnackbarText.of(R.string.feature_playlist_deleted, "Playlist p1"))
        assertThat(shown.action).isNull()
    }

    @Test
    fun aFailedDeleteKeepsThePlaylistAndSaysWhy() = runTest {
        val viewModel = viewModel()
        playlists.error = RemoteException.Unreachable(IOException("offline"))

        viewModel.delete()

        assertThat(viewModel.uiState.value.isDeleted).isFalse()
        assertThat(viewModel.uiState.value.message).isEqualTo(PlaylistMessage.Failed)
        assertThat(snackbars.current.value).isNull()
    }

    /** The snackbar showing now. */
    private val shown: SnackbarMessage get() = checkNotNull(snackbars.current.value)

    @Test
    fun removeFromMenuThenUndoNeverWritesAndPutsTheSongBackInPlace() = runTest {
        val viewModel = viewModel()

        viewModel.removeAt(1)
        assertThat(viewModel.songIds).containsExactly("a", "c").inOrder()
        assertThat(shown.text).isEqualTo(SnackbarText.of(R.string.feature_playlist_removed, "Song b"))

        snackbars.onAction(shown)

        assertThat(viewModel.songIds).containsExactly("a", "b", "c").inOrder()
        assertThat(playlists.removed).isEmpty()
    }

    @Test
    fun removeFromMenuIsWrittenOnceItsSnackbarIsDismissedOrTimesOut() = runTest {
        val viewModel = viewModel()

        viewModel.removeAt(1)
        assertThat(playlists.removed).isEmpty()

        snackbars.onDismiss(shown)

        assertThat(playlists.removed).containsExactly("p1" to listOf(1))
        assertThat(viewModel.songIds).containsExactly("a", "c").inOrder()
    }

    @Test
    fun aNewerRemovalWritesTheEarlierOneAndEachFindsItsSong() = runTest {
        playlists.songsByPlaylist.value = mapOf("p1" to listOf("a", "b", "c", "d").map(TestData::song))
        val viewModel = viewModel()

        viewModel.removeAt(1)
        viewModel.removeAt(2)
        assertThat(viewModel.songIds).containsExactly("a", "c").inOrder()
        // "Removed Song b" came down when "Removed Song d" was posted, and b was written.
        assertThat(shown.text).isEqualTo(SnackbarText.of(R.string.feature_playlist_removed, "Song d"))
        assertThat(playlists.removed).containsExactly("p1" to listOf(1))

        snackbars.onDismiss(shown)

        // b's write moved d up from position 3 to 2.
        assertThat(playlists.removed).containsExactly("p1" to listOf(1), "p1" to listOf(2)).inOrder()
        assertThat(playlists.songsByPlaylist.value["p1"]!!.map { it.id }).containsExactly("a", "c").inOrder()
    }

    @Test
    fun undoingTheNewerRemovalKeepsItsSongWhileTheEarlierOneIsWritten() = runTest {
        val viewModel = viewModel()

        viewModel.removeAt(0)
        viewModel.removeAt(1)
        snackbars.onAction(shown)

        assertThat(playlists.removed).containsExactly("p1" to listOf(0))
        assertThat(viewModel.songIds).containsExactly("b", "c").inOrder()
    }

    @Test
    fun editingWritesThePendingRemovalBeforeSavingTheNewOrder() = runTest {
        val viewModel = viewModel()
        viewModel.removeAt(1)

        viewModel.startEditing()
        assertThat(snackbars.current.value).isNull()
        viewModel.move(from = 1, to = 0)
        viewModel.save()

        assertThat(playlists.removed).containsExactly("p1" to listOf(1))
        assertThat(playlists.replaced).containsExactly("p1" to listOf("c", "a"))
        assertThat(playlists.songsByPlaylist.value["p1"]!!.map { it.id }).containsExactly("c", "a").inOrder()
    }

    @Test
    fun aFailedRemovalWriteBringsTheSongBack() = runTest {
        val viewModel = viewModel()
        viewModel.removeAt(1)
        playlists.error = RemoteException.Unreachable(IOException("offline"))

        snackbars.onDismiss(shown)

        assertThat(viewModel.songIds).containsExactly("a", "b", "c").inOrder()
        assertThat(shown.text).isEqualTo(SnackbarText.of(R.string.feature_playlist_error_generic))
    }

    @Test
    fun aFailedFirstRefreshShowsAnErrorThatRetryClears() = runTest {
        playlists.playlistsState.value = emptyList()
        playlists.error = RemoteException.ServerError("broken", IOException("500"))
        val viewModel = viewModel()
        assertThat(viewModel.uiState.value.loadState).isEqualTo(LoadState.Failed)

        playlists.error = null
        playlists.playlistsState.value = listOf(TestData.playlist("p1"))
        viewModel.refresh()

        assertThat(viewModel.uiState.value.loadState).isEqualTo(LoadState.Loaded)
    }

    @Test
    fun aRefreshThatLeavesNothingCachedIsNotFoundRatherThanLoadingForever() = runTest {
        playlists.playlistsState.value = emptyList()
        playlists.songsByPlaylist.value = emptyMap()

        val state = viewModel().uiState.value

        assertThat(state.loadState).isEqualTo(LoadState.NotFound)
        assertThat(state.isRefreshing).isFalse()
    }

    @Test
    fun aDeletedPlaylistIsNotFoundEvenWhileStillCached() = runTest {
        playlists.error = RemoteException.NotFound(IOException("70"))

        assertThat(viewModel().uiState.value.loadState).isEqualTo(LoadState.NotFound)
    }

    @Test
    fun aPlaylistWithNoSongsIsEmptyOnceItsRefreshEnds() = runTest {
        playlists.songsByPlaylist.value = emptyMap()
        val refresh = CompletableDeferred<Unit>()
        playlists.playlistRefreshGate = refresh
        val viewModel = viewModel()
        assertThat(viewModel.uiState.value.isEmpty).isFalse()

        refresh.complete(Unit)

        assertThat(viewModel.uiState.value.isEmpty).isTrue()
    }

    @Test
    fun offlineThePlaylistCanPlayOnlyWithADownloadedSong() = runTest {
        offlineMode.isOffline.value = true
        val viewModel = viewModel()
        assertThat(viewModel.uiState.value.canPlay).isFalse()

        downloads.songDownloads.value = persistentMapOf("b" to SongDownload("b", DownloadState.Completed, 1f))

        assertThat(viewModel.uiState.value.canPlay).isTrue()
    }

    @Test
    fun offlineThePlaylistIsRefreshedOnceTheDeviceIsBackOnline() = runTest {
        offlineMode.setOfflineMode(true)
        val viewModel = viewModel()
        assertThat(viewModel.uiState.value.loadState).isEqualTo(LoadState.Loaded)
        assertThat(viewModel.uiState.value.isRefreshing).isFalse()
        assertThat(viewModel.uiState.value.offlineStatus).isEqualTo(OfflineStatus.ShowingDownloadsInOfflineMode)
        assertThat(viewModel.songIds).containsExactly("a", "b", "c").inOrder()
        assertThat(playlists.refreshed).isEmpty()

        offlineMode.setOfflineMode(false)

        assertThat(playlists.refreshed).containsExactly("p1")
    }

    @Test
    fun offlineAPlaylistThatIsNotCachedFailedToLoad() = runTest {
        playlists.playlistsState.value = emptyList()
        offlineMode.isOffline.value = true

        assertThat(viewModel().uiState.value.loadState).isEqualTo(LoadState.Failed)
    }

    @Test
    fun refreshFailureWithCachedDataKeepsTheRowsWithTheOfflineChip() = runTest {
        playlists.error = RemoteException.Unreachable(IOException("offline"))

        val state = viewModel().uiState.value

        assertThat(state.loadState).isEqualTo(LoadState.Loaded)
        assertThat(state.offlineStatus).isEqualTo(OfflineStatus.ShowingCachedLibrary)
        assertThat(state.playlist).isNotNull()
        assertThat(state.entries).hasSize(3)
    }

    @Test
    fun playPlaysTheRowsAsShown() = runTest {
        val viewModel = viewModel()

        viewModel.play(startIndex = 1)

        assertThat(play.plays.single().target).isEqualTo(PlayTarget.Songs(viewModel.uiState.value.songs, 1))
    }

    @Test
    fun aSelectionIsQueuedInTheOrderPickedEachCopyOfASongOnItsOwn() = runTest {
        playlists.songsByPlaylist.value = mapOf("p1" to listOf("x", "a", "x").map(TestData::song))
        val viewModel = viewModel()
        val keys = viewModel.uiState.value.entries.map { it.key }

        viewModel.onSelectionAction(listOf(keys[2], keys[1], keys[0]), MediaAction.PlayNext, MediaActionHost())

        val played = play.plays.single()
        assertThat((played.target as PlayTarget.Songs).songs.map { it.id }).containsExactly("x", "a", "x").inOrder()
        assertThat(played.placement).isEqualTo(QueuePlacement.Next)
    }

    @Test
    fun removingASelectionHidesItsRowsWithOneUndoAndOneWrite() = runTest {
        playlists.songsByPlaylist.value = mapOf("p1" to listOf("x", "a", "b", "x").map(TestData::song))
        val viewModel = viewModel()
        val keys = viewModel.uiState.value.entries.map { it.key }

        viewModel.onSelectionAction(listOf(keys[3], keys[1]), MediaAction.RemoveFromPlaylist, MediaActionHost())

        assertThat(viewModel.songIds).containsExactly("x", "b").inOrder()
        assertThat(shown.text).isEqualTo(SnackbarText.plural(R.plurals.feature_playlist_removed_songs, 2, 2))
        snackbars.onAction(shown)
        assertThat(viewModel.songIds).containsExactly("x", "a", "b", "x").inOrder()
        assertThat(playlists.removed).isEmpty()

        viewModel.onSelectionAction(listOf(keys[3], keys[1]), MediaAction.RemoveFromPlaylist, MediaActionHost())
        snackbars.onDismiss(shown)

        assertThat(playlists.removed).containsExactly("p1" to listOf(3, 1))
        assertThat(viewModel.songIds).containsExactly("x", "b").inOrder()
    }

    @Test
    fun aRemovalAfterASelectionsFindsItsSongOnceTheFirstIsWritten() = runTest {
        playlists.songsByPlaylist.value = mapOf("p1" to listOf("x", "a", "x", "x").map(TestData::song))
        val viewModel = viewModel()
        val keys = viewModel.uiState.value.entries.map { it.key }

        viewModel.onSelectionAction(listOf(keys[0], keys[2]), MediaAction.RemoveFromPlaylist, MediaActionHost())
        viewModel.removeAt(1)
        assertThat(viewModel.songIds).containsExactly("a")
        snackbars.onDismiss(shown)

        assertThat(playlists.removed).containsExactly("p1" to listOf(0, 2), "p1" to listOf(1)).inOrder()
        assertThat(playlists.songsByPlaylist.value["p1"]!!.map { it.id }).containsExactly("a")
    }

    @Test
    fun playAndShuffleAlbumsNameThePlaylistAsTheQueueSource() = runTest {
        val viewModel = viewModel()

        viewModel.play(shuffle = true)
        viewModel.onPlaylistAction(MediaAction.ShuffleAlbums, MediaActionHost())

        val source = QueueSource.Playlist("p1", "Playlist p1")
        assertThat(play.plays.single().source).isEqualTo(source)
        assertThat(play.albumPlays.single().source).isEqualTo(source)
    }
}
