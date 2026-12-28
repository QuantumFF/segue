package com.quantumff.segue.core.data.sync

import com.quantumff.segue.core.data.model.artistCrossRefs
import com.quantumff.segue.core.data.model.asEntity
import com.quantumff.segue.core.data.model.genreCrossRefs
import com.quantumff.segue.core.data.model.songEntities
import com.quantumff.segue.core.database.TransactionRunner
import com.quantumff.segue.core.database.dao.AlbumDao
import com.quantumff.segue.core.database.dao.ArtistDao
import com.quantumff.segue.core.database.dao.DownloadDao
import com.quantumff.segue.core.database.dao.PendingStarDao
import com.quantumff.segue.core.database.dao.PlaylistDao
import com.quantumff.segue.core.database.dao.SongDao
import com.quantumff.segue.core.database.model.AlbumEntity
import com.quantumff.segue.core.database.model.ArtistEntity
import com.quantumff.segue.core.database.model.SongEntity
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.network.model.NetworkAlbum
import com.quantumff.segue.core.network.model.NetworkArtist
import com.quantumff.segue.core.network.model.NetworkChild
import com.quantumff.segue.core.network.model.NetworkPlaylist
import javax.inject.Inject
import kotlinx.coroutines.flow.first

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
    private val downloadDao: DownloadDao,
    private val transactions: TransactionRunner,
) {
    /** Returns the artists as stored. */
    suspend fun writeArtists(serverId: String, artists: List<NetworkArtist>): List<ArtistEntity> = transactions.run {
        artists.map { it.asEntity(serverId) }.keepingPendingStars(serverId).also { artistDao.upsertAll(it) }
    }

    /**
     * Stores albums from `getAlbum` with their complete track lists. An album that came without songs
     * is left as it is if its songs are known: Navidrome answers like that while the files are missing,
     * for example when its music folder isn't mounted, and downloads must outlive that. So must those
     * of an album that came with fewer songs than it had, while the server still counts as many.
     */
    suspend fun writeAlbums(serverId: String, albums: List<NetworkAlbum>) {
        transactions.run { songDao.deleteByIds(serverId, writeAlbumsKeepingRemovedSongs(serverId, albums)) }
    }

    /**
     * [writeAlbums], but songs no longer on these albums are only returned, by ID, for the caller to
     * delete: they may have moved to an album it has yet to fetch.
     */
    suspend fun writeAlbumsKeepingRemovedSongs(serverId: String, albums: List<NetworkAlbum>): List<String> =
        transactions.run {
            val withoutSongs = albums.filter { it.song.isEmpty() }.map { it.id }
            val leftAlone = songDao.getByAlbumIds(serverId, withoutSongs).mapTo(HashSet()) { it.albumId }
            val written = albums.filterNot { it.id in leftAlone }
            val ids = written.map { it.id }
            val someFilesMissing = written.filter { album ->
                album.song.size < album.songCount &&
                    album.songCount >= (albumDao.observe(serverId, album.id).first()?.songCount ?: 0)
            }
            writeAlbumSummaries(serverId, written)
            albumDao.replaceAlbumArtists(serverId, ids, written.flatMap { it.artistCrossRefs(serverId) })
            albumDao.replaceAlbumGenres(serverId, ids, written.flatMap { it.genreCrossRefs(serverId) })
            val songs = written.flatMap { it.song.songEntities(serverId) }
            val known = songDao.getByAlbumIds(serverId, someFilesMissing.map { it.id })
            val unavailable = downloaded(serverId, known).mapTo(HashSet()) { it.id }
            songDao.replaceSongsOfAlbums(serverId, ids, songs.keepingPendingStars(serverId), deleteRemoved = false)
                .filterNot { it in unavailable }
        }

    /** Stores albums from a list endpoint. Their songs are left alone. Returns the albums as stored. */
    suspend fun writeAlbumSummaries(serverId: String, albums: List<NetworkAlbum>): List<AlbumEntity> =
        transactions.run {
            albums.map { it.asEntity(serverId) }.keepingPendingStars(serverId).also { albumDao.upsertAll(it) }
        }

    /**
     * Stores playlists from `getPlaylist`, with their entries as songs. One that counts songs but came
     * without any is left as it is if its songs are known, as in [writeAlbums]. One that came with fewer
     * than it had, while the server counts as many as before, keeps the downloaded ones at its end.
     */
    suspend fun writePlaylists(serverId: String, playlists: List<NetworkPlaylist>) {
        transactions.run {
            playlists.forEach { playlist ->
                val known = playlistDao.observeSongs(serverId, playlist.id).first()
                if (playlist.entry.isEmpty() && playlist.songCount > 0 && known.isNotEmpty()) return@forEach
                val before = playlistDao.observe(serverId, playlist.id).first()?.songCount ?: 0
                val songs = writeSongs(serverId, playlist.entry).map { it.id }
                val someFilesMissing =
                    songs.size < minOf(known.size, playlist.songCount) && playlist.songCount >= before
                val unavailable = if (someFilesMissing) {
                    downloaded(serverId, known).map { it.id }.filterNot { it in songs }
                } else {
                    emptyList()
                }
                playlistDao.replacePlaylist(playlist.asEntity(serverId), songs + unavailable)
            }
        }
    }

    private suspend fun downloaded(serverId: String, songs: List<SongEntity>): List<SongEntity> =
        songs.filter { downloadDao.get(serverId, it.id)?.state == DownloadState.Completed }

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
