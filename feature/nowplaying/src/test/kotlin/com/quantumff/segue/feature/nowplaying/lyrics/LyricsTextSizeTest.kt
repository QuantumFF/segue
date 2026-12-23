package com.quantumff.segue.feature.nowplaying.lyrics

import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.LyricsSize
import org.junit.Test

class LyricsTextSizeTest {
    @Test
    fun `lyrics scale from 24sp, synced or not`() {
        assertThat(LyricsSize.entries.map { it.textSize }).containsExactly(20.sp, 24.sp, 29.sp, 35.sp).inOrder()
    }

    @Test
    fun `a run of blank lines is one stanza break, and none is left at the ends`() {
        val lines = listOf("", "One", " ", "", "Two", "Three ", "")

        assertThat(lines.asStanzas()).containsExactly("One", "", "Two", "Three").inOrder()
    }
}
