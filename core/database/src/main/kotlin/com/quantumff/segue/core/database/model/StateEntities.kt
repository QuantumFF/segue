package com.quantumff.segue.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.Lyrics
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.PinKind

/**
 * The local play queue snapshot: where playback was, so it can resume offline. [currentIndex]
 * points into the queue items, which are in play order (queues are never shuffled in place).
 * The source columns are the queue source's `QueueSourceRecord`; [sourceKind] is null for a queue
 * saved before the source was kept.
 */
@Entity(tableName = "queue_state")
data class QueueStateEntity(
    @PrimaryKey val serverId: String,
    val currentIndex: Int,
    val positionMillis: Long,
    val updatedAt: Long,
    val sourceKind: String? = null,
    val sourceId: String? = null,
    val sourceName: String? = null,
    @ColumnInfo(defaultValue = "0") val sourceShuffled: Boolean = false,
)

/** The snapshot's tracks by position. The same song may appear more than once. */
@Entity(tableName = "queue_items", primaryKeys = ["serverId", "position"])
data class QueueItemEntity(val serverId: String, val position: Int, val songId: String)

/**
 * Queue sync bookkeeping per server. [seenRemoteChangedAt] is the server's `changed` time of the
 * newest server queue this device has accounted for: its own save, or another client's save that
 * the user adopted or dismissed. It is a server timestamp, so comparing it with later server
 * timestamps does not depend on this device's clock.
 */
@Entity(tableName = "queue_sync_state")
data class QueueSyncStateEntity(@PrimaryKey val serverId: String, val seenRemoteChangedAt: Long)

/**
 * A favorite or unfavorite the server has not accepted yet. An item has at most one, its latest:
 * inserting another replaces it under a new [id], which tells the two apart while one is on its way.
 */
@Entity(tableName = "pending_stars", indices = [Index("serverId", "kind", "itemId", unique = true)])
data class PendingStarEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val serverId: String,
    val kind: MediaKind,
    val itemId: String,
    /** The item's `starredAt` as the user left it; null unfavorites it. */
    val starredAt: Long?,
    /** The item's `starredAt` as last known on the server, to go back to if it refuses the change. */
    val serverStarredAt: Long?,
)

/** A play not yet sent to the server. Sent in batches with one `scrobble` call. */
@Entity(tableName = "pending_scrobbles", indices = [Index("serverId", "playedAt")])
data class PendingScrobbleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val serverId: String,
    val songId: String,
    val playedAt: Long,
    val submission: Boolean,
)

/**
 * A song kept on the device for offline use. Rows exist while some pin covers the song; the file
 * is at [filePath] once [state] is Completed. Live byte progress of a running download is kept in
 * memory, not here, so progress does not rewrite the table many times a second.
 */
@Entity(
    tableName = "downloads",
    primaryKeys = ["serverId", "songId"],
    indices = [Index("serverId", "state"), Index("state", "updatedAt")],
)
data class DownloadEntity(
    val serverId: String,
    val songId: String,
    val state: DownloadState,
    /** The file size once completed; bytes saved so far for a paused or interrupted download. */
    val bytesDownloaded: Long = 0,
    val totalBytes: Long? = null,
    val filePath: String? = null,
    val failureReason: String? = null,
    /** When the row last changed state. Queued rows download oldest first. */
    val updatedAt: Long,
    /** Attempts that failed through this song's own trouble, since it was last queued by the user. */
    @ColumnInfo(defaultValue = "0") val attempts: Int = 0,
)

/**
 * An album, playlist, artist or song pinned for offline use. The songs it covers are worked out
 * from the library tables each time, so a pinned playlist follows its server copy and an artist
 * pin picks up new albums. [name] and [coverArtId] are kept for display if the item disappears.
 */
@Entity(tableName = "pins", primaryKeys = ["serverId", "kind", "itemId"])
data class PinEntity(
    val serverId: String,
    val kind: PinKind,
    val itemId: String,
    val name: String,
    val coverArtId: String? = null,
    val createdAt: Long,
)

/** One song covered by one pin. A song covered by several pins appears once per pin. */
data class PinSongRow(val kind: PinKind, val itemId: String, val songId: String)

/** Library sync bookkeeping per server. */
@Entity(tableName = "sync_metadata")
data class SyncMetadataEntity(
    @PrimaryKey val serverId: String,
    /** `getArtists` `lastModified` from the last sync. */
    val artistsLastModified: Long? = null,
    val lastFullSyncAt: Long? = null,
    val lastSyncAt: Long? = null,
)

/** Cached result of capability detection. [extensions] maps names to versions. */
@Entity(tableName = "server_capabilities")
data class ServerCapabilitiesEntity(
    @PrimaryKey val serverId: String,
    val apiVersion: String,
    val openSubsonic: Boolean,
    val serverType: String?,
    val serverVersion: String?,
    val extensions: ExtensionMap,
    val detectedAt: Long,
)

/** OpenSubsonic extension names to supported versions. */
data class ExtensionMap(val versions: Map<String, List<Int>> = emptyMap())

/**
 * The lyrics of a downloaded song, kept with the download so they show offline (DESIGN.md §4.9).
 * A row with no [lyrics] means the server has none for the song.
 */
@Entity(tableName = "lyrics", primaryKeys = ["serverId", "songId"])
data class LyricsEntity(val serverId: String, val songId: String, val lyrics: LyricsList)

/** Every lyrics track of a song, synced ones first. */
data class LyricsList(val items: List<Lyrics> = emptyList())
