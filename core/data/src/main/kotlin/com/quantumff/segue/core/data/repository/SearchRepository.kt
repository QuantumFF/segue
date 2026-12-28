package com.quantumff.segue.core.data.repository

import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.download.OfflineModeRepository
import com.quantumff.segue.core.data.session.SubsonicClientProvider
import com.quantumff.segue.core.data.sync.LibraryWriter
import com.quantumff.segue.core.database.FtsQuery
import com.quantumff.segue.core.database.dao.PlaylistDao
import com.quantumff.segue.core.database.dao.SearchDao
import com.quantumff.segue.core.database.model.asExternalModel
import com.quantumff.segue.core.model.SearchResult
import com.quantumff.segue.core.network.SubsonicException
import com.quantumff.segue.core.network.model.NetworkSearchResult3
import javax.inject.Inject
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

interface SearchRepository {
    /**
     * Emits local full-text matches at once, then the server's `search3` results merged in front
     * (server results are also stored in Room). Playlists are matched by name in Room only.
     * If the server search fails, or is skipped because the device is Offline, the local results stand.
     * Debounce typing before calling.
     */
    fun search(query: String): Flow<SearchResult>

    /** Local full-text matches only, in one emission. Cheap enough to run on every keystroke. */
    fun searchLocal(query: String): Flow<SearchResult>
}

internal class OfflineFirstSearchRepository @Inject constructor(
    private val clients: SubsonicClientProvider,
    private val searchDao: SearchDao,
    private val writer: LibraryWriter,
    private val playlistDao: PlaylistDao,
    private val offlineMode: OfflineModeRepository,
    @Dispatcher(SegueDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : SearchRepository {
    override fun search(query: String): Flow<SearchResult> = flow {
        val serverId = clients.activeServerId.first()
        val match = FtsQuery.prefixMatch(query)
        if (serverId == null || match == null) {
            emit(SearchResult.Empty)
            return@flow
        }
        val local = localSearch(serverId, query, match)
        emit(local)

        if (offlineMode.isOffline.value) return@flow
        val remote = try {
            clients.client(serverId)
                .search3(query.trim(), artistCount = ARTIST_LIMIT, albumCount = ALBUM_LIMIT, songCount = SONG_LIMIT)
        } catch (_: RemoteException.NotSignedIn) {
            return@flow
        } catch (_: SubsonicException) {
            return@flow
        }
        emit(storeAndMerge(serverId, remote, local))
    }.flowOn(ioDispatcher)

    override fun searchLocal(query: String): Flow<SearchResult> = flow {
        val serverId = clients.activeServerId.first()
        val match = FtsQuery.prefixMatch(query)
        emit(if (serverId == null || match == null) SearchResult.Empty else localSearch(serverId, query, match))
    }.flowOn(ioDispatcher)

    private suspend fun localSearch(serverId: String, query: String, match: String) = SearchResult(
        artists = searchDao.artists(serverId, match, ARTIST_LIMIT).map { it.asExternalModel() }.toImmutableList(),
        albums = searchDao.albums(serverId, match, ALBUM_LIMIT).map { it.asExternalModel() }.toImmutableList(),
        songs = searchDao.songs(serverId, match, SONG_LIMIT).map { it.asExternalModel() }.toImmutableList(),
        includesServerResults = false,
        playlists = playlistDao.search(serverId, query, PLAYLIST_LIMIT).map { it.asExternalModel() }.toImmutableList(),
    )

    /** Stores the server results and puts them first, in its relevance order, then local-only matches. */
    private suspend fun storeAndMerge(serverId: String, remote: NetworkSearchResult3, local: SearchResult) =
        SearchResult(
            artists = (writer.writeArtists(serverId, remote.artist).map { it.asExternalModel() } + local.artists)
                .distinctBy { it.id }.toImmutableList(),
            albums = (writer.writeAlbumSummaries(serverId, remote.album).map { it.asExternalModel() } + local.albums)
                .distinctBy { it.id }.toImmutableList(),
            songs = (writer.writeSongs(serverId, remote.song).map { it.asExternalModel() } + local.songs)
                .distinctBy { it.id }.toImmutableList(),
            includesServerResults = true,
            // search3 has no playlists: they are always the local matches.
            playlists = local.playlists,
        )

    private companion object {
        const val ARTIST_LIMIT = 20
        const val ALBUM_LIMIT = 20
        const val SONG_LIMIT = 50
        const val PLAYLIST_LIMIT = 20
    }
}
