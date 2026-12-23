package com.quantumff.segue.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LyricsSizeTest {
    @Test
    fun `steps go up and down the sizes`() {
        assertThat(LyricsSize.Default.stepped(1)).isEqualTo(LyricsSize.Large)
        assertThat(LyricsSize.Default.stepped(-1)).isEqualTo(LyricsSize.Small)
        assertThat(LyricsSize.Small.stepped(2)).isEqualTo(LyricsSize.Large)
        assertThat(LyricsSize.Large.stepped(0)).isEqualTo(LyricsSize.Large)
    }

    @Test
    fun `steps stop at the smallest and largest sizes`() {
        assertThat(LyricsSize.Small.stepped(-1)).isEqualTo(LyricsSize.Small)
        assertThat(LyricsSize.Large.stepped(5)).isEqualTo(LyricsSize.ExtraLarge)
    }
}
