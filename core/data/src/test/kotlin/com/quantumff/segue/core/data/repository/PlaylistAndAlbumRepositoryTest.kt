package com.quantumff.segue.core.data.repository

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.session.SubsonicClientProvider
import com.quantumff.segue.core.data.sync.LibrarySynchronizer
import com.quantumff.segue.core.data.testing.FakeClientProvider
import com.quantumff.segue.core.data.testing.FakeClock
import com.quantumff.segue.core.data.testing.FakeSubsonicClient
import com.quantumff.segue.core.data.testing.SERVER_ID
import com.quantumff.segue.core.data.testing.TestTransactionRunner
import com.quantumff.segue.core.data.testing.inMemoryDatabase
import com.quantumff.segue.core.data.testing.libraryWriter
import com.quantumff.segue.core.data.testing.networkAlbum
import com.quantumff.segue.core.data.testing.networkSong
import com.quantumff.segue.core.data.testing.pendingStars
import com.quantumff.segue.core.database.model.DownloadEntity
import com.quantumff.segue.core.model.AlbumListType
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.ServerCapabilities
import com.quantumff.segue.core.network.SubsonicClient
import com.quantumff.segue.core.network.model.NetworkLyricLine
import com.quantumff.segue.core.network.model.NetworkPlaylist
import com.quantumff.segue.core.network.model.NetworkStructuredLyrics
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakeServerCapabilitiesRepository
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaylistAndAlbumRepositoryTest {
    private val db = inMemoryDatabase()
    private val server = FakeSubsonicClient()
    private val clients = FakeClientProvider(server)

    /** Thrown when [albums] needs the server, when set. */
    private var clientError: RemoteException? = null
    private val offlineMode = FakeOfflineModeRepository()

    @After
    fun tearDown() = db.close()

    private fun TestScope.playlists(): PlaylistRepository {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val synchronizer = LibrarySynchronizer(
            clients, db.artistDao(), db.albumDao(), db.songDao(), db.genreDao(), db.playlistDao(), db.downloadDao(),
            db.syncMetadataDao(),
            libraryWriter(db), pendingStars(db, clients), TestTransactionRunner(db), FakeClock(), dispatcher,
        )
        return OfflineFirstPlaylistRepository(clients, db.playlistDao(), libraryWriter(db), synchronizer, dispatcher)
    }

    private fun TestScope.albums(): AlbumRepository = OfflineFirstAlbumRepository(
        object : SubsonicClientProvider by clients {
            override suspend fun client(serverId: String): SubsonicClient {
                clientError?.let { throw it }
                return clients.client(serverId)
            }
        },
        db.albumDao(),
        db.songDao(),
        db.albumListDao(),
        db.downloadDao(),
        libraryWriter(db),
        TestTransactionRunner(db),
        offlineMode,
        StandardTestDispatcher(testScheduler),
    )

    @Test
    fun `a created playlist is stored with its songs`() = runTest {
        val repository = playlists()

        val id = repository.createPlaylist("Road trip", listOf("a", "b"))

        assertThat(repository.playlist(id).first()!!.name).isEqualTo("Road trip")
        assertThat(repository.playlistSongs(id).first().map { it.id }).containsExactly("a", "b").inOrder()
    }

    @Test
    fun `removing songs sends sorted positions and refetches the playlist`() = runTest {
        server.playlists["p"] = NetworkPlaylist(
            id = "p",
            name = "Mix",
            entry = listOf(networkSong("a", "al"), networkSong("b", "al"), networkSong("a", "al")),
        )
        val repository = playlists()

        repository.removeSongs("p", positions = listOf(2, 0))

        assertThat(server.playlistEdits.single()).isEqualTo("update p name=null add=[] remove=[0, 2]")
        assertThat(repository.playlistSongs("p").first().map { it.id }).containsExactly("b")
    }

    @Test
    fun `a new order does not double a song whose file the server is missing`() = runTest {
        val all = listOf("a", "b", "c").map { networkSong(it, "al") }
        server.playlists["p"] = NetworkPlaylist(id = "p", name = "Mix", songCount = 3, entry = all)
        val repository = playlists()
        repository.refreshPlaylist("p")
        server.playlists["p"] = NetworkPlaylist(id = "p", name = "Mix", songCount = 3, entry = all.dropLast(1))

        repository.replaceSongs("p", listOf("b", "a", "c"))

        assertThat(server.playlistEdits.single()).isEqualTo("update p name=null add=[b, a] remove=[0, 1]")
    }

    @Test
    fun `a removed song stays removed while the server is missing another one's file`() = runTest {
        val all = listOf("a", "b", "c", "d").map { networkSong(it, "al") }
        server.playlists["p"] = NetworkPlaylist(id = "p", name = "Mix", songCount = 4, entry = all)
        val repository = playlists()
        repository.refreshPlaylist("p")
        all.forEach {
            db.downloadDao().upsert(
                DownloadEntity(SERVER_ID, it.id, DownloadState.Completed, 5, 5, "/f/${it.id}", updatedAt = 1),
            )
        }
        server.playlists["p"] = NetworkPlaylist(id = "p", name = "Mix", songCount = 4, entry = all.dropLast(1))

        repository.removeSongs("p", positions = listOf(0))
        assertThat(repository.playlistSongs("p").first().map { it.id }).containsExactly("b", "c", "d").inOrder()

        repository.replaceSongs("p", listOf("c", "d"))
        assertThat(repository.playlistSongs("p").first().map { it.id }).containsExactly("c", "d").inOrder()
    }

    @Test
    fun `a song repeated in one request is added and counted once`() = runTest {
        server.playlists["p"] = NetworkPlaylist(id = "p", name = "Mix", entry = listOf(networkSong("a", "al")))
        val repository = playlists()
        repository.refreshPlaylist("p")

        val result = repository.addSongs("p", listOf("b", "a", "b", "a"))

        assertThat(result).isEqualTo(AddedSongs(added = 1, alreadyPresent = 1))
        assertThat(server.playlistEdits.single()).isEqualTo("update p name=null add=[b] remove=[]")
    }

    @Test
    fun `adding to a playlist whose songs are not stored yet fetches them first`() = runTest {
        server.playlists["p"] = NetworkPlaylist(id = "p", name = "Mix", entry = listOf(networkSong("a", "al")))
        val repository = playlists()

        val result = repository.addSongs("p", listOf("a", "b"))

        assertThat(result).isEqualTo(AddedSongs(added = 1, alreadyPresent = 1))
        assertThat(server.playlistEdits.single()).isEqualTo("update p name=null add=[b] remove=[]")
    }

    @Test
    fun `a failed edit is reported and Room is untouched`() = runTest {
        server.playlists["p"] = NetworkPlaylist(id = "p", name = "Mix")
        val repository = playlists()
        repository.refreshPlaylist("p")
        server.nextWriteError = com.quantumff.segue.core.network.SubsonicException.NotAuthorized("not yours")

        val error = runCatching { repository.updatePlaylist("p", name = "Renamed") }.exceptionOrNull()

        assertThat(error).isInstanceOf(RemoteException.ServerError::class.java)
        assertThat(repository.playlist("p").first()!!.name).isEqualTo("Mix")
    }

    @Test
    fun `playing a playlist fetches its songs only when none are cached`() = runTest {
        server.playlists["p"] = NetworkPlaylist(
            id = "p",
            name = "Mix",
            entry = listOf(networkSong("b", "al"), networkSong("a", "al")),
        )
        val repository = playlists()

        assertThat(repository.songsForPlayback("p").map { it.id }).containsExactly("b", "a").inOrder()
        server.playlists["p"] = NetworkPlaylist(id = "p", name = "Mix", entry = listOf(networkSong("c", "al")))
        assertThat(repository.songsForPlayback("p").map { it.id }).containsExactly("b", "a").inOrder()
    }

    @Test
    fun `album lists keep the server's order`() = runTest {
        server.addAlbum(networkAlbum("b"))
        server.addAlbum(networkAlbum("a"))
        val repository = albums()

        repository.refreshAlbumList(AlbumListType.Recent)

        assertThat(repository.albumList(AlbumListType.Recent).first().map { it.id }).containsExactly("b", "a").inOrder()
        assertThat(server.albumListRequests.single()).isEqualTo(Triple(AlbumListType.Recent, 20, 0))
    }

    @Test
    fun `refreshing an album deleted on the server removes it`() = runTest {
        libraryWriter(db).writeAlbums(SERVER_ID, listOf(networkAlbum("gone")))
        val repository = albums()

        runCatching { repository.refreshAlbum("gone") }

        assertThat(repository.album("gone").first()).isNull()
        assertThat(repository.albumSongs("gone").first()).isEmpty()
    }

    @Test
    fun `refreshing a downloaded album the server can't find keeps it`() = runTest {
        libraryWriter(db).writeAlbums(SERVER_ID, listOf(networkAlbum("al")))
        db.downloadDao().upsert(DownloadEntity(SERVER_ID, "al-s1", DownloadState.Completed, updatedAt = 1))
        val repository = albums()

        val error = runCatching { repository.refreshAlbum("al") }.exceptionOrNull()

        assertThat(error).isInstanceOf(RemoteException.NotFound::class.java)
        assertThat(repository.albumSongs("al").first()).hasSize(2)
    }

    /** Stores an album of two songs with only the first of them, as a playlist's sync would. */
    private suspend fun storePartialAlbum(id: String) {
        val album = networkAlbum(id)
        libraryWriter(db).writeAlbumSummaries(SERVER_ID, listOf(album))
        libraryWriter(db).writeSongs(SERVER_ID, album.song.take(1))
    }

    @Test
    fun `playing an album fetches the songs that are missing`() = runTest {
        server.addAlbum(networkAlbum("al"))
        storePartialAlbum("al")

        assertThat(albums().songsForPlayback("al").map { it.id }).containsExactly("al-s1", "al-s2").inOrder()
    }

    @Test
    fun `Offline an album plays the songs it has without asking the server`() = runTest {
        server.addAlbum(networkAlbum("al"))
        storePartialAlbum("al")
        offlineMode.setOfflineMode(true)

        assertThat(albums().songsForPlayback("al").map { it.id }).containsExactly("al-s1")
        assertThat(server.albumRequests).isEmpty()
    }

    @Test
    fun `Offline an album without songs fails without asking the server`() = runTest {
        server.addAlbum(networkAlbum("al"))
        offlineMode.setOfflineMode(true)

        val error = runCatching { albums().songsForPlayback("al") }.exceptionOrNull()

        assertThat(error).isInstanceOf(RemoteException.Unreachable::class.java)
        assertThat(server.albumRequests).isEmpty()
    }

    @Test
    fun `an album whose missing songs can't be fetched plays the ones it has`() = runTest {
        storePartialAlbum("al")
        clientError = RemoteException.NotSignedIn()

        assertThat(albums().songsForPlayback("al").map { it.id }).containsExactly("al-s1")
    }

    @Test
    fun `an album without songs that can't be fetched fails`() = runTest {
        clientError = RemoteException.NotSignedIn()

        val error = runCatching { albums().songsForPlayback("al") }.exceptionOrNull()

        assertThat(error).isInstanceOf(RemoteException.NotSignedIn::class.java)
    }

    @Test
    fun `album flows follow the active server`() = runTest {
        libraryWriter(db).writeAlbums(SERVER_ID, listOf(networkAlbum("al", name = "One")))
        libraryWriter(db).writeAlbums("other", listOf(networkAlbum("al", name = "Two")))
        val repository = albums()

        repository.album("al").test {
            assertThat(awaitItem()!!.name).isEqualTo("One")
            clients.activeServerId.value = "other"
            assertThat(awaitItem()!!.name).isEqualTo("Two")
            clients.activeServerId.value = null
            assertThat(awaitItem()).isNull()
        }
    }

    private fun lyrics(capabilities: ServerCapabilitiesRepository, dispatcher: CoroutineDispatcher) =
        SubsonicLyricsRepository(
            clients = clients,
            capabilities = capabilities,
            lyricsDao = db.lyricsDao(),
            downloads = db.downloadDao(),
            transactions = TestTransactionRunner(db),
            ioDispatcher = dispatcher,
        )

    @Test
    fun `lyrics are fetched only when supported, synced first, and cached`() = runTest {
        val capabilities = FakeServerCapabilitiesRepository()
        capabilities.byServer[SERVER_ID] = ServerCapabilities.Unknown.copy(
            openSubsonic = true,
            extensions = persistentMapOf(ServerCapabilities.SONG_LYRICS to persistentListOf(1)),
        )
        server.lyrics["s"] = listOf(
            NetworkStructuredLyrics(lang = "xxx", synced = false, line = listOf(NetworkLyricLine(value = "plain"))),
            NetworkStructuredLyrics(
                lang = "eng",
                synced = true,
                offset = -100,
                line = listOf(NetworkLyricLine(1_000, "timed")),
            ),
        )
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = lyrics(capabilities, dispatcher)

        val lyrics = repository.lyrics("s")
        repository.lyrics("s")

        assertThat(lyrics.map { it.synced }).containsExactly(true, false).inOrder()
        assertThat(lyrics.first().offsetMillis).isEqualTo(-100)
        assertThat(lyrics.first().lines.single().startMillis).isEqualTo(1_000)
        assertThat(lyrics.last().lines.single().startMillis).isNull()
        assertThat(server.lyricsRequests).containsExactly("s")
    }

    @Test
    fun `lyrics are empty without the songLyrics extension`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = lyrics(FakeServerCapabilitiesRepository(), dispatcher)

        assertThat(repository.lyrics("s")).isEmpty()
        assertThat(server.lyricsRequests).isEmpty()
    }
}
