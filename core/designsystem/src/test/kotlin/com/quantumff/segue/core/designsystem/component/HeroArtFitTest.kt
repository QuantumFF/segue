package com.quantumff.segue.core.designsystem.component

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Hero art gives way where it would push the actions or the first track out (DESIGN.md §4.3, §5.4). */
class HeroArtFitTest {
    @Test
    fun `a tall phone keeps the full art and a short one shrinks it`() {
        fun art(height: Int) = heroArtThatFits(200.dp, HeroLayout.Compact, width = 411.dp, screenHeight = height.dp)

        assertThat(art(914)).isEqualTo(200.dp)
        assertThat(art(700)).isEqualTo(200.dp)
        assertThat(art(699)).isEqualTo(120.dp)
        assertThat(art(480)).isEqualTo(120.dp)
    }

    @Test
    fun `compact art stays clear of two top bar buttons at each side`() {
        fun art(width: Int) = heroArtThatFits(200.dp, HeroLayout.Compact, width = width.dp, screenHeight = 914.dp)

        assertThat(art(411)).isEqualTo(200.dp)
        assertThat(art(360)).isEqualTo(160.dp)
        assertThat(art(320)).isEqualTo(120.dp)
    }
}
