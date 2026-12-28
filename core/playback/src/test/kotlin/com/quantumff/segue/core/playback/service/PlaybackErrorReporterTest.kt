package com.quantumff.segue.core.playback.service

import android.content.Context
import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.PlaybackError
import com.quantumff.segue.core.model.PlaybackErrorKind
import com.quantumff.segue.core.playback.media.toMediaItem
import com.quantumff.segue.core.testing.data.TestData
import java.io.IOException
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackErrorReporterTest {
    private val exo = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build()
    private var changes = 0
    private var now = 0L

    /** What the sleep timer says of moving on to a song. */
    private var mayMoveOn = true
    private val reporter =
        PlaybackErrorReporter(exo, mayMoveOnTo = { mayMoveOn }, elapsedClock = { now }) { changes++ }
            .also { exo.addListener(it) }

    @After
    fun tearDown() = exo.release()

    private fun queue(vararg ids: String) = exo.setMediaItems(ids.map { TestData.song(it).toMediaItem() })

    private fun failure(errorCode: Int, cause: Throwable? = null) = PlaybackException("failed", cause, errorCode)

    private fun httpStatus(code: Int) = failure(
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        HttpDataSource.InvalidResponseCodeException(
            code,
            null,
            IOException(),
            emptyMap(),
            DataSpec(Uri.parse("https://music.example/rest/stream")),
            ByteArray(0),
        ),
    )

    private fun kindOf(error: PlaybackException): PlaybackErrorKind? {
        reporter.onPlayerError(error)
        return reporter.error?.kind
    }

    @Test
    fun `a failure reports the current song and why`() {
        queue("a", "b")

        reporter.onPlayerError(failure(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))

        val song = TestData.song("a")
        assertThat(reporter.error).isEqualTo(PlaybackError("a", song.title, PlaybackErrorKind.Network))
        assertThat(changes).isEqualTo(1)
    }

    @Test
    fun `errors are classified into network, unsupported, not found and other`() {
        queue("a")
        val expected = mapOf(
            failure(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED) to PlaybackErrorKind.Network,
            failure(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) to PlaybackErrorKind.Network,
            failure(PlaybackException.ERROR_CODE_TIMEOUT) to PlaybackErrorKind.Network,
            // What the URI resolver throws when it cannot reach the server for a stream URL.
            failure(PlaybackException.ERROR_CODE_IO_UNSPECIFIED) to PlaybackErrorKind.Network,
            httpStatus(503) to PlaybackErrorKind.Network,
            httpStatus(404) to PlaybackErrorKind.NotFound,
            httpStatus(410) to PlaybackErrorKind.NotFound,
            failure(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND) to PlaybackErrorKind.NotFound,
            failure(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED) to PlaybackErrorKind.Unsupported,
            failure(PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES) to
                PlaybackErrorKind.Unsupported,
            failure(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) to PlaybackErrorKind.Unsupported,
            failure(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED) to PlaybackErrorKind.Unsupported,
            failure(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED) to PlaybackErrorKind.Unsupported,
            failure(PlaybackException.ERROR_CODE_DECODING_FAILED) to PlaybackErrorKind.Unsupported,
            httpStatus(401) to PlaybackErrorKind.Other,
            failure(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED) to PlaybackErrorKind.Other,
            failure(PlaybackException.ERROR_CODE_UNSPECIFIED) to PlaybackErrorKind.Other,
        )
        for ((error, kind) in expected) {
            assertThat(kindOf(error)).isEqualTo(kind)
        }
    }

    @Test
    fun `moving to another item clears the error`() {
        queue("a", "b")
        reporter.onPlayerError(failure(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))

        exo.seekToNextMediaItem()

        assertThat(reporter.error).isNull()
        assertThat(changes).isEqualTo(2)
    }

    @Test
    fun `a retry that gets ready to play clears the error`() {
        queue("a")
        reporter.onPlayerError(failure(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))

        reporter.onPlaybackStateChanged(Player.STATE_BUFFERING)
        assertThat(reporter.error).isNotNull()

        reporter.onPlaybackStateChanged(Player.STATE_READY)
        assertThat(reporter.error).isNull()
    }

    @Test
    fun `skip plays the item after the failed one`() {
        queue("a", "b")
        exo.prepare()
        reporter.onPlayerError(failure(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))

        reporter.skip()

        assertThat(exo.currentMediaItem?.mediaId).isEqualTo("b")
        assertThat(exo.playWhenReady).isTrue()
        assertThat(reporter.error).isNull()
    }

    @Test
    fun `skip on the last item clears the error and leaves the player stopped`() {
        queue("a", "b")
        exo.seekToNextMediaItem()
        exo.play()
        reporter.onPlayerError(failure(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))
        val before = changes

        reporter.skip()

        assertThat(reporter.error).isNull()
        assertThat(changes).isEqualTo(before + 1)
        assertThat(exo.currentMediaItem?.mediaId).isEqualTo("b")
        assertThat(exo.playWhenReady).isFalse()
    }

    // --- Offline ------------------------------------------------------------------------------

    private val noNetwork = failure(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)

    private val current get() = exo.currentMediaItem?.mediaId

    private fun offlineWith(vararg downloaded: String) {
        reporter.downloadedWhileOffline = downloaded.toSet()
    }

    /** Plays [ids] from [from], as a queue made online. */
    private fun playing(vararg ids: String, from: Int = 0) {
        queue(*ids)
        exo.seekToDefaultPosition(from)
        exo.play()
    }

    @Test
    fun `offline, a song that can't be reached gives way to the next downloaded one`() {
        playing("a", "b", "c", "d")
        offlineWith("a", "d")
        val before = changes

        reporter.onPlayerError(noNetwork)

        assertThat(current).isEqualTo("d")
        assertThat(exo.playWhenReady).isTrue()
        assertThat(exo.playbackState).isEqualTo(Player.STATE_BUFFERING)
        // An ordinary transition: no error comes and goes.
        assertThat(reporter.error).isNull()
        assertThat(changes).isEqualTo(before)
    }

    @Test
    fun `offline, a missing or broken file is moved past, and the last one is reported`() {
        playing("a", "b", "c")
        offlineWith("a", "b", "c")
        reporter.onPlayerError(failure(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertThat(current).isEqualTo("b")

        reporter.onPlayerError(failure(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertThat(current).isEqualTo("c")
        assertThat(reporter.error).isNull()

        reporter.onPlayerError(failure(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))

        assertThat(current).isEqualTo("c")
        assertThat(reporter.error?.kind).isEqualTo(PlaybackErrorKind.Unsupported)
    }

    @Test
    fun `online, a network error stays on its song`() {
        playing("a", "b")

        reporter.onPlayerError(noNetwork)

        assertThat(current).isEqualTo("a")
        assertThat(reporter.error?.kind).isEqualTo(PlaybackErrorKind.Network)
    }

    @Test
    fun `offline while paused, it moves on without playing`() {
        queue("a", "b")
        offlineWith("b")

        reporter.onPlayerError(noNetwork)

        assertThat(current).isEqualTo("b")
        assertThat(exo.playWhenReady).isFalse()
    }

    @Test
    fun `with no downloaded song left it stops and reports the error`() {
        playing("a", "b", "c", from = 1)
        offlineWith("a")

        reporter.onPlayerError(noNetwork)

        assertThat(current).isEqualTo("b")
        assertThat(reporter.error?.kind).isEqualTo(PlaybackErrorKind.Network)
    }

    @Test
    fun `repeat all wraps around, and repeat one looks past the song like repeat off`() {
        playing("a", "b", "c", from = 1)
        offlineWith("a")
        exo.repeatMode = Player.REPEAT_MODE_ONE
        reporter.onPlayerError(noNetwork)
        assertThat(current).isEqualTo("b")

        exo.repeatMode = Player.REPEAT_MODE_ALL
        reporter.onPlayerError(noNetwork)
        assertThat(current).isEqualTo("a")

        exo.repeatMode = Player.REPEAT_MODE_ONE
        offlineWith("a", "c")
        reporter.onPlayerError(noNetwork)
        assertThat(current).isEqualTo("c")
    }

    @Test
    fun `downloaded songs that fail one after another are each tried once, until one plays to its end`() {
        playing("a", "b", "c")
        exo.repeatMode = Player.REPEAT_MODE_ALL
        offlineWith("a", "b", "c")

        reporter.onPlayerError(noNetwork)
        reporter.onPlayerError(noNetwork)
        assertThat(current).isEqualTo("c")
        reporter.onPlayerError(noNetwork)
        assertThat(current).isEqualTo("c")
        assertThat(reporter.error).isNotNull()

        // Broken further in: it starts and then fails again.
        reporter.onIsPlayingChanged(true)
        reporter.onPlayerError(noNetwork)
        assertThat(current).isEqualTo("c")

        reporter.onMediaItemTransition(exo.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        reporter.onPlayerError(noNetwork)
        assertThat(current).isEqualTo("a")
    }

    @Test
    fun `a new queue tries songs that failed before it`() {
        playing("a", "b")
        offlineWith("a", "b")
        reporter.onPlayerError(noNetwork)
        reporter.onPlayerError(noNetwork)
        assertThat(reporter.error).isNotNull()

        playing("c", "b")
        reporter.onPlayerError(noNetwork)

        assertThat(current).isEqualTo("b")
        assertThat(reporter.error).isNull()
    }

    @Test
    fun `an error just before the device counts as offline is moved past once it does`() {
        playing("a", "b", "c")
        reporter.onPlayerError(noNetwork)
        assertThat(reporter.error).isNotNull()

        now += 10_000
        offlineWith("c")

        assertThat(current).isEqualTo("c")
        assertThat(exo.playWhenReady).isTrue()
        assertThat(reporter.error).isNull()
    }

    @Test
    fun `going offline long after an error, or after a pause, starts nothing`() {
        playing("a", "b")
        reporter.onPlayerError(noNetwork)
        now += 60 * 60_000
        offlineWith("b")
        assertThat(current).isEqualTo("a")

        reporter.downloadedWhileOffline = null
        reporter.onPlayerError(noNetwork)
        exo.pause()
        offlineWith("b")
        assertThat(current).isEqualTo("a")
        assertThat(exo.playWhenReady).isFalse()
    }

    @Test
    fun `a sleep timer that ends with the song keeps playback from moving on`() {
        playing("a", "b")
        offlineWith("b")
        mayMoveOn = false

        reporter.onPlayerError(noNetwork)

        assertThat(current).isEqualTo("a")
        assertThat(reporter.error).isNotNull()
    }

    @Test
    fun `offline, skip goes to the next downloaded song, or stops when there is none`() {
        playing("a", "b", "c", "d")
        offlineWith("c")
        mayMoveOn = false
        reporter.onPlayerError(noNetwork)

        reporter.skip()
        assertThat(current).isEqualTo("c")
        assertThat(exo.playWhenReady).isTrue()

        reporter.onPlayerError(noNetwork)
        reporter.skip()
        assertThat(current).isEqualTo("c")
        assertThat(exo.playWhenReady).isFalse()
        assertThat(reporter.error).isNull()
    }
}
