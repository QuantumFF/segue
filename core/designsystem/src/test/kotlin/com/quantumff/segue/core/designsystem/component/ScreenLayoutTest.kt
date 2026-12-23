package com.quantumff.segue.core.designsystem.component

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The side margin (DESIGN.md §2.3) and the default album columns (§4.2). */
class ScreenLayoutTest {
    private val density = Density(density = 2f)

    /** Columns on a screen [screen] dp wide, inside its margins. */
    private fun columns(screen: Int): Int = with(AlbumGridCells) {
        val available = screen.dp - screenMargin(screen.dp) * 2
        with(density) { calculateCrossAxisCellSizes(available.roundToPx(), 12.dp.roundToPx()) }.size
    }

    @Test
    fun `the margin is 16 on a phone and 24 from 600 up`() {
        assertThat(screenMargin(411.dp)).isEqualTo(16.dp)
        assertThat(screenMargin(599.dp)).isEqualTo(16.dp)
        assertThat(screenMargin(600.dp)).isEqualTo(24.dp)
    }

    @Test
    fun `phones show three albums across, small ones too`() {
        assertThat(columns(360)).isEqualTo(3)
        assertThat(columns(393)).isEqualTo(3)
        assertThat(columns(411)).isEqualTo(3)
    }

    @Test
    fun `wide screens keep the larger cards`() {
        assertThat(albumGridCell(1000.dp, fontScale = 1f)).isEqualTo(112.dp)
        // Two columns on a phone, where three would cut titles after a few letters.
        assertThat(albumGridCell(379.dp, fontScale = 2f)).isEqualTo(144.dp)
        // 7 cells of 112 with their gutters take 856 of the 952; an eighth needs 980.
        assertThat(columns(1000)).isEqualTo(7)
    }
}
