package com.quantumff.segue.feature.artist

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
import com.quantumff.segue.core.data.download.requestRefresh
import com.quantumff.segue.core.data.getOrNull
import com.quantumff.segue.core.data.play.MediaActionHandler
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.play.PlayIntents
import com.quantumff.segue.core.data.play.PlayerStateSource
import com.quantumff.segue.core.data.play.PlayerTransport
import com.quantumff.segue.core.data.play.heroPlay
import com.quantumff.segue.core.data.play.pagePlayback
import com.quantumff.segue.core.data.remoteOutcome
import com.quantumff.segue.core.data.repository.ArtistRepository
import com.quantumff.segue.core.data.repository.StarRatingRepository
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.AlbumPlayRequest
import com.quantumff.segue.core.model.AlbumSource
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.ArtistAlbums
import com.quantumff.segue.core.model.ArtistInfo
import com.quantumff.segue.core.model.CurrentSong
import com.quantumff.segue.core.model.DownloadStatus
import com.quantumff.segue.core.model.HeroPlayback
import com.quantumff.segue.core.model.InstantMixSeed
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Artist detail (DESIGN.md §4.4). The artist and its albums come from Room; top songs and
 * `getArtistInfo2` are fetched on entry and are optional: without top songs the library's most played stand
 * in for them, and the other sections hide.
 */
