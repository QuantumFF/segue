package com.quantumff.segue.core.data.sync

import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.model.asEntity
import com.quantumff.segue.core.data.session.SubsonicClientProvider
import com.quantumff.segue.core.data.util.Clock
import com.quantumff.segue.core.database.TransactionRunner
import com.quantumff.segue.core.database.dao.AlbumDao
import com.quantumff.segue.core.database.dao.ArtistDao
import com.quantumff.segue.core.database.dao.DownloadDao
import com.quantumff.segue.core.database.dao.GenreDao
import com.quantumff.segue.core.database.dao.PlaylistDao
import com.quantumff.segue.core.database.dao.SongDao
import com.quantumff.segue.core.database.dao.SyncMetadataDao
import com.quantumff.segue.core.database.model.SyncMetadataEntity
import com.quantumff.segue.core.model.AlbumListType
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.SyncPhase
import com.quantumff.segue.core.model.SyncProgress
import com.quantumff.segue.core.network.SubsonicClient
import com.quantumff.segue.core.network.SubsonicDates
import com.quantumff.segue.core.network.SubsonicException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal typealias SyncProgressListener = suspend (SyncProgress.Running) -> Unit

/**
 * Mirrors a server's library into Room.
 *
 * - **Full** (first sync, when forced, or when the last full sync is older than
 *   [FULL_SYNC_MAX_AGE_MILLIS]): every artist, every album page of `alphabeticalByName`, every
 *   album's songs, and every playlist. Rows the server no longer has are deleted at the end.
 * - **Incremental**: artists only if `getArtists` reports a new `lastModified`; albums from the
 *   `newest` list until a page reaches albums already stored; playlists whose `changed` moved.
 *
 * Network calls run at most [ALBUM_FETCH_CONCURRENCY] at a time. Each batch of results is written
 * in one transaction. Albums edited in place on the server are picked up by the next full sync.
 *
 * Deleting a song here deletes its download, which can't be fetched again offline. So a listing that
 * lacks an item is never proof that it is gone: the server is asked for that item. Nor is everything
 * gone when a listing comes back empty, as it does while the server's music folder isn't mounted.
 */
