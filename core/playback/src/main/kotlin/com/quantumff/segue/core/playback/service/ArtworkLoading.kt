package com.quantumff.segue.core.playback.service

import android.graphics.Bitmap
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.session.CacheBitmapLoader
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.quantumff.segue.core.data.download.OfflineModeRepository
import com.quantumff.segue.core.data.image.KeptCovers
import com.quantumff.segue.core.playback.media.SegueUris
import java.io.IOException
import java.util.concurrent.ExecutionException
import kotlinx.coroutines.runBlocking

/**
 * Reads `segue://cover` artwork from the server through [server], or from the cover kept with
 * downloads: first while Offline, and online once the server has failed. Used on loader threads, so
 * blocking on [KeptCovers] is fine.
 */
internal class KeptCoverDataSource(
    private val server: DataSource,
    private val keptCovers: KeptCovers,
    private val offlineMode: OfflineModeRepository,
) : DataSource {
    private val file = FileDataSource()

    /** The one of the two that was opened last. */
    private var source = server

    override fun addTransferListener(transferListener: TransferListener) {
        server.addTransferListener(transferListener)
        file.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        if (offlineMode.isOffline.value) openKept(dataSpec)?.let { return it }
        source = server
        return try {
            server.open(dataSpec)
        } catch (e: IOException) {
            server.close()
            openKept(dataSpec) ?: throw e
        }
    }

    private fun openKept(dataSpec: DataSpec): Long? {
        val uri = dataSpec.uri
        if (uri.scheme != SegueUris.SCHEME || uri.authority != SegueUris.COVER) return null
        val kept = uri.lastPathSegment?.let { id -> runBlocking { keptCovers.find(id) } } ?: return null
        source = file
        return file.open(DataSpec(Uri.fromFile(kept)))
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = source.read(buffer, offset, length)

    override fun getUri(): Uri? = source.uri

    override fun getResponseHeaders(): Map<String, List<String>> = source.responseHeaders

    override fun close() = source.close()
}

/**
 * Keeps the last bitmap like [CacheBitmapLoader], which would also keep a failure: the song's cover
 * would then stay away for as long as it plays, though it can be had by now.
 */
internal class RetryingBitmapLoader(private val loader: BitmapLoader) : BitmapLoader {
    private var cache = CacheBitmapLoader(loader)
    private var last: ListenableFuture<Bitmap>? = null

    override fun supportsMimeType(mimeType: String): Boolean = loader.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = load { it.decodeBitmap(data) }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = load { it.loadBitmap(uri) }

    @Synchronized
    private fun load(block: (BitmapLoader) -> ListenableFuture<Bitmap>): ListenableFuture<Bitmap> {
        if (last?.hasFailed() == true) cache = CacheBitmapLoader(loader)
        return block(cache).also { last = it }
    }

    private fun ListenableFuture<Bitmap>.hasFailed(): Boolean = isDone && try {
        Futures.getDone(this)
        false
    } catch (_: ExecutionException) {
        true
    } catch (_: java.util.concurrent.CancellationException) {
        true
    }
}
