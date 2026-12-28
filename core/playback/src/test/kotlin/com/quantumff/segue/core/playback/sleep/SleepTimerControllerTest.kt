package com.quantumff.segue.core.playback.sleep

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.SleepTimer
import com.quantumff.segue.core.playback.media.toMediaItem
import com.quantumff.segue.core.playback.testing.FakeSleepAlarm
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
    private val alarm = FakeSleepAlarm()
    private var now = 1_000_000L

    @After
    fun tearDown() = exo.release()

    /** The controller listening to a playing player, as in the service. */
    private fun TestScope.controller(): SleepTimerController {
        exo.setMediaItems(listOf("a", "b").map { TestData.song(it).toMediaItem() })
        exo.play()
        return SleepTimerController(exo, backgroundScope, alarm, wallClock = { now }) {}.also(exo::addListener)
    }

    private fun inMinutes(minutes: Int) = SleepTimer.AtTime(now + minutes * MINUTE)

    @Test
    fun `a timed timer pauses on time though the CPU slept`() = runTest {
        val controller = controller()
        controller.set(inMinutes(30))
        assertThat(alarm.delayMillis).isEqualTo(30 * MINUTE)

        // The alarm wakes the device; the coroutine clock stood still meanwhile.
        alarm.goOff()

        assertThat(exo.playWhenReady).isFalse()
        assertThat(controller.timer).isNull()

        // The pause happened: nothing left over pauses again.
        exo.play()
        advanceTimeBy(31 * MINUTE)
        assertThat(exo.playWhenReady).isTrue()
    }

    @Test
    fun `an alarm that does not come leaves the pause to the coroutine clock`() = runTest {
        val controller = controller()
        controller.set(inMinutes(30))

        advanceTimeBy(30 * MINUTE)
        runCurrent()

        assertThat(exo.playWhenReady).isFalse()
        assertThat(controller.timer).isNull()
        assertThat(alarm.delayMillis).isNull()
    }

    @Test
    fun `changing the timer moves its alarm, and clearing it or ending with a song cancels it`() = runTest {
        val controller = controller()
        controller.set(inMinutes(30))

        controller.set(inMinutes(45))
        assertThat(alarm.delayMillis).isEqualTo(45 * MINUTE)

        controller.set(SleepTimer.EndOfTrack)
        assertThat(alarm.delayMillis).isNull()

        controller.set(inMinutes(30))
        controller.set(null)
        assertThat(alarm.delayMillis).isNull()
        assertThat(exo.playWhenReady).isTrue()
    }

    @Test
    fun `playing again sets the alarm anew, since the system may drop it while the app is idle`() = runTest {
        val controller = controller()
        controller.set(inMinutes(30))
        exo.pause()
        alarm.cancel()
        now += 10 * MINUTE

        exo.play()

        assertThat(alarm.delayMillis).isEqualTo(20 * MINUTE)
    }

    @Test
    fun `playing after the time passed unnoticed clears the timer and keeps playing`() = runTest {
        val controller = controller()
        controller.set(inMinutes(30))
        exo.pause()
        alarm.cancel()
        now += 40 * MINUTE

        exo.play()

        assertThat(controller.timer).isNull()
        assertThat(alarm.delayMillis).isNull()
        assertThat(exo.playWhenReady).isTrue()
    }

    @Test
    fun `the service stopping cancels the alarm`() = runTest {
        val controller = controller()
        controller.set(inMinutes(30))

        controller.stop()

        assertThat(alarm.delayMillis).isNull()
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
