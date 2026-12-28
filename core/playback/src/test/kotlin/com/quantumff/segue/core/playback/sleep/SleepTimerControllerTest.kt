package com.quantumff.segue.core.playback.sleep

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.SleepTimer
import com.quantumff.segue.core.playback.media.toMediaItem
import com.quantumff.segue.core.playback.testing.sleepWakeLock
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SleepTimerControllerTest {
    private val exo = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build()
    private val wakeLock = sleepWakeLock()
    private var now = 1_000_000L

    @After
    fun tearDown() = exo.release()

    /** The controller listening to a playing player, as in the service. */
    private fun TestScope.controller(): SleepTimerController {
        exo.setMediaItems(listOf("a", "b").map { TestData.song(it).toMediaItem() })
        exo.prepare()
        exo.play()
        return SleepTimerController(exo, backgroundScope, wakeLock, wallClock = { now }) {}.also(exo::addListener)
    }

    private fun inMinutes(minutes: Int) = SleepTimer.AtTime(now + minutes * MINUTE)

    @Test
    fun `a timed timer keeps the CPU awake while it counts down, and pauses on time`() = runTest {
        val controller = controller()
        controller.set(inMinutes(30))
        assertThat(wakeLock.isHeld).isTrue()

        advanceTimeBy(30 * MINUTE)
        runCurrent()

        assertThat(exo.playWhenReady).isFalse()
        assertThat(controller.timer).isNull()
        assertThat(wakeLock.isHeld).isFalse()
    }

    @Test
    fun `the CPU may sleep without a timed timer, and once the service stops`() = runTest {
        val controller = controller()
        controller.set(SleepTimer.EndOfTrack)
        assertThat(wakeLock.isHeld).isFalse()

        controller.set(inMinutes(30))
        controller.set(null)
        assertThat(wakeLock.isHeld).isFalse()
        assertThat(exo.playWhenReady).isTrue()

        controller.set(inMinutes(30))
        controller.stop()
        assertThat(wakeLock.isHeld).isFalse()
    }

    @Test
    fun `the CPU may sleep while paused, and playing again counts from the time it is then`() = runTest {
        val controller = controller()
        controller.set(inMinutes(30))
        exo.pause()
        assertThat(wakeLock.isHeld).isFalse()

        // The coroutine clock stood still meanwhile.
        now += 10 * MINUTE
        exo.play()
        assertThat(wakeLock.isHeld).isTrue()

        advanceTimeBy(20 * MINUTE)
        runCurrent()
        assertThat(exo.playWhenReady).isFalse()
    }

    @Test
    fun `the CPU may sleep once the player stops by itself`() = runTest {
        val controller = controller()
        controller.set(inMinutes(30))

        exo.stop()

        assertThat(wakeLock.isHeld).isFalse()
        assertThat(controller.timer).isNotNull()
    }

    @Test
    fun `playing after the time passed unnoticed clears the timer and keeps playing`() = runTest {
        val controller = controller()
        controller.set(inMinutes(30))
        exo.pause()
        now += 40 * MINUTE

        exo.play()

        assertThat(controller.timer).isNull()
        assertThat(wakeLock.isHeld).isFalse()
        assertThat(exo.playWhenReady).isTrue()
    }

    @Test
    fun `end of song and end of album end before a song that lies past them`() = runTest {
        val controller = controller()
        fun song(album: String) = TestData.song("n").copy(albumId = album).toMediaItem()
        exo.setMediaItems(listOf(song("one"), song("two")))

        assertThat(controller.endsBefore(song("two"))).isFalse()
        controller.set(SleepTimer.EndOfTrack)
        assertThat(controller.endsBefore(song("one"))).isTrue()
        controller.set(SleepTimer.EndOfAlbum)
        assertThat(controller.endsBefore(song("one"))).isFalse()
        assertThat(controller.endsBefore(song("two"))).isTrue()
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}
