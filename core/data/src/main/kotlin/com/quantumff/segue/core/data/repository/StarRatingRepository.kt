package com.quantumff.segue.core.data.repository

import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.isNotFromServer
import com.quantumff.segue.core.data.remote
import com.quantumff.segue.core.data.session.SubsonicClientProvider
import com.quantumff.segue.core.data.session.requireActiveServerId
import com.quantumff.segue.core.data.sync.PendingStarScheduler
import com.quantumff.segue.core.data.sync.PendingStars
import com.quantumff.segue.core.data.util.Clock
import com.quantumff.segue.core.database.dao.AlbumDao
import com.quantumff.segue.core.database.dao.ArtistDao
import com.quantumff.segue.core.database.dao.SongDao
import com.quantumff.segue.core.model.MediaKind
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Stars and ratings. Updates show at once. */
interface StarRatingRepository {
    /**
     * Favorites or unfavorites an item. When the server can't be reached the change is kept and
     * sent once it can be, which counts as success. Any other failure rolls it back and throws
     * RemoteException. Favoriting a favorite does nothing, so it keeps its date.
     */
    suspend fun setStarred(kind: MediaKind, id: String, starred: Boolean)

    /** [rating] 1–5, or 0 to clear. A failed server call rolls it back and throws RemoteException. */
    suspend fun setRating(kind: MediaKind, id: String, rating: Int)
}

internal class OptimisticStarRatingRepository @Inject constructor(
    private val clients: SubsonicClientProvider,
    private val songDao: SongDao,
    private val albumDao: AlbumDao,
    private val artistDao: ArtistDao,
    private val pendingStars: PendingStars,
    private val scheduler: PendingStarScheduler,
    private val clock: Clock,
    @Dispatcher(SegueDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : StarRatingRepository {
    override suspend fun setStarred(kind: MediaKind, id: String, starred: Boolean) = withContext(ioDispatcher) {
        val serverId = clients.requireActiveServerId()
        try {
            val change = pendingStars.record(serverId, kind, id, if (starred) clock.nowMillis() else null)
            if (change != null) pendingStars.send(change)
        } catch (e: RemoteException) {
            if (e !is RemoteException.Unreachable && !e.isNotFromServer) throw e
            scheduler.requestFlush(serverId)
        } catch (e: CancellationException) {
            // The caller is gone, but what it recorded still has to reach the server.
            scheduler.requestFlush(serverId)
            throw e
        }
    }

    override suspend fun setRating(kind: MediaKind, id: String, rating: Int) = withContext(ioDispatcher) {
        require(rating in 0..MAX_RATING) { "Rating must be 0..$MAX_RATING" }
        val serverId = clients.requireActiveServerId()
        val previous = rating(kind, serverId, id)
        writeRating(kind, serverId, id, rating.takeIf { it > 0 })
        rollbackOnFailure({ writeRating(kind, serverId, id, previous) }) {
            clients.client(serverId).setRating(id, rating)
        }
    }

    private suspend inline fun rollbackOnFailure(rollback: () -> Unit, call: () -> Unit) {
        try {
            remote(call)
        } catch (e: Exception) {
            rollback()
            throw e
        }
    }

    private suspend fun rating(kind: MediaKind, serverId: String, id: String): Int? = when (kind) {
        MediaKind.Song -> songDao.observe(serverId, id).first()?.userRating
        MediaKind.Album -> albumDao.observe(serverId, id).first()?.userRating
        MediaKind.Artist -> artistDao.observe(serverId, id).first()?.userRating
    }

    private suspend fun writeRating(kind: MediaKind, serverId: String, id: String, rating: Int?) = when (kind) {
        MediaKind.Song -> songDao.setRating(serverId, id, rating)
        MediaKind.Album -> albumDao.setRating(serverId, id, rating)
        MediaKind.Artist -> artistDao.setRating(serverId, id, rating)
    }

    private companion object {
        const val MAX_RATING = 5
    }
}
