package com.quantumff.segue.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.quantumff.segue.core.database.model.AlbumEntity
import com.quantumff.segue.core.database.model.ArtistEntity
import com.quantumff.segue.core.database.model.DownloadEntity
import com.quantumff.segue.core.database.model.LyricsEntity
import com.quantumff.segue.core.database.model.PendingScrobbleEntity
import com.quantumff.segue.core.database.model.PendingStarEntity
import com.quantumff.segue.core.database.model.PinEntity
import com.quantumff.segue.core.database.model.PinSongRow
import com.quantumff.segue.core.database.model.QueueItemEntity
import com.quantumff.segue.core.database.model.QueueStateEntity
import com.quantumff.segue.core.database.model.QueueSyncStateEntity
import com.quantumff.segue.core.database.model.ServerCapabilitiesEntity
import com.quantumff.segue.core.database.model.SongEntity
import com.quantumff.segue.core.database.model.SyncMetadataEntity
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.PinKind
import kotlinx.coroutines.flow.Flow

@Dao
abstract class QueueDao {
    @Query("SELECT * FROM queue_state WHERE serverId = :serverId")
    abstract fun observeState(serverId: String): Flow<QueueStateEntity?>

    @Query("SELECT songId FROM queue_items WHERE serverId = :serverId ORDER BY position")
    abstract fun observeSongIds(serverId: String): Flow<List<String>>

    @Query("SELECT songId FROM queue_items WHERE serverId = :serverId ORDER BY position")
    abstract suspend fun songIds(serverId: String): List<String>

    /** Replaces the whole snapshot atomically, so readers never see a half-written queue. */
    @Transaction
    open suspend fun replaceSnapshot(state: QueueStateEntity, songIds: List<String>) {
        deleteItems(state.serverId)
        insertItems(songIds.mapIndexed { index, id -> QueueItemEntity(state.serverId, index, id) })
        upsertState(state)
    }

    @Query("DELETE FROM queue_items WHERE serverId = :serverId")
    protected abstract suspend fun deleteItems(serverId: String)

    @Insert
    protected abstract suspend fun insertItems(items: List<QueueItemEntity>)

    @Upsert
    protected abstract suspend fun upsertState(state: QueueStateEntity)

    @Query("SELECT seenRemoteChangedAt FROM queue_sync_state WHERE serverId = :serverId")
    abstract suspend fun seenRemoteChangedAt(serverId: String): Long?

    /** Records [changedAt] as seen, unless a later server change was already seen. */
    @Transaction
    open suspend fun markRemoteChangeSeen(serverId: String, changedAt: Long) {
        val seen = seenRemoteChangedAt(serverId)
        if (seen == null || changedAt > seen) upsertSyncState(QueueSyncStateEntity(serverId, changedAt))
    }

    @Upsert
    protected abstract suspend fun upsertSyncState(state: QueueSyncStateEntity)
}

/** Favorites the server has not accepted yet. */
@Dao
interface PendingStarDao {
    /** Replaces the item's earlier change, if any. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(change: PendingStarEntity)

    @Query("SELECT * FROM pending_stars WHERE serverId = :serverId AND kind = :kind AND itemId = :itemId")
    suspend fun get(serverId: String, kind: MediaKind, itemId: String): PendingStarEntity?

    /** Oldest first. */
    @Query("SELECT * FROM pending_stars WHERE serverId = :serverId ORDER BY id")
    suspend fun getAll(serverId: String): List<PendingStarEntity>

    @Query("UPDATE pending_stars SET serverStarredAt = :serverStarredAt WHERE id = :id")
    suspend fun setServerState(id: Long, serverStarredAt: Long?)

