package com.quantumff.segue.image

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.network.HttpException
import coil3.request.CachePolicy
import coil3.request.Options
import coil3.toUri
import com.quantumff.segue.core.data.download.OfflineModeRepository
import com.quantumff.segue.core.data.image.CoverArtLocation
import com.quantumff.segue.core.data.image.CoverArtUrlResolver
import com.quantumff.segue.core.data.image.KeptCovers
import com.quantumff.segue.core.designsystem.art.CoverArtRequest
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import okio.Path.Companion.toOkioPath

/**
 * Loads a [CoverArtRequest]: resolves the signed `getCoverArt?id=…&size=…` URL for the active
 * server, then hands it to the OkHttp network fetcher. The URL carries a fresh auth salt on every
 * call, so the disk cache key is the stable [com.quantumff.segue.core.data.image.CoverArtLocation.cacheKey] instead.
 *
 * A cover kept with downloads stands in when the server cannot be asked. Online it is used once the
 * request has failed. While Offline it goes before the network, after the disk cache, so nobody
 * waits for a connection to time out. It is a file, which the decoder downsamples to the size asked
 * for, and is never copied into the disk cache, so the real cover is fetched once back online.
 *
 * Signed out (no URL): the fetch fails and the placeholder stays (DESIGN.md §5.8).
 */
internal class CoverArtFetcher(
    private val request: CoverArtRequest,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val resolver: CoverArtUrlResolver,
    private val keptCovers: KeptCovers,
    private val offlineMode: OfflineModeRepository,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val location = resolver.resolve(request.coverArtId, request.size)
            ?: error("No active server for cover art ${request.coverArtId}")
        val networkOptions = options.copy(diskCacheKey = location.cacheKey)
        if (offlineMode.isOffline.value) {
            val cacheOnly = networkOptions.copy(networkCachePolicy = CachePolicy.DISABLED)
            fetchOrNull(location, cacheOnly)?.let { return it }
            kept()?.let { return it }
        }
        return try {
            fetch(location, networkOptions)
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            kept() ?: throw e
        }
    }

    private suspend fun fetchOrNull(location: CoverArtLocation, options: Options): FetchResult? = try {
        fetch(location, options)
    } catch (_: IOException) {
        null
    } catch (_: HttpException) {
        // How the network fetcher says that the disk cache does not have it.
        null
    }

    private suspend fun fetch(location: CoverArtLocation, options: Options): FetchResult? {
        val (fetcher, _) = checkNotNull(imageLoader.components.newFetcher(location.url.toUri(), options, imageLoader)) {
            "No network fetcher registered"
        }
        return fetcher.fetch()
    }

    private suspend fun kept(): FetchResult? = keptCovers.find(request.coverArtId)?.let { file ->
        SourceFetchResult(
            source = ImageSource(file.toOkioPath(), options.fileSystem),
            mimeType = null,
            dataSource = DataSource.DISK,
        )
    }

    class Factory(
        private val resolver: CoverArtUrlResolver,
        private val keptCovers: KeptCovers,
        private val offlineMode: OfflineModeRepository,
    ) : Fetcher.Factory<CoverArtRequest> {
        override fun create(data: CoverArtRequest, options: Options, imageLoader: ImageLoader): Fetcher =
            CoverArtFetcher(data, options, imageLoader, resolver, keptCovers, offlineMode)
    }
}

/**
 * Memory cache key for cover art. The active server is not part of it: the memory cache is
 * cleared when the active server changes (see SegueApplication).
 */
internal class CoverArtKeyer : Keyer<CoverArtRequest> {
    override fun key(data: CoverArtRequest, options: Options): String = "cover:${data.coverArtId}:${data.size}"
}
