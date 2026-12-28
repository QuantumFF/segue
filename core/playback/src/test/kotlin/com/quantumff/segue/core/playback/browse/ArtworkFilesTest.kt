package com.quantumff.segue.core.playback.browse

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.image.CoverArtLocation
import com.quantumff.segue.core.data.image.CoverArtUrlResolver
import com.quantumff.segue.core.data.image.KeptCovers
import com.quantumff.segue.core.data.session.ServerCallFactory
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import java.io.File
import java.io.FileNotFoundException
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The images Android Auto gets, with and without the server. */
class ArtworkFilesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val client = OkHttpClient()
    private val offlineMode = FakeOfflineModeRepository()
    private var kept: File? = null
    private lateinit var files: ArtworkFiles

    @Before
    fun setUp() {
        server.start()
        files = ArtworkFiles(
            directory = File(tmp.root, "browse"),
            resolver = object : CoverArtUrlResolver {
                override suspend fun resolve(coverArtId: String, size: Int) =
                    CoverArtLocation(server.url("/$coverArtId").toString(), "$coverArtId:$size")
            },
            serverCalls = object : ServerCallFactory {
                override fun newCall(request: Request) = client.newCall(request)
            },
            keptCovers = object : KeptCovers {
                override suspend fun find(coverArtId: String): File? = kept
            },
            offlineMode = offlineMode,
        )
    }

    @After
    fun tearDown() = server.close()

    @Test
    fun `offline the cached image is served, else the kept cover, without asking the server`() {
        server.enqueue(MockResponse.Builder().body("server").build())
        files.get("al-1", 256)
        offlineMode.isOffline.value = true
        kept = tmp.newFile().apply { writeText("kept") }

        assertThat(files.get("al-1", 256).readText()).isEqualTo("server")
        assertThat(files.get("al-2", 256).readText()).isEqualTo("kept")
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `online the kept cover only stands in while the server fails`() {
        server.enqueue(MockResponse.Builder().code(502).build())
        assertThrows(FileNotFoundException::class.java) { files.get("al-1", 256) }

        kept = tmp.newFile().apply { writeText("kept") }
        server.enqueue(MockResponse.Builder().code(502).build())
        assertThat(files.get("al-1", 256).readText()).isEqualTo("kept")

        server.enqueue(MockResponse.Builder().body("server").build())
        assertThat(files.get("al-1", 256).readText()).isEqualTo("server")
    }
}
