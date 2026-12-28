package com.quantumff.segue.core.data.download

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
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
import com.quantumff.segue.core.data.testing.inMemoryDatabase
import com.quantumff.segue.core.database.model.DownloadEntity
import com.quantumff.segue.core.datastore.DownloadPreferencesDataSource
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.testing.repository.FakeServerCapabilitiesRepository
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The worker draining the queue against a real HTTP server that has trouble with some songs, or altogether. */
@RunWith(RobolectricTestRunner::class)
class DownloadWorkerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val db = inMemoryDatabase()
    private val dao = db.downloadDao()
    private val client = FakeSubsonicClient()
    private val clock = FakeClock()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var files: DownloadFiles
    private lateinit var preferences: DownloadPreferencesDataSource

    /** Songs the server answers differently than with audio. */
    private val answers = ConcurrentHashMap<String, () -> MockResponse>()
    private val run = DownloadRun()
    private var extrasRequests = 0

    @Volatile
    private var freeBytes = Long.MAX_VALUE
    private val requested = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val songId = request.url.pathSegments.last()
                requested += songId
                return answers[songId]?.invoke() ?: audio()
            }
        }
        server.start()
        client.streamBaseUrl = server.url("/stream/").toString()
        files = DownloadFiles(tmp.newFolder("downloads")) { freeBytes }
        preferences = DownloadPreferencesDataSource(
            PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "prefs.preferences_pb") },
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
        db.close()
    }

    private fun audio() = MockResponse.Builder().code(200).setHeader("Content-Type", "audio/flac").body("audio").build()

    private fun status(code: Int) = MockResponse.Builder().code(code).build()

    /** Sends part of the song, then drops the connection. */
    private fun brokenOff() = audio().newBuilder()
        .setHeader("Content-Length", 100)
        .onResponseEnd(SocketEffect.ShutdownConnection)
        .build()

    private suspend fun queue(vararg songIds: String) = dao.insertAll(
        songIds.mapIndexed { index, id ->
            DownloadEntity(SERVER_ID, id, DownloadState.Queued, updatedAt = index.toLong())
        },
    )

    private suspend fun stateOf(songId: String) = dao.get(SERVER_ID, songId)?.state

    private fun worker(attempt: Int = 0): ListenableWorker {
        val clients = FakeClientProvider(client)
        val factory = object : WorkerFactory() {
            override fun createWorker(context: Context, className: String, params: WorkerParameters) = DownloadWorker(
                context = context,
                params = params,
                dao = dao,
                downloader = HttpSongDownloader(clients, db.songDao(), files, Dispatchers.IO),
                files = files,
                progress = DownloadProgressTracker(),
                preferences = preferences,
                clock = clock,
                lyrics = SubsonicLyricsRepository(
                    clients = clients,
                    capabilities = FakeServerCapabilitiesRepository(),
                    lyricsDao = db.lyricsDao(),
                    downloads = dao,
                    transactions = TestTransactionRunner(db),
                    ioDispatcher = Dispatchers.IO,
                ),
                run = run,
                extras = { extrasRequests++ },
            )
        }
        return TestListenableWorkerBuilder<DownloadWorker>(ApplicationProvider.getApplicationContext())
            .setWorkerFactory(factory)
            .setRunAttemptCount(attempt)
            .build()
    }

    private suspend fun run(attempt: Int = 0): Result {
        clock.now += 60_000
        return (worker(attempt) as DownloadWorker).doWork()
    }

    @Test
    fun `a song the server always fails on does not hold up the others`() = runBlocking<Unit> {
        val songs = (1..8).map { "ok$it" }
        queue("bad", *songs.toTypedArray())
        answers["bad"] = { status(500) }

        val result = run()

        songs.forEach { assertThat(stateOf(it)).isEqualTo(DownloadState.Completed) }
        assertThat(stateOf("bad")).isEqualTo(DownloadState.Queued)
        // Covers and lyrics still missing are looked for after every run.
        assertThat(extrasRequests).isEqualTo(1)
        // Tried again with the next attempt, not over and over in this one.
        assertThat(requested.count { it == "bad" }).isEqualTo(1)
        assertThat(result).isEqualTo(Result.retry())
    }

    @Test
    fun `a nearly full device starts no new song until space is freed`() = runBlocking<Unit> {
        queue("a", "b")
        freeBytes = DownloadFiles.RESERVED_BYTES - 1

        assertThat(run()).isEqualTo(Result.success())
        assertThat(requested).isEmpty()
        assertThat(stateOf("a")).isEqualTo(DownloadState.Queued)
        assertThat(run.stopsForSpace.value).isEqualTo(1)

        freeBytes = DownloadFiles.RESERVED_BYTES
        run()
        assertThat(stateOf("a")).isEqualTo(DownloadState.Completed)
        assertThat(stateOf("b")).isEqualTo(DownloadState.Completed)
    }

    @Test
    fun `a device that fills up during a run says that songs wait for space`() = runBlocking<Unit> {
        queue(*(1..8).map { "s$it" }.toTypedArray())
        answers["s1"] = { audio().also { freeBytes = 0 } }

        assertThat(run()).isEqualTo(Result.success())

        assertThat(dao.queuedCount()).isGreaterThan(0)
        assertThat(run.stopsForSpace.value).isEqualTo(1)
    }

    @Test
    fun `a song that breaks off does not hold up the others`() = runBlocking<Unit> {
        val songs = (1..8).map { "ok$it" }
        queue("bad", *songs.toTypedArray())
        answers["bad"] = ::brokenOff

        run()

        songs.forEach { assertThat(stateOf(it)).isEqualTo(DownloadState.Completed) }
        assertThat(stateOf("bad")).isEqualTo(DownloadState.Queued)
    }

    @Test
    fun `a song's own trouble fails it after ten attempts and ends the work`() = runBlocking<Unit> {
        queue("bad")
        answers["bad"] = { status(500) }

        repeat(9) { assertThat(run(attempt = 0)).isEqualTo(Result.retry()) }
        val last = run(attempt = 0)

        assertThat(last).isEqualTo(Result.success())
        assertThat(stateOf("bad")).isEqualTo(DownloadState.Failed)
        assertThat(requested).hasSize(10)
    }

    @Test
    fun `a server that is out stops the run and is never held against the songs`() = runBlocking<Unit> {
        val songs = (1..20).map { "s$it" }.toTypedArray()
        queue(*songs)
        songs.forEach { answers[it] = { status(503) } }

        repeat(15) { attempt -> assertThat(run(attempt)).isEqualTo(Result.retry()) }

        songs.forEach { assertThat(stateOf(it)).isEqualTo(DownloadState.Queued) }
        // At most the songs under way together in each run.
        assertThat(requested.size).isAtMost(15 * 3)
        answers.clear()
        assertThat(run(attempt = 15)).isEqualTo(Result.success())
        songs.forEach { assertThat(stateOf(it)).isEqualTo(DownloadState.Completed) }
    }

    @Test
    fun `an unreachable server leaves every song queued however long it lasts`() = runBlocking<Unit> {
        queue("a", "b")
        server.close()

        repeat(12) { attempt -> assertThat(run(attempt)).isEqualTo(Result.retry()) }

        assertThat(stateOf("a")).isEqualTo(DownloadState.Queued)
        assertThat(stateOf("b")).isEqualTo(DownloadState.Queued)
    }

    @Test
    fun `songs cut off when the server goes out are not blamed for it`() = runBlocking<Unit> {
        queue("cut", "out")
        answers["cut"] = ::brokenOff
        answers["out"] = { status(503) }

        repeat(12) { attempt -> assertThat(run(attempt)).isEqualTo(Result.retry()) }

        assertThat(stateOf("cut")).isEqualTo(DownloadState.Queued)
    }

    @Test
    fun `a server that fails every song stops the run early`() = runBlocking<Unit> {
        val songs = (1..100).map { "s$it" }.toTypedArray()
        queue(*songs)
        songs.forEach { answers[it] = { status(500) } }

        assertThat(run()).isEqualTo(Result.retry())

        assertThat(requested.size).isAtMost(15)
    }

    @Test
    fun `a request during a run that ends in trouble is not left to the backoff`() = runBlocking<Unit> {
        queue("a")
        answers["a"] = {
            run.ask()
            status(503)
        }

        // The work appended for the request starts once this one succeeds.
        assertThat(run()).isEqualTo(Result.success())

        answers["a"] = { status(503) }
        assertThat(run()).isEqualTo(Result.retry())
    }

    @Test
    fun `a song paused and resumed while it downloads is not started twice`() = runBlocking<Unit> {
        queue("a", "b")
        answers["a"] = {
            runBlocking {
                dao.transition(SERVER_ID, listOf("a"), listOf(DownloadState.Downloading), DownloadState.Paused, 1)
                dao.transition(SERVER_ID, listOf("a"), listOf(DownloadState.Paused), DownloadState.Queued, 1)
                // Time for the other downloaders to look for work.
                delay(500)
            }
            audio()
        }

        assertThat(run()).isEqualTo(Result.success())

        assertThat(requested.count { it == "a" }).isEqualTo(1)
        assertThat(stateOf("a")).isEqualTo(DownloadState.Completed)
    }

    @Test
    fun `a stopped worker lets go of a stalled download and its successor finishes it`() = runBlocking<Unit> {
        queue("a")
        answers["a"] = { audio().newBuilder().headersDelay(20, TimeUnit.SECONDS).build() }
        val stalled = launch(Dispatchers.Default) { run() }
        while (requested.isEmpty()) delay(10)
        answers.clear()

        withTimeout(5_000) {
            stalled.cancel()
            assertThat(run()).isEqualTo(Result.success())
        }

        assertThat(stateOf("a")).isEqualTo(DownloadState.Completed)
    }
}
