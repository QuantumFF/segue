package com.quantumff.segue.core.playback.browse

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.quantumff.segue.core.data.download.OfflineModeRepository
import com.quantumff.segue.core.data.image.CoverArtUrlResolver
import com.quantumff.segue.core.data.image.KeptCovers
import com.quantumff.segue.core.data.session.ServerCallFactory
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.FileNotFoundException

/**
 * Serves cover art as `content://<package>.artwork/cover/<coverArtId>?size=<px>` for media
 * browsers in other processes (Android Auto), which cannot load the app's `segue://` URIs.
 *
 * Not exported: browsers get read access through a URI grant when they connect. Images are
 * fetched once at the requested (small) size and kept in a bounded file cache ([ArtworkFiles]).
 */
class ArtworkProvider : ContentProvider() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ArtworkEntryPoint {
        fun coverArtUrlResolver(): CoverArtUrlResolver

        fun serverCalls(): ServerCallFactory

        fun keptCovers(): KeptCovers

        fun offlineModeRepository(): OfflineModeRepository
    }

    private val entryPoint by lazy {
        EntryPointAccessors.fromApplication(requireNotNull(context).applicationContext, ArtworkEntryPoint::class.java)
    }

    private val files by lazy {
        with(entryPoint) {
            ArtworkFiles(
                directory = File(requireNotNull(context).cacheDir, "browse_artwork"),
                resolver = coverArtUrlResolver(),
                serverCalls = serverCalls(),
                keptCovers = keptCovers(),
                offlineMode = offlineModeRepository(),
            )
        }
    }

    override fun onCreate(): Boolean = true

    /** Runs on a binder thread, so blocking on the download is fine. */
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Artwork is read-only")
        val coverArtId = uri.pathSegments.takeIf { it.size == 2 && it[0] == COVER }?.get(1)
            ?: throw FileNotFoundException("Not artwork: $uri")
        val size = uri.getQueryParameter(SIZE)?.toIntOrNull()?.coerceIn(MIN_SIZE, MAX_SIZE) ?: DEFAULT_SIZE
        val file = files.get(coverArtId, size)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "image/*"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        args: Array<out String>?,
        sort: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        0

    companion object {
        private const val COVER = "cover"
        private const val SIZE = "size"
        private const val MIN_SIZE = 64
        private const val MAX_SIZE = 512

        /** Small: car screens show browse art as list thumbnails and grid tiles. */
        const val DEFAULT_SIZE = 256

        fun authority(context: Context) = "${context.packageName}.artwork"

        fun coverUri(context: Context, coverArtId: String, size: Int = DEFAULT_SIZE): Uri = Uri.Builder()
            .scheme("content")
            .authority(authority(context))
            .appendPath(COVER)
            .appendPath(coverArtId)
            .appendQueryParameter(SIZE, size.toString())
            .build()

        /** The prefix to grant a browser read access to. */
        fun rootUri(context: Context): Uri = Uri.Builder().scheme("content").authority(authority(context)).build()
    }
}
