package com.quantumff.segue.core.playback.service

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WriteBatcherTest {
    private val batcher = WriteBatcher(normalFrames = 500, batchFrames = 8_000, refillFrames = 2_000)

    private fun fill(batch: Boolean = true, started: Boolean = true) =
        batcher.onWritten(batch, full = true, started = started)

    @Test
    fun keepsTheUsualBufferWithTheScreenOn() {
        assertThat(batcher.shouldWrite(batch = false, queuedFrames = 500)).isTrue()
        fill(batch = false)

        assertThat(batcher.bufferFrames).isEqualTo(500)
        assertThat(batcher.shouldWrite(batch = false, queuedFrames = 499)).isTrue()
    }

    @Test
    fun fillsTheLongBufferThenWaitsUntilItRunsLow() {
        fill()
        assertThat(batcher.bufferFrames).isEqualTo(8_000)
        assertThat(batcher.shouldWrite(batch = true, queuedFrames = 500)).isTrue()
        fill()

        assertThat(batcher.shouldWrite(batch = true, queuedFrames = 7_999)).isFalse()
        assertThat(batcher.shouldWrite(batch = true, queuedFrames = 2_001)).isFalse()
        assertThat(batcher.shouldWrite(batch = true, queuedFrames = 2_000)).isTrue()
        // Once low, it fills all the way up again.
        assertThat(batcher.shouldWrite(batch = true, queuedFrames = 5_000)).isTrue()
    }

    @Test
    fun aBufferThatStillHasRoomKeepsFilling() {
        fill()
        batcher.onWritten(batch = true, full = false, started = true)

        assertThat(batcher.shouldWrite(batch = true, queuedFrames = 7_000)).isTrue()
    }

    @Test
    fun soundStartsFromTheUsualBuffer() {
        fill(started = false)
        assertThat(batcher.bufferFrames).isEqualTo(500)
    }

    @Test
    fun theScreenTurningOnGoesBackToTheUsualBuffer() {
        fill()
        fill()

        assertThat(batcher.shouldWrite(batch = false, queuedFrames = 7_999)).isTrue()
        assertThat(batcher.bufferFrames).isEqualTo(500)
    }

    @Test
    fun aSeekStartsOver() {
        fill()
        fill()
        batcher.reset()

        assertThat(batcher.bufferFrames).isEqualTo(500)
        assertThat(batcher.shouldWrite(batch = true, queuedFrames = 0)).isTrue()
    }
}
