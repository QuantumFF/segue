package com.quantumff.segue.core.playback.cache

import android.content.Context
import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.quantumff.segue.core.data.session.ServerCallFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Qualifier
import javax.inject.Singleton

/** The on-disk LRU cache of streamed audio. One instance per process, as SimpleCache requires. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class StreamCache

private const val BYTES_PER_MB = 1024L * 1024L

fun megabytes(mb: Int): Long = mb * BYTES_PER_MB

@Module
@InstallIn(SingletonComponent::class)
object StreamCacheModule {
    @Provides
    @Singleton
    fun evictor(): AdjustableLruCacheEvictor = AdjustableLruCacheEvictor()

    @Provides
    @Singleton
    @StreamCache
    fun cache(@ApplicationContext context: Context, evictor: AdjustableLruCacheEvictor): Cache =
        SimpleCache(File(context.cacheDir, "stream"), evictor, StandaloneDatabaseProvider(context))

    /**
     * Reads through the stream cache and writes what it downloads into it. A cache error falls back
     * to the network rather than failing playback.
     */
    @Provides
    @Singleton
    fun cacheDataSourceFactory(@StreamCache cache: Cache, calls: ServerCallFactory): CacheDataSource.Factory =
        CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(reportingRequestedUri(OkHttpDataSource.Factory(calls)))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
}

/**
 * [upstream], reporting the URI it was asked for instead of where a redirect led. [CacheDataSource]
 * writes a URI that differs into the cache's database, in plain text, and a redirected stream URL
 * still carries the credentials.
 */
private fun reportingRequestedUri(upstream: DataSource.Factory) = DataSource.Factory {
    var requested: Uri? = null
    ResolvingDataSource(
        upstream.createDataSource(),
        object : ResolvingDataSource.Resolver {
            override fun resolveDataSpec(dataSpec: DataSpec) = dataSpec.also { requested = it.uri }

            override fun resolveReportedUri(uri: Uri) = requested ?: uri
        },
    )
}
