package com.quantumff.segue.core.model

import com.google.common.truth.Truth.assertThat
import kotlinx.collections.immutable.persistentListOf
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
        assertThat(details.tags).isEqualTo(SongTags())
    }

    @Test
    fun `the library's tags show without the server`() {
        val tagged = song.copy(
            displayAlbumArtist = "Radiohead",
            track = 3,
            discNumber = 1,
            year = 2007,
            genre = "Alternative",
            bpm = 125,
        )

        assertThat(tagged.details(file = null).tags).isEqualTo(
            SongTags(
                albumArtist = "Radiohead",
                track = 3,
                discNumber = 1,
                year = 2007,
                genre = "Alternative",
                bpm = 125,
            ),
        )
    }

    @Test
    fun `several album artists are named when the server has no display name for them`() {
        val credited = song.copy(
            albumArtists = persistentListOf(ArtistRef("a", "Brian Eno"), ArtistRef("b", "David Byrne")),
        )

        assertThat(credited.details(file = null).tags.albumArtist).isEqualTo("Brian Eno, David Byrne")
    }
}
