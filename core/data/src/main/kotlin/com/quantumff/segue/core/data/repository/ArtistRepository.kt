package com.quantumff.segue.core.data.repository

import androidx.paging.PagingData
import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import com.quantumff.segue.core.data.model.asEntity
import com.quantumff.segue.core.data.remote
import com.quantumff.segue.core.data.session.SubsonicClientProvider
import com.quantumff.segue.core.data.session.requireActiveServerId
import com.quantumff.segue.core.data.sync.LibraryWriter
import com.quantumff.segue.core.database.TransactionRunner
import com.quantumff.segue.core.database.dao.AlbumDao
import com.quantumff.segue.core.database.dao.ArtistDao
import com.quantumff.segue.core.database.dao.SongDao
import com.quantumff.segue.core.database.model.AlbumEntity
import com.quantumff.segue.core.database.model.ArtistEntity
import com.quantumff.segue.core.database.model.SongEntity
import com.quantumff.segue.core.database.model.asExternalModel
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.ArtistFilter
import com.quantumff.segue.core.model.ArtistInfo
import com.quantumff.segue.core.model.ArtistSortOrder
import com.quantumff.segue.core.model.SectionIndex
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.sectionIndex
import com.quantumff.segue.core.network.model.NetworkChild
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

interface ArtistRepository {
    /** The Artists tab: artists in [sort] order, narrowed by [filter]. */
    fun artists(sort: ArtistSortOrder, filter: ArtistFilter = ArtistFilter()): Flow<PagingData<Artist>>

    /** How many artists [filter] keeps. */
    fun artistCount(filter: ArtistFilter = ArtistFilter()): Flow<Int>

    /** Where each initial starts in [artists] with the same [sort] and [filter]; null for a sort that isn't by name. */
    fun artistSections(sort: ArtistSortOrder, filter: ArtistFilter = ArtistFilter()): Flow<SectionIndex?>

    fun artist(id: String): Flow<Artist?>

    /** Newest first, including albums that credit the artist only in OpenSubsonic `artists`. */
    fun artistAlbums(id: String): Flow<ImmutableList<Album>>

    /**
     * The artist's songs in the library, most played first: their own, the rest of their albums, and the ones
     * that credit them on albums they share.
     */
    fun artistSongs(id: String): Flow<ImmutableList<Song>>

    val starredArtists: Flow<ImmutableList<Artist>>

    /** Fetches the artist and its album list. Throws RemoteException. */
    suspend fun refreshArtist(id: String)

    /**
     * The server's top songs for the artist, for one-off playback. The songs are also stored in
     * Room. Throws RemoteException.
     *
     * Servers look for [count] of the artist's best known songs in the library, so they answer with fewer,
     * and a short list for a low count.
     */
    suspend fun topSongs(artistId: String, count: Int = DEFAULT_TOP_SONG_COUNT): ImmutableList<Song>

    /** Songs similar to the artist (`getSimilarSongs2`), for an instant mix. Throws RemoteException. */
    suspend fun similarSongs(artistId: String, count: Int = DEFAULT_SONG_COUNT): ImmutableList<Song>

    /** Biography and similar artists (`getArtistInfo2`). Not cached. Throws RemoteException. */
    suspend fun artistInfo(artistId: String, similarCount: Int = DEFAULT_SIMILAR_COUNT): ArtistInfo

    companion object {
        const val DEFAULT_SONG_COUNT = 50
        const val DEFAULT_TOP_SONG_COUNT = 100
        const val DEFAULT_SIMILAR_COUNT = 20
    }
}

