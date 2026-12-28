package com.quantumff.segue.core.testing.repository

import androidx.paging.PagingData
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.repository.AlbumRepository
import com.quantumff.segue.core.data.repository.ArtistRepository
import com.quantumff.segue.core.data.repository.LibraryRepository
import com.quantumff.segue.core.data.repository.LibrarySyncRepository
import com.quantumff.segue.core.data.repository.SearchRepository
import com.quantumff.segue.core.data.repository.StarRatingRepository
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.AlbumFilter
import com.quantumff.segue.core.model.AlbumListType
import com.quantumff.segue.core.model.AlbumSortOrder
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.ArtistFilter
import com.quantumff.segue.core.model.ArtistInfo
import com.quantumff.segue.core.model.ArtistSortOrder
import com.quantumff.segue.core.model.Genre
import com.quantumff.segue.core.model.InitialCount
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.SearchResult
import com.quantumff.segue.core.model.SectionIndex
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SongFilter
import com.quantumff.segue.core.model.SongSortOrder
import com.quantumff.segue.core.model.SyncProgress
import com.quantumff.segue.core.model.sectionIndex
import com.quantumff.segue.core.model.sortKey
import kotlin.time.Duration
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

// In-memory fakes of the core:data repositories for ViewModel tests. State lives in public
// MutableStateFlows so tests can seed and change it; calls are recorded for assertions.

class FakeAlbumRepository : AlbumRepository {
    val albumsState = MutableStateFlow<List<Album>>(emptyList())
    val songsByAlbum = MutableStateFlow<Map<String, List<Song>>>(emptyMap())
    val lists = MutableStateFlow<Map<AlbumListType, List<Album>>>(emptyMap())
    val refreshedLists = mutableListOf<AlbumListType>()

    /** Thrown by refresh calls when set. */
    var refreshError: RemoteException? = null

    /** Thrown for these albums by [songsForPlayback], while the others load. */
    var playbackErrors: Map<String, RemoteException> = emptyMap()

    /** The albums [songsForPlayback] was called with. */
    val playbackRequests = mutableListOf<String>()

    /** When set, [refreshAlbumList] waits for it, so a test can hold a list refresh running. */
    var listRefreshGate: CompletableDeferred<Unit>? = null

    /** Albums that count as downloaded for [AlbumFilter.downloaded]. */
    var downloadedAlbumIds: Set<String> = emptySet()

    /** The last filter [albums] was called with. */
    var lastFilter: AlbumFilter? = null

    override fun albums(sort: AlbumSortOrder, filter: AlbumFilter): Flow<PagingData<Album>> {
        lastFilter = filter
        return albumsState.map { all -> PagingData.from(all.filter { matches(filter, it) }) }
    }

    override fun albumCount(filter: AlbumFilter): Flow<Int> = albumsState.map { all ->
        all.count { matches(filter, it) }
    }

    override fun albumSections(sort: AlbumSortOrder, filter: AlbumFilter): Flow<SectionIndex?> {
        val name: (Album) -> String? = when (sort) {
            AlbumSortOrder.Name -> Album::name
            AlbumSortOrder.Artist -> Album::artist
            AlbumSortOrder.RecentlyAdded, AlbumSortOrder.Year -> return flowOf(null)
        }
        return albumsState.map { all -> sectionsOf(all.filter { matches(filter, it) }.map(name)) }
    }

    private fun matches(filter: AlbumFilter, album: Album) =
        filter.matches(album) && (filter.downloaded == null || (album.id in downloadedAlbumIds) == filter.downloaded)

    override val albumYears: Flow<ImmutableList<Int>> =
        albumsState.map { all -> all.mapNotNull { it.year }.distinct().sortedDescending().toImmutableList() }

    override fun album(id: String): Flow<Album?> = albumsState.map { all -> all.firstOrNull { it.id == id } }

    override fun albumSongs(id: String): Flow<ImmutableList<Song>> =
        songsByAlbum.map { it[id].orEmpty().toImmutableList() }

    override fun albumList(type: AlbumListType): Flow<ImmutableList<Album>> =
        lists.map { it[type].orEmpty().toImmutableList() }

    override val starredAlbums: Flow<ImmutableList<Album>> =
        albumsState.map { all -> all.filter { it.isStarred }.toImmutableList() }

    /** The albums [refreshAlbum] was called with. */
    val refreshedAlbums = mutableListOf<String>()

    override suspend fun refreshAlbum(id: String) {
        refreshedAlbums += id
        refreshError?.let { throw it }
    }

