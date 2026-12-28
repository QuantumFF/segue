package com.quantumff.segue.image

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.quantumff.segue.core.data.download.OfflineModeRepository
import com.quantumff.segue.core.data.image.CoverArtUrlResolver
import com.quantumff.segue.core.data.image.KeptCovers
import com.quantumff.segue.core.data.session.ServerCallFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import okio.Path.Companion.toOkioPath

/** Coil configuration (DESIGN.md §6): memory cache 20% of the heap, disk cache 512 MB, each server's own client. */
@Module
@InstallIn(SingletonComponent::class)
object ImageModule {
    @Provides
    @Singleton
    fun imageLoader(
        @ApplicationContext context: Context,
        serverCalls: ServerCallFactory,
        resolver: CoverArtUrlResolver,
        keptCovers: KeptCovers,
        offlineMode: OfflineModeRepository,
    ): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(CoverArtKeyer())
            add(CoverArtFetcher.Factory(resolver, keptCovers, offlineMode))
            // The account's client per cover URL. Coil fetches on Dispatchers.IO, where it may block.
            add(OkHttpNetworkFetcherFactory(callFactory = { serverCalls }))
        }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, MEMORY_CACHE_PERCENT).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(context.cacheDir.resolve(DISK_CACHE_DIR).toOkioPath())
                .maxSizeBytes(DISK_CACHE_BYTES)
                .build()
        }
        .crossfade(false)
        .build()

    private const val MEMORY_CACHE_PERCENT = 0.2
    private const val DISK_CACHE_DIR = "image_cache"
    private const val DISK_CACHE_BYTES = 512L * 1024 * 1024
}
