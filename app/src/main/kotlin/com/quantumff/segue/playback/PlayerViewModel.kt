package com.quantumff.segue.playback

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumff.segue.R
import com.quantumff.segue.core.common.ApplicationScope
import com.quantumff.segue.core.data.play.PlayIntentMessage
import com.quantumff.segue.core.data.play.PlayIntents
import com.quantumff.segue.core.data.snackbar.SnackbarAction
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.playback.ClearedQueue
import com.quantumff.segue.core.playback.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The shell's link to playback: the state the mini player and player bar show, their commands,
 * and, posted to [Snackbars], what a play intent raised on any screen ([PlayIntents.messages]) queued
 * or why it queued nothing, an Instant mix that replaced the queue and "Stop and clear queue" (both
 * with Undo), and that another device's queue was adopted.
 */
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playback: PlaybackController,
    playIntents: PlayIntents,
    private val snackbars: Snackbars,
    volumeController: VolumeController,
    /** For Undo snackbars, which stay up when the activity finishes. */
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    val player: StateFlow<ShellPlayerState> = playback.state
        .map { it.toShellPlayerState() }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ShellPlayerState())

    /**
     * Position in milliseconds. Collect it only inside a visible player surface and read it in the
     * draw phase: collecting it is what runs the position ticker while music plays.
     */
    val positionMillis: StateFlow<Long> = playback.tickingState
        .map { it.positionMillis }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), 0L)

    /**
     * The player bar's volume slider: the media volume, and setting it. Collect it only inside the
     * player bar: collecting it is what listens for volume key presses.
     */
    val volume: ShellVolume = ShellVolume(
        level = volumeController.volume
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), MediaVolume.Full),
        onChange = volumeController::setVolume,
    )

    init {
        playIntents.messages
            .onEach { message ->
                val text = message.snackbarText() ?: return@onEach
                if (message is PlayIntentMessage.MixStarted && message.replacedQueue) {
                    snackbars.postQueueUndo(
                        text,
                        playback.canUndoInstantMix,
                        appScope,
                        SnackbarAction.undo(onUndo = playback::undoInstantMix),
                    )
                } else {
                    snackbars.post(text)
                }
            }
            .launchIn(viewModelScope)
        // "Continue from <device>" that adopted nothing, as when offline none of its songs is downloaded.
        playback.continueFailures
            .onEach { snackbars.post(SnackbarText.of(R.string.player_nothing_to_play)) }
            .launchIn(viewModelScope)
        // DESIGN.md §4.8: with auto-continue on, a snackbar replaces the banner, with Undo.
        playback.autoAdoptions
            .onEach { adoption ->
                snackbars.post(
                    SnackbarText.of(R.string.player_continued_from, adoption.deviceName),
                    if (adoption.canUndo) SnackbarAction.undo(onUndo = playback::undoAutoAdoption) else null,
                )
            }
            .launchIn(viewModelScope)
    }

    private fun stopAndClear() {
        // Not this ViewModel's scope: queue sync waits for the snackbar once the queue is cleared.
        appScope.launch { playback.stopAndClearQueue()?.let { snackbars.offerUndo(it, appScope) } }
    }

    fun shellActions() = ShellPlayerActions(
        onPlayPause = playback::togglePlayPause,
        onNext = playback::skipToNext,
        onPrevious = playback::skipToPrevious,
        onSkipTo = playback::skipTo,
        onCycleRepeat = ::cycleRepeatMode,
        onContinueRemote = playback::adoptRemoteQueue,
        onDismissRemote = playback::dismissRemoteQueue,
        onSkipPastError = playback::skipPastError,
        onRetryPlayback = playback::retry,
        onSeek = playback::seekTo,
        onStopAndClear = ::stopAndClear,
    )

    fun cycleRepeatMode() = playback.setRepeatMode(player.value.repeatMode.next())

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** "Queue cleared" with Undo, for the queue "Stop and clear queue" just cleared. */
internal fun Snackbars.offerUndo(cleared: ClearedQueue, scope: CoroutineScope) = postQueueUndo(
    SnackbarText.of(R.string.player_queue_cleared),
    cleared.canUndo,
    scope,
    SnackbarAction.undo(onDismiss = cleared.keepCleared, onUndo = cleared.undo),
)

/**
 * DESIGN.md §5.7: a queue that was replaced or cleared can be brought back ([undo]) until the queue
 * changes; then its snackbar goes, so its Undo never does nothing.
 */
private fun Snackbars.postQueueUndo(
    text: SnackbarText,
    canUndo: Flow<Boolean>,
    scope: CoroutineScope,
    undo: SnackbarAction,
) {
    val message = post(text, undo)
    scope.launch {
        canUndo.first { !it }
        takeBack(message)
    }
}

/**
 * "Playing next: <title>" for one song named, else "Added 12 songs to the queue"; an Instant mix
 * says it replaced the queue; failures say why. Null for an Instant mix over an empty queue: the
 * music starting is the feedback.
 */
internal fun PlayIntentMessage.snackbarText(): SnackbarText? = when (this) {
    is PlayIntentMessage.Queued -> queuedText()
    is PlayIntentMessage.MixStarted -> SnackbarText.of(R.string.player_instant_mix_replaced).takeIf { replacedQueue }
    PlayIntentMessage.NothingToPlay -> SnackbarText.of(R.string.player_nothing_to_play)
    PlayIntentMessage.LoadFailed -> SnackbarText.of(R.string.player_load_failed)
    PlayIntentMessage.InstantMixFailed -> SnackbarText.of(R.string.player_instant_mix_failed)
    PlayIntentMessage.InstantMixOffline -> SnackbarText.of(R.string.player_instant_mix_offline)
}

private fun PlayIntentMessage.Queued.queuedText(): SnackbarText {
    val next = placement == QueuePlacement.Next
    val song = name?.takeIf { count == 1 }
    return if (song != null) {
        SnackbarText.of(if (next) R.string.player_playing_next else R.string.player_added_to_queue, song)
    } else {
        SnackbarText.plural(
            if (next) R.plurals.player_playing_songs_next else R.plurals.player_added_songs,
            count,
            count,
        )
    }
}
