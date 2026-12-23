package com.quantumff.segue.core.designsystem.component

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** How many genre tiles sit side by side (DESIGN.md §4.2). */
class GenreTileColumnsTest {
    private val normal = Density(density = 2f, fontScale = 1f)
    private val large = Density(density = 2f, fontScale = 2f)

    @Test
    fun `a phone shows two columns`() {
        assertThat(with(normal) { genreTileColumns(328.dp) }).isEqualTo(2)
        assertThat(with(normal) { genreTileColumns(379.dp) }).isEqualTo(2)
    }

    @Test
    fun `large text on a phone shows one, so names fit`() {
        assertThat(with(large) { genreTileColumns(379.dp) }).isEqualTo(1)
    }

    @Test
    fun `a tablet shows more`() {
        assertThat(with(normal) { genreTileColumns(1008.dp) }).isEqualTo(4)
    }

    @Test
    fun `the grid cells fill the width to the pixel`() {
        val sizes = with(GenreTileCells) { normal.calculateCrossAxisCellSizes(availableSize = 657, spacing = 24) }

        assertThat(sizes).containsExactly(317, 316).inOrder()
    }
}