internal class OfflineFirstArtistRepository @Inject constructor(
    private val clients: SubsonicClientProvider,
    private val artistDao: ArtistDao,
    private val albumDao: AlbumDao,
    private val songDao: SongDao,
    private val capabilities: ServerCapabilitiesRepository,
    private val writer: LibraryWriter,
    private val transactions: TransactionRunner,
    @Dispatcher(SegueDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : ArtistRepository {
    override fun artists(sort: ArtistSortOrder, filter: ArtistFilter): Flow<PagingData<Artist>> =
        clients.pagedForActiveServer(
            source = { serverId ->
                val starred = filter.starred
                val downloaded = filter.downloaded
                if (downloaded != null) {
                    when (sort) {
                        ArtistSortOrder.Name ->
                            artistDao.downloadFilteredPagingSourceByName(serverId, starred, downloaded)

                        ArtistSortOrder.RecentlyAdded ->
                            artistDao.downloadFilteredPagingSourceByRecentlyAdded(serverId, starred, downloaded)

                        ArtistSortOrder.AlbumCount ->
                            artistDao.downloadFilteredPagingSourceByAlbumCount(serverId, starred, downloaded)
                    }
                } else {
                    when (sort) {
                        ArtistSortOrder.Name -> artistDao.pagingSourceByName(serverId, starred)
                        ArtistSortOrder.RecentlyAdded -> artistDao.pagingSourceByRecentlyAdded(serverId, starred)
                        ArtistSortOrder.AlbumCount -> artistDao.pagingSourceByAlbumCount(serverId, starred)
                    }
                }
            },
            mapper = ArtistEntity::asExternalModel,
        )

    override fun artistCount(filter: ArtistFilter): Flow<Int> = clients.forActiveServer(0) { serverId ->
        val downloaded = filter.downloaded
        if (downloaded != null) {
            artistDao.observeDownloadFilteredCount(serverId, filter.starred, downloaded)
        } else {
            artistDao.observeCount(serverId, filter.starred)
        }
    }

    override fun artistSections(sort: ArtistSortOrder, filter: ArtistFilter): Flow<SectionIndex?> =
        clients.forActiveServer(null) { serverId ->
            val downloaded = filter.downloaded
            when (sort) {
                ArtistSortOrder.Name -> if (downloaded != null) {
                    artistDao.observeDownloadFilteredNameInitials(serverId, filter.starred, downloaded)
                } else {
                    artistDao.observeNameInitials(serverId, filter.starred)
                }

                ArtistSortOrder.RecentlyAdded, ArtistSortOrder.AlbumCount -> null
            }?.map(::sectionIndex) ?: flowOf(null)
        }

    override fun artist(id: String): Flow<Artist?> =
        clients.forActiveServer(null) { serverId -> artistDao.observe(serverId, id).map { it?.asExternalModel() } }

    override fun artistAlbums(id: String): Flow<ImmutableList<Album>> = clients.listForActiveServer({ serverId ->
        albumDao.observeByArtist(serverId, id)
    }, AlbumEntity::asExternalModel)

    /** Mapped off the main thread: a big artist has thousands. */
    override fun artistSongs(id: String): Flow<ImmutableList<Song>> = clients.listForActiveServer({ serverId ->
        songDao.observeByArtist(serverId, id)
    }, SongEntity::asExternalModel).distinctUntilChanged().flowOn(ioDispatcher)

    override val starredArtists: Flow<ImmutableList<Artist>> =
        clients.listForActiveServer(artistDao::observeStarred, ArtistEntity::asExternalModel)

    override suspend fun refreshArtist(id: String): Unit = withContext(ioDispatcher) {
        val serverId = clients.requireActiveServerId()
        val artist = remote { clients.client(serverId).getArtist(id) }
        transactions.run {
            writer.writeArtists(serverId, listOf(artist))
            writer.writeAlbumSummaries(serverId, artist.album)
        }
    }

    override suspend fun topSongs(artistId: String, count: Int): ImmutableList<Song> = withContext(ioDispatcher) {
        val serverId = clients.requireActiveServerId()
        val name = artistDao.observe(serverId, artistId).first()?.name ?: return@withContext emptySongs()
        val byId = artistId.takeIf { capabilities.forServer(serverId).supportsTopSongsByArtistId }
        storeAndMap(serverId, remote { clients.client(serverId).getTopSongs(name, byId, count) })
    }

    override suspend fun similarSongs(artistId: String, count: Int): ImmutableList<Song> = withContext(ioDispatcher) {
        val serverId = clients.requireActiveServerId()
        storeAndMap(serverId, remote { clients.client(serverId).getSimilarSongs2(artistId, count) })
    }

    override suspend fun artistInfo(artistId: String, similarCount: Int): ArtistInfo = withContext(ioDispatcher) {
        val serverId = clients.requireActiveServerId()
        val info = remote { clients.client(serverId).getArtistInfo2(artistId, similarCount) }
        // Similar artists may be missing from the synced index, for example after a server-side rescan.
        val known = artistDao.observeAll(serverId).first().associateBy { it.id }
        ArtistInfo(
            biography = info.biography?.let(::plainBiography)?.takeIf { it.isNotBlank() },
            similarArtists = info.similarArtist
                .map { known[it.id]?.asExternalModel() ?: it.asEntity(serverId).asExternalModel() }
                .toImmutableList(),
        )
    }

    private suspend fun storeAndMap(serverId: String, songs: List<NetworkChild>): ImmutableList<Song> =
        writer.writeSongs(serverId, songs).map { it.asExternalModel() }.toImmutableList()

    private fun emptySongs(): ImmutableList<Song> = emptyList<Song>().toImmutableList()
}

/** Strips HTML tags, entities and the Last.fm "Read more on Last.fm" link from a biography. */
internal fun plainBiography(html: String): String = html
    .replace(Regex("<a [^>]*>.*?</a>\\.?", RegexOption.IGNORE_CASE), "")
    .replace(Regex("<[^>]+>"), "")
    .replace("&amp;", "&")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .trim()
