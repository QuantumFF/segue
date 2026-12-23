package com.quantumff.segue.feature.nowplaying.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LyricsStanzasTest {
    @Test
    fun `a run of blank lines is one stanza break, and none is left at the ends`() {
        val lines = listOf("", "One", " ", "", "Two", "Three ", "")

        assertThat(lines.asStanzas()).containsExactly("One", "", "Two", "Three").inOrder()
    }
}
