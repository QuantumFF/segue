package com.quantumff.segue.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ColorTokensTest {
    @Test
    fun `black replaces dark only when the system is dark`() {
        assertThat(ThemeMode.Black.palette(systemDark = true)).isEqualTo(SeguePalettes.Black)
        assertThat(ThemeMode.Black.palette(systemDark = false)).isEqualTo(SeguePalettes.Light)
        assertThat(ThemeMode.System.palette(systemDark = true)).isEqualTo(SeguePalettes.Dark)
        assertThat(ThemeMode.Dark.palette(systemDark = false)).isEqualTo(SeguePalettes.Dark)
        assertThat(ThemeMode.Light.palette(systemDark = true)).isEqualTo(SeguePalettes.Light)
    }

    @Test
    fun `every light preset reaches 4_5 to 1 on the light background`() {
        AccentPreset.entries.forEach { preset ->
            assertThat(contrastRatio(preset.light, SeguePalettes.Light.background)).isAtLeast(4.5f)
        }
    }

    @Test
    fun `art accents get readable content`() {
        assertThat(Color(0xFF3574FC).readableContent()).isEqualTo(Color.White)
        assertThat(Color(0xFFF2D35B).readableContent()).isEqualTo(Color.Black)
    }

    @Test
    fun `every accent is readable as text on cards and snackbars`() {
        for (palette in listOf(SeguePalettes.Dark, SeguePalettes.Black, SeguePalettes.Light)) {
            for (preset in AccentPreset.entries) {
                val accent = if (palette.isDark) preset.dark else preset.light
                val scheme = palette.colorScheme(AccentColors(primary = accent))
                val text = accent.readableAsTextOn(scheme.surfaceContainerHigh)
                assertThat(contrastRatio(text, scheme.surfaceContainerHigh)).isAtLeast(4.5f)
                assertThat(contrastRatio(text, scheme.background)).isAtLeast(4.5f)
                assertThat(contrastRatio(scheme.inversePrimary, scheme.inverseSurface)).isAtLeast(4.5f)
            }
        }
    }

    @Test
    fun `the Now Playing overline holds 4_5 to 1 over white art under the top bar shade`() {
        // Worst case: white art, darkened by the top of the backdrop's own gradient and the top bar's shade.
        val backdrop = Color.Black.copy(alpha = SegueAlpha.NOW_PLAYING_SHADE_TOP).compositeOver(Color.White)
        val behindTopBar = Color.Black.copy(alpha = SegueAlpha.NOW_PLAYING_TOP_BAR_SHADE).compositeOver(backdrop)
        val overline = Color.White.copy(alpha = SegueAlpha.ON_ART_MUTED).compositeOver(behindTopBar)

        assertThat(contrastRatio(overline, behindTopBar)).isAtLeast(4.5f)
    }
}