@HiltViewModel
class ArtistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val artistRepository: ArtistRepository,
    private val starRatingRepository: StarRatingRepository,
    private val downloadRepository: DownloadRepository,
    private val offlineView: OfflineLibraryView,
    private val playIntents: PlayIntents,
    playerState: PlayerStateSource,
    private val transport: PlayerTransport,
    private val mediaActions: MediaActionHandler,
    private val snackbars: Snackbars,
) : ViewModel() {
    private val artistId: String = checkNotNull(savedStateHandle[ARTIST_ID_KEY]) { "Missing $ARTIST_ID_KEY" }

    /** The last refresh's outcome; null while one runs. */
    private val refresh = MutableStateFlow<RemoteOutcome<Unit>?>(null)
    private val remote = MutableStateFlow(RemoteSections())
    private val message = MutableStateFlow<MediaActionFailure?>(null)
    private val busy = MutableStateFlow(PreparingPlayback.None)

    /** The current song, and whether this artist is the queue source and plays. */
    private val player = playerState.pagePlayback(SourcePage.Artist(artistId))

    /** The artist's songs in the library, most played first; only read while they stand in for the top songs. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val librarySongs: Flow<ImmutableList<Song>> =
        combine(remote, offlineView.songAvailability) { remote, availability ->
            showsTopSongs(remote.topSongs, availability)
        }
            .distinctUntilChanged()
            .flatMapLatest { if (it) flowOf(persistentListOf()) else artistRepository.artistSongs(artistId) }

    val uiState: StateFlow<ArtistUiState> = combine(
        artistRepository.artist(artistId),
        combine(artistRepository.artistAlbums(artistId), librarySongs, ::Pair),
        combine(remote, refresh, ::Pair),
        combine(message, busy, player, ::Triple),
        combine(
            downloadRepository.pinStatus(PinKind.Artist, artistId),
            offlineView.songAvailability,
            offlineView.offlineStatus,
            ::Triple,
        ),
    ) { artist, (albums, library), (remote, refresh), (message, busy, player), offline ->
        val (download, availability, offlineStatus) = offline
        when {
            artist != null -> {
                val grouped = ArtistAlbums.of(artistId, albums)
                val showsTopSongs = showsTopSongs(remote.topSongs, availability)
                ArtistUiState.Success(
                    artist = artist,
                    albums = grouped.albums.toImmutableList(),
                    epsAndSingles = grouped.epsAndSingles.toImmutableList(),
                    compilations = grouped.compilations.toImmutableList(),
                    appearsOn = grouped.appearsOn.toImmutableList(),
                    topSongs = if (showsTopSongs) {
                        remote.topSongs ?: persistentListOf()
                    } else {
                        artistSongs(top = emptyList(), library, availability)
                    },
                    areTopSongsFromLibrary = !showsTopSongs,
                    similarArtists = remote.info?.similarArtists ?: persistentListOf(),
                    biography = remote.info?.biography,
                    trackCount = albums.sumOf { it.songCount },
                    offlineStatus = offlineStatus.withServerUnreachable(refresh?.showsOfflineChip == true),
                    preparing = busy,
                    message = message,
                    download = download,
                    availability = availability,
                    currentSong = player.currentSong,
                    heroPlayback = player.hero,
                )
            }

            refresh == null -> ArtistUiState.Loading

            refresh is RemoteOutcome.NotFound -> ArtistUiState.NotFound

            else -> ArtistUiState.Error
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ArtistUiState.Loading)

    init {
        refresh()
    }

    /**
     * Retry, and the offline chip's tap: refetches the artist. Offline the server is not asked, and
     * a snackbar says why.
     */
    fun retry() = offlineView.requestRefresh(snackbars, ::refresh)

    fun refresh() {
        refresh.value = null
        viewModelScope.launch {
            launch {
                val info = remoteOutcome { artistRepository.artistInfo(artistId) }.getOrNull()
                remote.update { it.copy(info = info) }
            }
            refresh.value = remoteOutcome { artistRepository.refreshArtist(artistId) }
            // getTopSongs needs the artist's name, which the refresh stores on a first visit.
            val top = remoteOutcome { artistRepository.topSongs(artistId) }.getOrNull()
            remote.update { it.copy(topSongs = top ?: persistentListOf()) }
        }
    }

    /**
     * Plays the artist ([PlayTarget.Artist]): their top songs, or their albums when the server has
     * no top songs. [shuffle] shuffles the tracks. Ignored while another play is being prepared.
     */
    fun play(shuffle: Boolean) = preparing(if (shuffle) PreparingPlayback.Shuffle else PreparingPlayback.Play) {
        playIntents.play(
            PlayTarget.Artist(artistId),
            shuffle = shuffle,
            source = artistRepository.queueSource(artistId),
        )
    }

    /**
     * The hero's Play, or the collapsed top bar's: pauses this artist while they are the queue source
     * and play, resumes them while they are the paused queue source, and otherwise plays them.
     */
    fun onHeroPlay() {
        val success = uiState.value as? ArtistUiState.Success ?: return
        transport.heroPlay(success.heroPlayback) { play(shuffle = false) }
    }

    /** Plays the song at [index] of [ArtistUiState.Success.topSongs] and the rest of them after it. */
    fun playTopSong(index: Int) {
        val songs = (uiState.value as? ArtistUiState.Success)?.topSongs ?: return
        if (index !in songs.indices) return
        viewModelScope.launch {
            playIntents.play(PlayTarget.Songs(songs, index), source = artistRepository.queueSource(artistId))
        }
    }

    /** The hero's "Shuffle albums". */
    fun shuffleAlbums() = playAlbums(AlbumOrder.Shuffled, QueuePlacement.Replace)

    /**
     * "Play albums" (the ⋮ menu's) or "Shuffle albums" of the artist's albums, in the order the page shows them:
     * their own albums newest first, then the ones they appear on.
     */
    fun playAlbums(order: AlbumOrder, placement: QueuePlacement) {
        val request = AlbumPlayRequest(AlbumSource.Artist(artistId), order, placement)
        viewModelScope.launch { playIntents.playAlbums(request, artistRepository.queueSource(artistId)) }
    }

    /** Plays songs similar to the artist (`getSimilarSongs2`), topped up with their top songs. */
    fun startInstantMix() = preparing(PreparingPlayback.InstantMix) {
        val name = artistRepository.artist(artistId).first()?.name.orEmpty()
        playIntents.instantMix(InstantMixSeed.OfArtist(artistId, name))
    }

    /**
     * The artist's ⋮ menu and the hero's Play next and Add to queue pills ([MediaActionHandler]), which
     * all take the songs Play plays. Those that queue them are prepared as the hero's Play and Shuffle
     * are, and are ignored while another play is being prepared.
     */
    fun onArtistAction(action: MediaAction, host: MediaActionHost) {
        val artist = (uiState.value as? ArtistUiState.Success)?.artist ?: return
        val run: suspend () -> Unit = { mediaActions.artist(artist, action, host)?.let { message.value = it } }
        when (action) {
            MediaAction.Play -> preparing(PreparingPlayback.Play, run)
            MediaAction.Shuffle -> preparing(PreparingPlayback.Shuffle, run)
            MediaAction.PlayNext -> preparing(PreparingPlayback.PlayNext, run)
            MediaAction.AddToQueue -> preparing(PreparingPlayback.AddToQueue, run)
            else -> viewModelScope.launch { run() }
        }
    }

    /** A top song's ⋮ menu. */
    fun onSongAction(song: Song, action: MediaAction, host: MediaActionHost) {
        viewModelScope.launch { finish(mediaActions.song(song, action, host), action, listOf(song)) }
    }

    /** The multi-selection's toolbar or ⋮ menu, on top [songs] in the order they were picked. */
    fun onSelectionAction(songs: List<Song>, action: MediaAction, host: MediaActionHost) {
        viewModelScope.launch { finish(mediaActions.songs(songs, action, host), action, songs) }
    }

    private fun finish(failure: MediaActionFailure?, action: MediaAction, songs: List<Song>) {
        if (failure == null) {
            remote.update { it.copy(topSongs = it.topSongs?.afterAction(action, songs)) }
        } else {
            message.value = failure
        }
    }

    /** A track row's swipe: Play next or Add to queue ([placement]), confirming nothing (DESIGN.md §5.2). */
    fun onSongSwipe(song: Song, placement: QueuePlacement) {
        viewModelScope.launch { mediaActions.swipeSong(song, placement) }
    }

    fun toggleArtistStar() {
        val artist = (uiState.value as? ArtistUiState.Success)?.artist ?: return
        setStarred(MediaKind.Artist, artist.id, !artist.isStarred)
    }

    /** Pins the artist: all of their albums, including ones added later. Confirmed with their name. */
    fun download() {
        val artist = (uiState.value as? ArtistUiState.Success)?.artist ?: return
        viewModelScope.launch {
            val outcome = remoteOutcome {
                downloadRepository.pinAndConfirm(PinTarget.of(artist), snackbars)
            }
            if (outcome.isFailure) message.value = MediaActionFailure.DownloadFailed
        }
    }

    /**
     * An action from the artist's download sheet: Retry, Resume and Pause act on its download; Cancel
     * and Remove unpin it with Undo, and files no other pin needs go once the snackbar has gone.
     */
    fun onPinAction(action: PinAction) {
        val artist = (uiState.value as? ArtistUiState.Success)?.artist ?: return
        viewModelScope.launch {
            downloadRepository.carryOut(action, PinKind.Artist, artistId, artist.name, snackbars)
        }
    }

    fun onMessageDismiss() {
        message.value = null
    }

    /**
     * Runs [block] with the page showing that [what] is being prepared, unless something already is:
     * a second tap while the first resolves does nothing.
     */
    private fun preparing(what: PreparingPlayback, block: suspend () -> Unit) {
        if (!busy.compareAndSet(PreparingPlayback.None, what)) return
        viewModelScope.launch {
            try {
                block()
            } finally {
                busy.value = PreparingPlayback.None
            }
        }
    }

    private fun setStarred(kind: MediaKind, id: String, starred: Boolean) {
        viewModelScope.launch {
            try {
                starRatingRepository.setStarred(kind, id, starred)
            } catch (_: RemoteException) {
                message.value = MediaActionFailure.FavoriteFailed
            }
        }
    }

    private data class RemoteSections(
        /** Null until the first fetch is over, however it went. */
        val topSongs: ImmutableList<Song>? = null,
        val info: ArtistInfo? = null,
    )

    companion object {
        /** The [com.quantumff.segue.feature.artist.navigation.ArtistRoute] argument. */
        const val ARTIST_ID_KEY = "artistId"
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}

sealed interface ArtistUiState {
    data object Loading : ArtistUiState

    data object Error : ArtistUiState

    data object NotFound : ArtistUiState

    data class Success(
        val artist: Artist,
        /**
         * Albums credited to this artist as album artist whose primary release type is album, or
         * that have none (every one of them without the OpenSubsonic extension), newest first.
         */
        val albums: ImmutableList<Album>,
        /** Albums by others that credit this artist (OpenSubsonic `artists`), newest first. */
        val appearsOn: ImmutableList<Album>,
        /** The server's top songs, or the library's in their place ([areTopSongsFromLibrary]). */
        val topSongs: ImmutableList<Song>,
        val similarArtists: ImmutableList<Artist>,
        val biography: String?,
        val trackCount: Int,
        /**
         * Why the page may show less than the server has, for the chip: Offline only downloaded
         * songs are available; online, a refresh that could not reach the server leaves the cached artist.
         */
        val offlineStatus: OfflineStatus = OfflineStatus.Online,
        /** Which of the pills, Shuffle or Instant mix is fetching songs, if any. */
        val preparing: PreparingPlayback = PreparingPlayback.None,
        /** A failed menu, Favorite or Download action, for the snackbar. */
        val message: MediaActionFailure? = null,
        /** The artist's pin status; null when it is not pinned for offline. */
        val download: DownloadStatus? = null,
        /** Row badges; offline, top songs that are not downloaded are dimmed and do not play. */
        val availability: SongAvailability = SongAvailability(),
        /** The song the player is on; its top song row is marked. */
        val currentSong: CurrentSong? = null,
        /** Whether this artist is the queue source and plays: the hero's Play then shows Pause. */
        val heroPlayback: HeroPlayback = HeroPlayback.NotSource,
        /** This artist's own EPs and singles, newest first. */
        val epsAndSingles: ImmutableList<Album> = persistentListOf(),
        /** This artist's own compilations, newest first. */
        val compilations: ImmutableList<Album> = persistentListOf(),
        /**
         * The server has no top songs, or none that can play offline: [topSongs] are the artist's songs in the
         * library, most played first, and offline only the downloaded ones.
         */
        val areTopSongsFromLibrary: Boolean = false,
    ) : ArtistUiState {
        /** A pill, Shuffle or Instant mix is fetching songs: they are disabled until it is done. */
        val isPreparingPlayback: Boolean get() = preparing != PreparingPlayback.None

        val albumCount: Int get() = maxOf(artist.albumCount, albums.size + epsAndSingles.size + compilations.size)

        /** Whether any album section shows, so the ⋮ menu can play them. */
        val hasAlbums: Boolean
            get() = albums.isNotEmpty() || epsAndSingles.isNotEmpty() || compilations.isNotEmpty() ||
                appearsOn.isNotEmpty()

        /** The album groups that have any, in the order the page shows them. */
        val albumSections: ImmutableList<ArtistAlbumSection>
            get() = ArtistAlbums(albums, epsAndSingles, compilations, appearsOn).sections()

        internal val topSongRows: TopSongRows get() = TopSongRows(artist.name, availability, currentSong)
    }
}

/** The artist, as the queue source their plays record; unknown while the library does not have them. */
internal suspend fun ArtistRepository.queueSource(artistId: String): QueueSource =
    artist(artistId).first()?.let { QueueSource.Artist(it.id, it.name) } ?: QueueSource.Unknown

/** The artist page's button whose play intent is resolving: it shows a spinner, and the others wait. */
enum class PreparingPlayback {
    None,
    Play,
    PlayNext,
    AddToQueue,
    Shuffle,
    InstantMix,
}
