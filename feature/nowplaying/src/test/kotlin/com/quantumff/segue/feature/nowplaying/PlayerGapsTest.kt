package com.quantumff.segue.feature.nowplaying

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** How Now Playing spreads the height its controls don't need (DESIGN.md §4.7). */
class PlayerGapsTest {
    @Test
    fun `spare height is shared, and some is left for around the art`() {
        val gaps = playerGaps(spare = 160.dp, compact = false)

        assertThat(gaps.aboveSeekbar).isLessThan(gaps.belowTimes)
        assertThat(gaps.belowTimes).isLessThan(gaps.belowTransport)
        assertThat(gaps.total).isLessThan(160.dp)
    }

    @Test
    fun `with no height to spare the gaps keep their floors`() {
        assertThat(playerGaps(spare = (-40).dp, compact = false)).isEqualTo(PlayerGaps(8.dp, 12.dp, 8.dp))
    }

    @Test
    fun `in a tall window they stop growing`() {
        assertThat(playerGaps(spare = 900.dp, compact = false)).isEqualTo(PlayerGaps(28.dp, 56.dp, 64.dp))
    }

    @Test
    fun `an open panel takes the room from the gaps`() {
        val open = playerGaps(spare = 160.dp, compact = false, over = true)

        assertThat(open.total).isLessThan(playerGaps(spare = 160.dp, compact = false).total)
    }

    @Test
    fun `the time toggle's 48 target stays clear of the transport's buttons`() {
        // The 24 that hang below the times, against the gap and the space over the row's 48 buttons.
        for (compact in listOf(false, true)) {
            val overButtons = if (compact) 4.dp else 12.dp
            val gaps = playerGaps(spare = 0.dp, compact = compact, over = true)
            assertThat(gaps.belowTimes + overButtons).isAtLeast(24.dp)
        }
    }

    private val PlayerGaps.total: Dp get() = aboveSeekbar + belowTimes + belowTransport
}
