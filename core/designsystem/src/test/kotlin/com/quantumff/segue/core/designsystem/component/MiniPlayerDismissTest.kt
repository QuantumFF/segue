package com.quantumff.segue.core.designsystem.component

import androidx.compose.ui.geometry.Offset
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MiniPlayerDismissTest {
    private val slop = 10f
    private val height = 64f
    private val fling = 1000f

    private fun lock(x: Float, y: Float) = lockSwipeDirection(Offset(x, y), slop)

    private fun dismisses(offset: Float, velocity: Float = 0f, heightPx: Float = height) =
        settlesDismissed(offset, velocity, heightPx, fling)

    @Test
    fun `within touch slop no direction is decided`() {
        assertThat(lock(0f, 0f)).isNull()
        assertThat(lock(6f, 7f)).isNull()
        assertThat(lock(0f, -9f)).isNull()
    }

    @Test
    fun `the larger axis decides, and vertical splits into down and up`() {
        assertThat(lock(12f, 3f)).isEqualTo(SwipeDirection.Horizontal)
        assertThat(lock(-12f, 3f)).isEqualTo(SwipeDirection.Horizontal)
        assertThat(lock(3f, 12f)).isEqualTo(SwipeDirection.Down)
        assertThat(lock(-3f, -12f)).isEqualTo(SwipeDirection.Up)
    }

    @Test
    fun `a diagonal reaches slop along the diagonal, and an exact one is horizontal`() {
        assertThat(lock(8f, 9f)).isEqualTo(SwipeDirection.Down)
        assertThat(lock(8f, 8f)).isEqualTo(SwipeDirection.Horizontal)
    }

    @Test
    fun `half the height dismisses and less does not`() {
        assertThat(dismisses(offset = 32f)).isTrue()
        assertThat(dismisses(offset = 31f)).isFalse()
    }

    @Test
    fun `a downward fling dismisses even when short`() {
        assertThat(dismisses(offset = 5f, velocity = 1200f)).isTrue()
        assertThat(dismisses(offset = 5f, velocity = 800f)).isFalse()
    }

    @Test
    fun `a fling back up cancels however far it went`() {
        assertThat(dismisses(offset = 60f, velocity = -1200f)).isFalse()
    }

    @Test
    fun `an unmeasured height never dismisses`() {
        assertThat(dismisses(offset = 40f, heightPx = 0f)).isFalse()
    }
}
