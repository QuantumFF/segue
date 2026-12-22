package com.quantumff.segue.feature.nowplaying.lyrics

import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.LyricsSize
import org.junit.Test

/** The sizes table in DESIGN.md §4.7. */
class LyricsTextSizeTest {
    @Test
    fun `synced lyrics scale from 24sp`() {
        assertThat(LyricsSize.entries.map { it.syncedTextSize }).containsExactly(20.sp, 24.sp, 29.sp, 35.sp).inOrder()
    }

    @Test
    fun `unsynced lyrics scale from 18sp`() {
        assertThat(LyricsSize.entries.map { it.unsyncedTextSize }).containsExactly(15.sp, 18.sp, 22.sp, 26.sp).inOrder()
    }
}
