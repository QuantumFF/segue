package com.quantumff.segue.core.data.sync

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.testing.FakeClientProvider
import com.quantumff.segue.core.data.testing.FakeClock
import com.quantumff.segue.core.data.testing.FakeSubsonicClient
import com.quantumff.segue.core.data.testing.SERVER_ID
import com.quantumff.segue.core.data.testing.TestTransactionRunner
import com.quantumff.segue.core.data.testing.inMemoryDatabase
import com.quantumff.segue.core.data.testing.libraryWriter
import com.quantumff.segue.core.data.testing.networkAlbum
import com.quantumff.segue.core.data.testing.networkArtist
import com.quantumff.segue.core.data.testing.networkSong
import com.quantumff.segue.core.data.testing.pendingStars
import com.quantumff.segue.core.database.model.DownloadEntity
import com.quantumff.segue.core.database.model.PinEntity
import com.quantumff.segue.core.model.AlbumListType
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.SyncPhase
import com.quantumff.segue.core.model.SyncProgress
import com.quantumff.segue.core.network.SubsonicException
import com.quantumff.segue.core.network.model.NetworkGenre
import com.quantumff.segue.core.network.model.NetworkPlaylist
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibrarySynchronizerTest {
    private val db = inMemoryDatabase()
    private val server = FakeSubsonicClient()
    private val clients = FakeClientProvider(server)
    private val pendingStars = pendingStars(db, clients)
    private val clock = FakeClock()

    @After
    fun tearDown() = db.close()

    private fun TestScope.synchronizer() = LibrarySynchronizer(
        clients = clients,
        artistDao = db.artistDao(),
        albumDao = db.albumDao(),
        songDao = db.songDao(),
        genreDao = db.genreDao(),
        playlistDao = db.playlistDao(),
        downloadDao = db.downloadDao(),
        syncMetadataDao = db.syncMetadataDao(),
        writer = libraryWriter(db),
        pendingStars = pendingStars,
        transactions = TestTransactionRunner(db),
        clock = clock,
        ioDispatcher = StandardTestDispatcher(testScheduler),
    )

    private fun seedLibrary() {
        server.artists = listOf(networkArtist("ar1", "Radiohead"), networkArtist("ar2", "Björk"))
        server.addAlbum(networkAlbum("al1", artistId = "ar1", name = "In Rainbows"))
        server.addAlbum(networkAlbum("al2", artistId = "ar2", name = "Homogenic", songs = 3))
        server.genres = listOf(NetworkGenre("Rock", songCount = 2, albumCount = 1))
        server.playlists["p1"] = NetworkPlaylist(
            id = "p1",
            name = "Mix",
            changed = "2024-01-01T00:00:00Z",
            entry = listOf(networkSong("al2-s1", "al2"), networkSong("al1-s2", "al1")),
        )
    }

    private suspend fun songIds(albumId: String) = db.songDao().observeByAlbum(SERVER_ID, albumId).first().map { it.id }

    @Test
    fun `the first sync stores the whole library`() = runTest {
        seedLibrary()

        synchronizer().sync(SERVER_ID)

        assertThat(db.artistDao().ids(SERVER_ID)).containsExactly("ar1", "ar2")
        assertThat(db.albumDao().ids(SERVER_ID)).containsExactly("al1", "al2")
        assertThat(songIds("al2")).containsExactly("al2-s1", "al2-s2", "al2-s3").inOrder()
        assertThat(db.genreDao().observeAll(SERVER_ID).first().single().name).isEqualTo("Rock")
        assertThat(
            db.playlistDao().observeSongs(SERVER_ID, "p1").first().map {
                it.id
            },
        ).containsExactly("al2-s1", "al1-s2").inOrder()
        val metadata = db.syncMetadataDao().get(SERVER_ID)!!
        assertThat(metadata.lastFullSyncAt).isEqualTo(clock.now)
        assertThat(metadata.artistsLastModified).isEqualTo(server.artistsLastModified)
        assertThat(
            server.albumListRequests.map {
                it.first
            }.distinct(),
        ).containsExactly(AlbumListType.AlphabeticalByName)
    }

    @Test
    fun `a sync keeps artists, albums and songs whose favorite could not be sent yet`() = runTest {
        seedLibrary()
        synchronizer().sync(SERVER_ID)
        pendingStars.record(SERVER_ID, MediaKind.Artist, "ar1", starredAt = 1)
        pendingStars.record(SERVER_ID, MediaKind.Album, "al1", starredAt = 2)
        pendingStars.record(SERVER_ID, MediaKind.Song, "al2-s1", starredAt = 3)
        server.nextWriteError = SubsonicException.Network(IOException("offline"))

        synchronizer().sync(SERVER_ID, fullRefresh = true)

        assertThat(server.starCalls).isEmpty()
        assertThat(db.artistDao().observe(SERVER_ID, "ar1").first()!!.starredAt).isEqualTo(1)
        assertThat(db.albumDao().observe(SERVER_ID, "al1").first()!!.starredAt).isEqualTo(2)
        assertThat(db.songDao().observe(SERVER_ID, "al2-s1").first()!!.starredAt).isEqualTo(3)
    }

    @Test
    fun `a sync sends waiting favorites before it fetches anything`() = runTest {
        seedLibrary()
        synchronizer().sync(SERVER_ID)
        pendingStars.record(SERVER_ID, MediaKind.Album, "al1", starredAt = 2)
        server.artistRequests.clear()
        var fetchedBefore = -1
        server.onStar = { fetchedBefore = server.artistRequests.size }

        synchronizer().sync(SERVER_ID)

        assertThat(server.starCalls).containsExactly("star songs=[] albums=[al1] artists=[]")
        assertThat(fetchedBefore).isEqualTo(0)
    }

    @Test
    fun `a full sync pages through album lists of 500`() = runTest {
        repeat(501) { server.addAlbum(networkAlbum("al$it", songs = 1)) }

        synchronizer().sync(SERVER_ID)

        assertThat(
            server.albumListRequests.map {
                it.second to it.third
            },
        ).containsExactly(500 to 0, 500 to 500).inOrder()
        assertThat(db.albumDao().count(SERVER_ID)).isEqualTo(501)
    }

    @Test
    fun `an incremental sync only fetches albums newer than the known ones`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        server.albumRequests.clear()
        server.albumListRequests.clear()

        server.addAlbum(networkAlbum("new2"), newest = true)
        server.addAlbum(networkAlbum("new1"), newest = true)
        clock.now += 60_000
        synchronizer.sync(SERVER_ID)

        assertThat(server.albumListRequests.map { it.first }.distinct()).containsExactly(AlbumListType.Newest)
        assertThat(server.albumRequests).containsExactly("new1", "new2")
        assertThat(db.albumDao().ids(SERVER_ID)).containsExactly("al1", "al2", "new1", "new2")
        assertThat(db.syncMetadataDao().get(SERVER_ID)!!.lastSyncAt).isEqualTo(clock.now)
    }

    @Test
    fun `unchanged artists are not rewritten when the server returns an empty index`() = runTest {
        seedLibrary()
        server.honorIfModifiedSince = true
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)

        clock.now += 60_000
        synchronizer.sync(SERVER_ID)

        assertThat(server.artistRequests).containsExactly(null, server.artistsLastModified).inOrder()
        assertThat(db.artistDao().ids(SERVER_ID)).containsExactly("ar1", "ar2")
    }

    @Test
    fun `changed artists are replaced and removed artists deleted`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)

        server.artists = listOf(networkArtist("ar1", "Radiohead"), networkArtist("ar3", "Portishead"))
        server.artistsLastModified += 1
        clock.now += 60_000
        synchronizer.sync(SERVER_ID)

        assertThat(db.artistDao().ids(SERVER_ID)).containsExactly("ar1", "ar3")
    }

    @Test
    fun `a full sync removes albums, songs, and playlists deleted on the server`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)

        server.albums.remove("al1")
        server.addAlbum(networkAlbum("al2", artistId = "ar2", name = "Homogenic", songs = 2))
        server.playlists.clear()
        synchronizer.sync(SERVER_ID, fullRefresh = true)

        assertThat(db.albumDao().ids(SERVER_ID)).containsExactly("al2")
        assertThat(songIds("al1")).isEmpty()
        assertThat(songIds("al2")).containsExactly("al2-s1", "al2-s2")
        assertThat(db.playlistDao().observeAll(SERVER_ID).first()).isEmpty()
    }

    @Test
    fun `a stale library gets a full sync`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        server.albumListRequests.clear()

        clock.now += LibrarySynchronizer.FULL_SYNC_MAX_AGE_MILLIS + 1
        synchronizer.sync(SERVER_ID)

        assertThat(server.albumListRequests.map { it.first }).contains(AlbumListType.AlphabeticalByName)
        assertThat(db.syncMetadataDao().get(SERVER_ID)!!.lastFullSyncAt).isEqualTo(clock.now)
    }

    @Test
    fun `only playlists whose changed time moved are refetched`() = runTest {
        seedLibrary()
        server.playlists["p2"] = NetworkPlaylist(id = "p2", name = "Other", changed = "2024-01-01T00:00:00Z")
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        server.playlistRequests.clear()

        server.playlists["p2"] = server.playlists.getValue("p2").copy(
            changed = "2024-02-01T00:00:00Z",
            entry = listOf(networkSong("al1-s1", "al1")),
        )
        clock.now += 60_000
        synchronizer.sync(SERVER_ID)

        assertThat(server.playlistRequests).containsExactly("p2")
        assertThat(db.playlistDao().observeSongs(SERVER_ID, "p2").first().map { it.id }).containsExactly("al1-s1")
    }

    @Test
    fun `a playlist without a changed time is always refetched`() = runTest {
        server.playlists["p"] = NetworkPlaylist(id = "p", name = "No timestamps")
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        server.playlistRequests.clear()

        server.playlists["p"] =
            NetworkPlaylist(id = "p", name = "No timestamps", entry = listOf(networkSong("x", "al")))
        clock.now += 60_000
        synchronizer.sync(SERVER_ID)

        assertThat(server.playlistRequests).containsExactly("p")
        assertThat(db.playlistDao().observeSongs(SERVER_ID, "p").first().map { it.id }).containsExactly("x")
    }

    @Test
    fun `an album deleted between listing and fetching does not fail the sync`() = runTest {
        seedLibrary()
        server.addAlbum(networkAlbum("ghost"))
        server.missingOnFetch += "ghost"

        synchronizer().sync(SERVER_ID)

        assertThat(db.albumDao().ids(SERVER_ID)).containsExactly("al1", "al2")
        assertThat(songIds("al1")).hasSize(2)
    }

    @Test
    fun `an incremental sync counts new albums without a total`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        server.addAlbum(networkAlbum("new2"), newest = true)
        server.addAlbum(networkAlbum("new1"), newest = true)
        clock.now += 60_000
        val reported = mutableListOf<SyncProgress.Running>()

        synchronizer.sync(SERVER_ID) { reported += it }

        // Two new albums in a large library must not read as "0 / 2 albums".
        val albums = reported.filter { it.phase == SyncPhase.Albums }
        assertThat(albums.map { it.total }.distinct()).containsExactly(0)
        assertThat(albums.last()).isEqualTo(SyncProgress.Running(SyncPhase.Albums, 2, 0))
    }

    private suspend fun pin(kind: PinKind, id: String) = db.downloadDao().upsertPin(
        PinEntity(SERVER_ID, kind, id, name = id, coverArtId = null, createdAt = 1),
    )

    private suspend fun downloaded(vararg songIds: String) = songIds.forEach {
        db.downloadDao().upsert(DownloadEntity(SERVER_ID, it, DownloadState.Completed, updatedAt = 1))
    }

    /** The songs the pins keep on the device; the files of any others are deleted. */
    private suspend fun pinnedSongs() = db.downloadDao().pinMembership(SERVER_ID).map { it.songId }

    @Test
    fun `an empty listing deletes nothing and does not count as a full sync`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        val firstSync = clock.now
        pin(PinKind.Album, "al1")
        pin(PinKind.Playlist, "p1")
        val (artists, albums) = server.artists to server.albums.toMap()

        server.artists = emptyList()
        server.albums.clear()
        server.genres = emptyList()
        server.playlists.clear()
        clock.now += LibrarySynchronizer.FULL_SYNC_MAX_AGE_MILLIS + 1
        synchronizer.sync(SERVER_ID)

        assertThat(db.artistDao().ids(SERVER_ID)).containsExactly("ar1", "ar2")
        assertThat(db.albumDao().ids(SERVER_ID)).containsExactly("al1", "al2")
        assertThat(db.genreDao().observeAll(SERVER_ID).first()).hasSize(1)
        assertThat(pinnedSongs()).containsExactly("al1-s1", "al1-s2", "al2-s1", "al1-s2")
        assertThat(db.syncMetadataDao().get(SERVER_ID)!!.lastFullSyncAt).isEqualTo(firstSync)

        // The music is back, but for one album: the next sync is still due to be a full one.
        server.artists = artists
        server.albums += albums - "al2"
        synchronizer.sync(SERVER_ID)

        assertThat(db.albumDao().ids(SERVER_ID)).containsExactly("al1")
        assertThat(db.syncMetadataDao().get(SERVER_ID)!!.lastFullSyncAt).isEqualTo(clock.now)
    }

    @Test
    fun `an album the listing skipped is kept and refreshed`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)

        server.addAlbum(networkAlbum("al1", artistId = "ar1", name = "In Rainbows", songs = 3))
        server.unlisted += "al1"
        synchronizer.sync(SERVER_ID, fullRefresh = true)

        assertThat(db.albumDao().ids(SERVER_ID)).containsExactly("al1", "al2")
        assertThat(songIds("al1")).containsExactly("al1-s1", "al1-s2", "al1-s3").inOrder()
    }

    @Test
    fun `albums whose files the server is missing keep their downloaded songs`() = runTest {
        seedLibrary()
        server.addAlbum(networkAlbum("al3"))
        server.addAlbum(networkAlbum("al4"))
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        downloaded("al1-s1", "al3-s1")

        // al1 and al2 left the listing already; al3 has not yet, because the server is still scanning.
        server.unlisted += listOf("al1", "al2")
        server.withoutSongs += listOf("al1", "al2", "al3")
        synchronizer.sync(SERVER_ID, fullRefresh = true)

        assertThat(db.albumDao().ids(SERVER_ID)).containsExactly("al1", "al3", "al4")
        assertThat(songIds("al1")).containsExactly("al1-s1", "al1-s2")
        assertThat(songIds("al3")).containsExactly("al3-s1", "al3-s2")
        assertThat(db.albumDao().observe(SERVER_ID, "al1").first()!!.songCount).isEqualTo(2)
    }

    @Test
    fun `downloads are kept when most of the library is gone at once`() = runTest {
        seedLibrary()
        server.addAlbum(networkAlbum("al3"))
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        downloaded("al1-s1")

        server.albums.remove("al1")
        server.albums.remove("al2")
        synchronizer.sync(SERVER_ID, fullRefresh = true)

        assertThat(db.albumDao().ids(SERVER_ID)).containsExactly("al1", "al3")
    }

    @Test
    fun `a downloaded album the server confirms is gone is deleted`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        downloaded("al1-s1")

        server.albums.remove("al1")
        synchronizer.sync(SERVER_ID, fullRefresh = true)

        assertThat(db.albumDao().ids(SERVER_ID)).containsExactly("al2")
        assertThat(songIds("al1")).isEmpty()
    }

    @Test
    fun `a full sync cut short after the listing leaves the library as it was`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        val firstSync = clock.now

        server.albums.remove("al1")
        server.onGetAlbum = { throw SubsonicException.Network(IOException("offline")) }
        clock.now += LibrarySynchronizer.FULL_SYNC_MAX_AGE_MILLIS + 1
        runCatching { synchronizer.sync(SERVER_ID) }

        assertThat(songIds("al1")).hasSize(2)
        assertThat(songIds("al2")).hasSize(3)
        assertThat(db.syncMetadataDao().get(SERVER_ID)!!.lastFullSyncAt).isEqualTo(firstSync)
    }

    @Test
    fun `a song moved to another album is there throughout the sync`() = runTest {
        server.artists = listOf(networkArtist("ar1"))
        server.addAlbum(networkAlbum("a", name = "a", songs = 2))
        // Enough albums to put "z" in a later batch than "a".
        repeat(LibrarySynchronizer.WRITE_BATCH_SIZE) { server.addAlbum(networkAlbum("m$it", name = "m$it", songs = 1)) }
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        pin(PinKind.Artist, "ar1")

        server.addAlbum(networkAlbum("a", name = "a", songs = 1))
        server.addAlbum(networkAlbum("z", name = "z").copy(song = listOf(networkSong("a-s2", "z"))))
        var pinnedMeanwhile = false
        server.onGetAlbum = { if (it == "z") pinnedMeanwhile = "a-s2" in pinnedSongs() }
        synchronizer.sync(SERVER_ID, fullRefresh = true)

        assertThat(pinnedMeanwhile).isTrue()
        assertThat(songIds("a")).containsExactly("a-s1")
        assertThat(songIds("z")).containsExactly("a-s2")
    }

    @Test
    fun `an artist with downloaded songs is kept when the index leaves them out`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        downloaded("al1-s1")

        server.artists = listOf(networkArtist("ar3"))
        server.artistsLastModified += 1
        synchronizer.sync(SERVER_ID)

        assertThat(db.artistDao().ids(SERVER_ID)).containsExactly("ar1", "ar3")
    }

    @Test
    fun `new albums missed by an incremental sync cut short are fetched by the next one`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        val added = LibrarySynchronizer.WRITE_BATCH_SIZE + 10
        repeat(added) { server.addAlbum(networkAlbum("new$it", songs = 1), newest = true) }
        server.albumRequests.clear()
        server.onGetAlbum = {
            if (server.albumRequests.size > LibrarySynchronizer.WRITE_BATCH_SIZE) {
                throw SubsonicException.Network(IOException("offline"))
            }
        }
        runCatching { synchronizer.sync(SERVER_ID) }

        server.onGetAlbum = null
        synchronizer.sync(SERVER_ID)

        assertThat(db.albumDao().count(SERVER_ID)).isEqualTo(2 + added)
    }

    @Test
    fun `a playlist the listing skipped is kept, and one deleted on the server is not`() = runTest {
        seedLibrary()
        server.playlists["p2"] = NetworkPlaylist(id = "p2", name = "Other", changed = "2024-01-01T00:00:00Z")
        server.playlists["p3"] = NetworkPlaylist(id = "p3", name = "Third", changed = "2024-01-01T00:00:00Z")
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        pin(PinKind.Playlist, "p1")

        server.unlisted += "p1"
        server.playlists.remove("p2")
        synchronizer.syncPlaylists(SERVER_ID)

        assertThat(db.playlistDao().getAll(SERVER_ID).map { it.id }).containsExactly("p1", "p3")
        assertThat(pinnedSongs()).containsExactly("al2-s1", "al1-s2")
    }

    @Test
    fun `a playlist whose files the server is missing keeps its songs, and an emptied one does not`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        pin(PinKind.Playlist, "p1")

        server.playlists["p1"] = server.playlists.getValue("p1").copy(changed = "2024-02-01T00:00:00Z", songCount = 2)
        server.withoutSongs += "p1"
        synchronizer.syncPlaylists(SERVER_ID)
        assertThat(pinnedSongs()).containsExactly("al2-s1", "al1-s2")

        server.playlists["p1"] = server.playlists.getValue("p1").copy(songCount = 0, entry = emptyList())
        synchronizer.syncPlaylists(SERVER_ID)
        assertThat(pinnedSongs()).isEmpty()
    }

    @Test
    fun `an album or playlist sent with only some of its songs keeps the downloaded ones`() = runTest {
        seedLibrary()
        val synchronizer = synchronizer()
        synchronizer.sync(SERVER_ID)
        downloaded("al1-s2")
        pin(PinKind.Playlist, "p1")
        val album = server.albums.getValue("al1")
        val playlist = server.playlists.getValue("p1").copy(songCount = 2)
        server.playlists["p1"] = playlist.copy(changed = "2024-02-01T00:00:00Z")
        synchronizer.syncPlaylists(SERVER_ID)

        // The files of al1-s2 are missing: the server counts it, but leaves it out.
        server.albums["al1"] = album.copy(song = album.song.filterNot { it.id == "al1-s2" })
        val short = playlist.entry.filterNot { it.id == "al1-s2" }
        server.playlists["p1"] = playlist.copy(changed = "2024-03-01T00:00:00Z", entry = short)
        synchronizer.sync(SERVER_ID, fullRefresh = true)
        assertThat(songIds("al1")).containsExactly("al1-s1", "al1-s2")
        assertThat(pinnedSongs()).containsExactly("al2-s1", "al1-s2")

        // An edit elsewhere changes the count while the file is still missing: one song more, one less.
        val edited = short + server.albums.getValue("al1").song
        server.playlists["p1"] = playlist.copy(changed = "2024-03-02T00:00:00Z", entry = edited, songCount = 3)
        synchronizer.syncPlaylists(SERVER_ID)
        assertThat(pinnedSongs()).containsExactly("al2-s1", "al1-s1", "al1-s2")
        server.playlists["p1"] = playlist.copy(changed = "2024-03-03T00:00:00Z", entry = edited - short.toSet())
        synchronizer.syncPlaylists(SERVER_ID)
        assertThat(pinnedSongs()).containsExactly("al1-s1", "al1-s2")

        // Taken off both on the server: it counts one less.
        server.albums["al1"] = server.albums.getValue("al1").copy(songCount = 1)
        server.playlists["p1"] = playlist.copy(changed = "2024-04-01T00:00:00Z", entry = short, songCount = 1)
        synchronizer.sync(SERVER_ID, fullRefresh = true)
        assertThat(songIds("al1")).containsExactly("al1-s1")
        assertThat(pinnedSongs()).containsExactly("al2-s1")
    }
}
