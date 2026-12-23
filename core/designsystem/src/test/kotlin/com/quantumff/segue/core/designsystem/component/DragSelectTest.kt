package com.quantumff.segue.core.designsystem.component

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DragSelectTest {
    private data class Item(val id: String)

    private val albums = List(8) { Item("$it") }

    @Test
    fun `a range grows and shrinks around its anchor, which never changes`() {
        val range = DragSelectRange(anchor = 3)

        assertThat(range.moveTo(5)).isEqualTo(RangeChange(entered = listOf(4, 5), left = emptyList()))
        assertThat(range.moveTo(4)).isEqualTo(RangeChange(entered = emptyList(), left = listOf(5)))
        // Across the anchor: the far side leaves, the near side comes in, in list order.
        assertThat(range.moveTo(1)).isEqualTo(RangeChange(entered = listOf(1, 2), left = listOf(4)))
        assertThat(range.moveTo(3)).isEqualTo(RangeChange(entered = emptyList(), left = listOf(1, 2)))
    }

    @Test
    fun `a drag from an unpicked item picks, and what it leaves goes back to how it was`() {
        val state = DragSelectState<Item> { it.id }
        state.start(index = 2, id = "2", picked = setOf("4"))

        assertThat(state.moveTo(5, albums::getOrNull)).containsExactly(
            albums[3] to true,
            albums[4] to true,
            albums[5] to true,
        ).inOrder()
        assertThat(state.moveTo(3, albums::getOrNull)).containsExactly(
            albums[4] to true,
            albums[5] to false,
        ).inOrder()
    }

    @Test
    fun `a drag from a picked item drops`() {
        val state = DragSelectState<Item> { it.id }
        state.start(index = 0, id = "0", picked = setOf("0", "1", "2"))

        assertThat(state.moveTo(2, albums::getOrNull)).containsExactly(albums[1] to false, albums[2] to false).inOrder()
        assertThat(state.moveTo(1, albums::getOrNull)).containsExactly(albums[2] to true)
    }

    @Test
    fun `items not loaded yet are picked once they load, and an ended drag picks nothing`() {
        val state = DragSelectState<Item> { it.id }
        state.start(index = 0, id = "0", picked = emptySet())
        val loaded = albums.toMutableList<Item?>().apply {
            this[1] = null
            this[3] = null
        }

        assertThat(state.moveTo(3, loaded::getOrNull)).containsExactly(albums[2] to true)
        loaded[1] = albums[1]
        assertThat(state.moveTo(3, loaded::getOrNull)).containsExactly(albums[1] to true)
        // Item 3 never loaded, so leaving it changes nothing; once loaded it is not picked late.
        assertThat(state.moveTo(2, loaded::getOrNull)).isEmpty()
        loaded[3] = albums[3]
        assertThat(state.moveTo(2, loaded::getOrNull)).isEmpty()

        state.end()
        assertThat(state.isActive).isFalse()
        assertThat(state.moveTo(4, albums::getOrNull)).isEmpty()
    }

    @Test
    fun `auto-scroll starts near the edges, under whatever covers the top, and speeds up toward them`() {
        fun fraction(y: Float) = autoScrollFraction(y, top = 100f, bottom = 1000f, edge = 50f)

        assertThat(fraction(151f)).isEqualTo(0f)
        assertThat(fraction(125f)).isEqualTo(-0.5f)
        assertThat(fraction(100f)).isEqualTo(-1f)
        assertThat(fraction(20f)).isEqualTo(-1f)
        assertThat(fraction(949f)).isEqualTo(0f)
        assertThat(fraction(975f)).isEqualTo(0.5f)
        assertThat(fraction(1200f)).isEqualTo(1f)
    }
}
