package com.quantumff.segue.core.designsystem.component

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FastScrollMetricsTest {
    /** 1,000 rows of 50 pixels, ten to a screen. */
    private val list = FastScrollMetrics(itemCount = 1_000, columns = 1, rowPitch = 50f, viewport = 500f, scrolled = 0f)

    @Test
    fun `the ends of the track are the first and last items`() {
        assertThat(list.targetAt(0f)).isEqualTo(FastScrollTarget(0, 0))
        assertThat(list.itemAt(0f)).isEqualTo(0)
        assertThat(list.targetAt(1f)).isEqualTo(FastScrollTarget(999, 0))
        assertThat(list.itemAt(1f)).isEqualTo(999)
    }

    @Test
    fun `halfway is the middle item in the middle of the screen`() {
        assertThat(list.itemAt(0.5f)).isEqualTo(500)
        // Five rows above it fill the top half.
        assertThat(list.targetAt(0.5f)).isEqualTo(FastScrollTarget(495, 0))
    }

    @Test
    fun `the item pointed at is on screen wherever the thumb is`() {
        val grid = list.copy(itemCount = 100, columns = 3)
        (0..100).map { it / 100f }.forEach { fraction ->
            val top = grid.targetAt(fraction).let { it.index / 3 * 50f + it.offset }
            val row = grid.itemAt(fraction) / 3 * 50f
            if (fraction < 1f) assertThat(row + 50f).isGreaterThan(top)
            assertThat(row).isLessThan(top + 500f)
        }
    }

    @Test
    fun `a grid's target starts the row, at any column count`() {
        (1..8).forEach { columns ->
            val grid = list.copy(columns = columns)
            val target = grid.targetAt(0.37f)
            assertThat(target.index % columns).isEqualTo(0)
            assertThat(target.index).isLessThan(1_000)
        }
    }

    @Test
    fun `a dragged list puts the thumb back where it was dragged to`() {
        listOf(0f, 0.013f, 0.25f, 0.5f, 0.987f).forEach { fraction ->
            val target = list.targetAt(fraction)
            val scrolled = list.copy(scrolled = target.index * 50f + target.offset)
            assertThat(scrolled.fraction).isWithin(0.001f).of(fraction)
        }
        assertThat(list.copy(scrolled = 49_490f, atEnd = true).fraction).isEqualTo(1f)
    }

    @Test
    fun `an empty or short list stays at its start`() {
        val short = list.copy(itemCount = 3, atEnd = true)
        assertThat(short.fraction).isEqualTo(0f)
        assertThat(short.targetAt(0.5f)).isEqualTo(FastScrollTarget(0, 0))
        val empty = list.copy(itemCount = 0)
        assertThat(empty.targetAt(1f)).isEqualTo(FastScrollTarget(0, 0))
        assertThat(empty.itemAt(0.5f)).isEqualTo(0)
    }

    @Test
    fun `items fill as many screens as their rows do`() {
        assertThat(list.viewportsOf(30)).isEqualTo(3f)
        assertThat(list.copy(columns = 3).viewportsOf(91)).isGreaterThan(3f)
        assertThat(list.copy(columns = 3).viewportsOf(90)).isEqualTo(3f)
    }
}
