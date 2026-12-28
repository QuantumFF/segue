package com.quantumff.segue.feature.album

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.RemoteOutcome
import com.quantumff.segue.core.data.download.DownloadRepository
import com.quantumff.segue.core.data.download.OfflineLibraryView
import com.quantumff.segue.core.data.download.PinTarget
import com.quantumff.segue.core.data.download.carryOut
import com.quantumff.segue.core.data.download.pinAndConfirm
import com.quantumff.segue.core.data.download.refreshOnceOnline
import com.quantumff.segue.core.data.download.requestRefresh
import com.quantumff.segue.core.data.play.MediaActionHandler
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.play.PlayIntents
import com.quantumff.segue.core.data.play.PlayerStateSource
import com.quantumff.segue.core.data.play.PlayerTransport
import com.quantumff.segue.core.data.play.heroPlay
import com.quantumff.segue.core.data.play.pagePlayback
import com.quantumff.segue.core.data.remoteOutcome
import com.quantumff.segue.core.data.repository.AlbumRepository
import com.quantumff.segue.core.data.repository.ArtistRepository
import com.quantumff.segue.core.data.repository.StarRatingRepository
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.designsystem.component.TrackRowState
import com.quantumff.segue.core.designsystem.component.isSaidByHero
import com.quantumff.segue.core.designsystem.component.withoutDoneCheck
import com.quantumff.segue.core.designsystem.model.toTrackRowState
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.AlbumPlayRequest
import com.quantumff.segue.core.model.AlbumSource
import com.quantumff.segue.core.model.CurrentSong
import com.quantumff.segue.core.model.DownloadStatus
import com.quantumff.segue.core.model.HeroPlayback
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActionFailure
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.PinAction
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.PlayTarget
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SongAvailability
import com.quantumff.segue.core.model.SourcePage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Album detail (DESIGN.md §4.3). Room is the source of truth; the album is refetched on entry. */
@HiltViewModel
class AlbumViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val albumRepository: AlbumRepository,
    artistRepository: ArtistRepository,
    private val starRatingRepository: StarRatingRepository,
    private val downloadRepository: DownloadRepository,
    private val offlineView: OfflineLibraryView,
    private val playIntents: PlayIntents,
    playerState: PlayerStateSource,
    private val transport: PlayerTransport,
    private val mediaActions: MediaActionHandler,
    private val snackbars: Snackbars,
) : ViewModel() {
    private val albumId: String = checkNotNull(savedStateHandle[ALBUM_ID_KEY]) { "Missing $ALBUM_ID_KEY" }

    /** The last refresh's outcome; null while one runs, or while Offline holds the first one back. */
    private val refresh = MutableStateFlow<RemoteOutcome<Unit>?>(null)
    private val message = MutableStateFlow<AlbumMessage?>(null)

    private val album = albumRepository.album(albumId)

    /** The current song, and whether this album is the queue source and plays. */
    private val player = playerState.pagePlayback(SourcePage.Album(albumId))

    @OptIn(ExperimentalCoroutinesApi::class)
    private val moreByArtist = album
        .map { it?.artistId }
        .distinctUntilChanged()
        .flatMapLatest { artistId ->
            if (artistId == null) flowOf(persistentListOf()) else artistRepository.artistAlbums(artistId)
        }
        .map { albums -> albums.filterNot { it.id == albumId }.toImmutableList() }

    val uiState: StateFlow<AlbumUiState> = combine(
        album,
        albumRepository.albumSongs(albumId),
        moreByArtist,
        combine(refresh, message, player, ::Triple),
        combine(
            downloadRepository.pinStatus(PinKind.Album, albumId),
            offlineView.songAvailability,
            offlineView.offlineStatus,
            ::Triple,
        ),
    ) { album, songs, more, (refresh, message, player), (download, availability, offlineStatus) ->
        when {
            album != null -> AlbumUiState.Success(
                album = album,
                songs = songs,
                discs = groupDiscs(album, songs),
                moreByArtist = more,
                offlineStatus = offlineStatus.withServerUnreachable(refresh?.showsOfflineChip == true),
                message = message,
                download = download,
                availability = availability,
                currentSong = player.currentSong,
                heroPlayback = player.hero,
            )

            refresh == null && !offlineStatus.isShowingDownloads -> AlbumUiState.Loading

            refresh is RemoteOutcome.NotFound -> AlbumUiState.NotFound

            else -> AlbumUiState.Error
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AlbumUiState.Loading)

    init {
        viewModelScope.launch { offlineView.refreshOnceOnline(::refresh) }
    }

    /**
     * Retry, and the offline chip's tap: refetches the album. Offline the server is not asked, and a
     * snackbar says why.
     */
    fun retry() = offlineView.requestRefresh(snackbars, ::refresh)

    /** Refetches the album; the cached copy stays on screen meanwhile. */
    fun refresh() {
        refresh.value = null
        viewModelScope.launch { refresh.value = remoteOutcome { albumRepository.refreshAlbum(albumId) } }
    }

    /** Plays the album from [startIndex]; [shuffle] shuffles its tracks. The album is the queue source. */
    fun play(startIndex: Int = 0, shuffle: Boolean = false) {
        val success = uiState.value as? AlbumUiState.Success ?: return
        val songs = success.songs
        if (songs.isEmpty()) return
        val target = PlayTarget.Songs(songs, startIndex.coerceIn(songs.indices))
        val source = QueueSource.Album(success.album.id, success.album.name)
        viewModelScope.launch { playIntents.play(target, shuffle = shuffle, source = source) }
    }

    /**
     * The hero's Play, or the collapsed top bar's: pauses this album while it is the queue source
     * and plays, resumes it while it is the paused queue source, and otherwise plays it from the start.
     */
    fun onHeroPlay() {
        val success = uiState.value as? AlbumUiState.Success ?: return
        transport.heroPlay(success.heroPlayback) { play() }
    }

    /** Pins the album for offline use, confirmed with its name. */
    fun download() {
        val album = (uiState.value as? AlbumUiState.Success)?.album ?: return
        viewModelScope.launch {
            try {
                downloadRepository.pinAndConfirm(PinTarget.of(album), snackbars)
            } catch (_: RemoteException) {
                message.value = AlbumMessage.ActionFailed(MediaActionFailure.DownloadFailed)
            }
        }
    }

    /**
     * An action from the album's download sheet: Retry, Resume and Pause act on its download; Cancel
     * and Remove unpin it with Undo, and files no other pin needs go once the snackbar has gone.
     */
    fun onPinAction(action: PinAction) {
        val album = (uiState.value as? AlbumUiState.Success)?.album ?: return
        viewModelScope.launch {
            downloadRepository.carryOut(action, PinKind.Album, albumId, album.name, snackbars)
        }
    }

    fun shuffleAlbums(option: ShuffleAlbumsOption) {
        val request = AlbumPlayRequest(option.source, AlbumOrder.Shuffled)
        viewModelScope.launch { playIntents.playAlbums(request, option.queueSource) }
    }

    /** The album's ⋮ menu ([MediaActionHandler]). */
    fun onAlbumAction(action: MediaAction, host: MediaActionHost) {
        val album = (uiState.value as? AlbumUiState.Success)?.album ?: return
        menuAction { mediaActions.album(album, action, host) }
    }

    /** A track's ⋮ menu. */
    fun onSongAction(song: Song, action: MediaAction, host: MediaActionHost) =
        menuAction { mediaActions.song(song, action, host) }

    /** The multi-selection's toolbar or ⋮ menu, on [songs] in the order they were picked. */
    fun onSelectionAction(songs: List<Song>, action: MediaAction, host: MediaActionHost) =
        menuAction { mediaActions.songs(songs, action, host) }

    /** A track row's swipe: Play next or Add to queue ([placement]), confirming nothing (DESIGN.md §5.2). */
    fun onSongSwipe(song: Song, placement: QueuePlacement) {
        viewModelScope.launch { mediaActions.swipeSong(song, placement) }
    }

    private fun menuAction(run: suspend () -> MediaActionFailure?) {
        viewModelScope.launch { run()?.let { message.value = AlbumMessage.ActionFailed(it) } }
    }

    fun toggleAlbumStar() {
        val album = (uiState.value as? AlbumUiState.Success)?.album ?: return
        setStarred(MediaKind.Album, album.id, !album.isStarred)
    }

    fun setRating(rating: Int) {
        viewModelScope.launch {
            try {
                starRatingRepository.setRating(MediaKind.Album, albumId, rating)
            } catch (_: RemoteException) {
                message.value = AlbumMessage.RatingFailed
            }
        }
    }

    fun onMessageDismiss() {
        message.update { null }
    }

    private fun setStarred(kind: MediaKind, id: String, starred: Boolean) {
        viewModelScope.launch {
            try {
                starRatingRepository.setStarred(kind, id, starred)
            } catch (_: RemoteException) {
                message.value = AlbumMessage.ActionFailed(MediaActionFailure.FavoriteFailed)
            }
        }
    }

    companion object {
        /** The [com.quantumff.segue.feature.album.navigation.AlbumRoute] argument. */
        const val ALBUM_ID_KEY = "albumId"
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}

sealed interface AlbumUiState {
    /** Nothing cached yet and the first fetch is running. */
    data object Loading : AlbumUiState

    /** Nothing cached, and the fetch failed or waits for the device to be online. */
    data object Error : AlbumUiState

    /** The server no longer has this album. */
    data object NotFound : AlbumUiState

    data class Success(
        val album: Album,
        /** Disc, then track order: the play order. */
        val songs: ImmutableList<Song>,
        val discs: ImmutableList<Disc>,
        val moreByArtist: ImmutableList<Album>,
        /**
         * Why the page may show less than the server has, for the chip: Offline only downloaded
         * songs are available; online, a refresh that could not reach the server leaves the cached album.
         */
        val offlineStatus: OfflineStatus = OfflineStatus.Online,
        val message: AlbumMessage? = null,
        /** The album's pin status; null when it is not pinned for offline. */
        val download: DownloadStatus? = null,
        /** Row badges; offline, rows of songs that are not downloaded are dimmed and do not play. */
        val availability: SongAvailability = SongAvailability(),
        /** The song the player is on; its rows are marked. */
        val currentSong: CurrentSong? = null,
        /** Whether this album is the queue source and plays: the hero's Play then shows Pause. */
        val heroPlayback: HeroPlayback = HeroPlayback.NotSource,
    ) : AlbumUiState {
        val showDiscHeaders: Boolean get() = discs.size > 1

        /** Every track is downloaded, which the hero's check says, so the rows have none of their own. */
        internal val areChecksInHero: Boolean = availability.isSaidByHero(download, songs)

        /**
         * [song]'s track row: its download badge, whether it is available, and whether it is playing. The
         * artist is blank when it is the album's own, which the hero already names; screen readers still say it.
         */
        fun trackRow(song: Song): TrackRowState {
            val row = song.toTrackRowState(availability, currentSong)
                .let { if (areChecksInHero) it.withoutDoneCheck() else it }
            if (!row.artist.equals(album.artist, ignoreCase = true)) return row
            return row.copy(artist = "", spokenArtist = row.artist.ifEmpty { null })
        }

        val trackCount: Int get() = if (songs.isEmpty()) album.songCount else songs.size
        val durationSeconds: Long
            get() = if (songs.isEmpty()) album.durationSeconds.toLong() else songs.sumOf { it.durationSeconds.toLong() }

        /** "Shuffle albums" choices for the Shuffle long-press (DESIGN.md §4.3). */
        val shuffleOptions: ImmutableList<ShuffleAlbumsOption>
            get() = listOfNotNull(
                album.artistId?.let { ShuffleAlbumsOption.ByArtist(it, album.artist.orEmpty()) },
                album.genre?.takeIf { it.isNotBlank() }?.let { ShuffleAlbumsOption.ByGenre(it) },
            ).toImmutableList()
    }
}

/** One disc of the album. [title] is the OpenSubsonic disc subtitle, if any. */
data class Disc(val number: Int, val title: String?, val tracks: ImmutableList<IndexedSong>)

/** A song and its index in the album's play order. */
data class IndexedSong(val index: Int, val song: Song)

sealed interface ShuffleAlbumsOption {
    val source: AlbumSource

    /** What Now Playing says the shuffled albums came from. */
    val queueSource: QueueSource

    data class ByArtist(val artistId: String, val artistName: String) : ShuffleAlbumsOption {
        override val source get() = AlbumSource.Artist(artistId)
        override val queueSource get() = QueueSource.Artist(artistId, artistName)
    }

    data class ByGenre(val genre: String) : ShuffleAlbumsOption {
        override val source get() = AlbumSource.Genre(genre)
        override val queueSource get() = QueueSource.Genre(genre)
    }
}

sealed interface AlbumMessage {
    /** A menu action, or the header's Favorite or Download, failed. */
    data class ActionFailed(val failure: MediaActionFailure) : AlbumMessage

    data object RatingFailed : AlbumMessage
}

/** Groups [songs] (already in disc and track order) by disc number. Songs without one go on disc 1. */
internal fun groupDiscs(album: Album, songs: List<Song>): ImmutableList<Disc> {
    val titles = album.discTitles.associate { it.disc to it.title }
    return songs.withIndex()
        .groupBy { it.value.discNumber ?: 1 }
        .map { (number, entries) ->
            Disc(
                number = number,
                title = titles[number]?.takeIf { it.isNotBlank() },
                tracks = entries.map { IndexedSong(it.index, it.value) }.toImmutableList(),
            )
        }
        .toImmutableList()
}
