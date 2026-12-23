package com.quantumff.segue.core.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PositionTicksTest {
    @Test
    fun `the next sample falls just after the song's next whole second`() {
        assertThat(PositionTicks.millisToNext(positionMillis = 0, speed = 1f)).isEqualTo(1_005)
        assertThat(PositionTicks.millisToNext(positionMillis = 61_250, speed = 1f)).isEqualTo(755)
        assertThat(PositionTicks.millisToNext(positionMillis = 61_999, speed = 1f)).isEqualTo(6)
    }

    @Test
    fun `the wait follows the playback speed`() {
        assertThat(PositionTicks.millisToNext(positionMillis = 500, speed = 2f)).isEqualTo(255)
        assertThat(PositionTicks.millisToNext(positionMillis = 500, speed = 0.5f)).isEqualTo(1_005)
    }
}
