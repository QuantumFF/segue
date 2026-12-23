package com.quantumff.segue.core.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PositionTicksTest {
    @Test
    fun `the next sample falls just after the song's next whole second`() {
        assertThat(PositionTicks.millisToNext(positionMillis = 0, speed = 1f, moving = true)).isEqualTo(1_005)
        assertThat(PositionTicks.millisToNext(positionMillis = 61_250, speed = 1f, moving = true)).isEqualTo(755)
        assertThat(PositionTicks.millisToNext(positionMillis = 61_999, speed = 1f, moving = true)).isEqualTo(6)
    }

    @Test
    fun `the wait follows the playback speed`() {
        assertThat(PositionTicks.millisToNext(positionMillis = 500, speed = 2f, moving = true)).isEqualTo(255)
        assertThat(PositionTicks.millisToNext(positionMillis = 500, speed = 0.5f, moving = true)).isEqualTo(1_005)
    }

    @Test
    fun `a position that stands still is sampled once a second, however close the next second is`() {
        assertThat(PositionTicks.millisToNext(positionMillis = 61_999, speed = 1f, moving = false)).isEqualTo(1_000)
    }
}
