package com.quantumff.segue.feature.library

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.GridSize
import org.junit.Test

class GridSizeTest {
    @Test
    fun `a grid size adds columns to the adaptive count, from one up to eight`() {
        // 379 wide (a 411dp phone less its margins) fits two 150 cards with a 12 gutter.
        val columns = (-2..7).map { gridColumns(379.dp, 150.dp, 12.dp, GridSize(it)) }
        assertThat(columns).containsExactly(1, 1, 2, 3, 4, 5, 6, 7, 8, 8).inOrder()
        // A tablet's usual count moves the same way, up to eight.
        assertThat(gridColumns(800.dp, 150.dp, 12.dp, GridSize(2))).isEqualTo(7)
        assertThat(gridColumns(800.dp, 150.dp, 12.dp, GridSize(4))).isEqualTo(8)
        // A screen that already fits more than eight keeps them, but zooms no further out.
        assertThat(gridColumns(1300.dp, 112.dp, 12.dp, GridSize.Default)).isEqualTo(10)
        assertThat(gridColumns(1300.dp, 112.dp, 12.dp, GridSize(1))).isEqualTo(10)
    }
}
