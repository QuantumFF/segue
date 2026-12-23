package com.quantumff.segue.feature.artist

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumff.segue.core.data.download.OfflineLibraryView
import com.quantumff.segue.core.data.download.refreshIfOnline
import com.quantumff.segue.core.data.download.requestRefresh
import com.quantumff.segue.core.data.play.MediaActionHandler
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.play.PlayIntents
import com.quantumff.segue.core.data.remoteOutcome
import com.quantumff.segue.core.data.repository.ArtistRepository
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.AlbumPlayRequest
import com.quantumff.segue.core.model.AlbumSource
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.ArtistAlbums
import com.quantumff.segue.core.model.DownloadStatus
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActionFailure
import com.quantumff.segue.core.model.OfflineLibrary
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.ScreenState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The groups an artist's albums come in, in the order the page and the full list show them ([ArtistAlbums]). */
enum class ArtistAlbumGroup(@param:StringRes internal val title: Int) {
    Albums(R.string.feature_artist_section_albums),
    EpsAndSingles(R.string.feature_artist_section_eps_and_singles),
    Compilations(R.string.feature_artist_section_compilations),
    AppearsOn(R.string.feature_artist_section_appears_on),
}

/** One [group] of an artist's albums, newest first. */
data class ArtistAlbumSection(val group: ArtistAlbumGroup, val albums: ImmutableList<Album>)

/** The groups that have albums, in page order. */
internal fun ArtistAlbums.sections(): ImmutableList<ArtistAlbumSection> = listOf(
    ArtistAlbumGroup.Albums to albums,
    ArtistAlbumGroup.EpsAndSingles to epsAndSingles,
    ArtistAlbumGroup.Compilations to compilations,
    ArtistAlbumGroup.AppearsOn to appearsOn,
).filter { (_, albums) -> albums.isNotEmpty() }
    .map { (group, albums) -> ArtistAlbumSection(group, albums.toImmutableList()) }
    .toImmutableList()

data class ArtistAlbumsUiState(
    val artist: Artist? = null,
    val sections: ImmutableList<ArtistAlbumSection> = persistentListOf(),
    /** The group whose header opened the list, which it starts at. */
    val startGroup: ArtistAlbumGroup? = null,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    /** The last refresh failed: the server could not be reached, or refused. */
    val refreshFailed: Boolean = false,
    /** Online, or why the grid may show less than the server has: the chip under the top bar. */
    val offlineStatus: OfflineStatus = OfflineStatus.Online,
    /** Pin status by album ID, for the cards' download badges. */
    val albumDownloads: ImmutableMap<String, DownloadStatus> = persistentMapOf(),
    /** A failed menu action, for the snackbar. */
    val message: MediaActionFailure? = null,
) {
    val albumCount: Int get() = sections.sumOf { it.albums.size }

    /**
     * What the grid shows (DESIGN.md §5.8). Offline, empty means none of the albums is downloaded: the
     * server was not asked, so nothing failed.
     */
    val screen: ScreenState
        get() = ScreenState.of(
            itemCount = albumCount,
            isLoading = isLoading,
            failure = ScreenState.Cause.Server.takeIf { refreshFailed && !offlineStatus.isShowingDownloads },
        )
}

/**
 * All of an artist's albums, from Room, in the order their page shows them and "Play albums" queues them.
 * Offline only the downloaded ones.
 */
@HiltViewModel
class ArtistAlbumsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val artistRepository: ArtistRepository,
    private val offlineView: OfflineLibraryView,
    private val playIntents: PlayIntents,
    private val mediaActions: MediaActionHandler,
    private val snackbars: Snackbars,
) : ViewModel() {
    private val artistId: String =
        checkNotNull(savedStateHandle[ArtistViewModel.ARTIST_ID_KEY]) { "Missing ${ArtistViewModel.ARTIST_ID_KEY}" }
    private val startGroup: ArtistAlbumGroup? =
        savedStateHandle.get<String>(GROUP_KEY)?.let { name ->
            ArtistAlbumGroup.entries.firstOrNull { it.name == name }
        }

    private val status = MutableStateFlow(Status())

    val uiState: StateFlow<ArtistAlbumsUiState> = combine(
        combine(artistRepository.artist(artistId), artistRepository.artistAlbums(artistId), ::Pair),
        offlineView.downloadedWhileOffline,
        offlineView.offlineStatus,
        offlineView.pinStatuses.map { it[PinKind.Album] },
        status,
    ) { (artist, albums), downloaded, offlineStatus, pins, status ->
        ArtistAlbumsUiState(
            artist = artist,
            sections = ArtistAlbums.of(artistId, OfflineLibrary.albums(albums, downloaded)).sections(),
            startGroup = startGroup,
            isLoading = status.isLoading,
            isRefreshing = status.isRefreshing,
            refreshFailed = status.failed,
            offlineStatus = offlineStatus.withServerUnreachable(status.serverUnreachable),
            albumDownloads = pins,
            message = status.message,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        ArtistAlbumsUiState(startGroup = startGroup),
    )

    init {
        // The artist's page has just fetched them, so this only shows when there is nothing to list yet.
        offlineView.refreshIfOnline { load(pulled = false) }
    }

    /** Pull to refresh, Retry and the chip's tap. Offline the server is not asked, and a snackbar says why. */
    fun refresh() = offlineView.requestRefresh(snackbars) { load(pulled = true) }

    private fun load(pulled: Boolean) {
        if (status.value.isLoading) return
        status.update { it.copy(isLoading = true, isRefreshing = pulled) }
        viewModelScope.launch {
            val outcome = remoteOutcome { artistRepository.refreshArtist(artistId) }
            status.update {
                it.copy(
                    isLoading = false,
                    isRefreshing = false,
                    failed = outcome.isFailure,
                    serverUnreachable = outcome.showsOfflineChip,
                )
            }
        }
    }

    /** "Play albums" or "Shuffle albums" of the grid as shown. */
    fun playAlbums(order: AlbumOrder, placement: QueuePlacement) {
        val request = AlbumPlayRequest(AlbumSource.Artist(artistId), order, placement)
        viewModelScope.launch { playIntents.playAlbums(request, artistRepository.queueSource(artistId)) }
    }

    /** A card's long-press menu. */
    fun onAlbumAction(album: Album, action: MediaAction, host: MediaActionHost) {
        viewModelScope.launch {
            mediaActions.album(album, action, host)?.let { failure -> status.update { it.copy(message = failure) } }
        }
    }

    fun onMessageDismiss() = status.update { it.copy(message = null) }

    private data class Status(
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val failed: Boolean = false,
        val serverUnreachable: Boolean = false,
        val message: MediaActionFailure? = null,
    )

    companion object {
        /** The [com.quantumff.segue.feature.artist.navigation.ArtistAlbumsRoute] argument: a group's name. */
        const val GROUP_KEY = "group"
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
