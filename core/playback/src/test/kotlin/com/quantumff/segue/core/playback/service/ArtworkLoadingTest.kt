package com.quantumff.segue.core.playback.service

import android.graphics.Bitmap
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.media3.common.util.BitmapLoader
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.google.common.truth.Truth.assertThat
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.quantumff.segue.core.data.image.KeptCovers
import com.quantumff.segue.core.playback.media.SegueUris
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import java.io.File
import java.io.IOException
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Artwork for the notification and the lock screen, with and without the server. */
@RunWith(RobolectricTestRunner::class)
class ArtworkLoadingTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val offlineMode = FakeOfflineModeRepository()
    private val server = FakeServer()
    private val keptCovers = object : KeptCovers {
        override suspend fun find(coverArtId: String): File? = File(tmp.root, coverArtId).takeIf { it.isFile }
    }

    @Before
    fun setUp() = File(tmp.root, "al-1").writeText("kept")

    private fun read(coverArtId: String): String {
        val source = KeptCoverDataSource(server, keptCovers, offlineMode)
        try {
            source.open(DataSpec(SegueUris.cover(coverArtId, 512)))
            val buffer = ByteArray(16)
            return String(buffer, 0, source.read(buffer, 0, buffer.size))
        } finally {
            source.close()
        }
    }

    @Test
    fun `offline the kept cover is read without asking the server`() {
        offlineMode.isOffline.value = true

        assertThat(read("al-1")).isEqualTo("kept")
        assertThat(server.opened).isEqualTo(0)
        // One that is not kept may still be on a server the device can reach.
        assertThat(read("al-2")).isEqualTo("server")
    }

    @Test
    fun `online the server's cover is read, and the kept one when that fails`() {
        assertThat(read("al-1")).isEqualTo("server")

        server.isUp = false

        assertThat(read("al-1")).isEqualTo("kept")
        assertThrows(IOException::class.java) { read("al-2") }
    }

    @Test
    fun `a bitmap is loaded once, and again after a failure`() {
        val bitmap = createBitmap(1, 1)
        var answer: ListenableFuture<Bitmap> = Futures.immediateFailedFuture(IOException("offline"))
        var loads = 0
        val loader = RetryingBitmapLoader(
            object : BitmapLoader {
                override fun supportsMimeType(mimeType: String) = true

                override fun decodeBitmap(data: ByteArray) = error("Not used")

                override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
                    loads++
                    return answer
                }
            },
        )
        val uri = SegueUris.cover("al-1", 512)
        assertThat(loader.loadBitmap(uri).isDone).isTrue()

        answer = Futures.immediateFuture(bitmap)

        assertThat(loader.loadBitmap(uri).get()).isSameInstanceAs(bitmap)
        assertThat(loader.loadBitmap(uri).get()).isSameInstanceAs(bitmap)
        assertThat(loads).isEqualTo(2)
    }

    private class FakeServer : DataSource {
        var isUp = true
        var opened = 0
        private val body = ByteArrayDataSource("server".toByteArray())

        override fun addTransferListener(transferListener: TransferListener) = Unit

        override fun open(dataSpec: DataSpec): Long {
            opened++
            if (!isUp) throw IOException("connect timed out")
            return body.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int) = body.read(buffer, offset, length)

        override fun getUri() = body.uri

        override fun close() = body.close()
    }
}
