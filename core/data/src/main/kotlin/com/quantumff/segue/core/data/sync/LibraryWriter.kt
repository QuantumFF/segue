package com.quantumff.segue.core.data.sync

import com.quantumff.segue.core.data.model.artistCrossRefs
import com.quantumff.segue.core.data.model.asEntity
import com.quantumff.segue.core.data.model.genreCrossRefs
import com.quantumff.segue.core.data.model.songEntities
import com.quantumff.segue.core.database.TransactionRunner
import com.quantumff.segue.core.database.dao.AlbumDao
import com.quantumff.segue.core.database.dao.ArtistDao
import com.quantumff.segue.core.database.dao.PendingStarDao
import com.quantumff.segue.core.database.dao.PlaylistDao
import com.quantumff.segue.core.database.dao.SongDao
import com.quantumff.segue.core.database.model.AlbumEntity
import com.quantumff.segue.core.database.model.ArtistEntity
import com.quantumff.segue.core.database.model.SongEntity
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.network.model.NetworkAlbum
import com.quantumff.segue.core.network.model.NetworkArtist
import com.quantumff.segue.core.network.model.NetworkChild
import com.quantumff.segue.core.network.model.NetworkPlaylist
import javax.inject.Inject

/**
 * Writes network results into Room, one transaction per call. Shared by sync and refreshes.
 *
 * Every artist, album and song the server sends goes through here, because a favorite still waiting
 * to be sent ([PendingStars]) must win over the server's older state.
 */
internal class LibraryWriter @Inject constructor(
    private val artistDao: ArtistDao,
    private val albumDao: AlbumDao,
    private val songDao: SongDao,
    private val playlistDao: PlaylistDao,
    private val pendingStarDao: PendingStarDao,
    private val transactions: TransactionRunner,
) {
    /** Returns the artists as stored. */
    suspend fun writeArtists(serverId: String, artists: List<NetworkArtist>): List<ArtistEntity> = transactions.run {
        artists.map { it.asEntity(serverId) }.keepingPendingStars(serverId).also { artistDao.upsertAll(it) }
    }

    /**
     * Stores albums from `getAlbum` with their complete track lists, and deletes [missing] albums
     * (listed earlier but gone by the time they were fetched).
     */
    suspend fun writeAlbums(serverId: String, albums: List<NetworkAlbum>, missing: Collection<String> = emptyList()) {
        val ids = albums.map { it.id }
        transactions.run {
            writeAlbumSummaries(serverId, albums)
            albumDao.replaceAlbumArtists(serverId, ids, albums.flatMap { it.artistCrossRefs(serverId) })
            albumDao.replaceAlbumGenres(serverId, ids, albums.flatMap { it.genreCrossRefs(serverId) })
            val songs = albums.flatMap { it.song.songEntities(serverId) }
            songDao.replaceSongsOfAlbums(serverId, ids, songs.keepingPendingStars(serverId))
            albumDao.deleteByIds(serverId, missing)
        }
    }

    /** Stores albums from a list endpoint. Their songs are left alone. Returns the albums as stored. */
    suspend fun writeAlbumSummaries(serverId: String, albums: List<NetworkAlbum>): List<AlbumEntity> =
        transactions.run {
            albums.map { it.asEntity(serverId) }.keepingPendingStars(serverId).also { albumDao.upsertAll(it) }
        }

    /** Stores playlists from `getPlaylist`, with their entries as songs. */
    suspend fun writePlaylists(serverId: String, playlists: List<NetworkPlaylist>) {
        transactions.run {
            playlists.forEach { playlist ->
                val songs = writeSongs(serverId, playlist.entry)
                playlistDao.replacePlaylist(playlist.asEntity(serverId), songs.map { it.id })
            }
        }
    }

    /** Returns the songs as stored, in the order given. Directories are left out. */
    suspend fun writeSongs(serverId: String, songs: List<NetworkChild>): List<SongEntity> = transactions.run {
        songs.songEntities(serverId).keepingPendingStars(serverId).also { songDao.upsertAll(it) }
    }

    @JvmName("artistsKeepingPendingStars")
    private suspend fun List<ArtistEntity>.keepingPendingStars(serverId: String) =
        keepingPendingStars(serverId, MediaKind.Artist, { it.id }, { it.starredAt }) { copy(starredAt = it) }

    @JvmName("albumsKeepingPendingStars")
    private suspend fun List<AlbumEntity>.keepingPendingStars(serverId: String) =
        keepingPendingStars(serverId, MediaKind.Album, { it.id }, { it.starredAt }) { copy(starredAt = it) }

    @JvmName("songsKeepingPendingStars")
    private suspend fun List<SongEntity>.keepingPendingStars(serverId: String) =
        keepingPendingStars(serverId, MediaKind.Song, { it.id }, { it.starredAt }) { copy(starredAt = it) }

    /**
     * The entities from the server with waiting favorites put back over the server's state. That
     * state is noted on the waiting change, to go back to if the server refuses it.
     */
    private suspend fun <E> List<E>.keepingPendingStars(
        serverId: String,
        kind: MediaKind,
        id: (E) -> String,
        starredAt: (E) -> Long?,
        withStarredAt: E.(Long?) -> E,
    ): List<E> {
        val waiting = pendingStarDao.getAll(serverId).filter { it.kind == kind }.associateBy { it.itemId }
        if (waiting.isEmpty()) return this
        return map { entity ->
            val change = waiting[id(entity)] ?: return@map entity
            pendingStarDao.setServerState(change.id, starredAt(entity))
            entity.withStarredAt(change.starredAt)
        }
    }
}
