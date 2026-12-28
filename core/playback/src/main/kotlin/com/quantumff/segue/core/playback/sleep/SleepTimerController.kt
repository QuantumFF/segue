package com.quantumff.segue.core.playback.sleep

import android.os.PowerManager.WakeLock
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
 * Runs the sleep timer inside the service. A timed timer is one delayed pause. With the screen off and
 * audio offloaded the CPU sleeps, and a coroutine's clock with it, so [wakeLock] keeps it awake while
 * something plays. An alarm would not do: Doze, which starts on a phone lying still, holds alarms back,
 * but it honors the wake lock of a foreground service. "End of song" and
 * "end of album" use ExoPlayer's pause-at-end-of-item, switched on only for the item after which
 * playback should stop, so the pause lands exactly at the boundary.
 */
class SleepTimerController(
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    private val wakeLock: WakeLock,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val onChanged: (SleepTimer?) -> Unit,
) : Player.Listener {
    var timer: SleepTimer? = null
        private set
    private var job: Job? = null

    fun set(newTimer: SleepTimer?) {
        stop()
        timer = newTimer
        if (newTimer is SleepTimer.AtTime) countDown(newTimer)
        updatePauseAtEnd()
        onChanged(newTimer)
    }

    /** Stops waiting for a timed timer, as when the service stops. */
    fun stop() {
        job?.cancel()
        job = null
        if (wakeLock.isHeld) wakeLock.release()
    }

    /** Whether the timer pauses playback before it gets from the current item to [next]. */
    fun endsBefore(next: MediaItem): Boolean = SleepTimerPolicy.pauseAtEndOfCurrentItem(
        timer = timer,
        currentAlbumId = player.currentMediaItem?.albumKey,
        nextAlbumId = next.albumKey,
        hasNext = true,
    )

    private fun countDown(timer: SleepTimer.AtTime) {
        stop()
        val left = (timer.endsAtMillis - wallClock()).coerceAtLeast(0)
        job = scope.launch {
            delay(left)
            end()
        }
        if (isActive()) wakeLock.acquire(left + WAKE_LOCK_MARGIN_MILLIS)
    }

    private fun isActive() = player.playWhenReady &&
        (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY)

    /**
     * Without anything playing the CPU may sleep, so the countdown starts over from the time it is once
     * something plays again. If the timer's time passed meanwhile, the user is done with it.
     */
    private fun followPlayback() {
        val timer = timer as? SleepTimer.AtTime ?: return
        when {
            !isActive() -> if (wakeLock.isHeld) wakeLock.release()
            wakeLock.isHeld -> Unit
            timer.endsAtMillis > wallClock() -> countDown(timer)
            else -> set(null)
        }
    }

    /** A timed timer's time has come. */
    private fun end() {
        player.pause()
        set(null)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = updatePauseAtEnd()

    override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = updatePauseAtEnd()

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        followPlayback()
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && timer != null) {
            set(null)
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) = followPlayback()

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

    private companion object {
        /** The lock's own limit, for if it were never released. */
        const val WAKE_LOCK_MARGIN_MILLIS = 60_000L
    }
}