internal class LibrarySynchronizer @Inject constructor(
    private val clients: SubsonicClientProvider,
    private val artistDao: ArtistDao,
    private val albumDao: AlbumDao,
    private val songDao: SongDao,
    private val genreDao: GenreDao,
    private val playlistDao: PlaylistDao,
    private val downloadDao: DownloadDao,
    private val syncMetadataDao: SyncMetadataDao,
    private val writer: LibraryWriter,
    private val pendingStars: PendingStars,
    private val transactions: TransactionRunner,
    private val clock: Clock,
    @Dispatcher(SegueDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    /** Throws [SubsonicException] when the server cannot be reached or refuses a request. */
    suspend fun sync(serverId: String, fullRefresh: Boolean = false, onProgress: SyncProgressListener = {}) =
        withContext(ioDispatcher) {
            sendPendingStars(serverId)
            val client = clients.client(serverId)
            val metadata = syncMetadataDao.get(serverId) ?: SyncMetadataEntity(serverId)
            val startedAt = clock.nowMillis()
            val lastFull = metadata.lastFullSyncAt
            val full = fullRefresh || lastFull == null || startedAt - lastFull > FULL_SYNC_MAX_AGE_MILLIS

            val artistsLastModified = syncArtists(client, serverId, metadata, full, onProgress)
            syncGenres(client, serverId, onProgress)
            val fullDone = full && fullAlbumSync(client, serverId, onProgress)
            if (!full) incrementalAlbumSync(client, serverId, onProgress)
            syncPlaylists(client, serverId, onProgress)

            syncMetadataDao.upsert(
                metadata.copy(
                    artistsLastModified = artistsLastModified,
                    lastSyncAt = startedAt,
                    lastFullSyncAt = if (fullDone) startedAt else metadata.lastFullSyncAt,
                ),
            )
        }

    /**
     * Before anything is fetched, so what comes back already has the favorites that were waiting.
     * This also sends ones whose own job is backing off, gave up signed out, or was never scheduled
     * because the app was killed. Ones that still can't be sent keep waiting and survive the sync.
     */
    private suspend fun sendPendingStars(serverId: String) {
        try {
            pendingStars.flush(serverId)
        } catch (_: RemoteException) {
            // The sync meets the same trouble and reports it, unless it is one favorite's own HTTP error:
            // that one keeps waiting, and the rest were sent.
        }
    }

    /** Returns the `lastModified` to remember. */
    private suspend fun syncArtists(
        client: SubsonicClient,
        serverId: String,
        metadata: SyncMetadataEntity,
        full: Boolean,
        onProgress: SyncProgressListener,
    ): Long? {
        onProgress(SyncProgress.Running(SyncPhase.Artists, completed = 0, total = 0))
        val known = metadata.artistsLastModified.takeUnless { full }
        val index = client.getArtists(ifModifiedSince = known)
        val artists = index.index.flatMap { it.artist }
        // Navidrome ignores ifModifiedSince, so compare lastModified as well. A server that honors it
        // answers an unchanged library with an empty index, which must not delete everything.
        val changed = artists.isNotEmpty() && (full || index.lastModified != known)
        if (changed) {
            val keep = artists.mapTo(HashSet()) { it.id }
            transactions.run {
                // Their songs may outlive this sync, and offline they are found through their artist.
                keep += downloadDao.observeDownloadedArtistIds(serverId).first()
                writer.writeArtists(serverId, artists)
                artistDao.deleteByIds(serverId, artistDao.ids(serverId).filterNot { it in keep })
            }
        }
        return if (changed) index.lastModified else metadata.artistsLastModified
    }

    private suspend fun syncGenres(client: SubsonicClient, serverId: String, onProgress: SyncProgressListener) {
        onProgress(SyncProgress.Running(SyncPhase.Genres, completed = 0, total = 0))
        val genres = client.getGenres()
        if (genres.isNotEmpty()) genreDao.replaceAll(serverId, genres.map { it.asEntity(serverId) })
    }

    /** False when the server listed no albums though some are known, so a full sync is still due. */
    private suspend fun fullAlbumSync(
        client: SubsonicClient,
        serverId: String,
        onProgress: SyncProgressListener,
    ): Boolean {
        val knownIds = albumDao.ids(serverId)
        val remoteIds = LinkedHashSet<String>()
        var offset = 0
        do {
            onProgress(SyncProgress.Running(SyncPhase.Albums, completed = remoteIds.size, total = 0))
            val page = client.getAlbumList2(AlbumListType.AlphabeticalByName, size = PAGE_SIZE, offset = offset)
            writer.writeAlbumSummaries(serverId, page)
            page.mapTo(remoteIds) { it.id }
            offset += PAGE_SIZE
        } while (page.size == PAGE_SIZE)

        if (remoteIds.isEmpty() && knownIds.isNotEmpty()) return false

        val listed = fetchAlbumDetails(client, serverId, remoteIds.toList(), isWholeLibrary = true, onProgress)
        // Last, so songs that moved to a listed album are already there.
        val unlistedIds = knownIds.filterNot { it in remoteIds }
        val unlisted = fetchAlbumDetails(client, serverId, unlistedIds, isWholeLibrary = true, onProgress = {})
        deleteGone(serverId, remoteIds.size, listed, unlisted)
        return true
    }

    /**
     * Deletes the songs and albums the server no longer has. Two answers don't cost an album its downloads:
     * - It is unlisted but still there without songs: its files are missing, and may come back.
     * - It is not found, but neither is most of the library: a server set to forget missing files does
     *   that when its music folder isn't mounted.
     */
    private suspend fun deleteGone(serverId: String, listedCount: Int, listed: AlbumAnswers, unlisted: AlbumAnswers) {
        val notFound = listed.notFound + unlisted.notFound
        val gone = notFound + unlisted.withoutSongs
        val mostAreGone = gone.size > listedCount - listed.notFound.size
        transactions.run {
            val downloaded = downloadDao.observeDownloadedAlbumIds(serverId).first().toSet()
            val kept = if (mostAreGone) downloaded else downloaded - notFound
            // A song missing from the album it was on may have turned up on any album fetched after it.
            songDao.deleteByIds(serverId, listed.removedSongs - unlisted.writtenSongs + unlisted.removedSongs)
            albumDao.deleteByIds(serverId, gone - kept)
        }
    }

    /** What the server answered for a set of albums, besides those written. */
    private class AlbumAnswers {
        val notFound = mutableSetOf<String>()
        val withoutSongs = mutableSetOf<String>()

        /** Songs no longer on the album they were on, nor on any album fetched since. Still in Room. */
        val removedSongs = mutableSetOf<String>()
        val writtenSongs = mutableSetOf<String>()
    }

    private suspend fun incrementalAlbumSync(
        client: SubsonicClient,
        serverId: String,
        onProgress: SyncProgressListener,
    ) {
        val newIds = mutableListOf<String>()
        var offset = 0
        while (true) {
            onProgress(SyncProgress.Running(SyncPhase.Albums, completed = newIds.size, total = 0))
            val page = client.getAlbumList2(AlbumListType.Newest, size = NEWEST_PAGE_SIZE, offset = offset)
            val known = albumDao.knownIds(serverId, page.map { it.id }).toSet()
            page.filterNot { it.id in known }.mapTo(newIds) { it.id }
            if (known.isNotEmpty() || page.size < NEWEST_PAGE_SIZE) break
            offset += NEWEST_PAGE_SIZE
        }
        // Oldest first: if this is cut short, the ones still missing are newer than every known album,
        // so the next sync finds them.
        val answers = fetchAlbumDetails(client, serverId, newIds.reversed(), isWholeLibrary = false, onProgress)
        transactions.run {
            songDao.deleteByIds(serverId, answers.removedSongs)
            // Listed, then deleted before it was fetched.
            albumDao.deleteByIds(serverId, answers.notFound)
        }
    }

    /**
     * `getAlbum` for each ID, a few at a time, writing each batch in one transaction. Progress counts
     * albums against [albumIds] only when [isWholeLibrary]: a full sync's listing is the only album
     * total Subsonic reports. An incremental sync's new albums are a count with no total, so a large
     * library never reads as "0 / 2 albums". Deletes nothing: what may be gone is in the answers.
     */
    private suspend fun fetchAlbumDetails(
        client: SubsonicClient,
        serverId: String,
        albumIds: List<String>,
        isWholeLibrary: Boolean,
        onProgress: SyncProgressListener,
    ): AlbumAnswers {
        val answers = AlbumAnswers()
        val total = if (isWholeLibrary) albumIds.size else 0
        onProgress(SyncProgress.Running(SyncPhase.Albums, completed = 0, total = total))
        fetchInBatches(albumIds, fetch = { id -> notFoundAsNull { client.getAlbum(id) } }) { results, done ->
            val albums = results.values.filterNotNull()
            answers.removedSongs += writer.writeAlbumsKeepingRemovedSongs(serverId, albums)
            val songs = albums.flatMap { album -> album.song.map { it.id } }
            answers.removedSongs -= songs.toSet()
            answers.writtenSongs += songs
            answers.notFound += results.filterValues { it == null }.keys
            answers.withoutSongs += albums.filter { it.song.isEmpty() }.map { it.id }
            onProgress(SyncProgress.Running(SyncPhase.Albums, completed = done, total = total))
        }
        return answers
    }

    /** Playlists only: fetches those whose `changed` moved and deletes those gone from the server. */
    suspend fun syncPlaylists(serverId: String) = withContext(ioDispatcher) {
        syncPlaylists(clients.client(serverId), serverId, onProgress = {})
    }

    private suspend fun syncPlaylists(client: SubsonicClient, serverId: String, onProgress: SyncProgressListener) {
        onProgress(SyncProgress.Running(SyncPhase.Playlists, completed = 0, total = 0))
        val remote = client.getPlaylists()
        val local = playlistDao.getAll(serverId).associateBy { it.id }
        val changedIds = remote.filter { playlist ->
            val changedAt = SubsonicDates.toEpochMillis(playlist.changed)
            // Without a timestamp there is no way to tell, so refetch.
            changedAt == null || local[playlist.id]?.changedAt != changedAt
        }.map { it.id }
        val remoteIds = remote.mapTo(HashSet()) { it.id }
        val unlistedIds = local.keys.filterNot { it in remoteIds }
        val notFound = mutableSetOf<String>()
        fetchInBatches(changedIds, fetch = { id -> notFoundAsNull { client.getPlaylist(id) } }) { results, done ->
            writer.writePlaylists(serverId, results.values.filterNotNull())
            onProgress(SyncProgress.Running(SyncPhase.Playlists, completed = done, total = changedIds.size))
        }
        fetchInBatches(unlistedIds, fetch = { id -> notFoundAsNull { client.getPlaylist(id) } }) { results, _ ->
            writer.writePlaylists(serverId, results.values.filterNotNull())
            notFound += results.filterValues { it == null }.keys
        }
        // When every playlist is gone at once, the pinned ones keep their downloads until unpinned.
        val kept = if (remote.isEmpty()) {
            downloadDao.observePins(serverId).first().filter {
                it.kind == PinKind.Playlist
            }.mapTo(HashSet()) { it.itemId }
        } else {
            emptySet()
        }
        playlistDao.deleteByIds(serverId, notFound - kept)
        onProgress(SyncProgress.Running(SyncPhase.Playlists, completed = changedIds.size, total = changedIds.size))
    }

    /**
     * Fetches [ids] at most [ALBUM_FETCH_CONCURRENCY] at a time, handing each batch of
     * [WRITE_BATCH_SIZE] results to [write] with the running count of IDs done.
     */
    private suspend fun <T> fetchInBatches(
        ids: List<String>,
        fetch: suspend (String) -> T,
        write: suspend (results: Map<String, T>, done: Int) -> Unit,
    ) {
        val permits = Semaphore(ALBUM_FETCH_CONCURRENCY)
        var done = 0
        ids.chunked(WRITE_BATCH_SIZE).forEach { batch ->
            val results = coroutineScope {
                batch.map { id -> async { permits.withPermit { id to fetch(id) } } }.awaitAll()
            }
            done += batch.size
            write(results.toMap(), done)
        }
    }

    /** Null when the item was deleted on the server after it was listed. */
    private suspend fun <T : Any> notFoundAsNull(fetch: suspend () -> T): T? = try {
        fetch()
    } catch (_: SubsonicException.NotFound) {
        null
    }

    companion object {
        /** Navidrome's maximum `getAlbumList2` size. */
        const val PAGE_SIZE = 500
        const val NEWEST_PAGE_SIZE = 50
        const val ALBUM_FETCH_CONCURRENCY = 4
        const val WRITE_BATCH_SIZE = 50
        const val FULL_SYNC_MAX_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}