    override suspend fun songsForPlayback(id: String): ImmutableList<Song> {
        playbackRequests += id
        (playbackErrors[id] ?: refreshError)?.let { throw it }
        return songsByAlbum.value[id].orEmpty().toImmutableList()
    }

    override suspend fun fetchMissingSongs(id: String) = refreshAlbum(id)

    override suspend fun refreshAlbumList(type: AlbumListType, size: Int) {
        refreshedLists += type
        listRefreshGate?.await()
        refreshError?.let { throw it }
    }
}

/** The section index of a list sorted by [names]. */
private fun sectionsOf(names: List<String?>): SectionIndex =
    sectionIndex(names.map { sortKey(it.orEmpty()) }.sorted().map { InitialCount(it, count = 1) })

private fun AlbumFilter.matches(album: Album): Boolean = (starred == null || album.isStarred == starred) &&
    (genre == null || album.genre == genre) &&
    (year == null || album.year == year)

class FakeArtistRepository : ArtistRepository {
    val artistsState = MutableStateFlow<List<Artist>>(emptyList())
    val albumsByArtist = MutableStateFlow<Map<String, List<Album>>>(emptyMap())

    /** What [artistSongs] lists, most played first. */
    val songsByArtist = MutableStateFlow<Map<String, List<Song>>>(emptyMap())
    var topSongs: List<Song> = emptyList()

    /** How long the server takes to name the [topSongs]. */
    var topSongsDelay: Duration = Duration.ZERO
    var similarSongs: List<Song> = emptyList()
    var info = ArtistInfo(biography = null, similarArtists = persistentListOf())
    var error: RemoteException? = null
    val refreshed = mutableListOf<String>()

    /** Artists that count as downloaded for [ArtistFilter.downloaded]. */
    var downloadedArtistIds: Set<String> = emptySet()

    /** The last sort [artists] was called with. Artists come back unsorted. */
    var lastSort: ArtistSortOrder? = null

    /** The last filter [artists] was called with. */
    var lastFilter: ArtistFilter? = null

    override fun artists(sort: ArtistSortOrder, filter: ArtistFilter): Flow<PagingData<Artist>> {
        lastSort = sort
        lastFilter = filter
        return artistsState.map { all -> PagingData.from(all.filter { matches(filter, it) }) }
    }

    override fun artistCount(filter: ArtistFilter): Flow<Int> = artistsState.map { all ->
        all.count { matches(filter, it) }
    }

    override fun artistSections(sort: ArtistSortOrder, filter: ArtistFilter): Flow<SectionIndex?> = when (sort) {
        ArtistSortOrder.Name -> artistsState.map { all ->
            sectionsOf(all.filter { matches(filter, it) }.map { it.name })
        }

        ArtistSortOrder.RecentlyAdded, ArtistSortOrder.AlbumCount -> flowOf(null)
    }

    private fun matches(filter: ArtistFilter, artist: Artist) =
        (filter.starred == null || artist.isStarred == filter.starred) &&
            (filter.downloaded == null || (artist.id in downloadedArtistIds) == filter.downloaded)

    override fun artist(id: String): Flow<Artist?> = artistsState.map { all -> all.firstOrNull { it.id == id } }

    override fun artistAlbums(id: String): Flow<ImmutableList<Album>> =
        albumsByArtist.map { it[id].orEmpty().toImmutableList() }

    override fun artistSongs(id: String): Flow<ImmutableList<Song>> =
        songsByArtist.map { it[id].orEmpty().toImmutableList() }

    override val starredArtists: Flow<ImmutableList<Artist>> =
        artistsState.map { all -> all.filter { it.isStarred }.toImmutableList() }

    override suspend fun refreshArtist(id: String) {
        refreshed += id
        error?.let { throw it }
    }

    override suspend fun topSongs(artistId: String, count: Int): ImmutableList<Song> {
        delay(topSongsDelay)
        error?.let { throw it }
        return topSongs.take(count).toImmutableList()
    }

    override suspend fun similarSongs(artistId: String, count: Int): ImmutableList<Song> {
        error?.let { throw it }
        return similarSongs.take(count).toImmutableList()
    }

    override suspend fun artistInfo(artistId: String, similarCount: Int): ArtistInfo {
        error?.let { throw it }
        return info
    }
}

class FakeLibraryRepository : LibraryRepository {
    val genresState = MutableStateFlow<List<Genre>>(emptyList())
    val songsState = MutableStateFlow<List<Song>>(emptyList())

    override val genres: Flow<ImmutableList<Genre>> = genresState.map { it.toImmutableList() }

    val downloadedGenresState = MutableStateFlow<List<Genre>>(emptyList())

    override val downloadedGenres: Flow<ImmutableList<Genre>> = downloadedGenresState.map { it.toImmutableList() }

