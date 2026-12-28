package com.quantumff.segue.core.data.download

import android.graphics.BitmapFactory
import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.image.KeptCovers
import com.quantumff.segue.core.data.session.SubsonicClientProvider
import com.quantumff.segue.core.data.util.Clock
import com.quantumff.segue.core.data.util.executeCancellably
import com.quantumff.segue.core.database.dao.DownloadDao
import com.quantumff.segue.core.network.SubsonicClient
import com.quantumff.segue.core.network.SubsonicException
import com.quantumff.segue.core.network.saysNoSuchCover
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response

/**
 * The cover files kept with downloads. Room says which covers those are
 * ([DownloadDao.downloadCovers]); the files alone say which are there:
 * `downloads/<server>/covers/<picture>/<version>.img`, both hashed from the cover ID.
 *
 * Navidrome's IDs end in the time the picture last changed (`al-<id>_<time>`). That is the version
 * and the rest names the picture, so a cover whose ID a sync replaced still shows, and is fetched
 * again. The IDs of other servers name both, and their covers are fetched once.
 */
@Singleton
internal class DownloadedCovers @Inject constructor(
    private val clients: SubsonicClientProvider,
    private val dao: DownloadDao,
    private val files: DownloadFiles,
    private val clock: Clock,
    @Dispatcher(SegueDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : KeptCovers {
    /** Held while checking that a cover is still wanted and saving it, so [prune] misses none. */
    private val changing = Mutex()

    override suspend fun find(coverArtId: String): File? = withContext(ioDispatcher) {
        val serverId = clients.activeServerId.first() ?: return@withContext null
        val picture = picture(coverArtId)
        image(serverId, picture)
            ?: dao.albumCoverFor(
                serverId,
                coverArtId,
                songId = picture.takeIf {
                    it.startsWith(SONG)
                }?.drop(SONG.length),
            )
                ?.let { image(serverId, picture(it)) }
    }

    private fun image(serverId: String, picture: String): File? = directory(serverId, picture)
        .listFiles { file -> file.name.endsWith(IMAGE) }
        ?.maxByOrNull { it.lastModified() }

    /** The covers still to fetch: never kept in this version, and not known to be missing on the server. */
    suspend fun missing(serverId: String): List<String> = withContext(ioDispatcher) {
        dao.downloadCovers(serverId).distinctBy(::picture).filterNot { isSettled(serverId, it) }
    }

    private fun isSettled(serverId: String, coverArtId: String): Boolean {
        if (imageFile(serverId, coverArtId).isFile) return true
        val askedAt = absentMark(serverId, coverArtId).lastModified()
        return askedAt > 0 && clock.nowMillis() - askedAt < ASK_AGAIN_MILLIS
    }

    /** Fetches one cover and saves it if downloads still show it. An older version stays until then. */
    suspend fun keep(serverId: String, coverArtId: String): Outcome = withContext(ioDispatcher) {
        val client = try {
            clients.client(serverId)
        } catch (_: RemoteException) {
            return@withContext Outcome.Settled
        }
        val part = File(files.coversDirectory(serverId), "${hash(picture(coverArtId))}$PART")
        try {
            val request = Request.Builder().url(client.coverArtUrl(coverArtId, SIZE)).build()
            client.callFactory.newCall(request).executeCancellably { response ->
                when {
                    response.isSuccessful -> {
                        part.parentFile?.mkdirs()
                        response.writeTo(part)
                        if (!isImage(part)) return@executeCancellably Outcome.Failed
                        save(serverId, coverArtId) { image -> part.renameTo(image) }
                    }

                    response.saysNoSuchCover || (response.code in GONE && client.answers()) ->
                        save(serverId, coverArtId) { _ -> markAbsent(serverId, coverArtId) }

                    else -> Outcome.Failed
                }
            }
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            Outcome.Failed
        } finally {
            part.delete()
        }
    }

    private suspend fun save(serverId: String, coverArtId: String, write: (image: File) -> Boolean): Outcome =
        changing.withLock {
            // Removed while its cover was on the way.
            if (!dao.isDownloadCover(serverId, coverArtId)) return Outcome.Settled
            val image = imageFile(serverId, coverArtId)
            val directory = checkNotNull(image.parentFile)
            directory.mkdirs()
            if (!write(image)) return Outcome.Failed
            // The version it replaces, and what was noted of it.
            if (image.isFile) directory.listFiles { file -> file != image }?.forEach { it.delete() }
            Outcome.Settled
        }

    private fun markAbsent(serverId: String, coverArtId: String): Boolean {
        val mark = absentMark(serverId, coverArtId)
        return (mark.isFile || mark.createNewFile()) && mark.setLastModified(clock.nowMillis())
    }

    /** Written to the disk before it is renamed, or a power cut could leave an empty file that looks complete. */
    private fun Response.writeTo(file: File) = file.outputStream().use { out ->
        body.byteStream().copyTo(out)
        out.fd.sync()
    }

    /** What a network's login page or an error in the image's place is not. */
    private fun isImage(file: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    /** Deletes the covers the server's downloads and pins no longer show, keeping those of [except]. */
    suspend fun prune(serverId: String, except: Collection<String>) = withContext(ioDispatcher) {
        changing.withLock {
            val shown = (dao.downloadCovers(serverId) + except).mapTo(HashSet()) { hash(picture(it)) }
            files.coversDirectory(serverId).listFiles()
                ?.filterNot { it.name.removeSuffix(PART) in shown }
                ?.forEach { it.deleteRecursively() }
        }
    }

    private fun directory(serverId: String, picture: String) = File(files.coversDirectory(serverId), hash(picture))

    private fun imageFile(serverId: String, coverArtId: String) =
        File(directory(serverId, picture(coverArtId)), hash(coverArtId) + IMAGE)

    /** An empty file saying the server has no such cover, dated when it said so. */
    private fun absentMark(serverId: String, coverArtId: String) =
        File(directory(serverId, picture(coverArtId)), hash(coverArtId) + ABSENT)

    private fun picture(coverArtId: String): String =
        NAVIDROME_ID.matchEntire(coverArtId)?.groupValues?.get(1) ?: coverArtId

    private fun hash(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    /** How an attempt to keep a cover ended. */
    enum class Outcome {
        /** Kept, or there is nothing to keep: the server lacks it, or no download shows it any more. */
        Settled,

        /** It may work another time. */
        Failed,
    }

    private companion object {
        /** The largest `size` bucket (DESIGN.md §6), for Now Playing. */
        const val SIZE = 1024
        const val IMAGE = ".img"
        const val ABSENT = ".absent"
        const val PART = ".part"

        /** Somebody may have added the cover since. */
        const val ASK_AGAIN_MILLIS = 30L * 24 * 60 * 60 * 1000

        /** Not found, and gone. */
        val GONE = setOf(404, 410)

        /** Navidrome's prefix for a song's own cover, before the song ID. */
        const val SONG = "mf-"
        val NAVIDROME_ID = Regex("""([a-z]{2}-.+)_[0-9a-f]*""")
    }
}

/** Whether the server itself answers: tells one without a cover or song from a proxy without the server. */
internal suspend fun SubsonicClient.answers(): Boolean = try {
    ping()
    true
} catch (_: SubsonicException) {
    false
}
