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
    fun `what isn't known is left out`() {
        val details = song.details(file = null)

        assertThat(details.format).isEqualTo("FLAC")
        assertThat(details.path).isNull()
        assertThat(details.sizeBytes).isNull()
        assertThat(details.tags).isEqualTo(SongTags())
    }

    @Test
    fun `several album artists are named when the server has no display name for them`() {
        val credited = song.copy(
            albumArtists = persistentListOf(ArtistRef("a", "Brian Eno"), ArtistRef("b", "David Byrne")),
        )

        assertThat(credited.details(file = null).tags.albumArtist).isEqualTo("Brian Eno, David Byrne")
    }
}
