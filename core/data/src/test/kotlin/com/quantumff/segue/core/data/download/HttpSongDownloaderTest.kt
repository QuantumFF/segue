package com.quantumff.segue.core.data.download

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.testing.FakeClientProvider
import com.quantumff.segue.core.data.testing.FakeSubsonicClient
import com.quantumff.segue.core.data.testing.SERVER_ID
import com.quantumff.segue.core.data.testing.inMemoryDatabase
import com.quantumff.segue.core.database.model.DownloadEntity
import com.quantumff.segue.core.database.model.SongEntity
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.StreamingQuality
import com.quantumff.segue.core.network.SubsonicException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.Headers
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HttpSongDownloaderTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val db = inMemoryDatabase()
    private val client = FakeSubsonicClient()
    private val row = DownloadEntity(SERVER_ID, "s1", DownloadState.Downloading, updatedAt = 0)
    private lateinit var files: DownloadFiles

    @Before
    fun setUp() {
        server.start()
        client.streamBaseUrl = server.url("/stream/").toString()
        files = DownloadFiles(tmp.newFolder("downloads"))
    }

    @After
    fun tearDown() {
        server.close()
        db.close()
    }

    private fun TestScope.downloader() = HttpSongDownloader(
        clients = FakeClientProvider(client),
        songDao = db.songDao(),
        files = files,
        ioDispatcher = StandardTestDispatcher(testScheduler),
    )

    private fun response(code: Int, body: String, vararg headers: Pair<String, String>) = MockResponse.Builder()
        .code(code)
        .headers(Headers.headersOf(*headers.flatMap { listOf(it.first, it.second) }.toTypedArray()))
        .body(body)
        .build()

    @Test
    fun `an original download is saved under the song's suffix with format raw`() = runTest {
        db.songDao().upsertAll(listOf(SongEntity(SERVER_ID, "s1", "t", "t", suffix = "flac")))
        server.enqueue(response(200, "abcdef", "Content-Type" to "audio/flac"))

        val outcome = downloader().download(row, StreamingQuality.Original, { _, _ -> }, { true })

        val completed = outcome as DownloadOutcome.Completed
        assertThat(completed.file.name).isEqualTo("s1.flac")
        assertThat(completed.file.readText()).isEqualTo("abcdef")
        assertThat(client.streamRequests.single().third).isEqualTo("raw")
    }

    @Test
    fun `a partial file resumes with a range request`() = runTest {
        val target = files.fileFor(SERVER_ID, "s1", "audio")
        target.parentFile?.mkdirs()
        files.partFileFor(target).writeText("abc")
        server.enqueue(response(206, "def", "Content-Type" to "audio/mpeg", "Content-Range" to "bytes 3-5/6"))

        val outcome = downloader().download(row, StreamingQuality.Original, { _, _ -> }, { true })

        assertThat(server.takeRequest().headers["Range"]).isEqualTo("bytes=3-")
        assertThat((outcome as DownloadOutcome.Completed).file.readText()).isEqualTo("abcdef")
    }

    @Test
    fun `a part that does not say where it belongs restarts the file`() = runTest {
        val target = files.fileFor(SERVER_ID, "s1", "audio")
        target.parentFile?.mkdirs()
        files.partFileFor(target).writeText("abc")
        server.enqueue(response(206, "abcdef", "Content-Type" to "audio/mpeg"))
        server.enqueue(response(200, "abcdef", "Content-Type" to "audio/mpeg"))

        assertThat((download() as DownloadOutcome.Completed).file.readText()).isEqualTo("abcdef")
    }

    @Test
    fun `a part sent for the whole song is not taken for it`() = runTest {
        server.enqueue(response(206, "abc", "Content-Type" to "audio/mpeg"))
        server.enqueue(response(206, "abc", "Content-Type" to "audio/mpeg", "Content-Range" to "bytes 0-2/*"))

        repeat(2) { assertThat(download()).isInstanceOf(DownloadOutcome.Retry::class.java) }
        assertThat(savedSongs()).isEmpty()
    }

    @Test
    fun `a server that ignores the range restarts the file`() = runTest {
        val target = files.fileFor(SERVER_ID, "s1", "128.opus")
        target.parentFile?.mkdirs()
        files.partFileFor(target).writeText("stale")
        server.enqueue(response(200, "fresh", "Content-Type" to "audio/ogg"))

        val outcome = downloader().download(row, StreamingQuality(128, "opus"), { _, _ -> }, { true })

        assertThat((outcome as DownloadOutcome.Completed).file.readText()).isEqualTo("fresh")
        assertThat(client.streamRequests.single()).isEqualTo(Triple("s1", 128, "opus"))
    }

    @Test
    fun `a song the server does not have fails and a server error retries`() = runTest {
        server.enqueue(
            response(
                200,
                """{"subsonic-response":{"status":"failed","error":{"code":70,"message":"not found"}}}""",
                "Content-Type" to "application/json",
            ),
        )
        server.enqueue(response(503, "busy"))

        val refused = downloader().download(row, StreamingQuality.Original, { _, _ -> }, { true })
        val busy = downloader().download(row, StreamingQuality.Original, { _, _ -> }, { true })

        assertThat(refused).isInstanceOf(DownloadOutcome.Failed::class.java)
        assertThat(busy).isInstanceOf(DownloadOutcome.Retry::class.java)
    }

    @Test
    fun `a download no longer wanted stops and keeps its partial file`() = runTest {
        server.enqueue(response(200, "x".repeat(2 * 1024 * 1024), "Content-Type" to "audio/mpeg"))

        val outcome = downloader().download(row, StreamingQuality.Original, { _, _ -> }, { false })

        assertThat(outcome).isEqualTo(DownloadOutcome.Stopped)
        assertThat(files.partFileFor(files.fileFor(SERVER_ID, "s1", "audio")).length()).isGreaterThan(0L)
    }

    private suspend fun TestScope.download(quality: StreamingQuality = StreamingQuality.Original) =
        downloader().download(row, quality, { _, _ -> }, { true })

    /** Answers [sent] and drops the connection, though the headers promise [length] bytes. */
    private fun cutOff(sent: String, length: Int, vararg headers: Pair<String, String>) =
        response(200, sent, "Content-Type" to "audio/flac", *headers).newBuilder()
            .setHeader("Content-Length", length)
            .onResponseEnd(SocketEffect.ShutdownConnection)
            .build()

    private fun partOf(extension: String) = files.partFileFor(files.fileFor(SERVER_ID, "s1", extension))

    private fun savedSongs() = files.serverDirectory(SERVER_ID).listFiles().orEmpty()
        .filterNot { it.name.contains(DownloadFiles.PART_SUFFIX) }

    @Test
    fun `a timed out or throttled request is tried again`() = runTest {
        server.enqueue(response(408, ""))
        server.enqueue(response(429, "slow down"))

        assertThat(download()).isInstanceOf(DownloadOutcome.Retry::class.java)
        assertThat(download()).isInstanceOf(DownloadOutcome.Retry::class.java)
    }

    @Test
    fun `a login page is never saved as the song`() = runTest {
        val page = "\n<!DOCTYPE html><html><body>Sign in to Hotel Wi-Fi</body></html>"
        server.enqueue(response(200, page, "Content-Type" to "text/html; charset=utf-8"))
        server.enqueue(response(200, page, "Content-Type" to "Text/HTML"))
        server.enqueue(response(200, page, "Content-Type" to "application/xhtml+xml"))
        server.enqueue(response(200, page))
        server.enqueue(response(200, page, "Content-Type" to "application/octet-stream"))
        server.enqueue(response(200, "Please sign in", "Content-Type" to "text/plain"))
        server.enqueue(response(200, "Please sign in"))
        server.enqueue(response(200, "Please sign in", "Content-Type" to "application/octet-stream"))

        repeat(8) { assertThat(download()).isInstanceOf(DownloadOutcome.Retry::class.java) }

        assertThat(savedSongs()).isEmpty()
    }

    @Test
    fun `a login page leaves the partial file for later`() = runTest {
        server.enqueue(cutOff("abc", length = 6))
        server.enqueue(response(200, "<html>Sign in</html>", "Content-Type" to "text/html"))
        download()

        download()

        assertThat(partOf("audio").readText()).isEqualTo("abc")
    }

    @Test
    fun `a subsonic error without a telling type is not saved`() = runTest {
        val xml = """<?xml version="1.0"?><subsonic-response><error code="70" message="gone"/></subsonic-response>"""
        server.enqueue(response(200, xml, "Content-Type" to "application/octet-stream"))
        server.enqueue(response(200, """{"subsonic-response":{"error":{"code": 70}}}"""))

        repeat(2) { assertThat(download()).isInstanceOf(DownloadOutcome.Failed::class.java) }
        assertThat(savedSongs()).isEmpty()
    }

    private suspend fun TestScope.troubleWith(answer: MockResponse): DownloadOutcome.Trouble {
        server.enqueue(answer)
        return (download() as DownloadOutcome.Retry).trouble
    }

    @Test
    fun `a busy server or a rejected login does not fail the song`() = runTest {
        fun error(code: Int) = response(200, """{"subsonic-response":{"error":{"code":$code}}}""")

        assertThat(troubleWith(error(0))).isEqualTo(DownloadOutcome.Trouble.ThisSong)
        assertThat(troubleWith(error(40))).isEqualTo(DownloadOutcome.Trouble.Everything)
    }

    @Test
    fun `an HTTP error is about the song only while the server itself answers`() = runTest {
        assertThat(troubleWith(response(500, ""))).isEqualTo(DownloadOutcome.Trouble.ThisSong)
        assertThat(troubleWith(response(403, ""))).isEqualTo(DownloadOutcome.Trouble.ThisSong)
        server.enqueue(response(404, ""))
        assertThat(download()).isInstanceOf(DownloadOutcome.Failed::class.java)

        // A proxy whose server was stopped, or that wants a login.
        client.pingError = SubsonicException.Http(404)
        assertThat(troubleWith(response(404, ""))).isEqualTo(DownloadOutcome.Trouble.Everything)
        assertThat(troubleWith(response(500, ""))).isEqualTo(DownloadOutcome.Trouble.Everything)
        assertThat(troubleWith(response(403, ""))).isEqualTo(DownloadOutcome.Trouble.Everything)
    }

    @Test
    fun `audio with a missing or odd type is saved`() = runTest {
        val audio = "ID3\u0004\u0000\u0000audio"
        listOf(null, "application/octet-stream", "video/mp4", "binary", "text/plain").forEach { type ->
            files.deleteSong(SERVER_ID, "s1")
            val headers = listOfNotNull(type?.let { "Content-Type" to it }).toTypedArray()
            server.enqueue(response(200, audio, *headers))

            assertThat((download() as DownloadOutcome.Completed).file.readText()).isEqualTo(audio)
        }
    }

    @Test
    fun `an empty answer is tried again`() = runTest {
        server.enqueue(response(200, "", "Content-Type" to "audio/flac"))

        assertThat(download()).isInstanceOf(DownloadOutcome.Retry::class.java)
        assertThat(savedSongs()).isEmpty()
    }

    @Test
    fun `an empty file left by a power cut is downloaded again`() = runTest {
        files.fileFor(SERVER_ID, "s1", "audio").apply { parentFile?.mkdirs() }.writeText("")
        server.enqueue(response(200, "abc", "Content-Type" to "audio/flac"))

        assertThat((download() as DownloadOutcome.Completed).file.readText()).isEqualTo("abc")
    }

    @Test
    fun `a resumed file is asked for as it was`() = runTest {
        server.enqueue(cutOff("abc", length = 6, "ETag" to "\"v1\""))
        server.enqueue(response(206, "def", "Content-Range" to "bytes 3-5/6", "ETag" to "\"v1\""))
        download()
        server.takeRequest()

        val outcome = download()

        val resumed = server.takeRequest()
        assertThat(resumed.headers["Range"]).isEqualTo("bytes=3-")
        assertThat(resumed.headers["If-Range"]).isEqualTo("\"v1\"")
        assertThat((outcome as DownloadOutcome.Completed).file.readText()).isEqualTo("abcdef")
        assertThat(files.serverDirectory(SERVER_ID).list()).asList().containsExactly("s1.audio")
    }

    @Test
    fun `a file that changed on the server starts over instead of being pieced together`() = runTest {
        server.enqueue(cutOff("abc", length = 6))
        // A server that ignores If-Range: only the size tells.
        server.enqueue(response(206, "4567", "Content-Range" to "bytes 3-6/7"))
        server.enqueue(response(200, "1234567", "Content-Type" to "audio/flac"))
        download()

        val outcome = download()

        assertThat((outcome as DownloadOutcome.Completed).file.readText()).isEqualTo("1234567")
    }

    @Test
    fun `a range that starts elsewhere is not appended`() = runTest {
        server.enqueue(cutOff("abc", length = 6))
        server.enqueue(response(206, "abcdef", "Content-Range" to "bytes 0-5/6"))
        server.enqueue(response(200, "abcdef", "Content-Type" to "audio/flac"))
        download()

        assertThat((download() as DownloadOutcome.Completed).file.readText()).isEqualTo("abcdef")
    }

    @Test
    fun `a range that stops short is not taken for the whole song`() = runTest {
        server.enqueue(cutOff("abc", length = 9))
        server.enqueue(response(206, "def", "Content-Range" to "bytes 3-5/9"))
        download()

        assertThat(download()).isInstanceOf(DownloadOutcome.Retry::class.java)
        assertThat(partOf("audio").readText()).isEqualTo("abcdef")
    }

    @Test
    fun `an unsatisfiable range completes only a whole file`() = runTest {
        partOf("audio").apply { parentFile?.mkdirs() }.writeText("abcdef")
        server.enqueue(response(416, "", "Content-Range" to "bytes */6"))

        assertThat((download() as DownloadOutcome.Completed).file.readText()).isEqualTo("abcdef")

        files.deleteSong(SERVER_ID, "s1")
        partOf("audio").writeText("abcdef")
        server.enqueue(response(416, "", "Content-Range" to "bytes */4"))
        server.enqueue(response(200, "wxyz", "Content-Type" to "audio/flac"))

        assertThat((download() as DownloadOutcome.Completed).file.readText()).isEqualTo("wxyz")

        files.deleteSong(SERVER_ID, "s1")
        partOf("audio").writeText("abcdef")
        server.enqueue(response(416, ""))
        server.enqueue(response(200, "wxyz", "Content-Type" to "audio/flac"))

        assertThat((download() as DownloadOutcome.Completed).file.readText()).isEqualTo("wxyz")
    }

    @Test
    fun `a transcode of unknown length starts over instead of resuming`() = runTest {
        partOf("128.opus").apply { parentFile?.mkdirs() }.writeText("abc")
        server.enqueue(response(200, "abcdef", "Content-Type" to "audio/ogg"))

        val outcome = download(StreamingQuality(128, "opus"))

        assertThat(server.takeRequest().headers["Range"]).isNull()
        assertThat((outcome as DownloadOutcome.Completed).file.readText()).isEqualTo("abcdef")
    }
}
