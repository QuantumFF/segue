package com.quantumff.segue.core.database

import androidx.paging.PagingSource
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.database.model.AlbumArtistCrossRef
import com.quantumff.segue.core.database.model.AlbumEntity
import com.quantumff.segue.core.database.model.AlbumGenreCrossRef
import com.quantumff.segue.core.database.model.ArtistRefList
import com.quantumff.segue.core.database.model.DiscTitleList
import com.quantumff.segue.core.database.model.DownloadEntity
import com.quantumff.segue.core.database.model.PlaylistEntity
import com.quantumff.segue.core.database.model.ReplayGainEntity
import com.quantumff.segue.core.model.ArtistRef
import com.quantumff.segue.core.model.DiscTitle
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.InitialCount
import com.quantumff.segue.core.model.nameInitial
import com.quantumff.segue.core.model.sectionIndex
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryDaoTest {
    private val db = inMemoryDatabase()

    @After
    fun tearDown() = db.close()

    @Test
    fun `album songs come in disc then track order`() = runTest {
        db.songDao().upsertAll(
            listOf(
                song("c", albumId = "al", disc = 2, track = 1),
                song("b", albumId = "al", disc = 1, track = 2),
                song("a", albumId = "al", disc = 1, track = 1),
                song("x", albumId = "other", disc = 1, track = 1),
            ),
        )

        assertThat(
            db.songDao().observeByAlbum("s1", "al").first().map {
                it.id
            },
        ).containsExactly("a", "b", "c").inOrder()
    }

    @Test
    fun `replacing an album's songs drops songs removed on the server`() = runTest {
        val dao = db.songDao()
        dao.upsertAll(listOf(song("a", albumId = "al"), song("b", albumId = "al"), song("z", albumId = "keep")))

        dao.replaceSongsOfAlbums("s1", albumIds = listOf("al"), songs = listOf(song("a", albumId = "al")))

        assertThat(dao.observeByAlbum("s1", "al").first().map { it.id }).containsExactly("a")
        assertThat(dao.observeByAlbum("s1", "keep").first()).hasSize(1)
    }

    @Test
    fun `OpenSubsonic fields survive a round trip`() = runTest {
        val refs = ArtistRefList(listOf(ArtistRef("1", "Radiohead"), ArtistRef("2", "Some, \"Quoted\" Name")))
        val gain = ReplayGainEntity(trackGain = -7.1f, albumGain = -6.5f, trackPeak = 0.98f, albumPeak = 1f)
        db.songDao().upsertAll(
            listOf(song("a", albumId = "al").copy(artists = refs, albumArtists = refs, replayGain = gain)),
        )
        db.albumDao().upsertAll(listOf(album("al").copy(discTitles = DiscTitleList(listOf(DiscTitle(1, "Live"))))))

        val stored = db.songDao().observe("s1", "a").first()!!
        assertThat(stored.artists).isEqualTo(refs)
        assertThat(stored.replayGain).isEqualTo(gain)
        assertThat(db.albumDao().observe("s1", "al").first()!!.discTitles.items).containsExactly(DiscTitle(1, "Live"))
    }

    @Test
    fun `a song without ReplayGain tags reads back null gain`() = runTest {
        db.songDao().upsertAll(listOf(song("a")))

        assertThat(db.songDao().observe("s1", "a").first()!!.replayGain).isNull()
    }

    @Test
    fun `an artist's albums include albums credited through the cross reference`() = runTest {
        db.albumDao().upsertAll(listOf(album("own", artistId = "ar"), album("feat", artistId = "other"), album("none")))
        db.albumDao().replaceAlbumArtists("s1", listOf("feat"), listOf(AlbumArtistCrossRef("s1", "feat", "ar", 1)))

        assertThat(db.albumDao().observeByArtist("s1", "ar").first().map { it.id }).containsExactly("own", "feat")
    }

    @Test
    fun `a genre's albums include albums that list it after their first genre`() = runTest {
        val dao = db.albumDao()
        dao.upsertAll(
            listOf(
                album("first").copy(genre = "Hip-Hop"),
                album("later").copy(genre = "Blues"),
                album("other").copy(genre = "Jazz"),
            ),
        )
        dao.replaceAlbumGenres(
            "s1",
            listOf("later"),
            listOf(AlbumGenreCrossRef("s1", "later", "Blues"), AlbumGenreCrossRef("s1", "later", "Hip-Hop")),
        )

        assertThat(dao.idsInViewOrder("s1", "Name", null, "Hip-Hop", null, downloaded = null))
            .containsExactly("first", "later").inOrder()
        assertThat(dao.observeCount("s1", starred = null, genre = "Hip-Hop", year = null).first()).isEqualTo(2)

        dao.deleteByIds("s1", listOf("later"))
        dao.upsertAll(listOf(album("later").copy(genre = "Blues")))

        assertThat(dao.idsInViewOrder("s1", "Name", null, "Hip-Hop", null, downloaded = null))
            .containsExactly("first")
    }

    @Test
    fun `deleting by id handles more ids than SQLite allows in one statement`() = runTest {
        val ids = (1..2_500).map { "al$it" }
        db.albumDao().upsertAll(ids.map { album(it) })

        db.albumDao().deleteByIds("s1", ids.drop(1))

        assertThat(db.albumDao().ids("s1")).containsExactly("al1")
    }

    @Test
    fun `known ids returns only ids already stored`() = runTest {
        db.albumDao().upsertAll(listOf(album("a"), album("b")))

        assertThat(db.albumDao().knownIds("s1", listOf("a", "c"))).containsExactly("a")
    }

    @Test
    fun `playlist songs keep order and duplicates`() = runTest {
        db.songDao().upsertAll(listOf(song("a"), song("b")))
        db.playlistDao().replacePlaylist(playlist("p"), songIds = listOf("b", "a", "b"))

        assertThat(
            db.playlistDao().observeSongs("s1", "p").first().map {
                it.id
            },
        ).containsExactly("b", "a", "b").inOrder()

        db.playlistDao().replacePlaylist(playlist("p"), songIds = listOf("a"))

        assertThat(db.playlistDao().observeSongs("s1", "p").first().map { it.id }).containsExactly("a")
    }

    @Test
    fun `album lists keep the server's order`() = runTest {
        db.albumDao().upsertAll(listOf(album("a"), album("b"), album("c")))

        db.albumListDao().replace("s1", "recent", listOf("c", "a"))

        assertThat(
            db.albumListDao().observeAlbums("s1", "recent").first().map {
                it.id
            },
        ).containsExactly("c", "a").inOrder()
    }

    @Test
    fun `clearing a server leaves other servers untouched`() = runTest {
        db.songDao().upsertAll(listOf(song("a"), song("a", serverId = "s2")))
        db.albumDao().upsertAll(listOf(album("al"), album("al", serverId = "s2")))
        db.playlistDao().replacePlaylist(playlist("p"), listOf("a"))

        db.serverDataDao().deleteServer("s1")

        assertThat(db.songDao().observe("s1", "a").first()).isNull()
        assertThat(db.songDao().observe("s2", "a").first()).isNotNull()
        assertThat(db.albumDao().ids("s2")).containsExactly("al")
        assertThat(db.playlistDao().observeAll("s1").first()).isEmpty()
    }

    @Test
    fun `album IDs in view order match the paged Library albums for every sort`() = runTest {
        val dao = db.albumDao()
        dao.upsertAll(
            listOf(
                album("a1", name = "Greatest Hits", artist = "queen").copy(year = 1981, createdAt = 5, genre = "Rock"),
                album("a2", name = "Greatest Hits", artist = "ABBA").copy(year = 1975, createdAt = 5, genre = "Pop"),
                album("a3", name = "Kid A", artist = "Radiohead").copy(year = 2000, createdAt = 9, genre = "Rock"),
                album("a4", name = "Amnesiac", artist = "radiohead").copy(year = 2001, createdAt = null),
                album("a5", name = "Blue", artist = null).copy(year = null, createdAt = 1, starredAt = 3),
                album("a0", name = "Greatest Hits", artist = "Queen").copy(year = 1981, createdAt = 5, genre = "Rock"),
            ),
        )

        suspend fun ids(sort: String, genre: String? = null, starred: Boolean? = null) =
            dao.idsInViewOrder("s1", sort, starred, genre, null, downloaded = null)

        assertThat(ids("Name")).isEqualTo(dao.pagingSourceByName("s1", null, null, null).loadAllIds())
        assertThat(ids("Artist")).isEqualTo(dao.pagingSourceByArtist("s1", null, null, null).loadAllIds())
        assertThat(ids("RecentlyAdded"))
            .isEqualTo(dao.pagingSourceByRecentlyAdded("s1", null, null, null).loadAllIds())
        assertThat(ids("Year")).isEqualTo(dao.pagingSourceByYear("s1", null, null, null).loadAllIds())
        // Duplicate names fall back to the album ID, so both lists agree on ties too.
        assertThat(ids("Name").take(3)).containsExactly("a4", "a5", "a0").inOrder()
        assertThat(ids("Year", genre = "Rock")).containsExactly("a3", "a0", "a1").inOrder()
        assertThat(ids("Name", starred = true)).containsExactly("a5")
        assertThat(ids("Name", starred = false)).containsExactly("a4", "a0", "a1", "a2", "a3").inOrder()
    }

    @Test
    fun `albums sort accented names and artists with their base letter`() = runTest {
        val dao = db.albumDao()
        dao.upsertAll(
            listOf(
                album("a1", name = "Zoo", artist = "Édith Piaf"),
                album("a2", name = "Été", artist = "Zebra"),
                album("a3", name = "Eve", artist = "eels"),
                album("a4", name = "Faust", artist = "Øystein"),
                album("a5", name = "Eden", artist = "ÉDITH PIAF"),
            ),
        )
        db.songDao().upsertAll((1..5).map { song("s$it", albumId = "a$it") })
        db.downloadDao().insertAll(
            (1..5).map {
                DownloadEntity(serverId = "s1", songId = "s$it", state = DownloadState.Completed, updatedAt = 0)
            },
        )
        val byName = listOf("a5", "a2", "a3", "a4", "a1")
        val byArtist = listOf("a5", "a1", "a3", "a4", "a2")

        assertThat(dao.pagingSourceByName("s1", null, null, null).loadAllIds()).isEqualTo(byName)
        assertThat(dao.pagingSourceByArtist("s1", null, null, null).loadAllIds()).isEqualTo(byArtist)
        assertThat(dao.downloadFilteredPagingSourceByArtist("s1", null, null, null, downloaded = true).loadAllIds())
            .isEqualTo(byArtist)
        assertThat(dao.idsInViewOrder("s1", "Name", null, null, null, downloaded = null)).isEqualTo(byName)
        assertThat(dao.idsInViewOrder("s1", "Artist", null, null, null, downloaded = null)).isEqualTo(byArtist)
        assertThat(dao.idsInViewOrder("s1", "Artist", null, null, null, downloaded = true)).isEqualTo(byArtist)
    }

    @Test
    fun `album initials follow the order of the name and artist lists`() = runTest {
        val dao = db.albumDao()
        val names = listOf(
            "99 Luftballons", "(What's the Story)", "Été", "Eve", "Édith", "Øresund", "Oh", "zebra", "~untitled",
            "Žižek", "Жар", "東京", "\uD83D\uDE00 smile", "\uD835\uDD38 bold", "", "Blue",
        )
        dao.upsertAll(
            names.mapIndexed { index, name ->
                // The artist sort differs from the name sort, and some albums have no artist.
                album("a$index", name = name, artist = names.reversed()[index].takeIf { index % 5 != 0 })
            } +
                // Not synced since keys drop accents, so it sorts after every letter.
                album("old", name = "Écho", artist = "Écho").copy(sortName = "écho", artistSortName = "écho"),
        )
        val byName = dao.pagingSourceByName("s1", null, null, null).loadAll().map { nameInitial(it.sortName) }
        val byArtist = dao.pagingSourceByArtist("s1", null, null, null).loadAll().map { nameInitial(it.artistSortName) }

        assertThat(dao.observeNameInitials("s1", null, null, null).first().initials()).isEqualTo(byName)
        assertThat(dao.observeArtistInitials("s1", null, null, null).first().initials()).isEqualTo(byArtist)
        // "#" on both sides of the letters, and É after E's own run.
        assertThat(byName.first()).isEqualTo("#")
        assertThat(byName.lastIndexOf("#")).isGreaterThan(byName.indexOf("Z"))
        assertThat(byName.lastIndexOf("E")).isGreaterThan(byName.indexOf("Z"))
    }

    @Test
    fun `album initials honour the filters`() = runTest {
        val dao = db.albumDao()
        dao.upsertAll(
            listOf(
                album("a1", name = "Amber", artist = "Yes").copy(genre = "Rock", year = 1990, starredAt = 1),
                album("a2", name = "Amnesiac", artist = "Zero").copy(genre = "Rock", year = 2001),
                album("a3", name = "Blue", artist = "Yes").copy(genre = "Jazz", year = 2001),
                album("a4", name = "Coda", artist = "Xiu", serverId = "s2"),
            ),
        )
        db.songDao().upsertAll(listOf(song("s2", albumId = "a2"), song("s3", albumId = "a3")))
        db.downloadDao().insertAll(
            listOf(DownloadEntity(serverId = "s1", songId = "s3", state = DownloadState.Completed, updatedAt = 0)),
        )

        assertThat(dao.observeNameInitials("s1", null, null, null).first())
            .containsExactly(InitialCount("a", 2), InitialCount("b", 1)).inOrder()
        assertThat(dao.observeNameInitials("s1", true, null, null).first()).containsExactly(InitialCount("a", 1))
        assertThat(dao.observeArtistInitials("s1", null, "Rock", null).first())
            .containsExactly(InitialCount("y", 1), InitialCount("z", 1)).inOrder()
        assertThat(dao.observeArtistInitials("s1", null, null, 1990).first()).containsExactly(InitialCount("y", 1))
        assertThat(dao.observeDownloadFilteredNameInitials("s1", null, null, null, downloaded = true).first())
            .containsExactly(InitialCount("b", 1))
        assertThat(dao.observeDownloadFilteredNameInitials("s1", null, null, null, downloaded = false).first())
            .containsExactly(InitialCount("a", 2))
        assertThat(dao.observeDownloadFilteredArtistInitials("s1", null, null, 2001, downloaded = false).first())
            .containsExactly(InitialCount("z", 1))
    }

    /** The initial of every item, in list order. */
    private fun List<InitialCount>.initials(): List<String> {
        val index = sectionIndex(this)
        return List(index.itemCount) { index.initialAt(it)!! }
    }

    @Test
    fun `album IDs in view order honour the downloaded filter`() = runTest {
        db.albumDao().upsertAll(listOf(album("al1", name = "B"), album("al2", name = "A")))
        db.songDao().upsertAll(listOf(song("a", albumId = "al1"), song("b", albumId = "al2")))
        db.downloadDao().insertAll(
            listOf(DownloadEntity(serverId = "s1", songId = "a", state = DownloadState.Completed, updatedAt = 0)),
        )

        assertThat(db.albumDao().idsInViewOrder("s1", "Name", null, null, null, downloaded = true))
            .containsExactly("al1")
        assertThat(db.albumDao().idsInViewOrder("s1", "Name", null, null, null, downloaded = false))
            .containsExactly("al2")
        assertThat(db.albumDao().idsInViewOrder("s1", "Name", null, null, null, downloaded = null))
            .containsExactly("al2", "al1")
            .inOrder()
    }

    private suspend fun PagingSource<Int, AlbumEntity>.loadAllIds(): List<String> = loadAll().map { it.id }

    private suspend fun PagingSource<Int, AlbumEntity>.loadAll(): List<AlbumEntity> {
        val result = load(PagingSource.LoadParams.Refresh(key = null, loadSize = 100, placeholdersEnabled = false))
        return (result as PagingSource.LoadResult.Page).data
    }

    private fun playlist(id: String) = PlaylistEntity(serverId = "s1", id = id, name = id)
}
