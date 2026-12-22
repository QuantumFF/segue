package com.quantumff.segue.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SongDetailsTest {
    private val song = Song(
        id = "s",
        title = "Nude",
        albumId = null,
        album = null,
        artist = null,
        artistId = null,
        suffix = "flac",
        bitRate = 900,
        sizeBytes = 0,
    )

    @Test
    fun `the server's file info joins the library's`() {
        val details = song.details(SongFileInfo("a/b.flac", 44_100, 16, 2))

        assertThat(details.format).isEqualTo("FLAC")
        assertThat(details.bitRateKbps).isEqualTo(900)
        assertThat(details.samplingRateHz).isEqualTo(44_100)
        assertThat(details.path).isEqualTo("a/b.flac")
    }

    @Test
    fun `what isn't known is left out`() {
        val details = song.details(file = null)

        assertThat(details.format).isEqualTo("FLAC")
        assertThat(details.path).isNull()
        assertThat(details.sizeBytes).isNull()
    }
}
