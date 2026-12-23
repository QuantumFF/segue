package com.quantumff.segue.feature.nowplaying

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** How Now Playing spreads the height its controls don't need (DESIGN.md §4.7). */
class PlayerGapsTest {
    @Test
    fun `the time toggle's 48 target stays clear of the transport's buttons`() {
        // The 24 that hang below the times, against the gap and the space over the row's 48 buttons.
        for (compact in listOf(false, true)) {
            val overButtons = if (compact) 4.dp else 12.dp
            val gaps = playerGaps(spare = 0.dp, compact = compact, over = true)
            assertThat(gaps.belowTimes + overButtons).isAtLeast(24.dp)
        }
    }
}
