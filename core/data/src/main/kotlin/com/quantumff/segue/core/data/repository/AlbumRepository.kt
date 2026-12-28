package com.quantumff.segue.core.data.repository

import androidx.paging.PagingData
import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.download.OfflineModeRepository
import com.quantumff.segue.core.data.exceptionOrNull
import com.quantumff.segue.core.data.remote
import com.quantumff.segue.core.data.remoteOutcome
import com.quantumff.segue.core.data.session.SubsonicClientProvider
import com.quantumff.segue.core.data.session.requireActiveServerId
import com.quantumff.segue.core.data.sync.LibraryWriter
import com.quantumff.segue.core.database.TransactionRunner
import com.quantumff.segue.core.database.dao.AlbumDao
import com.quantumff.segue.core.database.dao.AlbumListDao
import com.quantumff.segue.core.database.dao.DownloadDao
import com.quantumff.segue.core.database.dao.SongDao
import com.quantumff.segue.core.database.model.AlbumEntity
import com.quantumff.segue.core.database.model.SongEntity
import com.quantumff.segue.core.database.model.asExternalModel
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.AlbumFilter
import com.quantumff.segue.core.model.AlbumListType
import com.quantumff.segue.core.model.AlbumSortOrder
import com.quantumff.segue.core.model.SectionIndex
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.sectionIndex
import java.io.IOException
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

interface AlbumRepository {
    fun albums(sort: AlbumSortOrder, filter: AlbumFilter = AlbumFilter()): Flow<PagingData<Album>>

    /** How many albums [filter] matches. */
    fun albumCount(filter: AlbumFilter = AlbumFilter()): Flow<Int>

    /** Where each initial starts in [albums] with the same [sort] and [filter]; null for a sort that isn't by name. */
    fun albumSections(sort: AlbumSortOrder, filter: AlbumFilter = AlbumFilter()): Flow<SectionIndex?>

    /** Release years in the library, newest first, for the year filter. */
    val albumYears: Flow<ImmutableList<Int>>

    fun album(id: String): Flow<Album?>

    /** In disc, then track order. */
    fun albumSongs(id: String): Flow<ImmutableList<Song>>

    /** A server-ordered list such as recently played, as last refreshed. For home sections. */
    fun albumList(type: AlbumListType): Flow<ImmutableList<Album>>

    val starredAlbums: Flow<ImmutableList<Album>>

    /** Fetches the album and its songs. An album deleted on the server is removed. Throws RemoteException. */
    suspend fun refreshAlbum(id: String)

    /**
     * The album's songs in disc and track order, for playing it from a card or menu: from Room, with the
     * missing ones fetched first unless the device is Offline. The songs Room has are enough when they can't
     * be fetched; throws RemoteException when it has none.
     */
    suspend fun songsForPlayback(id: String): ImmutableList<Song>

    /**
     * Fetches the album's songs unless Room has them all: some may have come through search or a playlist.
     * Asks the server even Offline. Throws RemoteException.
     */
    suspend fun fetchMissingSongs(id: String)

    /** Fetches the first [size] albums of [type]. Throws RemoteException. */
    suspend fun refreshAlbumList(type: AlbumListType, size: Int = DEFAULT_LIST_SIZE)

    companion object {
        const val DEFAULT_LIST_SIZE = 20
    }
}

