package com.quantumff.segue.feature.queue

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.PlayerUiState
import com.quantumff.segue.core.model.QueueItem
import com.quantumff.segue.core.model.SongDownload
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.play.FakePlayerStateSource
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.offlineLibraryView
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** The queue's row actions (DESIGN.md §4.8): swipes and the ⋮ menu. */
@OptIn(ExperimentalCoroutinesApi::class)
class QueueViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun item(id: String, position: Int, starred: Boolean = false) = QueueItem(
        songId = id,
        timelineIndex = position,
        title = id.uppercase(),
        artist = "Artist",
        album = "Album",
        albumId = "al-$id",
        coverArtId = null,
        durationMillis = 200_000,
        isStarred = starred,
        artistId = "ar-$id",
    )

    private val player = FakePlayerStateSource(
        PlayerUiState(
            queue = persistentListOf(item("a", 0), item("b", 1), item("c", 2, starred = true)),
            currentQueueIndex = 0,
        ),
    )
    private val controls = RecordingQueueControls()
    private val snackbars = Snackbars()
    private val offlineMode = FakeOfflineModeRepository()
    private val downloads = FakeDownloadRepository()
    private val offlineView = offlineLibraryView(offlineMode, downloads)

    // Lazy: viewModelScope must be created after MainDispatcherRule has installed the test dispatcher.
    private val viewModel by lazy { QueueViewModel(player, controls, snackbars, offlineView) }

    private val actions by lazy { viewModel.actions() }

    private fun row(id: String) =
        QueueList.build(player.state.value.queue, 0, isPlaying = false, historyExpanded = false)
            .filterIsInstance<QueueListItem.Track>()
            .single { it.song.id == id }

    /** Removes [row] one way, then reports the player's commands and the snackbar, and taps its Undo. */
    private fun removalBy(remove: (QueueListItem.Track) -> Unit): Pair<List<String>, SnackbarText?> {
        controls.commands.clear()
        remove(row("b"))
        val shown = snackbars.current.value
        shown?.let(snackbars::onAction)
        return controls.commands.toList() to shown?.text
    }

    @Test
    fun `Remove from the menu removes and offers Undo just like the swipe`() {
        val swiped = removalBy(actions.onRemove)
        val fromMenu = removalBy { actions.onMenuAction(it, QueueMenuAction.Remove) }

        assertThat(swiped.first).containsExactly("remove 1", "undoRemove").inOrder()
        assertThat(swiped.second).isEqualTo(SnackbarText.of(R.string.feature_queue_removed, "B"))
        assertThat(fromMenu).isEqualTo(swiped)
    }

    @Test
    fun `Play next from the menu moves the track like the swipe`() {
        actions.onMenuAction(row("c"), QueueMenuAction.PlayNext)

        assertThat(controls.commands).containsExactly("move 2 1")
    }

    @Test
    fun `tapping a row plays it`() {
        actions.onTrackClick(row("c"))

        assertThat(controls.commands).containsExactly("playItem 2")
    }

    @Test
    fun `Favorite stars that queued song`() {
        actions.onMenuAction(row("b"), QueueMenuAction.Favorite)

        assertThat(controls.commands).containsExactly("toggleFavorite b")
    }

    @Test
    fun `songs that can't play offline are dimmed, and come back online`() = runTest {
        downloads.songDownloads.value = persistentMapOf(
            "b" to SongDownload("b", DownloadState.Downloading, progress = 0.5f),
            "c" to SongDownload("c", DownloadState.Completed, progress = 1f),
        )
        suspend fun dimmed() = viewModel.uiState.first { !it.isLoading }.items
            .filterIsInstance<QueueListItem.Track>()
            .filterNot { it.row.isAvailable }
            .map { it.song.id }

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertThat(dimmed()).isEmpty()

        offlineMode.isOffline.value = true
        // a is not downloaded either, but it is the current song.
        assertThat(dimmed()).containsExactly("b")

        offlineMode.isOffline.value = false
        assertThat(dimmed()).isEmpty()
    }
}
