package com.quantumff.segue.core.data.play

import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.download.OfflineModeRepository
import com.quantumff.segue.core.data.exceptionOrNull
import com.quantumff.segue.core.data.getOrNull
import com.quantumff.segue.core.data.remoteOutcome
import com.quantumff.segue.core.data.repository.AlbumRepository
import com.quantumff.segue.core.data.repository.ArtistRepository
import com.quantumff.segue.core.data.repository.PlaylistRepository
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.ArtistAlbums
import com.quantumff.segue.core.model.PlayTarget
import com.quantumff.segue.core.model.Song
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/**
 * The songs a [PlayTarget] stands for, in play order: the one place that knows what playing an
 * album, a playlist or an artist means. Room first; songs not synced yet are fetched, but not while Offline.
 */
class PlayTargetSongs @Inject constructor(
    private val albums: AlbumRepository,
    private val playlists: PlaylistRepository,
    private val artists: ArtistRepository,
    private val offlineMode: OfflineModeRepository,
) {
    /**
     * Songs that can't be fetched don't cost the ones that can: throws RemoteException only when that
     * leaves none at all.
     */
    suspend fun songsFor(target: PlayTarget): List<Song> = Lookup().songsFor(target)

    /** One [songsFor] call. Once the server can't be reached it asks for nothing more and uses what Room has. */
    private inner class Lookup {
        private var isServerUnreachable = false
        private val roomOnly get() = offlineMode.isOffline.value || isServerUnreachable

        suspend fun songsFor(target: PlayTarget): List<Song> = when (target) {
            is PlayTarget.Songs -> target.songs

            is PlayTarget.Album -> albumSongs(target.albumId)

            is PlayTarget.Playlist -> if (roomOnly) {
                playlists.playlistSongs(target.playlistId).first()
            } else {
                playlists.songsForPlayback(target.playlistId)
            }

            is PlayTarget.Artist -> if (roomOnly) {
                artistSongsOnDevice(target.artistId)
            } else {
                artistSongs(target.artistId)
            }

            is PlayTarget.Each -> {
                val gathered = gather(target.targets) { songsFor(it) }
                gathered.songs.ifEmpty { throwOrEmpty(gathered.failure) }
            }
        }

        private suspend fun albumSongs(albumId: String): List<Song> =
            if (isServerUnreachable) albums.albumSongs(albumId).first() else albums.songsForPlayback(albumId)

        /** Top songs; without them (none, or no server) every album's songs in page order. */
        private suspend fun artistSongs(artistId: String): List<Song> {
            val top = remoteOutcome { artists.topSongs(artistId) }
            top.getOrNull()?.ifEmpty { null }?.let { return it }
            val gathered = gather(albumsInPageOrder(artistId)) { albumSongs(it.id) }
            return gathered.songs
                .ifEmpty { artists.artistSongs(artistId).first() }
                .ifEmpty { throwOrEmpty(gathered.failure ?: top.exceptionOrNull()) }
        }

        /**
         * Every album's songs in page order, then the artist's songs on albums that are not on their page, so an
         * artist with a downloaded song always plays.
         */
        private suspend fun artistSongsOnDevice(artistId: String): List<Song> {
            val onAlbums = albumsInPageOrder(artistId).flatMap { albums.albumSongs(it.id).first() }
            return (onAlbums + artists.artistSongs(artistId).first()).distinctBy { it.id }
        }

        /** The [songs] of each of [items] in turn, without those that fail to load. */
        private suspend fun <T> gather(items: List<T>, songs: suspend (T) -> List<Song>): Gathered {
            var failure: RemoteException? = null
            val gathered = items.flatMap { item ->
                try {
                    songs(item)
                } catch (e: RemoteException) {
                    // An HTTP error came from a server that answers, which may have the others.
                    if (e is RemoteException.Unreachable && e.httpCode == null) isServerUnreachable = true
                    failure = failure ?: e
                    emptyList()
                }
            }
            return Gathered(gathered, failure)
        }
    }

    private suspend fun albumsInPageOrder(artistId: String): List<Album> =
        ArtistAlbums.of(artistId, artists.artistAlbums(artistId).first()).inPageOrder

    /** No songs, because of [failure] if there is one. */
    private fun throwOrEmpty(failure: RemoteException?): List<Song> {
        failure?.let { throw it }
        return emptyList()
    }

    /** The [songs] that loaded, and the first [failure] among those that didn't. */
    private class Gathered(val songs: List<Song>, val failure: RemoteException?)
}
