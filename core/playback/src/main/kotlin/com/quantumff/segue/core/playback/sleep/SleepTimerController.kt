package com.quantumff.segue.core.playback.sleep

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.quantumff.segue.core.model.SleepTimer
import com.quantumff.segue.core.playback.media.albumKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs the sleep timer inside the service. A timed timer is one delayed pause, on [alarm]: with the
 * screen off and audio offloaded the CPU sleeps, and a coroutine's clock with it. The coroutine still
 * waits as well, for when the system holds the alarm back or drops it. "End of song" and
 * "end of album" use ExoPlayer's pause-at-end-of-item, switched on only for the item after which
 * playback should stop, so the pause lands exactly at the boundary.
 */
class SleepTimerController(
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    private val alarm: SleepAlarm,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val onChanged: (SleepTimer?) -> Unit,
) : Player.Listener {
    var timer: SleepTimer? = null
        private set
    private var job: Job? = null

    fun set(newTimer: SleepTimer?) {
        stop()
        timer = newTimer
        if (newTimer is SleepTimer.AtTime) {
            job = scope.launch {
                delay(newTimer.endsAtMillis - wallClock())
                end()
            }
            setAlarm(newTimer)
        }
        updatePauseAtEnd()
        onChanged(newTimer)
    }

    /** Stops waiting for a timed timer, as when the service stops. */
    fun stop() {
        job?.cancel()
        job = null
        alarm.cancel()
    }

    /** Whether the timer pauses playback before it gets from the current item to [next]. */
    fun endsBefore(next: MediaItem): Boolean = SleepTimerPolicy.pauseAtEndOfCurrentItem(
        timer = timer,
        currentAlbumId = player.currentMediaItem?.albumKey,
        nextAlbumId = next.albumKey,
        hasNext = true,
    )

    private fun setAlarm(timer: SleepTimer.AtTime) = alarm.set(timer.endsAtMillis - wallClock(), ::end)

    /**
     * The system may have dropped the alarm while the app was paused in the background. If the time
     * passed meanwhile, the user pressing play is done with the timer.
     */
    private fun resume(timer: SleepTimer.AtTime) {
        if (timer.endsAtMillis > wallClock()) setAlarm(timer) else set(null)
    }

    /** A timed timer's time has come. */
    private fun end() {
        player.pause()
        set(null)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = updatePauseAtEnd()

    override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = updatePauseAtEnd()

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (playWhenReady) (timer as? SleepTimer.AtTime)?.let(::resume)
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && timer != null) {
            set(null)
        }
    }

    private fun updatePauseAtEnd() {
        val next = player.nextMediaItemIndex
        val hasNext = next != C.INDEX_UNSET
        val pause = SleepTimerPolicy.pauseAtEndOfCurrentItem(
            timer = timer,
            currentAlbumId = player.currentMediaItem?.albumKey,
            nextAlbumId = if (hasNext) player.getMediaItemAt(next).albumKey else null,
            hasNext = hasNext,
        )
        if (player.pauseAtEndOfMediaItems != pause) player.pauseAtEndOfMediaItems = pause
    }
}
