package com.quantumff.segue.core.designsystem.component

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The default album columns (DESIGN.md §4.2). */
class ScreenLayoutTest {
    private val density = Density(density = 2f)

    /** Columns on a screen [screen] dp wide, inside its margins. */
    private fun columns(screen: Int): Int = with(AlbumGridCells) {
        val available = screen.dp - screenMargin(screen.dp) * 2
        with(density) { calculateCrossAxisCellSizes(available.roundToPx(), 12.dp.roundToPx()) }.size
    }

    @Test
    fun `phones show three albums across, small ones too`() {
        assertThat(columns(360)).isEqualTo(3)
        assertThat(columns(393)).isEqualTo(3)
        assertThat(columns(411)).isEqualTo(3)
    }
}
