package com.quantumff.segue.core.designsystem.component

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HeroLayoutTest {
    @Test
    fun `the wide hero needs both 600 of width and 480 of height`() {
        assertThat(heroLayout(width = 600.dp, screenHeight = 480.dp)).isEqualTo(HeroLayout.Wide)
        assertThat(heroLayout(width = 1280.dp, screenHeight = 800.dp)).isEqualTo(HeroLayout.Wide)
        assertThat(heroLayout(width = 600.dp, screenHeight = 479.dp)).isEqualTo(HeroLayout.Short)
    }

    @Test
    fun `a narrow short window keeps the centered hero, so the actions keep their width`() {
        assertThat(heroLayout(width = 320.dp, screenHeight = 470.dp)).isEqualTo(HeroLayout.Compact)
        assertThat(heroArtSize(HeroLayout.Compact, circular = false, screenHeight = 300.dp)).isEqualTo(120.dp)
    }
}
