package com.quantumff.segue.sample

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import okio.BufferedSink

/** Quiet notes as a WAV file, worked out as they are sent, so seeking to any byte costs nothing. */
internal class SampleAudio(songId: String, seconds: Int) {
    private val seed = songId.hashCode().toUInt().toInt() and 0xFFFF
    val sizeBytes: Long = sizeBytes(seconds)

    /** Writes the bytes from [first] to [last], both included. */
    fun writeTo(sink: BufferedSink, first: Long, last: Long) {
        val header = header()
        var position = first
        while (position <= last && position < HEADER_BYTES) sink.writeByte(header[(position++).toInt()].toInt())
        while (position <= last) {
            val offset = position - HEADER_BYTES
            val sample = sampleAt(offset / BYTES_PER_SAMPLE)
            sink.writeByte(if (offset % BYTES_PER_SAMPLE == 0L) sample else sample shr Byte.SIZE_BITS)
            position++
        }
    }

    private fun sampleAt(index: Long): Int {
        val note = SCALE[((index / NOTE_SAMPLES * 5 + seed) % SCALE.size).toInt()]
        val inNote = (index % NOTE_SAMPLES).toDouble()
        val fade = 1 - inNote / NOTE_SAMPLES
        return (sin(2 * PI * note * inNote / SAMPLE_RATE) * fade * LOUDNESS).toInt()
    }

    private fun header(): ByteArray = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN).apply {
        val dataBytes = (sizeBytes - HEADER_BYTES).toInt()
        put("RIFF".toByteArray()).putInt(dataBytes + HEADER_BYTES - 8).put("WAVEfmt ".toByteArray())
        putInt(16).putShort(1).putShort(1)
        putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * BYTES_PER_SAMPLE)
        putShort(BYTES_PER_SAMPLE.toShort()).putShort(BIT_DEPTH.toShort())
        put("data".toByteArray()).putInt(dataBytes)
    }.array()

    companion object {
        const val CONTENT_TYPE = "audio/wav"
        const val SAMPLE_RATE = 8_000
        const val BIT_DEPTH = 16
        const val BIT_RATE_KBPS = SAMPLE_RATE * BIT_DEPTH / 1_000
        private const val BYTES_PER_SAMPLE = BIT_DEPTH / Byte.SIZE_BITS
        private const val HEADER_BYTES = 44
        private const val NOTE_SAMPLES = SAMPLE_RATE / 2
        private const val LOUDNESS = 6_000
        private val SCALE = doubleArrayOf(220.0, 247.5, 277.2, 330.0, 371.3, 440.0, 495.0)

        fun sizeBytes(seconds: Int): Long = HEADER_BYTES + seconds.toLong() * SAMPLE_RATE * BYTES_PER_SAMPLE
    }
}
