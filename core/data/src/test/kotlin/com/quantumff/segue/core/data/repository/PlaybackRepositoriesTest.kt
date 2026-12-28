package com.quantumff.segue.core.data.repository

import androidx.paging.LoadState
import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.testing.FakeClientProvider
import com.quantumff.segue.core.data.testing.FakeSubsonicClient
import com.quantumff.segue.core.data.testing.SERVER_ID
import com.quantumff.segue.core.data.testing.inMemoryDatabase
import com.quantumff.segue.core.data.testing.libraryWriter
import com.quantumff.segue.core.data.testing.networkAlbum
import com.quantumff.segue.core.data.testing.networkSong
import com.quantumff.segue.core.model.AlbumFilter
import com.quantumff.segue.core.model.AlbumSortOrder
import com.quantumff.segue.core.model.AlbumSource
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SongFilter
import com.quantumff.segue.core.model.SongSortOrder
import com.quantumff.segue.core.model.StreamingQuality
import com.quantumff.segue.core.network.SubsonicException
import com.quantumff.segue.core.network.model.NetworkArtistRef
import java.io.IOException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackRepositoriesTest {
    private val db = inMemoryDatabase()
    private val server = FakeSubsonicClient()
    private val clients = FakeClientProvider(server)
    private val flushRequests = mutableListOf<String>()

    @After
    fun tearDown() = db.close()

    private fun TestScope.scrobbles() = PendingScrobbleRepository(
        clients,
        db.scrobbleDao(),
        { flushRequests += it },
        StandardTestDispatcher(testScheduler),
    )

    @Test
    fun `now playing is sent at once and not stored`() = runTest {
        scrobbles().nowPlaying("s1")

        assertThat(server.scrobbles).containsExactly(FakeSubsonicClient.Scrobble(listOf("s1"), emptyList(), false))
        assertThat(db.scrobbleDao().oldest(SERVER_ID, 10)).isEmpty()
    }

    @Test
    fun `a submitted play is stored and a flush is requested`() = runTest {
        scrobbles().submit("s1", playedAtMillis = 1_000)

        val pending = db.scrobbleDao().oldest(SERVER_ID, 10).single()
        assertThat(pending.songId).isEqualTo("s1")
        assertThat(pending.playedAt).isEqualTo(1_000)
        assertThat(pending.submission).isTrue()
        assertThat(flushRequests).containsExactly(SERVER_ID)
        assertThat(server.scrobbles).isEmpty()
    }

    @Test
    fun `the flusher sends pending plays in batches, oldest first, and deletes them`() = runTest {
        val repository = scrobbles()
        repeat(60) { repository.submit("s$it", playedAtMillis = it.toLong()) }

        ScrobbleFlusher(clients, db.scrobbleDao()).flush(SERVER_ID)

        assertThat(server.scrobbles.map { it.songIds.size }).containsExactly(50, 10).inOrder()
        assertThat(server.scrobbles.first().timesMillis.take(2)).containsExactly(0L, 1L).inOrder()
        assertThat(server.scrobbles.all { it.submission }).isTrue()
        assertThat(db.scrobbleDao().oldest(SERVER_ID, 100)).isEmpty()
    }

    @Test
    fun `plays that fail to send stay pending`() = runTest {
        scrobbles().submit("s1", 1)
        server.nextWriteError = SubsonicException.Network(IOException("offline"))

        val error = runCatching { ScrobbleFlusher(clients, db.scrobbleDao()).flush(SERVER_ID) }.exceptionOrNull()

        assertThat(error).isInstanceOf(RemoteException.Unreachable::class.java)
        assertThat(db.scrobbleDao().oldest(SERVER_ID, 10)).hasSize(1)
    }

    @Test
    fun `a play the server has no song for is dropped and the rest are sent, in order`() = runTest {
        val repository = scrobbles()
        repeat(60) { repository.submit("s$it", playedAtMillis = it.toLong()) }
        server.refusedScrobbles["s3"] = SubsonicException.NotFound("no song")

        ScrobbleFlusher(clients, db.scrobbleDao()).flush(SERVER_ID)

        assertThat(server.scrobbles.flatMap { it.songIds }).isEqualTo((0..59).filter { it != 3 }.map { "s$it" })
        assertThat(server.scrobbles.flatMap { it.timesMillis }).isEqualTo((0L..59L).filter { it != 3L })
        assertThat(db.scrobbleDao().oldest(SERVER_ID, 100)).isEmpty()
    }

    @Test
    fun `a play the server fails on is kept without holding up the rest`() = runTest {
        val repository = scrobbles()
        repeat(60) { repository.submit("s$it", playedAtMillis = it.toLong()) }
        server.refusedScrobbles["s3"] = SubsonicException.Generic("Internal Server Error")
        val flusher = ScrobbleFlusher(clients, db.scrobbleDao())

        val error = runCatching { flusher.flush(SERVER_ID) }.exceptionOrNull()

        assertThat(error).isInstanceOf(RemoteException.ServerError::class.java)
        assertThat(db.scrobbleDao().oldest(SERVER_ID, 100).map { it.songId }).containsExactly("s3")
        assertThat(server.scrobbles.flatMap { it.songIds }).hasSize(59)

        server.refusedScrobbles.clear()
        flusher.flush(SERVER_ID)
        assertThat(server.scrobbles.last().songIds).containsExactly("s3")
        assertThat(db.scrobbleDao().oldest(SERVER_ID, 100)).isEmpty()
    }

    @Test
    fun `trouble that is not about a play keeps them all`() = runTest {
        val repository = scrobbles()
        repeat(3) { repository.submit("s$it", playedAtMillis = it.toLong()) }

        listOf(
            SubsonicException.Http(500),
            SubsonicException.WrongCredentials("no"),
            SubsonicException.NotAuthorized("no"),
            // A Wi-Fi sign-in page.
            SubsonicException.Malformed(IOException("<html>")),
        ).forEach { trouble ->
            server.nextWriteError = trouble
            runCatching { ScrobbleFlusher(clients, db.scrobbleDao()).flush(SERVER_ID) }
            assertThat(server.scrobbles).isEmpty()
            assertThat(db.scrobbleDao().oldest(SERVER_ID, 10)).hasSize(3)
        }
    }

    @Test
    fun `stream locations carry a cache key per server, song and quality`() = runTest {
        val urls = SubsonicMediaUrlRepository(clients)
        val original = urls.stream("s1", StreamingQuality.Original)
        val opus = urls.stream("s1", StreamingQuality(128, "opus"))

        assertThat(original.cacheKey).isEqualTo("$SERVER_ID/s1/0/raw")
        assertThat(opus.cacheKey).isEqualTo("$SERVER_ID/s1/128/opus")
        assertThat(opus.url).contains("s1")
    }

    @Test
    fun `a tracks shuffle draws on every song of the source`() = runTest {
        libraryWriter(db).writeAlbums(
            SERVER_ID,
            listOf(networkAlbum("a1", artistId = "ar1", songs = 3), networkAlbum("a2", artistId = "ar2", songs = 2)),
        )
        val repository = RoomAlbumShuffleRepository(
            clients,
            db.albumDao(),
            db.songDao(),
            db.playlistDao(),
            StandardTestDispatcher(testScheduler),
        )

        assertThat(repository.allSongs(AlbumSource.Library).map { it.id })
            .containsExactly("a1-s1", "a1-s2", "a1-s3", "a2-s1", "a2-s2")
        assertThat(repository.allSongs(AlbumSource.Artist("ar2")).map { it.id }).containsExactly("a2-s1", "a2-s2")
    }

    @Test
    fun `an artist's albums come in the artist page's order - their own newest first, then appearances`() = runTest {
        val guest = listOf(NetworkArtistRef("ar1", "Artist ar1"), NetworkArtistRef("ar2", "Artist ar2"))
        libraryWriter(db).writeAlbums(
            SERVER_ID,
            listOf(
                networkAlbum("own-old", artistId = "ar1").copy(year = 2000),
                networkAlbum("guest-new", artistId = "ar2").copy(year = 2020, artists = guest),
                networkAlbum("own-new", artistId = "ar1").copy(year = 2010),
            ),
        )
        val repository = RoomAlbumShuffleRepository(
            clients,
            db.albumDao(),
            db.songDao(),
            db.playlistDao(),
            StandardTestDispatcher(testScheduler),
        )

        assertThat(repository.albumIds(AlbumSource.Artist("ar1")))
            .containsExactly("own-new", "own-old", "guest-new")
            .inOrder()
    }

    @Test
    fun `the Library albums view source lists albums in the order the view shows them`() = runTest {
        libraryWriter(db).writeAlbums(
            SERVER_ID,
            listOf(
                networkAlbum("a1", name = "Zebra", songs = 1),
                networkAlbum("a2", name = "Apple", songs = 2),
                networkAlbum("a3", name = "Mango", songs = 1),
            ),
        )
        val repository = RoomAlbumShuffleRepository(
            clients,
            db.albumDao(),
            db.songDao(),
            db.playlistDao(),
            StandardTestDispatcher(testScheduler),
        )
        val byName = AlbumSource.Albums(AlbumSortOrder.Name)

        assertThat(repository.albumIds(byName)).containsExactly("a2", "a3", "a1").inOrder()
        assertThat(repository.albumIds(AlbumSource.Albums(AlbumSortOrder.Name, AlbumFilter(starred = true))))
            .isEmpty()
        assertThat(repository.songs(byName, listOf("a2")).map { it.id }).containsExactly("a2-s1", "a2-s2").inOrder()
    }

    @Test
    fun `a genre source lists the albums tagged with it by name, as the genre page does`() = runTest {
        libraryWriter(db).writeAlbums(
            SERVER_ID,
            listOf(
                networkAlbum("rock-b", name = "B").copy(genre = "Rock"),
                networkAlbum("rock-a", name = "A").copy(genre = "Rock"),
                // A Jazz album with one Rock song is not one of Rock's albums.
                networkAlbum("jazz", name = "C").copy(
                    genre = "Jazz",
                    song = listOf(networkSong("jazz-s1", albumId = "jazz", track = 1).copy(genre = "Rock")),
                ),
            ),
        )
        val repository = RoomAlbumShuffleRepository(
            clients,
            db.albumDao(),
            db.songDao(),
            db.playlistDao(),
            StandardTestDispatcher(testScheduler),
        )

        assertThat(repository.albumIds(AlbumSource.Genre("Rock"))).containsExactly("rock-a", "rock-b").inOrder()
    }

    @Test
    fun `songs by id keep order and duplicates and skip unknown ids`() = runTest {
        libraryWriter(db).writeAlbums(SERVER_ID, listOf(networkAlbum("a1", songs = 2)))
        val repository = OfflineFirstLibraryRepository(
            clients,
            db.songDao(),
            db.genreDao(),
            StandardTestDispatcher(testScheduler),
        )

        val songs = repository.songsByIds(listOf("a1-s2", "missing", "a1-s1", "a1-s2"))

        assertThat(songs.map { it.id }).containsExactly("a1-s2", "a1-s1", "a1-s2").inOrder()
    }

    @Test
    fun `every song of the songs tab is read in list order, past the first page`() = runTest {
        libraryWriter(db).writeAlbums(SERVER_ID, listOf(networkAlbum("a1", songs = 400), networkAlbum("a2", songs = 1)))
        val repository = OfflineFirstLibraryRepository(
            clients,
            db.songDao(),
            db.genreDao(),
            StandardTestDispatcher(testScheduler),
        )

        for (sort in SongSortOrder.entries) {
            val list = object : PagingDataPresenter<Song>(StandardTestDispatcher(testScheduler)) {
                override suspend fun presentPagingDataEvent(event: PagingDataEvent<Song>) = Unit
            }
            val collecting = launch { repository.songs(sort).collectLatest(list::collectFrom) }
            list.loadStateFlow.filterNotNull().first { it.refresh is LoadState.NotLoading && list.size > 0 }
            val firstPage = list.snapshot().items
            collecting.cancel()

            val all = repository.allSongs(sort)
            assertThat(all).hasSize(401)
            assertThat(firstPage.size).isLessThan(all.size)
            assertThat(all.take(firstPage.size)).isEqualTo(firstPage)
        }
        assertThat(repository.allSongs(SongSortOrder.Title, SongFilter(starred = true))).isEmpty()
    }

    @Test
    fun `a list the database outdates before it is read is read again`() = runTest {
        var sources = 0
        val rows = readAll {
            sources++
            object : PagingSource<Int, Int>() {
                private val outdated = sources == 1

                override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Int> =
                    if (outdated) LoadResult.Invalid() else LoadResult.Page(listOf(1, 2), null, null)

                override fun getRefreshKey(state: PagingState<Int, Int>): Int? = null
            }
        }

        assertThat(rows).containsExactly(1, 2).inOrder()
        assertThat(sources).isEqualTo(2)
    }
}
