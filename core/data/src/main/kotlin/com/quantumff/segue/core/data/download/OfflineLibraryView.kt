package com.quantumff.segue.core.data.download

import androidx.paging.PagingData
import com.quantumff.segue.core.data.repository.ArtistRepository
import com.quantumff.segue.core.data.repository.LibraryRepository
import com.quantumff.segue.core.data.repository.PlaylistRepository
import com.quantumff.segue.core.model.AlbumFilter
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.ArtistFilter
import com.quantumff.segue.core.model.ArtistSortOrder
import com.quantumff.segue.core.model.DownloadStatus
import com.quantumff.segue.core.model.DownloadedLibrary
import com.quantumff.segue.core.model.Genre
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.Playlist
import com.quantumff.segue.core.model.SectionIndex
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SongAvailability
import com.quantumff.segue.core.model.SongFilter
import com.quantumff.segue.core.model.SongSortOrder
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * The library as browse screens may show it (DESIGN.md §1: offline is first-class). Online
 * everything is shown and plays. Offline (no network, or the "Offline mode" switch) lists narrow
 * to downloaded music and pinned playlists, and rows of songs that are not downloaded are disabled.
 * Screens read their lists through this module instead of choosing a source per offline state.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OfflineLibraryView @Inject constructor(
    private val offlineMode: OfflineModeRepository,
    private val downloads: DownloadRepository,
    private val artistRepository: ArtistRepository,
    private val libraryRepository: LibraryRepository,
    private val playlistRepository: PlaylistRepository,
) {
    val isOffline: StateFlow<Boolean> = offlineMode.isOffline

    /**
     * Whether lists show everything ([OfflineStatus.Online]) or downloads only, and why: no network
     * ([OfflineStatus.ShowingDownloads]) or Offline mode ([OfflineStatus.ShowingDownloadsInOfflineMode]).
     * A screen that refreshes from the server adds its own outcome with [OfflineStatus.withServerUnreachable].
     */
    val offlineStatus: Flow<OfflineStatus> =
        combine(isOffline, offlineMode.isOfflineModeOn) { offline, offlineModeOn ->
            when {
                !offline -> OfflineStatus.Online
                offlineModeOn -> OfflineStatus.ShowingDownloadsInOfflineMode
                else -> OfflineStatus.ShowingDownloads
            }
        }.distinctUntilChanged()

    /** What is downloaded while offline, and null online: what album lists and search narrow to. */
    val downloadedWhileOffline: Flow<DownloadedLibrary?> = offlineMode.downloadedWhileOffline(downloads)

    /** Pin status of every pinned album, artist, playlist and song, for badges. */
    val pinStatuses: Flow<PinStatuses> = downloads.overview.map { overview ->
        PinStatuses(
            overview.pins.groupBy { it.kind }
                .mapValues { (_, pins) -> pins.associate { it.id to it.status }.toImmutableMap() },
        )
    }

    /** The playlists to list: offline only the pinned ones. Pins are observed only while offline. */
    val playlists: Flow<ImmutableList<Playlist>> = combine(
        playlistRepository.playlists,
        isOffline.flatMapLatest { offline ->
            if (offline) pinStatuses.map { it[PinKind.Playlist].keys } else flowOf(null)
        },
    ) { playlists, pinned ->
        if (pinned == null) playlists else playlists.filter { it.id in pinned }.toImmutableList()
    }

    /** The genres to list: offline only those of downloaded music, counting what is downloaded. */
    val genres: Flow<ImmutableList<Genre>> = isOffline.flatMapLatest { offline ->
        if (offline) libraryRepository.downloadedGenres else libraryRepository.genres
    }

    /** The Artists tab in [sort] order, narrowed by [filter]: offline only artists of downloaded music. */
    fun artists(sort: ArtistSortOrder, filter: ArtistFilter): Flow<PagingData<Artist>> =
        isOffline.flatMapLatest { offline -> artistRepository.artists(sort, shownFilter(filter, offline)) }

    /** How many [artists] [filter] keeps, following offline mode the same way. */
    fun artistCount(filter: ArtistFilter): Flow<Int> =
        isOffline.flatMapLatest { offline -> artistRepository.artistCount(shownFilter(filter, offline)) }

    /**
     * Where each initial starts in [artists], following offline mode the same way; null for a sort that
     * isn't by name. Null first, and again when offline mode changes, so the old list's initials
     * never show for the new one.
     */
    fun artistSections(sort: ArtistSortOrder, filter: ArtistFilter): Flow<SectionIndex?> =
        isOffline.flatMapLatest { offline ->
            artistRepository.artistSections(sort, shownFilter(filter, offline)).onStart { emit(null) }
        }

    /** The Songs tab in [sort] order, narrowed by [filter]: offline only downloaded songs. */
    fun songs(sort: SongSortOrder, filter: SongFilter): Flow<PagingData<Song>> =
        isOffline.flatMapLatest { offline -> libraryRepository.songs(sort, shownFilter(filter, offline)) }

    /** Every song of [songs] right now, in the same order. */
    suspend fun allSongs(sort: SongSortOrder, filter: SongFilter): ImmutableList<Song> =
        libraryRepository.allSongs(sort, shownFilter(filter, isOffline.value))

    /** How many [songs] [filter] keeps, following offline mode the same way. */
    fun songCount(filter: SongFilter): Flow<Int> =
        isOffline.flatMapLatest { offline -> libraryRepository.songCount(shownFilter(filter, offline)) }

    /**
     * Where each initial starts in [songs], following offline mode the same way; null for a sort that
     * isn't by name. Null first, and again when offline mode changes, so the old list's initials
     * never show for the new one.
     */
    fun songSections(sort: SongSortOrder, filter: SongFilter): Flow<SectionIndex?> =
        isOffline.flatMapLatest { offline ->
            libraryRepository.songSections(sort, shownFilter(filter, offline)).onStart { emit(null) }
        }

    /** Which track rows are enabled, with the downloads behind their badges. */
    val songAvailability: Flow<SongAvailability> = combine(isOffline, downloads.songDownloads, ::SongAvailability)

    /** [filter] as the Albums list applies it, following offline mode: downloaded only while offline. */
    fun albumFilter(filter: Flow<AlbumFilter>): Flow<AlbumFilter> =
        combine(filter, isOffline, ::shownFilter).distinctUntilChanged()

    /** [filter] as the Albums list applies it right now. */
    fun albumFilter(filter: AlbumFilter): AlbumFilter = shownFilter(filter, isOffline.value)

    private fun shownFilter(filter: AlbumFilter, offline: Boolean): AlbumFilter =
        if (offline) filter.copy(downloaded = true) else filter

    private fun shownFilter(filter: ArtistFilter, offline: Boolean): ArtistFilter =
        if (offline) filter.copy(downloaded = true) else filter

    private fun shownFilter(filter: SongFilter, offline: Boolean): SongFilter =
        if (offline) filter.copy(downloaded = true) else filter
}

/** Pin status by ID for each [PinKind]; empty for a kind with no pins. */
class PinStatuses(private val byKind: Map<PinKind, ImmutableMap<String, DownloadStatus>>) {
    operator fun get(kind: PinKind): ImmutableMap<String, DownloadStatus> = byKind[kind] ?: persistentMapOf()
}