    /**
     * The downloaded songs: what [songs] lists for [SongFilter.downloaded] true (they need not be
     * in [songsState]), and what [allDownloadedSongs] returns. False drops them from [songsState].
     */
    val downloadedSongsState = MutableStateFlow<List<Song>>(emptyList())

    /** The last sort [songs] or [allSongs] was called with. Songs come back unsorted. */
    var lastSort: SongSortOrder? = null

    /** The last filter [songs] or [allSongs] was called with. */
    var lastFilter: SongFilter? = null

    override fun songs(sort: SongSortOrder, filter: SongFilter): Flow<PagingData<Song>> {
        lastSort = sort
        lastFilter = filter
        return matching(filter).map { PagingData.from(it) }
    }

    /** When set, [allSongs] waits for it, so a test can hold the read running. */
    var allSongsGate: CompletableDeferred<Unit>? = null

    override suspend fun allSongs(sort: SongSortOrder, filter: SongFilter): ImmutableList<Song> {
        lastSort = sort
        lastFilter = filter
        allSongsGate?.await()
        return matching(filter).first().toImmutableList()
    }

    override fun songCount(filter: SongFilter): Flow<Int> = matching(filter).map { it.size }

    override fun songSections(sort: SongSortOrder, filter: SongFilter): Flow<SectionIndex?> {
        val name: (Song) -> String? = when (sort) {
            SongSortOrder.Title -> Song::title
            SongSortOrder.Artist -> Song::artist
            SongSortOrder.Album -> Song::album
            SongSortOrder.RecentlyAdded, SongSortOrder.Year, SongSortOrder.PlayCount -> return flowOf(null)
        }
        return matching(filter).map { sectionsOf(it.map(name)) }
    }

    private fun matching(filter: SongFilter): Flow<List<Song>> =
        combine(songsState, downloadedSongsState) { all, downloaded ->
            val shown = when (filter.downloaded) {
                null -> all
                true -> downloaded
                false -> downloaded.mapTo(HashSet()) { it.id }.let { ids -> all.filterNot { it.id in ids } }
            }
            shown.filter { filter.starred == null || it.isStarred == filter.starred }
        }

    override suspend fun allDownloadedSongs(): ImmutableList<Song> = downloadedSongsState.value.toImmutableList()

    override fun songsByGenre(genre: String): Flow<PagingData<Song>> =
        songsState.map { all -> PagingData.from(all.filter { it.genre == genre }) }

    override fun song(id: String): Flow<Song?> = songsState.map { all -> all.firstOrNull { it.id == id } }

    override val starredSongs: Flow<ImmutableList<Song>> =
        songsState.map { all -> all.filter { it.isStarred }.toImmutableList() }

    override suspend fun songsByIds(ids: List<String>): ImmutableList<Song> {
        val byId = songsState.value.associateBy { it.id }
        return ids.mapNotNull { byId[it] }.toImmutableList()
    }
}

class FakeLibrarySyncRepository : LibrarySyncRepository {
    override val progress = MutableStateFlow<SyncProgress>(SyncProgress.Idle)
    val requests = mutableListOf<Boolean>()

    override suspend fun requestSync(fullRefresh: Boolean) {
        requests += fullRefresh
    }
}

class FakeSearchRepository : SearchRepository {
    /** Emissions per query; queries without an entry emit [SearchResult.Empty]. */
    val results = mutableMapOf<String, List<SearchResult>>()
    val queries = mutableListOf<String>()

    /** Local-only results per query; falls back to the first emission in [results]. */
    val localResults = mutableMapOf<String, SearchResult>()

    override fun searchLocal(query: String): Flow<SearchResult> =
        flowOf(localResults[query] ?: results[query]?.firstOrNull() ?: SearchResult.Empty)

    override fun search(query: String): Flow<SearchResult> {
        queries += query
        return flowOf(*(results[query] ?: listOf(SearchResult.Empty)).toTypedArray())
    }
}

class FakeStarRatingRepository : StarRatingRepository {
    val starred = mutableMapOf<Pair<MediaKind, String>, Boolean>()
    val ratings = mutableMapOf<Pair<MediaKind, String>, Int>()
    var error: RemoteException? = null

    /** Every [setStarred] call, failed ones included. */
    var starCalls = 0

    override suspend fun setStarred(kind: MediaKind, id: String, starred: Boolean) {
        starCalls++
        error?.let { throw it }
        this.starred[kind to id] = starred
    }

    override suspend fun setRating(kind: MediaKind, id: String, rating: Int) {
        error?.let { throw it }
        ratings[kind to id] = rating
    }
}
