package com.quantumff.segue.core.data.sync

import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.isNotFromServer
import com.quantumff.segue.core.data.remote
import com.quantumff.segue.core.data.session.SubsonicClientProvider
import com.quantumff.segue.core.database.TransactionRunner
import com.quantumff.segue.core.database.dao.AlbumDao
import com.quantumff.segue.core.database.dao.ArtistDao
import com.quantumff.segue.core.database.dao.PendingStarDao
import com.quantumff.segue.core.database.dao.SongDao
import com.quantumff.segue.core.database.model.PendingStarEntity
import com.quantumff.segue.core.model.MediaKind
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Favorites on their way to the server. Each is recorded in Room before it is sent and forgotten
 * once the server has answered, so one that never got an answer is still there to send later.
 * Until then [LibraryWriter] keeps it over the server's older state.
 *
 * Singleton: [sending] keeps an item's changes in order between the app's calls and the flush.
 */
@Singleton
internal class PendingStars @Inject constructor(
    private val clients: SubsonicClientProvider,
    private val dao: PendingStarDao,
    private val songDao: SongDao,
    private val albumDao: AlbumDao,
    private val artistDao: ArtistDao,
    private val transactions: TransactionRunner,
) {
    private val sending = Mutex()

    /**
     * Shows the item as [starredAt] in Room and records the change, replacing one still waiting.
     * Null when favoriting what is already a favorite: that one keeps its date, and nothing is recorded.
     */
    suspend fun record(serverId: String, kind: MediaKind, id: String, starredAt: Long?): PendingStarEntity? =
        transactions.run {
            val shown = starredAt(serverId, kind, id)
            if (starredAt != null && shown != null) return@run null
            val earlier = dao.get(serverId, kind, id)
            val serverState = if (earlier != null) earlier.serverStarredAt else shown
            dao.put(
                PendingStarEntity(
                    serverId = serverId,
                    kind = kind,
                    itemId = id,
                    starredAt = starredAt,
                    serverStarredAt = serverState,
                ),
            )
            writeStarred(serverId, kind, id, starredAt)
            checkNotNull(dao.get(serverId, kind, id))
        }

    /**
     * Sends a [recorded][record] change. Throws RemoteException: when unreachable, or behind a Wi-Fi
     * sign-in page, the change keeps waiting; any other failure (signed out included) drops it and puts
     * Room back to the server's state.
     */
    suspend fun send(change: PendingStarEntity) = sending.withLock {
        // Nothing waiting: a flush sent this change, or a later one already had its answer.
        if (waiting(change) != null) deliver(change, inFlush = false)
    }

    /**
     * Sends the server's waiting changes, oldest first, until each has been tried. Refused ones are
     * dropped. One that gets an HTTP error which [may be about that item alone][mayBeItemsOwn] keeps
     * waiting, and the rest are still sent; then this throws RemoteException, so the caller tries
     * again later. Any other failure would stop the rest too, so it throws at once and they all keep
     * waiting: no connection, a server that is down, a Wi-Fi sign-in page, signed out or a rejected login.
     */
    suspend fun flush(serverId: String) {
        clients.client(serverId)
        val failed = LinkedHashMap<Long, RemoteException.Unreachable>()
        while (true) {
            val changes = dao.getAll(serverId).filter { it.id !in failed }
            if (changes.isEmpty()) break
            changes.forEach { change ->
                sending.withLock {
                    val latest = waiting(change) ?: return@withLock
                    try {
                        deliver(latest, inFlush = true)
                    } catch (e: RemoteException) {
                        when {
                            e is RemoteException.Unreachable && e.mayBeItemsOwn -> failed[latest.id] = e

                            e is RemoteException.Unreachable || e.stopsFlush -> throw e

                            // Refused, and already dropped: nobody is waiting for the answer.
                            else -> Unit
                        }
                    }
                }
            }
        }
        failed.values.firstOrNull()?.let { throw it }
    }

    /** What is waiting for the item of [change]: the change itself, a later one, or nothing. */
    private suspend fun waiting(change: PendingStarEntity) = dao.get(change.serverId, change.kind, change.itemId)

    /** Signed out, or answered by something other than the server: every change would fail the same way. */
    private val RemoteException.stopsFlush
        get() = this is RemoteException.AuthFailed || this is RemoteException.NotSignedIn || isNotFromServer

    /** An HTTP error, but not one for the whole server: too many requests, or a proxy that can't reach it. */
    private val RemoteException.Unreachable.mayBeItemsOwn get() = httpCode != null && httpCode !in SERVER_WIDE_ERRORS

    private suspend fun deliver(change: PendingStarEntity, inFlush: Boolean) {
        val songs = listOfNotNull(change.itemId.takeIf { change.kind == MediaKind.Song })
        val albums = listOfNotNull(change.itemId.takeIf { change.kind == MediaKind.Album })
        val artists = listOfNotNull(change.itemId.takeIf { change.kind == MediaKind.Artist })
        try {
            remote {
                val client = clients.client(change.serverId)
                if (change.starredAt != null) {
                    client.star(songs, albums, artists)
                } else {
                    client.unstar(songs, albums, artists)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteException.Unreachable) {
            throw e
        } catch (e: Exception) {
            val keepsWaiting = e is RemoteException && (e.isNotFromServer || (inFlush && e.stopsFlush))
            if (!keepsWaiting) refused(change)
            throw e
        }
        accepted(change)
    }

    private suspend fun accepted(change: PendingStarEntity) = transactions.run {
        val waiting = waiting(change)
        when (waiting?.id) {
            null -> Unit

            change.id -> dao.delete(change.id)

            // A later change was made meanwhile. If that one is refused, this is what it goes back to.
            else -> dao.setServerState(waiting.id, change.starredAt)
        }
    }

    private suspend fun refused(change: PendingStarEntity) = transactions.run {
        // The row, not [change]: a sync may have brought the server's state up to date since. After
        // a later change, that one decides what shows.
        val waiting = waiting(change)?.takeIf { it.id == change.id } ?: return@run
        writeStarred(waiting.serverId, waiting.kind, waiting.itemId, waiting.serverStarredAt)
        dao.delete(waiting.id)
    }

    private suspend fun starredAt(serverId: String, kind: MediaKind, id: String): Long? = when (kind) {
        MediaKind.Song -> songDao.observe(serverId, id).first()?.starredAt
        MediaKind.Album -> albumDao.observe(serverId, id).first()?.starredAt
        MediaKind.Artist -> artistDao.observe(serverId, id).first()?.starredAt
    }

    private suspend fun writeStarred(serverId: String, kind: MediaKind, id: String, starredAt: Long?) = when (kind) {
        MediaKind.Song -> songDao.setStarred(serverId, id, starredAt)
        MediaKind.Album -> albumDao.setStarred(serverId, id, starredAt)
        MediaKind.Artist -> artistDao.setStarred(serverId, id, starredAt)
    }

    private companion object {
        val SERVER_WIDE_ERRORS = setOf(429, 502, 503, 504)
    }
}
