package com.quantumff.segue.core.data.repository

import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.remote
import com.quantumff.segue.core.data.session.SubsonicClientProvider
import com.quantumff.segue.core.data.session.requireActiveServerId
import com.quantumff.segue.core.data.sync.ScrobbleScheduler
import com.quantumff.segue.core.database.dao.ScrobbleDao
import com.quantumff.segue.core.database.model.PendingScrobbleEntity
import com.quantumff.segue.core.network.SubsonicClient
import com.quantumff.segue.core.network.SubsonicException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Reports plays to the server. When to scrobble is the playback layer's policy; this only stores
 * and sends.
 */
interface ScrobbleRepository {
    /** Marks [songId] as playing now (`submission=false`). Best effort: failures are ignored, never queued. */
    suspend fun nowPlaying(songId: String)

    /**
     * Records a play that started at [playedAtMillis] (epoch). It is stored in Room first and sent
     * in batches by a WorkManager job once there is a network, so plays made offline are kept.
     */
    suspend fun submit(songId: String, playedAtMillis: Long)
}

internal class PendingScrobbleRepository @Inject constructor(
    private val clients: SubsonicClientProvider,
    private val scrobbleDao: ScrobbleDao,
    private val scheduler: ScrobbleScheduler,
    @Dispatcher(SegueDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : ScrobbleRepository {
    override suspend fun nowPlaying(songId: String) = withContext(ioDispatcher) {
        try {
            val serverId = clients.requireActiveServerId()
            remote { clients.client(serverId).scrobble(listOf(songId), emptyList(), submission = false) }
        } catch (_: RemoteException) {
            // A stale "now playing" is worthless later, so it is not retried.
        }
    }

    override suspend fun submit(songId: String, playedAtMillis: Long) = withContext(ioDispatcher) {
        val serverId = try {
            clients.requireActiveServerId()
        } catch (_: RemoteException.NotSignedIn) {
            return@withContext
        }
        scrobbleDao.insert(
            PendingScrobbleEntity(serverId = serverId, songId = songId, playedAt = playedAtMillis, submission = true),
        )
        scheduler.requestFlush(serverId)
    }
}

/** Sends a server's pending scrobbles, oldest first, in batches of one `scrobble` call each. */
internal class ScrobbleFlusher @Inject constructor(
    private val clients: SubsonicClientProvider,
    private val scrobbleDao: ScrobbleDao,
) {
    /**
     * Sends every pending play. When the server refuses a batch over [its plays][mayBePlaysOwn], they are
     * sent one at a time. A play whose song it doesn't have is dropped. One it fails on otherwise is kept
     * without holding up the rest, then this throws. Any other failure throws RemoteException at once and
     * keeps everything not yet sent; what was sent before stays deleted.
     *
     * Navidrome never refuses a batch: it skips songs it doesn't have and answers OK. Servers that do may
     * have counted the plays before the bad one, so those can count twice, as they would on any retry.
     */
    suspend fun flush(serverId: String) {
        val client = clients.client(serverId)
        val kept = LinkedHashMap<Long, RemoteException>()
        while (true) {
            val batch = scrobbleDao.oldest(serverId, BATCH_SIZE + kept.size).filter { it.id !in kept }.take(BATCH_SIZE)
            if (batch.isEmpty()) break
            // One call per submission flag; each group is deleted as soon as it is sent, so a later
            // failure never resends it.
            batch.groupBy { it.submission }.values.forEach { rows ->
                val error = send(client, rows) ?: return@forEach
                if (rows.size == 1) {
                    settle(rows.single(), error, kept)
                } else {
                    rows.forEach { row -> send(client, listOf(row))?.let { settle(row, it, kept) } }
                }
            }
        }
        kept.values.firstOrNull()?.let { throw it }
    }

    /** Sends [rows], which share a submission flag, and deletes them. Returns why the server refused them, if it did. */
    private suspend fun send(client: SubsonicClient, rows: List<PendingScrobbleEntity>): RemoteException? {
        try {
            remote { client.scrobble(rows.map { it.songId }, rows.map { it.playedAt }, rows.first().submission) }
        } catch (e: RemoteException) {
            if (!e.mayBePlaysOwn) throw e
            return e
        }
        scrobbleDao.delete(rows.map { it.id })
        return null
    }

    private suspend fun settle(
        row: PendingScrobbleEntity,
        error: RemoteException,
        kept: MutableMap<Long, RemoteException>,
    ) {
        if (error is RemoteException.NotFound) scrobbleDao.delete(listOf(row.id)) else kept[row.id] = error
    }

    /** An error the server answered that can be about the plays sent, not about the account, the app or the server. */
    private val RemoteException.mayBePlaysOwn
        get() = when (cause) {
            is SubsonicException.NotFound,
            is SubsonicException.Generic,
            is SubsonicException.MissingParameter,
            is SubsonicException.Unknown,
            -> true

            else -> false
        }

    companion object {
        const val BATCH_SIZE = 50
    }
}
