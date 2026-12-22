package com.quantumff.segue.feature.playlist

import androidx.compose.runtime.mutableStateOf
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import org.junit.Test

/** A dragged edit row swaps by the height rows really have, which large text grows. */
class DragReorderStateTest {
    private val moves = mutableListOf<Pair<Int, Int>>()
    private val entries: ImmutableList<PlaylistEntry> =
        listOf("a", "b", "c").map { PlaylistEntry(TestData.song(it)) }.toImmutableList()

    private fun reorder(rowHeight: Int) = DragReorderState(
        rowHeight = { rowHeight },
        entries = mutableStateOf(entries),
        onMove = mutableStateOf({ from, to -> moves += from to to }),
    )

    @Test
    fun `a tall row swaps past half its own height, not half a normal row's`() {
        val reorder = reorder(rowHeight = 200)
        reorder.start(entries[0].key)

        reorder.drag(99f)
        assertThat(moves).isEmpty()

        reorder.drag(2f)
        assertThat(moves).containsExactly(0 to 1)
        // It stays under the finger: 101 below where it started, 99 above its new place.
        assertThat(reorder.offset).isEqualTo(-99f)
    }

    @Test
    fun `it goes one row per height dragged, and stops at the end`() {
        val reorder = reorder(rowHeight = 100)
        reorder.start(entries[0].key)

        repeat(30) { reorder.drag(20f) }

        assertThat(moves).containsExactly(0 to 1, 1 to 2).inOrder()
    }

    @Test
    fun `dragging up swaps with the row above`() {
        val reorder = reorder(rowHeight = 100)
        reorder.start(entries[2].key)

        reorder.drag(-60f)

        assertThat(moves).containsExactly(2 to 1)
        assertThat(reorder.offset).isEqualTo(40f)
    }
}
