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
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ArtistSongsUiState(
    val artist: Artist? = null,
    val songs: ImmutableList<Song> = persistentListOf(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    /** The last load failed: the server could not be reached, or refused. */
    val loadFailed: Boolean = false,
    /** Online, or why songs may be missing or dimmed: the chip under the top bar. */
    val offlineStatus: OfflineStatus = OfflineStatus.Online,
    /** Row badges; offline, songs that are not downloaded are dimmed and do not play. */
    val availability: SongAvailability = SongAvailability(),
    /** The song the player is on; its row is marked. */
    val currentSong: CurrentSong? = null,
    /** A failed menu action, for the snackbar. */
    val message: MediaActionFailure? = null,
) {
    /** What the list shows (DESIGN.md §5.8). Top songs only come from the server, so Offline is an error. */
    val screen: ScreenState
        get() = ScreenState.of(
            itemCount = songs.size,
            isLoading = isLoading,
            failure = when {
                offlineStatus.isShowingDownloads -> ScreenState.Cause.Offline
                loadFailed -> ScreenState.Cause.Server
                else -> null
            },
        )

    internal val rows: TopSongRows get() = TopSongRows(artist?.name, availability, currentSong)
}

/** All of an artist's top songs, fetched on entry: as many as the server names, up to [MAX_SONGS]. */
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
        artistRepository.artist(artistId),
        offlineView.songAvailability,
        offlineView.offlineStatus,
        playerState.pagePlayback(SourcePage.Artist(artistId)),
        status,
    ) { artist, availability, offlineStatus, player, status ->
        ArtistSongsUiState(
            artist = artist,
            songs = status.songs,
            isLoading = status.isLoading,
            isRefreshing = status.isRefreshing,
            loadFailed = status.failed,
            offlineStatus = offlineStatus.withServerUnreachable(status.serverUnreachable),
            availability = availability,
            currentSong = player.currentSong,
            message = status.message,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ArtistSongsUiState())

    init {
        // On entry, and again on coming back online with nothing listed.
        viewModelScope.launch {
            offlineView.isOffline.collect { offline -> if (!offline && status.value.songs.isEmpty()) load(false) }
        }
    }

    /** Pull to refresh, Retry and the chip's tap. Offline the server is not asked, and a snackbar says why. */
    fun refresh() = offlineView.requestRefresh(snackbars) { load(pulled = true) }

    private fun load(pulled: Boolean) {
        if (status.value.isLoading) return
        status.update { it.copy(isLoading = true, isRefreshing = pulled) }
        viewModelScope.launch {
            val outcome = remoteOutcome { artistRepository.topSongs(artistId, MAX_SONGS) }
            status.update {
                it.copy(
                    songs = outcome.getOrNull() ?: it.songs,
                    isLoading = false,
                    isRefreshing = false,
                    failed = outcome.isFailure,
                    serverUnreachable = outcome.showsOfflineChip,
                )
            }
        }
    }

    /** Plays the song at [index] and the rest of the list after it. */
    fun playFrom(index: Int) {
        if (index in status.value.songs.indices) play(QueuePlacement.Replace, startIndex = index)
    }

    /** The count line's buttons: the whole list at [placement], or with [shuffle] in a fresh shuffled order. */
    fun play(placement: QueuePlacement, shuffle: Boolean = false, startIndex: Int = 0) {
        val target = PlayTarget.Songs(status.value.songs, startIndex)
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
        if (failure == null) it.copy(songs = it.songs.afterAction(action, songs)) else it.copy(message = failure)
    }

    /** A track row's swipe: Play next or Add to queue ([placement]), confirming nothing (DESIGN.md §5.2). */
    fun onSongSwipe(song: Song, placement: QueuePlacement) {
        viewModelScope.launch { mediaActions.swipeSong(song, placement) }
    }

    fun onMessageDismiss() = status.update { it.copy(message = null) }

    private data class Status(
        val songs: ImmutableList<Song> = persistentListOf(),
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val failed: Boolean = false,
        val serverUnreachable: Boolean = false,
        val message: MediaActionFailure? = null,
    )

    companion object {
        /** Twice what the artist's page fetches; servers rarely name more. */
        const val MAX_SONGS = 100
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