    @Query("DELETE FROM pending_stars WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
abstract class ScrobbleDao {
    @Insert
    abstract suspend fun insert(scrobble: PendingScrobbleEntity)

    @Query("SELECT * FROM pending_scrobbles WHERE serverId = :serverId ORDER BY playedAt LIMIT :limit")
    abstract suspend fun oldest(serverId: String, limit: Int): List<PendingScrobbleEntity>

    @Query("SELECT COUNT(*) FROM pending_scrobbles WHERE serverId = :serverId")
    abstract fun observeCount(serverId: String): Flow<Int>

    @Transaction
    open suspend fun delete(ids: Collection<Long>) {
        ids.chunked(SQL_CHUNK).forEach { deleteChunk(it) }
    }

    @Query("DELETE FROM pending_scrobbles WHERE id IN (:ids)")
    protected abstract suspend fun deleteChunk(ids: List<Long>)
}

/** Songs covered by each pin of a server: album tracks, playlist entries, all albums of an artist, single songs. */
private const val PIN_MEMBERSHIP = """
    SELECT p.kind AS kind, p.itemId AS itemId, s.id AS songId FROM pins p
    INNER JOIN songs s ON s.serverId = p.serverId AND s.albumId = p.itemId
    WHERE p.serverId = :serverId AND p.kind = 'Album'
    UNION ALL
    SELECT p.kind, p.itemId, ps.songId FROM pins p
    INNER JOIN playlist_songs ps ON ps.serverId = p.serverId AND ps.playlistId = p.itemId
    WHERE p.serverId = :serverId AND p.kind = 'Playlist'
    UNION ALL
    SELECT p.kind, p.itemId, s.id FROM pins p
    INNER JOIN albums a ON a.serverId = p.serverId AND (
        a.artistId = p.itemId OR a.id IN (
            SELECT aa.albumId FROM album_artists aa WHERE aa.serverId = p.serverId AND aa.artistId = p.itemId
        )
    )
    INNER JOIN songs s ON s.serverId = a.serverId AND s.albumId = a.id
    WHERE p.serverId = :serverId AND p.kind = 'Artist'
    UNION ALL
    SELECT p.kind, p.itemId, p.itemId FROM pins p WHERE p.serverId = :serverId AND p.kind = 'Song'
"""

/**
 * Cover IDs of everything a server's downloads show: the albums of their songs (a song's own cover
 * only where its album has none), the songs' artists and album artists, and pinned playlists and
 * artists. Songs still waiting count, so their covers are there before them.
 */
private const val DOWNLOAD_COVERS = """
    SELECT a.coverArtId AS coverArtId FROM downloads d
    INNER JOIN songs s ON s.serverId = d.serverId AND s.id = d.songId
    INNER JOIN albums a ON a.serverId = s.serverId AND a.id = s.albumId
    WHERE d.serverId = :serverId AND a.coverArtId IS NOT NULL
    UNION
    SELECT s.coverArtId FROM downloads d
    INNER JOIN songs s ON s.serverId = d.serverId AND s.id = d.songId
    LEFT JOIN albums a ON a.serverId = s.serverId AND a.id = s.albumId
    WHERE d.serverId = :serverId AND s.coverArtId IS NOT NULL AND a.coverArtId IS NULL
    UNION
    SELECT ar.coverArtId FROM downloads d
    INNER JOIN songs s ON s.serverId = d.serverId AND s.id = d.songId
    INNER JOIN artists ar ON ar.serverId = s.serverId AND ar.id = s.artistId
    WHERE d.serverId = :serverId AND ar.coverArtId IS NOT NULL
    UNION
    SELECT ar.coverArtId FROM downloads d
    INNER JOIN songs s ON s.serverId = d.serverId AND s.id = d.songId
    INNER JOIN albums a ON a.serverId = s.serverId AND a.id = s.albumId
    INNER JOIN artists ar ON ar.serverId = a.serverId AND ar.id = a.artistId
    WHERE d.serverId = :serverId AND ar.coverArtId IS NOT NULL
    UNION
    SELECT ar.coverArtId FROM downloads d
    INNER JOIN songs s ON s.serverId = d.serverId AND s.id = d.songId
    INNER JOIN album_artists aa ON aa.serverId = s.serverId AND aa.albumId = s.albumId
    INNER JOIN artists ar ON ar.serverId = aa.serverId AND ar.id = aa.artistId
    WHERE d.serverId = :serverId AND ar.coverArtId IS NOT NULL
    UNION
    SELECT COALESCE(pl.coverArtId, p.coverArtId) FROM pins p
    LEFT JOIN playlists pl ON pl.serverId = p.serverId AND pl.id = p.itemId
    WHERE p.serverId = :serverId AND p.kind = 'Playlist' AND COALESCE(pl.coverArtId, p.coverArtId) IS NOT NULL
    UNION
    SELECT COALESCE(ar.coverArtId, p.coverArtId) FROM pins p
    LEFT JOIN artists ar ON ar.serverId = p.serverId AND ar.id = p.itemId
    WHERE p.serverId = :serverId AND p.kind = 'Artist' AND COALESCE(ar.coverArtId, p.coverArtId) IS NOT NULL
"""

/**
 * Pins and the per-song download rows they produce. Which songs should be on the device is
 * always derived from the pins ([pinMembership]); the download engine reconciles the rows to it.
 *
 * Queries here, in BrowseDao and in LibraryDaos name DownloadState and PinKind values as SQL
 * literals ('Completed', 'Song'); DownloadDaoTest pins those enum names.
 */
@Dao
abstract class DownloadDao {
    @Query("SELECT * FROM downloads WHERE serverId = :serverId ORDER BY updatedAt DESC")
    abstract fun observeAll(serverId: String): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE serverId = :serverId AND state = :state ORDER BY updatedAt DESC")
    abstract fun observeByState(serverId: String, state: DownloadState): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE serverId = :serverId AND songId = :songId")
    abstract fun observe(serverId: String, songId: String): Flow<DownloadEntity?>

    @Query("SELECT * FROM downloads WHERE serverId = :serverId AND songId = :songId")
    abstract suspend fun get(serverId: String, songId: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE serverId = :serverId")
    abstract suspend fun getAll(serverId: String): List<DownloadEntity>

    @Query("SELECT songId FROM downloads WHERE serverId = :serverId AND state = 'Completed'")
    abstract fun observeCompletedSongIds(serverId: String): Flow<List<String>>

    /** Albums with at least one downloaded song (the offline filter's albums). */
    @Query(
        """
        SELECT DISTINCT s.albumId FROM songs s INNER JOIN downloads d ON d.serverId = s.serverId AND d.songId = s.id
        WHERE s.serverId = :serverId AND d.state = 'Completed' AND s.albumId IS NOT NULL
        """,
    )
    abstract fun observeDownloadedAlbumIds(serverId: String): Flow<List<String>>

    /** Artists with a downloaded song, as track artist or as the artist of an album with one. */
    @Query(
        """
        SELECT s.artistId FROM songs s INNER JOIN downloads d ON d.serverId = s.serverId AND d.songId = s.id
        WHERE s.serverId = :serverId AND d.state = 'Completed' AND s.artistId IS NOT NULL
        UNION
        SELECT a.artistId FROM albums a INNER JOIN songs s ON s.serverId = a.serverId AND s.albumId = a.id
        INNER JOIN downloads d ON d.serverId = s.serverId AND d.songId = s.id
        WHERE a.serverId = :serverId AND d.state = 'Completed' AND a.artistId IS NOT NULL
        """,
    )
    abstract fun observeDownloadedArtistIds(serverId: String): Flow<List<String>>

    @Upsert
    abstract suspend fun upsert(download: DownloadEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertAll(downloads: List<DownloadEntity>)

    @Query("DELETE FROM downloads WHERE serverId = :serverId AND songId = :songId")
    abstract suspend fun delete(serverId: String, songId: String)

    @Transaction
    open suspend fun delete(serverId: String, songIds: Collection<String>) {
        songIds.chunked(SQL_CHUNK).forEach { deleteChunk(serverId, it) }
    }

    @Query("DELETE FROM downloads WHERE serverId = :serverId AND songId IN (:songIds)")
    protected abstract suspend fun deleteChunk(serverId: String, songIds: List<String>)

    // --- Pins -------------------------------------------------------------------------------------

    @Query("SELECT * FROM pins WHERE serverId = :serverId ORDER BY createdAt DESC")
    abstract fun observePins(serverId: String): Flow<List<PinEntity>>

    @Upsert
    abstract suspend fun upsertPin(pin: PinEntity)

    @Query("DELETE FROM pins WHERE serverId = :serverId AND kind = :kind AND itemId = :itemId")
    abstract suspend fun deletePin(serverId: String, kind: PinKind, itemId: String)

    @Query(PIN_MEMBERSHIP)
    abstract fun observePinMembership(serverId: String): Flow<List<PinSongRow>>

    @Query(PIN_MEMBERSHIP)
    abstract suspend fun pinMembership(serverId: String): List<PinSongRow>

    // --- Covers kept with downloads -----------------------------------------------------------------

    /** Servers with downloads or pins, signed in or not. */
    @Query("SELECT serverId FROM downloads UNION SELECT serverId FROM pins")
    abstract suspend fun serverIds(): List<String>

    /** The covers to keep for the server's downloads and pins. */
    @Query("$DOWNLOAD_COVERS ORDER BY coverArtId")
    abstract suspend fun downloadCovers(serverId: String): List<String>

    /** Whether [coverArtId] is (still) one of [downloadCovers]. */
    @Query("SELECT EXISTS(SELECT 1 FROM ($DOWNLOAD_COVERS) WHERE coverArtId = :coverArtId)")
    abstract suspend fun isDownloadCover(serverId: String, coverArtId: String): Boolean

    /**
     * The cover of the album a song's own [coverArtId] belongs to: of the song [songId] if the caller
     * can tell it from the cover ID, of the album with that very ID (what a song without a cover
     * carries), or of a downloaded song with that cover. The last reads the downloaded songs only, so it needs
     * no index on the songs' covers; CROSS JOIN keeps SQLite from starting with the songs.
     */
    @Query(
        """
        SELECT coverArtId FROM (
            SELECT a.coverArtId AS coverArtId FROM songs s
            INNER JOIN albums a ON a.serverId = s.serverId AND a.id = s.albumId
            WHERE s.serverId = :serverId AND s.id = :songId
            UNION ALL
            SELECT a.coverArtId FROM albums a WHERE a.serverId = :serverId AND a.id = :coverArtId
            UNION ALL
            SELECT a.coverArtId FROM downloads d
            CROSS JOIN songs s ON s.serverId = d.serverId AND s.id = d.songId
            INNER JOIN albums a ON a.serverId = s.serverId AND a.id = s.albumId
            WHERE d.serverId = :serverId AND s.coverArtId = :coverArtId
        ) WHERE coverArtId IS NOT NULL LIMIT 1
        """,
    )
    abstract suspend fun albumCoverFor(serverId: String, coverArtId: String, songId: String?): String?

    // --- Download engine ----------------------------------------------------------------------------

    /**
     * Claims the oldest queued download of any server: marks it Downloading and returns it, or
     * returns null when nothing is queued. Atomic, so parallel downloaders never take the same row.
     * Songs in [except] (server ID to song ID) are passed over.
     */
    @Transaction
    open suspend fun claimNext(now: Long, except: Set<Pair<String, String>> = emptySet()): DownloadEntity? {
        val next = oldestQueued(limit = except.size + 1).firstOrNull { (it.serverId to it.songId) !in except }
            ?: return null
        setState(next.serverId, next.songId, DownloadState.Downloading, now)
        return next.copy(state = DownloadState.Downloading, updatedAt = now)
    }

    @Query("SELECT * FROM downloads WHERE state = 'Queued' ORDER BY updatedAt, songId LIMIT :limit")
    protected abstract suspend fun oldestQueued(limit: Int): List<DownloadEntity>

    @Query("UPDATE downloads SET state = :state, updatedAt = :now WHERE serverId = :serverId AND songId = :songId")
    protected abstract suspend fun setState(serverId: String, songId: String, state: DownloadState, now: Long)

    /** Downloads left Downloading by a stopped or killed worker go back to the queue. */
    @Query("UPDATE downloads SET state = 'Queued' WHERE state = 'Downloading'")
    abstract suspend fun requeueInterrupted()

    @Query("SELECT COUNT(*) FROM downloads WHERE state = 'Queued'")
    abstract suspend fun queuedCount(): Int

    @Query("SELECT COUNT(*) FROM downloads WHERE state = 'Downloading'")
    abstract suspend fun downloadingCount(): Int

    /** Bytes on disk for every server's downloads, partial ones included: what the storage limit counts. */
    @Query("SELECT COALESCE(SUM(bytesDownloaded), 0) FROM downloads")
    abstract suspend fun totalBytes(): Long

    @Query("SELECT COALESCE(SUM(bytesDownloaded), 0) FROM downloads")
    abstract fun observeTotalBytes(): Flow<Long>

    /** Holds every queued or running download of the server (the notification's "Pause all"). */
    @Query(
        """
        UPDATE downloads SET state = 'Paused', updatedAt = :now
        WHERE serverId = :serverId AND state IN ('Queued', 'Downloading')
        """,
    )
    abstract suspend fun pauseUnfinished(serverId: String, now: Long)

    /**
     * Marks a running download finished. Returns false when the row is no longer Downloading
     * (paused, removed): the caller then discards the file.
     */
    open suspend fun complete(serverId: String, songId: String, path: String, bytes: Long, now: Long): Boolean =
        completeRow(serverId, songId, path, bytes, now) > 0

    @Query(
        """
        UPDATE downloads SET state = 'Completed', filePath = :path, bytesDownloaded = :bytes, totalBytes = :bytes,
            failureReason = NULL, attempts = 0, updatedAt = :now
        WHERE serverId = :serverId AND songId = :songId AND state = 'Downloading'
        """,
    )
    protected abstract suspend fun completeRow(
        serverId: String,
        songId: String,
        path: String,
        bytes: Long,
        now: Long,
    ): Int

    /** Saves how far a stopped download got. Only touches a row that is still Downloading. */
    @Query(
        """
        UPDATE downloads SET state = :state, bytesDownloaded = :bytes, totalBytes = :total, failureReason = :reason,
            updatedAt = :now
        WHERE serverId = :serverId AND songId = :songId AND state = 'Downloading'
        """,
    )
    abstract suspend fun finishAttempt(
        serverId: String,
        songId: String,
        state: DownloadState,
        bytes: Long,
        total: Long?,
        reason: String?,
        now: Long,
    ): Int

    /** Counts a failed attempt against a song that is still Downloading. Call before [finishAttempt]. */
    @Query(
        """
        UPDATE downloads SET attempts = attempts + 1
        WHERE serverId = :serverId AND songId = :songId AND state = 'Downloading'
        """,
    )
    abstract suspend fun countAttempt(serverId: String, songId: String)

    /** Takes back one [countAttempt], and the failure it may have led to. */
    @Query(
        """
        UPDATE downloads SET attempts = attempts - 1, state = 'Queued'
        WHERE serverId = :serverId AND songId = :songId AND attempts > 0 AND state IN ('Queued', 'Failed')
        """,
    )
    abstract suspend fun forgiveAttempt(serverId: String, songId: String)

    /** Whether the row is still Downloading: false once it was paused or removed mid-download. */
    @Query(
        "SELECT COUNT(*) > 0 FROM downloads WHERE serverId = :serverId AND songId = :songId AND state = 'Downloading'",
    )
    abstract suspend fun isDownloading(serverId: String, songId: String): Boolean

    /** Moves [songIds] in state [from] to [to]; for pause, resume and retry. Queueing forgets failed attempts. */
    @Transaction
    open suspend fun transition(
        serverId: String,
        songIds: Collection<String>,
        from: Collection<DownloadState>,
        to: DownloadState,
        now: Long,
    ) {
        songIds.chunked(SQL_CHUNK).forEach { transitionChunk(serverId, it, from.toList(), to, now) }
    }

    @Query(
        """
        UPDATE downloads SET state = :to, updatedAt = :now,
            attempts = CASE WHEN :to = 'Queued' THEN 0 ELSE attempts END
        WHERE serverId = :serverId AND songId IN (:songIds) AND state IN (:from)
        """,
    )
    protected abstract suspend fun transitionChunk(
        serverId: String,
        songIds: List<String>,
        from: List<DownloadState>,
        to: DownloadState,
        now: Long,
    )
}

@Dao
interface SyncMetadataDao {
    @Query("SELECT * FROM sync_metadata WHERE serverId = :serverId")
    suspend fun get(serverId: String): SyncMetadataEntity?

    @Query("SELECT * FROM sync_metadata WHERE serverId = :serverId")
    fun observe(serverId: String): Flow<SyncMetadataEntity?>

    @Upsert
    suspend fun upsert(metadata: SyncMetadataEntity)
}

@Dao
interface ServerCapabilitiesDao {
    @Query("SELECT * FROM server_capabilities WHERE serverId = :serverId")
    suspend fun get(serverId: String): ServerCapabilitiesEntity?

    @Upsert
    suspend fun upsert(capabilities: ServerCapabilitiesEntity)
}

/** Lyrics kept with downloaded songs. */
@Dao
abstract class LyricsDao {
    @Query("SELECT * FROM lyrics WHERE serverId = :serverId AND songId = :songId")
    abstract suspend fun get(serverId: String, songId: String): LyricsEntity?

    /** Downloaded songs whose lyrics were never fetched. */
    @Query(
        """
        SELECT d.songId FROM downloads d WHERE d.serverId = :serverId AND d.state = 'Completed' AND NOT EXISTS (
            SELECT 1 FROM lyrics l WHERE l.serverId = d.serverId AND l.songId = d.songId
        )
        """,
    )
    abstract suspend fun downloadsWithout(serverId: String): List<String>

    @Upsert
    abstract suspend fun upsert(lyrics: LyricsEntity)

    @Transaction
    open suspend fun delete(serverId: String, songIds: Collection<String>) {
        songIds.chunked(SQL_CHUNK).forEach { deleteChunk(serverId, it) }
    }

    @Query("DELETE FROM lyrics WHERE serverId = :serverId AND songId IN (:songIds)")
    protected abstract suspend fun deleteChunk(serverId: String, songIds: List<String>)
}

/** Full-text search over the FTS4 tables. Pass a `MATCH` expression from FtsQuery. */
@Dao
interface SearchDao {
    @Query(
        """
        SELECT songs.* FROM songs JOIN songs_fts ON songs.rowid = songs_fts.rowid
        WHERE songs_fts MATCH :match AND songs.serverId = :serverId
        ORDER BY songs.sortName LIMIT :limit
        """,
    )
    suspend fun songs(serverId: String, match: String, limit: Int): List<SongEntity>

    @Query(
        """
        SELECT albums.* FROM albums JOIN albums_fts ON albums.rowid = albums_fts.rowid
        WHERE albums_fts MATCH :match AND albums.serverId = :serverId
        ORDER BY albums.sortName LIMIT :limit
        """,
    )
    suspend fun albums(serverId: String, match: String, limit: Int): List<AlbumEntity>

    @Query(
        """
        SELECT artists.* FROM artists JOIN artists_fts ON artists.rowid = artists_fts.rowid
        WHERE artists_fts MATCH :match AND artists.serverId = :serverId
        ORDER BY artists.sortName LIMIT :limit
        """,
    )
    suspend fun artists(serverId: String, match: String, limit: Int): List<ArtistEntity>
}

/**
 * Removes everything stored for a server, for when its account is deleted. ServerDataDaoTest fails
 * when a table with a serverId column is missing here.
 */
@Dao
abstract class ServerDataDao {
    @Transaction
    open suspend fun deleteServer(serverId: String) {
        deleteSongs(serverId)
        deleteAlbums(serverId)
        deleteAlbumArtists(serverId)
        deleteAlbumGenres(serverId)
        deleteArtists(serverId)
        deleteGenres(serverId)
        deletePlaylistSongs(serverId)
        deletePlaylists(serverId)
        deleteAlbumLists(serverId)
        deleteQueueItems(serverId)
        deleteQueueState(serverId)
        deleteQueueSyncState(serverId)
        deleteScrobbles(serverId)
        deletePendingStars(serverId)
        deleteDownloads(serverId)
        deletePins(serverId)
        deleteSyncMetadata(serverId)
        deleteCapabilities(serverId)
        deleteLyrics(serverId)
    }

    @Query("DELETE FROM songs WHERE serverId = :serverId")
    protected abstract suspend fun deleteSongs(serverId: String)

    @Query("DELETE FROM albums WHERE serverId = :serverId")
    protected abstract suspend fun deleteAlbums(serverId: String)

    @Query("DELETE FROM album_artists WHERE serverId = :serverId")
    protected abstract suspend fun deleteAlbumArtists(serverId: String)

    @Query("DELETE FROM album_genres WHERE serverId = :serverId")
    protected abstract suspend fun deleteAlbumGenres(serverId: String)

    @Query("DELETE FROM artists WHERE serverId = :serverId")
    protected abstract suspend fun deleteArtists(serverId: String)

    @Query("DELETE FROM genres WHERE serverId = :serverId")
    protected abstract suspend fun deleteGenres(serverId: String)

    @Query("DELETE FROM playlist_songs WHERE serverId = :serverId")
    protected abstract suspend fun deletePlaylistSongs(serverId: String)

    @Query("DELETE FROM playlists WHERE serverId = :serverId")
    protected abstract suspend fun deletePlaylists(serverId: String)

    @Query("DELETE FROM album_list_entries WHERE serverId = :serverId")
    protected abstract suspend fun deleteAlbumLists(serverId: String)

    @Query("DELETE FROM queue_items WHERE serverId = :serverId")
    protected abstract suspend fun deleteQueueItems(serverId: String)

    @Query("DELETE FROM queue_state WHERE serverId = :serverId")
    protected abstract suspend fun deleteQueueState(serverId: String)

    @Query("DELETE FROM queue_sync_state WHERE serverId = :serverId")
    protected abstract suspend fun deleteQueueSyncState(serverId: String)

    @Query("DELETE FROM pending_scrobbles WHERE serverId = :serverId")
    protected abstract suspend fun deleteScrobbles(serverId: String)

    @Query("DELETE FROM pending_stars WHERE serverId = :serverId")
    protected abstract suspend fun deletePendingStars(serverId: String)

    @Query("DELETE FROM downloads WHERE serverId = :serverId")
    protected abstract suspend fun deleteDownloads(serverId: String)

    @Query("DELETE FROM pins WHERE serverId = :serverId")
    protected abstract suspend fun deletePins(serverId: String)

    @Query("DELETE FROM sync_metadata WHERE serverId = :serverId")
    protected abstract suspend fun deleteSyncMetadata(serverId: String)

    @Query("DELETE FROM server_capabilities WHERE serverId = :serverId")
    protected abstract suspend fun deleteCapabilities(serverId: String)

    @Query("DELETE FROM lyrics WHERE serverId = :serverId")
    protected abstract suspend fun deleteLyrics(serverId: String)
}
