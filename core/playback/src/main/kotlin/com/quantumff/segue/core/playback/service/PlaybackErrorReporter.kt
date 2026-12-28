package com.quantumff.segue.core.playback.service

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import com.quantumff.segue.core.model.PlaybackError
import com.quantumff.segue.core.model.PlaybackErrorKind

/**
 * What happens when a song fails to play. Online it is the playback error the app shows ("Couldn't
 * play <title>"), read from the player's error callback, where the cause still carries the HTTP status:
 * the song that was current, and why it failed. It clears when playback moves to another item, or when
 * a retry gets the player ready or playing. [skip] is the error's Skip.
 *
 * Offline, a song that can't be reached, or whose downloaded file is missing or broken, instead gives
 * way to the next downloaded song in the queue, so music goes on in a pocket. Only a failure does
 * that: a song still in the stream cache plays offline too. Without a downloaded song left to try, or
 * when [mayMoveOnTo] refuses it (a sleep timer that ends first), the error is reported as online.
 *
 * [onChange] runs after each change, for the service to put [error] in the session extras. Call on the
 * player's thread.
 */
internal class PlaybackErrorReporter(
    private val player: Player,
    private val mayMoveOnTo: (MediaItem) -> Boolean = { true },
    private val elapsedClock: () -> Long = SystemClock::elapsedRealtime,
    private val onChange: () -> Unit,
) : Player.Listener {
    var error: PlaybackError? = null
        private set

    /** When the player last failed, by [elapsedClock]. */
    private var failedAt = 0L

    /**
     * The songs that failed since one last played to its end or the queue was replaced, so songs failing in turn are each tried
     * once. One that merely started may be broken further in, and repeat all would go round forever.
     */
    private val failed = mutableSetOf<String>()

    /**
     * The IDs of the downloaded songs while offline; null online. The network can fail a song a moment
     * before the device counts as offline, so going offline moves past an error from just before.
     */
    var downloadedWhileOffline: Set<String>? = null
        set(value) {
            val wentOffline = field == null && value != null
            field = value
            if (value == null) failed.clear()
            if (wentOffline && isStoppedByRecentNetworkError()) moveOn()
        }

    override fun onPlayerError(error: PlaybackException) {
        val item = player.currentMediaItem ?: return
        val kind = kindOf(error)
        failed += item.mediaId
        failedAt = elapsedClock()
        if (moveOn()) return
        report(PlaybackError(item.mediaId, item.mediaMetadata.title?.toString().orEmpty(), kind))
    }

    /**
     * The error's Skip: plays the item after the failed one, or offline the next downloaded one. A
     * failed player is idle, so it is prepared again. After the last item there is nothing to play: the
     * error clears and the player stays stopped.
     */
    fun skip() {
        val next = when (val downloaded = downloadedWhileOffline) {
            null -> player.nextMediaItemIndex
            else -> nextOf(downloaded)
        }
        if (next != C.INDEX_UNSET) {
            playFrom(next)
            player.play()
        } else {
            player.pause()
            report(null)
        }
    }

    /**
     * Offline, goes to the next downloaded song, which plays if the failed one was playing. False if
     * there is none to go to.
     */
    private fun moveOn(): Boolean {
        val next = nextOf(downloadedWhileOffline ?: return false)
        if (next == C.INDEX_UNSET || !mayMoveOnTo(player.getMediaItemAt(next))) return false
        playFrom(next)
        return true
    }

    private fun playFrom(index: Int) {
        player.seekToDefaultPosition(index)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
    }

    /**
     * The first item after the current one whose song is in [downloaded] and has not just failed,
     * around the end of the queue with repeat all. Repeat one counts as repeat off.
     */
    private fun nextOf(downloaded: Set<String>): Int {
        val current = player.currentMediaItemIndex
        val after = (current + 1 until player.mediaItemCount).asSequence()
        val candidates = if (player.repeatMode == Player.REPEAT_MODE_ALL) after + (0 until current) else after
        return candidates.firstOrNull { index ->
            val songId = player.getMediaItemAt(index).mediaId
            songId in downloaded && songId !in failed
        } ?: C.INDEX_UNSET
    }

    /** Not one from long ago: going offline then must not start music out of nowhere. */
    private fun isStoppedByRecentNetworkError(): Boolean = error?.kind == PlaybackErrorKind.Network &&
        elapsedClock() - failedAt <= RECENT_ERROR_MILLIS &&
        player.playbackState == Player.STATE_IDLE &&
        player.playWhenReady

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        // A seek is how [moveOn] goes on. Otherwise a song played to its end, or the queue is another one.
        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) failed.clear()
        report(null)
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY) report(null)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) report(null)
    }

    private fun report(error: PlaybackError?) {
        if (error == this.error) return
        this.error = error
        onChange()
    }

    private companion object {
        /** How long the system may take to notice that a network has no internet left. */
        private const val RECENT_ERROR_MILLIS = 2 * 60_000L
        private const val HTTP_REQUEST_TIMEOUT = 408
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_GONE = 410
        private const val HTTP_SERVER_ERRORS = 500

        fun kindOf(error: PlaybackException): PlaybackErrorKind = when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_TIMEOUT,
            // The URI resolver's failure to reach the server for a stream URL.
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            -> PlaybackErrorKind.Network

            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode.let(::kindOfStatus)

            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> PlaybackErrorKind.NotFound

            // A file the device cannot parse or decode: retrying would fail the same way.
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            -> PlaybackErrorKind.Unsupported

            else -> PlaybackErrorKind.Other
        }

        /** A 404 or 410 is a missing file; a timeout, throttling or a server error may pass, as a network error. */
        fun kindOfStatus(status: Int?): PlaybackErrorKind = when {
            status == HTTP_NOT_FOUND || status == HTTP_GONE -> PlaybackErrorKind.NotFound
            status == HTTP_REQUEST_TIMEOUT || status == HTTP_TOO_MANY_REQUESTS -> PlaybackErrorKind.Network
            status != null && status >= HTTP_SERVER_ERRORS -> PlaybackErrorKind.Network
            else -> PlaybackErrorKind.Other
        }
    }
}
