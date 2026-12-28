package com.quantumff.segue.feature.queue

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumff.segue.core.data.download.OfflineLibraryView
import com.quantumff.segue.core.data.play.PlayerStateSource
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.PlayerUiState
import com.quantumff.segue.core.model.RemoteQueueOffer
import com.quantumff.segue.core.playback.QueueControls
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update

@Immutable
data class QueueUiState(
    val items: ImmutableList<QueueListItem> = persistentListOf(),
    /** The current track's row key, for highlighting and scrolling to it. */
    val currentKey: String? = null,
    val trackCount: Int = 0,
    /** The current track's place in the queue, counted from 1; 0 without one. */
    val currentPlace: Int = 0,
    /** How long the whole queue plays at normal speed. */
    val totalMillis: Long = 0,
    /** A newer queue saved by another device: the "Continue from" banner. */
    val remoteOffer: RemoteQueueOffer? = null,
    /** True until the player state first arrives, so the empty state does not flash. */
    val isLoading: Boolean = true,
)

/**
 * The play queue (DESIGN.md §4.8): reorder, play next, remove with undo, favorite a queued song, and
 * the "Continue from <device>" banner. What acts on the whole queue, such as Clear, is Now Playing's.
 * Queues are shuffled only when music is added, never in place, so the queue order is the play
 * order. Songs that can't play offline are dimmed. It reads the queue from [PlayerStateSource] and
 * edits it through [QueueControls].
 * Its messages go to the app's [Snackbars].
 */
@HiltViewModel
class QueueViewModel @Inject constructor(
    private val player: PlayerStateSource,
    private val playback: QueueControls,
    private val snackbars: Snackbars,
    offlineView: OfflineLibraryView,
) : ViewModel() {
    private val historyExpanded = MutableStateFlow(false)
    private val removals = QueueRemovals(snackbars)

    /** The IDs of the downloaded songs while offline, null online: download progress leaves the rows alone. */
    private val downloadedWhileOffline = offlineView.songAvailability
        .map { availability ->
            if (availability.isOffline) {
                availability.downloads.filterValues { it.state == DownloadState.Completed }.keys
            } else {
                null
            }
        }
        .distinctUntilChanged()

    val uiState: StateFlow<QueueUiState> = combine(
        player.state,
        historyExpanded,
        downloadedWhileOffline,
    ) { state, expanded, downloaded ->
        state.toUiState(expanded, downloaded)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), QueueUiState())

    /** When the queue ends, as epoch millis; null while repeating. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val endsAtMillis: StateFlow<Long?> = player.tickingState
        .transformLatest { state ->
            emit(state.queueEndsAt(System.currentTimeMillis()))
            // Playing, each position sample brings the next one. Paused, only the clock moves the end.
            while (!state.isPlaying && state.queue.isNotEmpty()) {
                delay(PAUSED_END_REFRESH_MS)
                emit(state.queueEndsAt(System.currentTimeMillis()))
            }
        }
        .distinctUntilChanged(::isSameEnd)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** How far into the current song playback is, from 0 to 1. Ticks, so read it only where it is drawn. */
    val progress: StateFlow<Float> = player.tickingState
        .map { it.currentProgress() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0f)

    /** Plays [track] from its start, also when paused. */
    fun playItem(track: QueueListItem.Track) = playback.playItem(track.position)

    fun move(move: QueueMove) = playback.move(move.from, move.to)

    fun playNext(track: QueueListItem.Track) {
        val state = player.state.value
        QueueList.playNextMove(state.queue.size, state.currentQueueIndex, track.position)?.let(::move)
    }

    fun remove(track: QueueListItem.Track) {
        playback.remove(track.position)
        removals.offerUndo(track.row.title, onUndo = playback::undoRemove)
    }

    /** Stars or unstars [track]'s song, wherever it is in the queue. */
    fun toggleFavorite(track: QueueListItem.Track) = playback.toggleFavorite(track.song.id)

    fun toggleHistory() = historyExpanded.update { !it }

    fun continueFromOtherDevice() = playback.adoptRemoteQueue()

    fun dismissOtherDevice() = playback.dismissRemoteQueue()

    private fun PlayerUiState.toUiState(historyExpanded: Boolean, downloadedWhileOffline: Set<String>?): QueueUiState {
        val items = QueueList.build(queue, currentQueueIndex, isPlaying, historyExpanded, downloadedWhileOffline)
        return QueueUiState(
            items = items,
            currentKey = items.firstOrNull { it is QueueListItem.Track && it.row.isCurrent }?.key,
            trackCount = queue.size,
            currentPlace = currentQueueIndex + 1,
            totalMillis = queue.sumOf { it.durationMillis },
            remoteOffer = remoteQueue,
            isLoading = false,
        )
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L

        /** How late the shown minute may turn while paused. */
        const val PAUSED_END_REFRESH_MS = 10_000L
    }
}
