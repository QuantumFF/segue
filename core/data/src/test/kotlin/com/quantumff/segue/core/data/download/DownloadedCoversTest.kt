package com.quantumff.segue.core.data.download

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.createBitmap
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.repository.SubsonicLyricsRepository
import com.quantumff.segue.core.data.testing.FakeClientProvider
import com.quantumff.segue.core.data.testing.FakeClock
import com.quantumff.segue.core.data.testing.FakeSubsonicClient
import com.quantumff.segue.core.data.testing.SERVER_ID
import com.quantumff.segue.core.data.testing.TestTransactionRunner
import com.quantumff.segue.core.data.testing.downloadedCovers
import com.quantumff.segue.core.data.testing.inMemoryDatabase
import com.quantumff.segue.core.database.model.AlbumArtistCrossRef
import com.quantumff.segue.core.database.model.AlbumEntity
import com.quantumff.segue.core.database.model.ArtistEntity
import com.quantumff.segue.core.database.model.DownloadEntity
import com.quantumff.segue.core.database.model.PlaylistEntity
import com.quantumff.segue.core.database.model.SongEntity
import com.quantumff.segue.core.datastore.DownloadPreferencesDataSource
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.ServerCapabilities
import com.quantumff.segue.core.network.SubsonicException
import com.quantumff.segue.core.testing.repository.FakeAlbumRepository
import com.quantumff.segue.core.testing.repository.FakeArtistRepository
import com.quantumff.segue.core.testing.repository.FakePlaylistRepository
import com.quantumff.segue.core.testing.repository.FakeServerCapabilitiesRepository
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Covers kept with downloads: fetched from a real HTTP server for what is downloaded, found again
 * offline whatever cover ID a screen asks for, and deleted with the last download that shows them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DownloadedCoversTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** By width. */
    private val pictures = listOf(PICTURE_WIDTH, OTHER_WIDTH).associateWith { width ->
        val png = ByteArrayOutputStream()
        createBitmap(width, width).compress(Bitmap.CompressFormat.PNG, 100, png)
        png.toByteArray()
    }

    private val server = MockWebServer()
    private val db = inMemoryDatabase()
    private val dao = db.downloadDao()
    private val client = FakeSubsonicClient()
    private val clients = FakeClientProvider(client)
    private val clock = FakeClock(System.currentTimeMillis())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val capabilities = FakeServerCapabilitiesRepository()
    private lateinit var files: DownloadFiles
    private lateinit var covers: DownloadedCovers

    /** Covers the server answers with something other than a picture [PICTURE_WIDTH] wide. */
    private val answers = ConcurrentHashMap<String, () -> MockResponse>()
    private val requested = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        // Robolectric's decoder must be used on the test's own thread first, or it aborts the process.
        val warmUp = tmp.newFile().apply { writeBytes(pictures.getValue(PICTURE_WIDTH)) }
        assertThat(BitmapFactory.decodeFile(warmUp.path).width).isEqualTo(PICTURE_WIDTH)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val coverArtId = request.url.pathSegments.last()
                requested += coverArtId
                assertThat(request.url.queryParameter("size")).isEqualTo("1024")
                return answers[coverArtId]?.invoke() ?: picture(PICTURE_WIDTH)
            }
        }
        server.start()
        client.coverBaseUrl = server.url("/rest/").toString()
        files = DownloadFiles(tmp.newFolder("downloads"))
        covers = downloadedCovers(db, files, clients, clock)
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
        db.close()
    }

    private fun picture(width: Int) = MockResponse.Builder()
        .setHeader("Content-Type", "image/png")
        .body(Buffer().write(pictures.getValue(width)))
        .build()

    private fun status(code: Int, message: String = "") =
        MockResponse.Builder().status("HTTP/1.1 $code $message").build()

    private fun lyrics() = SubsonicLyricsRepository(
        clients = clients,
        capabilities = capabilities,
        lyricsDao = db.lyricsDao(),
        downloads = dao,
        transactions = TestTransactionRunner(db),
        ioDispatcher = Dispatchers.IO,
    )

    private fun extras() = DownloadExtras(dao, covers, lyrics())

    private fun repository() = OfflineDownloadRepository(
        clients = clients,
        dao = dao,
        lyrics = db.lyricsDao(),
        covers = covers,
        files = files,
        progress = DownloadProgressTracker(),
        scheduler = { _, _ -> },
        extras = {},
        preferenceSource = DownloadPreferencesDataSource(
            PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "prefs.preferences_pb") },
        ),
        albums = FakeAlbumRepository(),
        artists = FakeArtistRepository(),
        playlists = FakePlaylistRepository(),
        clock = clock,
        scope = scope,
        ioDispatcher = Dispatchers.IO,
    )

    /** Two songs of an album, each with a cover of its own as on Navidrome, and a playlist with one. */
    private suspend fun library(albumCover: String? = "al-a_100") {
        db.artistDao().upsertAll(
            listOf("singer", "band", "guest").map { ArtistEntity(SERVER_ID, it, it, it, coverArtId = "ar-${it}_0") },
        )
        db.albumDao().upsertAll(
            listOf(AlbumEntity(SERVER_ID, "a", "Album", "album", artistId = "band", coverArtId = albumCover)),
        )
        db.albumDao().replaceAlbumArtists(
            SERVER_ID,
            listOf("a"),
            listOf(AlbumArtistCrossRef(SERVER_ID, "a", "guest", 1)),
        )
        db.songDao().upsertAll(
            listOf("one", "two").map {
                SongEntity(SERVER_ID, it, it, it, albumId = "a", artistId = "singer", coverArtId = "mf-${it}_5")
            },
        )
        db.playlistDao().replacePlaylist(
            PlaylistEntity(SERVER_ID, "p", "Mix", coverArtId = "pl-p_7"),
            listOf("one"),
        )
    }

    private suspend fun downloaded(vararg songIds: String) = songIds.forEach {
        dao.upsert(DownloadEntity(SERVER_ID, it, DownloadState.Completed, 5, 5, "/f/$it", updatedAt = 1))
    }

    private suspend fun widthOf(coverArtId: String): Int? =
        covers.find(coverArtId)?.let { BitmapFactory.decodeFile(it.path).width }

    @Test
    fun `an existing download gets its album's and artists' covers, not one per song`() = runBlocking<Unit> {
        library()
        downloaded("one", "two")

        assertThat(extras().isAnyMissing()).isTrue()
        assertThat(extras().keepMissing()).isEqualTo(DownloadExtras.Outcome.Complete)

        assertThat(requested).containsExactly("al-a_100", "ar-band_0", "ar-singer_0", "ar-guest_0")
        assertThat(extras().isAnyMissing()).isFalse()
        extras().keepMissing()
        assertThat(requested).hasSize(4)
    }

    @Test
    fun `offline a song's own cover falls back to its album's, whatever became of its ID`() = runBlocking<Unit> {
        library()
        downloaded("one")
        extras().keepMissing()
        server.close()

        // The song's own, one from an older queue, a song's of the album that is not downloaded, and the album's.
        listOf("mf-one_5", "mf-one_1", "mf-two_5", "al-a_100", "al-a_0").forEach {
            assertThat(widthOf(it)).isEqualTo(PICTURE_WIDTH)
        }
        assertThat(covers.find("mf-other_5")).isNull()
        assertThat(covers.find("al-other_5")).isNull()
    }

    @Test
    fun `cover IDs of other servers find the album's cover too`() = runBlocking<Unit> {
        db.albumDao().upsertAll(listOf(AlbumEntity(SERVER_ID, "a", "Album", "album", coverArtId = "cover-a")))
        db.songDao().upsertAll(listOf(SongEntity(SERVER_ID, "one", "x", "x", albumId = "a", coverArtId = "cover-one")))
        downloaded("one")
        extras().keepMissing()

        assertThat(requested).containsExactly("cover-a")
        assertThat(covers.find("cover-one")).isNotNull()
        // What a song without a cover of its own carries.
        assertThat(covers.find("a")).isNotNull()
    }

    @Test
    fun `a song keeps its own cover where the album has none`() = runBlocking<Unit> {
        library(albumCover = null)
        downloaded("one")
        extras().keepMissing()

        assertThat(requested).contains("mf-one_5")
        assertThat(covers.find("mf-one_5")).isNotNull()
    }

    @Test
    fun `after a sync replaced a cover ID the old cover shows until the new one is there`() = runBlocking<Unit> {
        library()
        downloaded("one")
        extras().keepMissing()

        library(albumCover = "al-a_200")
        answers["al-a_200"] = { status(500) }
        extras().keepMissing()
        assertThat(widthOf("al-a_200")).isEqualTo(PICTURE_WIDTH)

        answers["al-a_200"] = { picture(OTHER_WIDTH) }
        assertThat(covers.missing(SERVER_ID)).containsExactly("al-a_200")
        extras().keepMissing()

        assertThat(widthOf("al-a_200")).isEqualTo(OTHER_WIDTH)
        assertThat(widthOf("al-a_100")).isEqualTo(OTHER_WIDTH)
        assertThat(covers.missing(SERVER_ID)).isEmpty()
    }

    @Test
    fun `a page or an error in the cover's place is never kept and is tried again`() = runBlocking<Unit> {
        library()
        downloaded("one")
        answers["al-a_100"] = { MockResponse.Builder().body("<html>Sign in</html>").build() }
        answers["ar-band_0"] = { status(404) }
        client.pingError = SubsonicException.Network(IOException("only the proxy is there"))

        assertThat(extras().keepMissing()).isEqualTo(DownloadExtras.Outcome.SomeFailed)

        assertThat(covers.find("al-a_100")).isNull()
        assertThat(covers.missing(SERVER_ID)).containsExactly("al-a_100", "ar-band_0")
        assertThat(files.coversDirectory(SERVER_ID).walk().filter { it.name.endsWith(".part") }.toList()).isEmpty()
    }

    @Test
    fun `a cover the server does not have is not asked for again until a month later`() = runBlocking<Unit> {
        library()
        downloaded("one")
        // As CoverArtResponseInterceptor hands on Subsonic's "not found".
        answers["al-a_100"] = { status(502, "Subsonic error 70: Artwork not found") }
        answers["ar-band_0"] = { status(404) }

        assertThat(extras().keepMissing()).isEqualTo(DownloadExtras.Outcome.Complete)

        assertThat(extras().isAnyMissing()).isFalse()
        assertThat(covers.find("al-a_100")).isNull()
        clock.now += 31L * 24 * 60 * 60 * 1000
        assertThat(covers.missing(SERVER_ID)).containsExactly("al-a_100", "ar-band_0")
    }

    @Test
    fun `a pass stops when nothing works any more`() = runBlocking<Unit> {
        val ids = (1..60).map { "x$it" }
        db.albumDao().upsertAll(ids.map { AlbumEntity(SERVER_ID, it, it, it, coverArtId = "al-${it}_1") })
        db.songDao().upsertAll(ids.map { SongEntity(SERVER_ID, it, it, it, albumId = it) })
        downloaded(*ids.toTypedArray())
        ids.forEach { answers["al-${it}_1"] = { status(503) } }

        assertThat(extras().keepMissing()).isEqualTo(DownloadExtras.Outcome.Out)

        assertThat(requested.size).isAtMost(DownloadExtras.MAX_FAILURES_IN_A_ROW + 2)
    }

    @Test
    fun `the work gives up on a cover with trouble of its own, but waits out an outage`() = runBlocking<Unit> {
        library()
        downloaded("one")
        answers["al-a_100"] = { status(500) }

        assertThat(work(attempt = 0)).isEqualTo(Result.retry())
        assertThat(work(attempt = 3)).isEqualTo(Result.success())

        val ids = (1..20).map { "x$it" }
        db.albumDao().upsertAll(ids.map { AlbumEntity(SERVER_ID, it, it, it, coverArtId = "al-${it}_1") })
        db.songDao().upsertAll(ids.map { SongEntity(SERVER_ID, it, it, it, albumId = it) })
        downloaded(*ids.toTypedArray())
        server.close()
        assertThat(work(attempt = 50)).isEqualTo(Result.retry())
    }

    private suspend fun work(attempt: Int): Result {
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ) = DownloadExtrasWorker(appContext, workerParameters, extras())
        }
        return TestListenableWorkerBuilder<DownloadExtrasWorker>(ApplicationProvider.getApplicationContext())
            .setWorkerFactory(factory)
            .setRunAttemptCount(attempt)
            .build()
            .doWork()
    }

    @Test
    fun `the lyrics of existing downloads are kept in the same pass`() = runBlocking<Unit> {
        library()
        downloaded("one", "two")
        capabilities.byServer[SERVER_ID] = ServerCapabilities.Unknown.copy(
            openSubsonic = true,
            extensions = persistentMapOf(ServerCapabilities.SONG_LYRICS to persistentListOf(1)),
        )

        extras().keepMissing()

        assertThat(client.lyricsRequests).containsExactly("one", "two")
        assertThat(db.lyricsDao().get(SERVER_ID, "one")).isNotNull()
        assertThat(extras().isAnyMissing()).isFalse()
    }

    @Test
    fun `lyrics are kept even when no cover works`() = runBlocking<Unit> {
        library()
        downloaded("one", "two")
        val ids = (1..DownloadExtras.MAX_FAILURES_IN_A_ROW).map { "x$it" }
        db.albumDao().upsertAll(ids.map { AlbumEntity(SERVER_ID, it, it, it, coverArtId = "al-${it}_1") })
        db.songDao().upsertAll(ids.map { SongEntity(SERVER_ID, it, it, it, albumId = it) })
        downloaded(*ids.toTypedArray())
        listOf("al-a_100", "ar-band_0", "ar-singer_0", "ar-guest_0").forEach { answers[it] = { status(500) } }
        ids.forEach { answers["al-${it}_1"] = { status(500) } }
        capabilities.byServer[SERVER_ID] = ServerCapabilities.Unknown.copy(
            openSubsonic = true,
            extensions = persistentMapOf(ServerCapabilities.SONG_LYRICS to persistentListOf(1)),
        )

        extras().keepMissing()

        assertThat(client.lyricsRequests).containsAtLeast("one", "two")
        assertThat(db.lyricsDao().get(SERVER_ID, "one")).isNotNull()
    }

    @Test
    fun `removing downloads removes the covers nothing downloaded shows any more`() = runBlocking<Unit> {
        library()
        val repository = repository()
        repository.pin(PinTarget(PinKind.Album, "a", "Album", null))
        repository.pin(PinTarget(PinKind.Playlist, "p", "Mix", null))
        extras().keepMissing()
        assertThat(covers.find("pl-p_7")).isNotNull()

        // All of the playlist's songs stay, with the album.
        repository.unpin(PinKind.Playlist, "p")
        assertThat(covers.find("pl-p_7")).isNull()
        assertThat(covers.find("al-a_100")).isNotNull()

        repository.removeAll()
        assertThat(files.coversDirectory(SERVER_ID).list()).isEmpty()
    }

    @Test
    fun `an undoable removal keeps the covers until the Undo has passed`() = runBlocking<Unit> {
        library()
        val repository = repository()
        repository.pin(PinTarget(PinKind.Playlist, "p", "Mix", null))
        extras().keepMissing()

        val undone = checkNotNull(repository.unpinUndoably(PinKind.Playlist, "p"))
        // Another removal meanwhile.
        repository.removeAll()
        assertThat(covers.find("pl-p_7")).isNotNull()
        assertThat(covers.find("al-a_100")).isNotNull()
        undone.undo().join()
        assertThat(covers.missing(SERVER_ID)).isEmpty()

        checkNotNull(repository.unpinUndoably(PinKind.Playlist, "p")).commit().join()

        assertThat(files.coversDirectory(SERVER_ID).list()).isEmpty()
    }

    @Test
    fun `a cover whose download was removed while it was on its way is not kept`() = runBlocking<Unit> {
        library()
        downloaded("one")
        answers["al-a_100"] = {
            runBlocking { dao.delete(SERVER_ID, "one") }
            picture(PICTURE_WIDTH)
        }

        covers.keep(SERVER_ID, "al-a_100")

        assertThat(covers.find("al-a_100")).isNull()
    }

    @Test
    fun `the covers of a signed-out server go with its songs`() = runBlocking<Unit> {
        library()
        downloaded("one")
        extras().keepMissing()

        files.deleteServersExcept(setOf("another"))

        assertThat(covers.find("al-a_100")).isNull()
    }

    private companion object {
        const val PICTURE_WIDTH = 10
        const val OTHER_WIDTH = 20
    }
}
