package com.quantumff.segue.core.playback.service

import android.content.Context
import android.media.AudioTrack
import androidx.media3.common.C
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider.OutputConfig
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioOutput
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import java.nio.ByteBuffer
import kotlin.math.max

/**
 * Decodes several seconds at a time while the screen is off and the song cannot be offloaded (FLAC
 * on most phones), so the decoder and the playback thread sleep in between instead of waking for
 * every fraction of a second of audio.
 *
 * With the screen on the output holds Media3's usual half second. A speed or ReplayGain boost change
 * only reaches audio that is not in the output yet, so a long buffer would make it lag.
 */
class ScreenOffBatches {
    /** Set on the main thread, read on the playback thread. */
    @Volatile
    var enabled = false

    fun outputProvider(context: Context) = BatchingOutputProvider(
        AudioTrackAudioOutputProvider.Builder(context)
            .setAudioTrackBufferSizeProvider(::outputBufferBytes)
            .build(),
        this,
    )
}

class BatchingOutputProvider(
    private val provider: AudioTrackAudioOutputProvider,
    private val batches: ScreenOffBatches,
) : ForwardingAudioOutputProvider(provider) {
    override fun getAudioOutput(config: OutputConfig): AudioOutput {
        val output = provider.getAudioOutput(config)
        if (config.isOffload || config.isTunneling || !Util.isEncodingLinearPcm(config.encoding)) return output
        return BatchingOutput(output, output.audioTrack, batches)
    }
}

/** Applies [WriteBatcher] to an output. Media3 retries a refused write at its next wake-up, a second later at most. */
private class BatchingOutput(
    output: AudioOutput,
    private val track: AudioTrack,
    private val batches: ScreenOffBatches,
) : ForwardingAudioOutput(output) {
    private val frameBytes = track.format.frameSizeInBytes
    private val batcher = WriteBatcher(
        normalFrames = max(
            (track.sampleRate * NORMAL_BUFFER_US / C.MICROS_PER_SECOND).toInt(),
            AudioTrack.getMinBufferSize(track.sampleRate, track.format.channelMask, track.format.encoding) / frameBytes,
        ).coerceAtMost(track.bufferCapacityInFrames),
        batchFrames = track.bufferCapacityInFrames,
        refillFrames = track.sampleRate * REFILL_SECONDS,
    )
    private var writtenBytes = 0L
    private var bufferFrames = 0

    init {
        applyBufferSize()
    }

    override fun play() {
        batcher.onPlay(track.playbackHeadPosition)
        applyBufferSize()
        super.play()
    }

    override fun write(buffer: ByteBuffer, encodedAccessUnitCount: Int, presentationTimeUs: Long): Boolean {
        val batch = batches.enabled
        // Both counts wrap at 32 bits; their difference does not.
        val playedFrames = track.playbackHeadPosition
        val queuedFrames = (writtenBytes / frameBytes).toInt() - playedFrames
        val write = batcher.shouldWrite(batch, queuedFrames)
        applyBufferSize()
        if (!write) return false
        val before = buffer.remaining()
        val handled = super.write(buffer, encodedAccessUnitCount, presentationTimeUs)
        writtenBytes += before - buffer.remaining()
        batcher.onWritten(batch, full = !handled, playedFrames)
        applyBufferSize()
        return handled
    }

    override fun flush() {
        super.flush()
        writtenBytes = 0
        batcher.reset()
        applyBufferSize()
    }

    private fun applyBufferSize() {
        if (bufferFrames == batcher.bufferFrames) return
        bufferFrames = batcher.bufferFrames
        track.setBufferSizeInFrames(bufferFrames)
    }
}

/**
 * When to write to the output, and how much it may hold. In batches it fills to [batchFrames], then
 * nothing is written until [refillFrames] are left.
 */
internal class WriteBatcher(
    private val normalFrames: Int,
    private val batchFrames: Int,
    private val refillFrames: Int,
) {
    var bufferFrames = normalFrames
        private set
    private var draining = false
    private var playedAtStart = 0

    /**
     * Android starts an output, and resumes a paused one, only once its buffer is full. So it starts
     * from the usual buffer, which also ends a wait for a batch to run low.
     */
    fun onPlay(playedFrames: Int) {
        playedAtStart = playedFrames
        reset()
    }

    fun shouldWrite(batch: Boolean, queuedFrames: Int): Boolean {
        if (!batch) reset()
        if (draining && queuedFrames <= refillFrames) draining = false
        return !draining
    }

    /** The buffer grows only once sound has moved since [onPlay]. */
    fun onWritten(batch: Boolean, full: Boolean, playedFrames: Int) {
        if (!batch || !full || playedFrames == playedAtStart) return
        if (bufferFrames < batchFrames) bufferFrames = batchFrames else draining = true
    }

    fun reset() {
        bufferFrames = normalFrames
        draining = false
    }
}

/** Room for a batch when the output plays PCM; Media3's own size for everything else. */
@Suppress("LongParameterList") // Media3's AudioTrackBufferSizeProvider signature.
internal fun outputBufferBytes(
    minBufferBytes: Int,
    encoding: Int,
    outputMode: Int,
    frameBytes: Int,
    sampleRate: Int,
    bitrate: Int,
    maxSpeed: Double,
): Int {
    val usual = DefaultAudioSink.AudioTrackBufferSizeProvider.DEFAULT
        .getBufferSizeInBytes(minBufferBytes, encoding, outputMode, frameBytes, sampleRate, bitrate, maxSpeed)
    if (outputMode != DefaultAudioSink.OUTPUT_MODE_PCM) return usual
    val batch = minOf(sampleRate.toLong() * BATCH_SECONDS * frameBytes, MAX_BUFFER_BYTES).toInt()
    return max(usual, batch / frameBytes * frameBytes)
}

private const val NORMAL_BUFFER_US = 500_000L
private const val BATCH_SECONDS = 8

/** Media3 wakes at least once a second while playing, so this leaves a second to spare. */
private const val REFILL_SECONDS = 2

/** Android gives an app 4 MB of memory for all its outputs. */
private const val MAX_BUFFER_BYTES = 1_500_000L
