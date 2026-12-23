package com.quantumff.segue.feature.artist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumff.segue.core.data.download.OfflineLibraryView
import com.quantumff.segue.core.data.download.requestRefresh
import com.quantumff.segue.core.data.getOrNull
import com.quantumff.segue.core.data.play.MediaActionHandler
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.play.PlayIntents
import com.quantumff.segue.core.data.play.PlayerStateSource
import com.quantumff.segue.core.data.play.pagePlayback
import com.quantumff.segue.core.data.remoteOutcome
import com.quantumff.segue.core.data.repository.ArtistRepository
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.CurrentSong
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActionFailure
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.PlayTarget
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.ScreenState
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SongAvailability
import com.quantumff.segue.core.model.SourcePage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class ArtistSongsUiState(
    val artist: Artist? = null,
    /** The server's top songs, then the artist's others by plays; offline the downloaded ones ([artistSongs]). */
    val songs: ImmutableList<Song> = persistentListOf(),
    /** The server's top songs lead [songs]. Without any, all of them come by plays. */
    val startsWithTopSongs: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    /** The last load failed: the server could not be reached, or refused. */
    val loadFailed: Boolean = false,
    /** Online, or why songs may be missing or dimmed: the chip under the top bar. */
    val offlineStatus: OfflineStatus = OfflineStatus.Online,
    /** Row badges. */
    val availability: SongAvailability = SongAvailability(),
    /** The song the player is on; its row is marked. */
    val currentSong: CurrentSong? = null,
    /** A failed menu action, for the snackbar. */
    val message: MediaActionFailure? = null,
) {
    /**
     * What the list shows (DESIGN.md §5.8). Offline, empty means none of the songs is downloaded: the server
     * was not asked, so nothing failed.
     */
    val screen: ScreenState
        get() = ScreenState.of(
            itemCount = songs.size,
            isLoading = isLoading,
            failure = ScreenState.Cause.Server.takeIf { loadFailed && !offlineStatus.isShowingDownloads },
        )

    internal val rows: TopSongRows get() = TopSongRows(artist?.name, availability, currentSong)
}

/**
 * All of an artist's songs (DESIGN.md §4.4): the server's top songs, fetched on entry, then the rest of the
 * library's by plays. The list waits for the top songs, so it doesn't change order under a finger, but not
 * for longer than [TOP_SONGS_WAIT]: a slow server only costs their place at the top.
 */
@HiltViewModel
class ArtistSongsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val artistRepository: ArtistRepository,
    private val offlineView: OfflineLibraryView,
    private val playIntents: PlayIntents,
    playerState: PlayerStateSource,
    private val mediaActions: MediaActionHandler,
    private val snackbars: Snackbars,
) : ViewModel() {
    private val artistId: String =
        checkNotNull(savedStateHandle[ArtistViewModel.ARTIST_ID_KEY]) { "Missing ${ArtistViewModel.ARTIST_ID_KEY}" }

    private val status = MutableStateFlow(Status())

    val uiState: StateFlow<ArtistSongsUiState> = combine(
        combine(artistRepository.artist(artistId), artistRepository.artistSongs(artistId), ::Pair),
        offlineView.songAvailability,
        offlineView.offlineStatus,
        playerState.pagePlayback(SourcePage.Artist(artistId)),
        status,
    ) { (artist, library), availability, offlineStatus, player, status ->
        val ready = status.topSongs != null || availability.isOffline
        ArtistSongsUiState(
            artist = artist,
            songs = if (ready) {
                artistSongs(status.topSongs.orEmpty(), library, availability)
            } else {
                persistentListOf()
            },
            startsWithTopSongs = status.topSongs.orEmpty().any(availability::isAvailable),
            isLoading = !ready || status.isLoading,
            isRefreshing = status.isRefreshing,
            loadFailed = status.failed,
            offlineStatus = offlineStatus.withServerUnreachable(status.serverUnreachable),
            availability = availability,
            currentSong = player.currentSong,
            message = status.message,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ArtistSongsUiState())

    init {
        // On entry, and again on coming back online without them.
        viewModelScope.launch {
            offlineView.isOffline.collect { offline ->
                if (!offline && status.value.topSongs.isNullOrEmpty()) load(pulled = false)
            }
        }
    }

    /** Pull to refresh, Retry and the chip's tap. Offline the server is not asked, and a snackbar says why. */
    fun refresh() = offlineView.requestRefresh(snackbars) { load(pulled = true) }

    private fun load(pulled: Boolean) {
        if (status.value.isLoading) return
        status.update { it.copy(isLoading = true, isRefreshing = pulled) }
        viewModelScope.launch {
            // Null when the server took too long. A pull waits for as long as it takes.
            val outcome = if (pulled) topSongs() else withTimeoutOrNull(TOP_SONGS_WAIT) { topSongs() }
            status.update {
                it.copy(
                    topSongs = outcome?.getOrNull() ?: it.topSongs ?: persistentListOf(),
                    isLoading = false,
                    isRefreshing = false,
                    failed = outcome == null || outcome.isFailure,
                    serverUnreachable = outcome?.showsOfflineChip == true,
                )
            }
        }
    }

    private suspend fun topSongs() = remoteOutcome { artistRepository.topSongs(artistId) }

    /** Plays the song at [index] and the rest of the list after it. */
    fun playFrom(index: Int) {
        if (index in uiState.value.songs.indices) play(QueuePlacement.Replace, startIndex = index)
    }

    /** The count line's buttons: the whole list at [placement], or with [shuffle] in a fresh shuffled order. */
    fun play(placement: QueuePlacement, shuffle: Boolean = false, startIndex: Int = 0) {
        val target = PlayTarget.Songs(uiState.value.songs, startIndex)
        viewModelScope.launch { playIntents.play(target, placement, shuffle, artistRepository.queueSource(artistId)) }
    }

    /** A song's ⋮ menu, or its heart. */
    fun onSongAction(song: Song, action: MediaAction, host: MediaActionHost) {
        viewModelScope.launch { finish(mediaActions.song(song, action, host), action, listOf(song)) }
    }

    /** The multi-selection's toolbar or ⋮ menu, on [songs] in the order they were picked. */
    fun onSelectionAction(songs: List<Song>, action: MediaAction, host: MediaActionHost) {
        viewModelScope.launch { finish(mediaActions.songs(songs, action, host), action, songs) }
    }

    private fun finish(failure: MediaActionFailure?, action: MediaAction, songs: List<Song>) = status.update {
        if (failure == null) {
            it.copy(topSongs = it.topSongs?.afterAction(action, songs))
        } else {
            it.copy(message = failure)
        }
    }

    /** A track row's swipe: Play next or Add to queue ([placement]), confirming nothing (DESIGN.md §5.2). */
    fun onSongSwipe(song: Song, placement: QueuePlacement) {
        viewModelScope.launch { mediaActions.swipeSong(song, placement) }
    }

    fun onMessageDismiss() = status.update { it.copy(message = null) }

    private data class Status(
        /** Null until the first fetch is over, however it went. */
        val topSongs: ImmutableList<Song>? = null,
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val failed: Boolean = false,
        val serverUnreachable: Boolean = false,
        val message: MediaActionFailure? = null,
    )

    companion object {
        private val TOP_SONGS_WAIT = 3.seconds
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
