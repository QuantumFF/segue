package com.quantumff.segue.core.playback

import android.content.Context
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.google.common.collect.ImmutableList
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.PlaybackError
import com.quantumff.segue.core.model.PlaybackErrorKind
import com.quantumff.segue.core.model.PlayerUiState
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.RepeatMode
import com.quantumff.segue.core.model.SleepTimer
import com.quantumff.segue.core.model.StreamFormat
import com.quantumff.segue.core.model.StreamingQuality
import com.quantumff.segue.core.playback.cache.StreamRequest
import com.quantumff.segue.core.playback.media.toMediaItem
import com.quantumff.segue.core.playback.service.SegueSessionCommands
import com.quantumff.segue.core.testing.data.TestData
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlayerUiStateProjectionTest {
    private val exo = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build()
    private val projection = PlayerUiStateProjection()

    @After
    fun tearDown() = exo.release()

    private fun items(vararg ids: String) = ids.map { TestData.song(it).toMediaItem() }

    private fun project(extras: Bundle = Bundle.EMPTY) = projection.project(exo, extras)

    @Test
    fun `an empty player is the empty state`() {
        assertThat(project()).isEqualTo(PlayerUiState())
    }

    @Test
    fun `the queue in play order, the current item and its position`() {
        exo.setMediaItems(items("a", "b", "c"), 1, 5_000)

        val state = project()

        assertThat(state.queue.map { it.songId }).containsExactly("a", "b", "c").inOrder()
        assertThat(state.queue.map { it.timelineIndex }).containsExactly(0, 1, 2).inOrder()
        assertThat(state.currentQueueIndex).isEqualTo(1)
        assertThat(state.currentItem?.songId).isEqualTo("b")
        assertThat(state.positionMillis).isEqualTo(5_000)
        assertThat(state.isPlaying).isFalse()
    }

    @Test
    fun `playItem plays the chosen item from its start, also from paused and idle`() {
        exo.setMediaItems(items("a", "b", "c"), 0, 5_000)
        assertThat(exo.playbackState).isEqualTo(Player.STATE_IDLE)

        exo.playItem(2)

        assertThat(exo.currentMediaItemIndex).isEqualTo(2)
        assertThat(exo.currentPosition).isEqualTo(0)
        assertThat(exo.playWhenReady).isTrue()
        assertThat(exo.playbackState).isNotEqualTo(Player.STATE_IDLE)
    }

    @Test
    fun `a restored queue can be seeked before it is prepared`() {
        exo.setMediaItems(items("a", "b"), 1, 3_000)
        assertThat(exo.playbackState).isEqualTo(Player.STATE_IDLE)
        // Like a MediaController, which drops a command the player says is unavailable.
        val controller = object : ForwardingPlayer(exo) {
            override fun seekTo(positionMs: Long) {
                if (isCommandAvailable(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) super.seekTo(positionMs)
            }

            override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
                if (isCommandAvailable(COMMAND_SEEK_TO_MEDIA_ITEM)) super.seekTo(mediaItemIndex, positionMs)
            }
        }
        controller.seekTo(90_000)
        assertThat(exo.currentPosition).isEqualTo(3_000)

        controller.seekInCurrentItem(90_000)

        assertThat(exo.currentMediaItemIndex).isEqualTo(1)
        assertThat(exo.currentPosition).isEqualTo(90_000)
    }

    @Test
    fun `the playback speed is the player's`() {
        exo.setPlaybackSpeed(1.5f)

        assertThat(project().speed).isEqualTo(1.5f)
    }

    @Test
    fun `before the player knows the duration, the item's own stands in`() {
        exo.setMediaItems(items("a"))

        assertThat(project().durationMillis).isEqualTo(200_000)
    }

    @Test
    fun `the queue is rebuilt only when the timeline changes`() {
        exo.setMediaItems(items("a", "b"))
        val first = project().queue

        exo.seekTo(1, 3_000)
        assertThat(project().queue).isSameInstanceAs(first)

        exo.addMediaItems(items("c"))
        val grown = project().queue
        assertThat(grown).isNotSameInstanceAs(first)
        assertThat(grown.map { it.songId }).containsExactly("a", "b", "c").inOrder()
    }

    @Test
    fun `buffering after play`() {
        exo.setMediaItems(items("a"))
        exo.prepare()
        exo.play()

        assertThat(project().isBuffering).isTrue()
    }

    @Test
    fun `buffering after play still reads as playing`() {
        exo.setMediaItems(items("a"))
        exo.prepare()
        exo.play()

        val state = project()

        assertThat(state.isPlaying).isTrue()
        assertThat(state.hasEnded).isFalse()
    }

    @Test
    fun `a paused player is not playing`() {
        exo.setMediaItems(items("a"))
        exo.prepare()

        assertThat(project().isPlaying).isFalse()
    }

    @Test
    fun `a queue that played to its end has ended and is not playing`() {
        exo.setMediaItems(items("a"))
        exo.play()

        val state = projection.project(inState(Player.STATE_ENDED), Bundle.EMPTY)

        assertThat(state.isPlaying).isFalse()
        assertThat(state.hasEnded).isTrue()
    }

    @Test
    fun `a failed player is idle and not playing, though it would play when ready`() {
        exo.setMediaItems(items("a"))
        exo.play()

        val state = projection.project(inState(Player.STATE_IDLE), Bundle.EMPTY)

        assertThat(state.isPlaying).isFalse()
        assertThat(state.hasEnded).isFalse()
    }

    @Test
    fun `repeat modes map both ways`() {
        for (mode in RepeatMode.entries) {
            exo.repeatMode = mode.playerRepeatMode
            assertThat(project().repeatMode).isEqualTo(mode)
        }
    }

    @Test
    fun `the sleep timer comes from the session extras`() {
        assertThat(project(SegueSessionCommands.sleepArgs(SleepTimer.EndOfAlbum)).sleepTimer)
            .isEqualTo(SleepTimer.EndOfAlbum)
        assertThat(project(SegueSessionCommands.sleepArgs(SleepTimer.AtTime(9_000))).sleepTimer)
            .isEqualTo(SleepTimer.AtTime(9_000))
        assertThat(project().sleepTimer).isNull()
    }

    @Test
    fun `a playback error comes from the session extras, for each kind`() {
        for (kind in PlaybackErrorKind.entries) {
            val error = PlaybackError(songId = "a", title = "Nude", kind = kind)
            assertThat(project(SegueSessionCommands.playbackErrorArgs(error)).playbackError).isEqualTo(error)
        }
        assertThat(project().playbackError).isNull()
    }

    @Test
    fun `the sleep timer and a playback error share the session extras`() {
        val error = PlaybackError(songId = "a", title = "Nude", kind = PlaybackErrorKind.Network)
        val extras = SegueSessionCommands.sleepArgs(SleepTimer.EndOfTrack).apply {
            putAll(SegueSessionCommands.playbackErrorArgs(error))
        }

        val state = project(extras)

        assertThat(state.sleepTimer).isEqualTo(SleepTimer.EndOfTrack)
        assertThat(state.playbackError).isEqualTo(error)
    }

    @Test
    fun `the queue source comes from the session extras`() {
        val extras = Bundle().apply {
            putAll(SegueSessionCommands.sleepArgs(SleepTimer.EndOfTrack))
            putAll(SegueSessionCommands.queueSourceArgs(QueueSource.Playlist("p1", "Road trip")))
        }

        val state = project(extras)

        assertThat(state.queueSource).isEqualTo(QueueSource.Playlist("p1", "Road trip"))
        assertThat(state.sleepTimer).isEqualTo(SleepTimer.EndOfTrack)
        assertThat(project().queueSource).isEqualTo(QueueSource.Unknown)
    }

    @Test
    fun `no stream format before the player knows its tracks`() {
        exo.setMediaItems(items("a"))

        assertThat(project().streamFormat).isNull()
    }

    @Test
    fun `the stream format is the selected audio track's codec and bit rate`() {
        exo.setMediaItems(items("a"))
        val mp3 = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_MPEG).setAverageBitrate(320_000)
            .setSampleRate(44_100).build()

        assertThat(projection.project(playing(mp3), Bundle.EMPTY).streamFormat)
            .isEqualTo(StreamFormat(codec = "MP3", bitRateKbps = 320, sampleRateHz = 44_100))
    }

    @Test
    fun `a lossless stream carries its bit depth and sample rate`() {
        exo.setMediaItems(items("a"))
        val flac = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_FLAC).setSampleRate(96_000)
            .setPcmEncoding(C.ENCODING_PCM_24BIT).setAverageBitrate(4_608_000).build()

        val format = projection.project(playing(flac), Bundle.EMPTY).streamFormat

        assertThat(format?.codec).isEqualTo("FLAC")
        assertThat(format?.bitDepth).isEqualTo(24)
        assertThat(format?.sampleRateHz).isEqualTo(96_000)
    }

    @Test
    fun `a transcode names the requested codec and bit rate until the player decodes it`() {
        exo.setMediaItems(items("a"))
        val extras = requested("a", StreamRequest.Stream(StreamingQuality(maxBitRateKbps = 128, format = "opus")))

        assertThat(project(extras).streamFormat).isEqualTo(StreamFormat(codec = "OPUS", bitRateKbps = 128))
    }

    @Test
    fun `the requested bit rate fills in what the decoded codec does not declare`() {
        exo.setMediaItems(items("a"))
        val opus = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_OPUS).setSampleRate(48_000).build()
        val extras = requested("a", StreamRequest.Stream(StreamingQuality(maxBitRateKbps = 128, format = "opus")))

        assertThat(projection.project(playing(opus), extras).streamFormat)
            .isEqualTo(StreamFormat(codec = "OPUS", bitRateKbps = 128, sampleRateHz = 48_000))
    }

    @Test
    fun `a request the server did not honour leaves the bit rate unknown`() {
        exo.setMediaItems(items("a"))
        val opus = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_OPUS).build()
        val extras = requested("a", StreamRequest.Stream(StreamingQuality(maxBitRateKbps = 320, format = "mp3")))

        assertThat(projection.project(playing(opus), extras).streamFormat).isEqualTo(StreamFormat(codec = "OPUS"))
    }

    @Test
    fun `a request for another song is ignored`() {
        exo.setMediaItems(items("a", "b"))
        val extras = requested("b", StreamRequest.Stream(StreamingQuality(maxBitRateKbps = 128, format = "opus")))

        assertThat(project(extras).streamFormat).isNull()
    }

    @Test
    fun `an original-quality request names nothing by itself`() {
        exo.setMediaItems(items("a"))

        assertThat(project(requested("a", StreamRequest.Stream(StreamingQuality.Original))).streamFormat).isNull()
        assertThat(project(requested("a", StreamRequest.Stream(StreamingQuality(0, "raw")))).streamFormat).isNull()
    }

    @Test
    fun `a downloaded file's bit rate comes from its size and duration when its codec does not declare one`() {
        exo.setMediaItems(items("a")) // 200 seconds
        val opus = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_OPUS).build()
        val extras = requested("a", StreamRequest.Download(sizeBytes = 3_200_000))

        assertThat(projection.project(playing(opus), extras).streamFormat)
            .isEqualTo(StreamFormat(codec = "OPUS", bitRateKbps = 128))
    }

    private fun requested(songId: String, request: StreamRequest) =
        SegueSessionCommands.streamRequestArgs(songId, request)

    /** [exo], reporting [playbackState] (such as ended, which a test player does not reach by itself). */
    private fun inState(playbackState: Int): Player = object : ForwardingPlayer(exo) {
        override fun getPlaybackState() = playbackState
    }

    /** [exo] with [format] as its selected audio track, as once the current song has loaded. */
    private fun playing(format: Format): Player = object : ForwardingPlayer(exo) {
        override fun getCurrentTracks() = Tracks(
            ImmutableList.of(
                Tracks.Group(TrackGroup(format), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(true)),
            ),
        )
    }
}