internal class OfflineFirstAlbumRepository @Inject constructor(
    private val clients: SubsonicClientProvider,
    private val albumDao: AlbumDao,
    private val songDao: SongDao,
    private val albumListDao: AlbumListDao,
    private val downloadDao: DownloadDao,
    private val writer: LibraryWriter,
    private val transactions: TransactionRunner,
    private val offlineMode: OfflineModeRepository,
    @Dispatcher(SegueDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : AlbumRepository {
    override fun albums(sort: AlbumSortOrder, filter: AlbumFilter): Flow<PagingData<Album>> =
        clients.pagedForActiveServer(
            source = { serverId ->
                val starred = filter.starred
                val (genre, year) = filter.genre to filter.year
                val downloaded = filter.downloaded
                if (downloaded != null) {
                    when (sort) {
                        AlbumSortOrder.Name ->
                            albumDao.downloadFilteredPagingSourceByName(serverId, starred, genre, year, downloaded)

                        AlbumSortOrder.Artist ->
                            albumDao.downloadFilteredPagingSourceByArtist(serverId, starred, genre, year, downloaded)

                        AlbumSortOrder.RecentlyAdded -> albumDao.downloadFilteredPagingSourceByRecentlyAdded(
                            serverId,
                            starred,
                            genre,
                            year,
                            downloaded,
                        )

                        AlbumSortOrder.Year ->
                            albumDao.downloadFilteredPagingSourceByYear(serverId, starred, genre, year, downloaded)
                    }
                } else {
                    when (sort) {
                        AlbumSortOrder.Name -> albumDao.pagingSourceByName(serverId, starred, genre, year)

                        AlbumSortOrder.Artist -> albumDao.pagingSourceByArtist(serverId, starred, genre, year)

                        AlbumSortOrder.RecentlyAdded -> albumDao.pagingSourceByRecentlyAdded(
                            serverId,
                            starred,
                            genre,
                            year,
                        )

                        AlbumSortOrder.Year -> albumDao.pagingSourceByYear(serverId, starred, genre, year)
                    }
                }
            },
            mapper = AlbumEntity::asExternalModel,
        )

    override fun albumCount(filter: AlbumFilter): Flow<Int> = clients.forActiveServer(0) { serverId ->
        val downloaded = filter.downloaded
        if (downloaded != null) {
            albumDao.observeDownloadFilteredCount(serverId, filter.starred, filter.genre, filter.year, downloaded)
        } else {
            albumDao.observeCount(serverId, filter.starred, filter.genre, filter.year)
        }
    }

    override fun albumSections(sort: AlbumSortOrder, filter: AlbumFilter): Flow<SectionIndex?> =
        clients.forActiveServer(null) { serverId ->
            val starred = filter.starred
            val (genre, year) = filter.genre to filter.year
            val downloaded = filter.downloaded
            when (sort) {
                AlbumSortOrder.Name -> if (downloaded != null) {
                    albumDao.observeDownloadFilteredNameInitials(serverId, starred, genre, year, downloaded)
                } else {
                    albumDao.observeNameInitials(serverId, starred, genre, year)
                }

                AlbumSortOrder.Artist -> if (downloaded != null) {
                    albumDao.observeDownloadFilteredArtistInitials(serverId, starred, genre, year, downloaded)
                } else {
                    albumDao.observeArtistInitials(serverId, starred, genre, year)
                }

                AlbumSortOrder.RecentlyAdded, AlbumSortOrder.Year -> null
            }?.map(::sectionIndex) ?: flowOf(null)
        }

    override val albumYears: Flow<ImmutableList<Int>> =
        clients.listForActiveServer(albumDao::observeYears) { it }

    override fun album(id: String): Flow<Album?> = clients.forActiveServer(null) { serverId ->
        combine(albumDao.observe(serverId, id), albumDao.observeGenres(serverId, id)) { entity, genres ->
            val album = entity?.asExternalModel()
            if (album == null || genres.isEmpty()) album else album.copy(genres = genres.toImmutableList())
        }
    }

    override fun albumSongs(id: String): Flow<ImmutableList<Song>> =
        clients.listForActiveServer({ serverId -> songDao.observeByAlbum(serverId, id) }, SongEntity::asExternalModel)

    override fun albumList(type: AlbumListType): Flow<ImmutableList<Album>> = clients.listForActiveServer({ serverId ->
        albumListDao.observeAlbums(serverId, type.apiValue)
    }, AlbumEntity::asExternalModel)

    override val starredAlbums: Flow<ImmutableList<Album>> =
        clients.listForActiveServer(albumDao::observeStarred, AlbumEntity::asExternalModel)

    override suspend fun refreshAlbum(id: String) = withContext(ioDispatcher) {
        val serverId = clients.requireActiveServerId()
        val album = try {
            remote { clients.client(serverId).getAlbum(id) }
        } catch (e: RemoteException.NotFound) {
            // One with downloads is left to a full sync, which can tell whether the whole library is missing.
            if (id !in
                downloadDao.observeDownloadedAlbumIds(serverId).first()
            ) {
                albumDao.deleteByIds(serverId, listOf(id))
            }
            throw e
        }
        writer.writeAlbums(serverId, listOf(album))
    }

    override suspend fun songsForPlayback(id: String): ImmutableList<Song> {
        val failure = if (offlineMode.isOffline.value) {
            RemoteException.Unreachable(IOException("Offline"))
        } else {
            remoteOutcome { fetchMissingSongs(id) }.exceptionOrNull()
        }
        return albumSongs(id).first().ifEmpty { if (failure != null) throw failure else persistentListOf() }
    }

    override suspend fun fetchMissingSongs(id: String) {
        val cached = albumSongs(id).first()
        val album = album(id).first()
        if (cached.isEmpty() || (album != null && cached.size < album.songCount)) refreshAlbum(id)
    }

    override suspend fun refreshAlbumList(type: AlbumListType, size: Int) = withContext(ioDispatcher) {
        val serverId = clients.requireActiveServerId()
        val albums = remote { clients.client(serverId).getAlbumList2(type, size = size, offset = 0) }
        transactions.run {
            writer.writeAlbumSummaries(serverId, albums)
            albumListDao.replace(serverId, type.apiValue, albums.map { it.id })
        }
    }
}
