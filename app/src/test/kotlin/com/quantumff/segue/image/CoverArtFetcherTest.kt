package com.quantumff.segue.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.image.CoverArtLocation
import com.quantumff.segue.core.data.image.CoverArtUrlResolver
import com.quantumff.segue.core.data.image.KeptCovers
import com.quantumff.segue.core.designsystem.art.CoverArtRequest
import com.quantumff.segue.core.designsystem.art.loadBlurredCover
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Where covers come from, through a real image loader: its caches, the server, or the kept file. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverArtFetcherTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val server = MockWebServer()
    private val offlineMode = FakeOfflineModeRepository()
    private var kept: File? = null
    private lateinit var keptFile: File
    private lateinit var loader: ImageLoader

    @Before
    fun setUp() {
        keptFile = tmp.newFile().apply { writeBytes(picture(1024, Color.BLUE)) }
        // Robolectric's decoder must be used on the test's own thread first, or it aborts the process.
        assertThat(BitmapFactory.decodeFile(keptFile.path).width).isEqualTo(1024)
        server.start()
        val resolver = object : CoverArtUrlResolver {
            override suspend fun resolve(coverArtId: String, size: Int) =
                CoverArtLocation(server.url("/$coverArtId?size=$size").toString(), "srv:$coverArtId:$size")
        }
        val keptCovers = object : KeptCovers {
            override suspend fun find(coverArtId: String): File? = kept
        }
        loader = ImageLoader.Builder(context)
            .components {
                add(CoverArtKeyer())
                add(CoverArtFetcher.Factory(resolver, keptCovers, offlineMode))
                add(OkHttpNetworkFetcherFactory(callFactory = { OkHttpClient() }))
            }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context).build() }
            .diskCache { DiskCache.Builder().directory(tmp.newFolder("coil").toOkioPath()).build() }
            .build()
    }

    @After
    fun tearDown() {
        loader.shutdown()
        server.close()
    }

    private fun picture(width: Int, color: Int): ByteArray {
        val png = ByteArrayOutputStream()
        createBitmap(width, width).apply { eraseColor(color) }.compress(Bitmap.CompressFormat.PNG, 100, png)
        return png.toByteArray()
    }

    /** The server's cover is red, the kept one blue. */
    private fun serverHasCover() =
        server.enqueue(MockResponse.Builder().body(Buffer().write(picture(128, Color.RED))).build())

    private suspend fun load(size: Int = 128) = loader.execute(
        ImageRequest.Builder(context).data(CoverArtRequest("mf-1", size)).size(size).allowHardware(false).build(),
    )

    private val ImageResult.width get() = (this as SuccessResult).image.width
    private val ImageResult.color get() = (this as SuccessResult).image.toBitmap()[0, 0]

    @Test
    fun `offline the kept cover shows at once, decoded at the size asked for`() = runBlocking<Unit> {
        offlineMode.isOffline.value = true
        kept = keptFile

        assertThat(load(128).width).isEqualTo(128)
        assertThat(load(1024).width).isEqualTo(1024)
        assertThat(loadBlurredCover(context, loader, "mf-1")).isNotNull()

        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `offline a cover in the disk cache goes before the kept one`() = runBlocking<Unit> {
        serverHasCover()
        load()
        loader.memoryCache?.clear()
        offlineMode.isOffline.value = true
        kept = keptFile

        assertThat(load().color).isEqualTo(Color.RED)
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `offline a cover that is nowhere on the device is still asked for`() = runBlocking<Unit> {
        offlineMode.isOffline.value = true
        serverHasCover()

        assertThat(load().color).isEqualTo(Color.RED)
    }

    @Test
    fun `online the server's cover goes before the kept one, which stands in when the request fails`() =
        runBlocking<Unit> {
            kept = keptFile
            server.enqueue(MockResponse.Builder().code(502).build())
            assertThat(load().color).isEqualTo(Color.BLUE)

            // The stand-in is not taken for the server's cover once it is back.
            loader.memoryCache?.clear()
            serverHasCover()
            assertThat(load().color).isEqualTo(Color.RED)
        }

    @Test
    fun `a failure is not remembered once the cover can be had`() = runBlocking<Unit> {
        offlineMode.isOffline.value = true
        server.enqueue(MockResponse.Builder().code(502).build())
        assertThat(load()).isInstanceOf(ErrorResult::class.java)

        kept = keptFile

        assertThat(load().color).isEqualTo(Color.BLUE)
    }
}
