package com.quantumff.segue.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AlbumSourceRecordTest {
    @Test
    fun `every kind of source round-trips, albums with their sort and every filter field`() {
        val sources = listOf(
            AlbumSource.Library,
            AlbumSource.Albums(AlbumSortOrder.Artist, AlbumFilter(true, "Jazz", 1971, true)),
            AlbumSource.Albums(AlbumSortOrder.Name),
            AlbumSource.Artist("ar1"),
            AlbumSource.Genre("Rock"),
            AlbumSource.Playlist("p1"),
        )
        for (source in sources) {
            assertThat(AlbumSourceRecord.of(source).toSource()).isEqualTo(source)
        }
    }

    @Test
    fun `unreadable records decode to null`() {
        assertThat(AlbumSourceRecord("Mixtape").toSource()).isNull()
        assertThat(AlbumSourceRecord("Albums", sort = "Mood").toSource()).isNull()
        assertThat(AlbumSourceRecord("Artist").toSource()).isNull()
        assertThat(AlbumSourceRecord("Genre").toSource()).isNull()
        assertThat(AlbumSourceRecord("Playlist").toSource()).isNull()
    }
}
