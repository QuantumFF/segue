package com.quantumff.segue.feature.nowplaying

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.download.OfflineLibraryView
import com.quantumff.segue.core.data.exceptionOrNull
import com.quantumff.segue.core.data.getOrNull
import com.quantumff.segue.core.data.play.MediaActionHandler
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.play.PlayIntents
import com.quantumff.segue.core.data.play.PlayerStateSource
import com.quantumff.segue.core.data.play.SongInfoRequests
import com.quantumff.segue.core.data.remoteOutcome
import com.quantumff.segue.core.data.repository.ArtistRepository
import com.quantumff.segue.core.data.repository.LibraryRepository
import com.quantumff.segue.core.data.repository.LyricsRepository
import com.quantumff.segue.core.data.repository.PlaylistRepository
import com.quantumff.segue.core.data.repository.SongFileInfoRepository
import com.quantumff.segue.core.data.repository.UserPreferencesRepository
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.designsystem.component.text
import com.quantumff.segue.core.model.CurrentSong
import com.quantumff.segue.core.model.InstantMixSeed
import com.quantumff.segue.core.model.LyricsSize
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActionFailure
import com.quantumff.segue.core.model.PlayTarget
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SongFileInfo
import com.quantumff.segue.core.model.currentSong
import com.quantumff.segue.core.playback.FavoriteControls
import com.quantumff.segue.core.playback.PlaybackController
import com.quantumff.segue.core.playback.QueueControls
import com.quantumff.segue.feature.nowplaying.lyrics.LyricSync
import com.quantumff.segue.feature.nowplaying.lyrics.LyricsContent
import com.quantumff.segue.feature.nowplaying.lyrics.PlaybackSample
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.withIndex
import kotlinx.coroutines.launch

/**
 * Now Playing: the player state plus what the library and server know about the current track.
 * Lyrics and related songs load only while their panel is visible (see [setVisiblePanels]).
 * It reads player state from [PlayerStateSource] and sends transport commands to [PlaybackController].
 * Its messages go to the app's [Snackbars], which the shell shows over Now Playing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NowPlayingViewModel @Inject constructor(
    private val player: PlayerStateSource,
    private val playback: PlaybackController,
    queueControls: QueueControls,
    private val favorites: FavoriteControls,
    private val library: LibraryRepository,
    private val lyricsRepository: LyricsRepository,
    private val artists: ArtistRepository,
    private val fileInfo: SongFileInfoRepository,
    private val playIntents: PlayIntents,
    private val playlists: PlaylistRepository,
    private val snackbars: Snackbars,
    private val offlineView: OfflineLibraryView,
    private val preferences: UserPreferencesRepository,
    private val mediaActions: MediaActionHandler,
    private val songInfo: SongInfoRequests,
) : ViewModel() {
    private val currentSongId: Flow<String?> = player.state
        .map { it.currentItem?.songId }
        .distinctUntilChanged()

    private val currentSong: Flow<Song?> = currentSongId.flatMapLatest { id ->
        if (id == null) flowOf(null) else library.song(id)
    }

    private val currentFileInfo: Flow<SongFileInfo?> = currentSongId.flatMapLatest { id ->
        flow {
            emit(null)
            if (id != null) emit(loadOrNull("file info") { fileInfo.fileInfo(id) })
        }
    }

    // The speed is the player's. A speed just chosen ([setPlaybackSpeed]) shows at once, until the
    // player next reports its speed, so the sheet and badge don't wait for the playback service.
    private val chosenSpeed = MutableStateFlow<Float?>(null)
    private var chosenSpeedJob: Job? = null

    private val queueTransfers = QueueTransfers(
        controls = queueControls,
        snackbars = snackbars,
        scope = viewModelScope,
        hasQueue = { player.state.value.queue.isNotEmpty() },
    )

    val uiState: StateFlow<NowPlayingUiState> = combine(
        player.state,
        currentSong,
        currentFileInfo,
        chosenSpeed,
        queueTransfers.offer,
    ) { state, song, file, chosen, offer ->
        val ui = state.toNowPlayingUiState(song, file)
        ui.copy(speed = chosen ?: ui.speed, queueLoadOffer = offer)
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), NowPlayingUiState())

    /**
     * Position in milliseconds. Collect it only where it is drawn, while visible: collecting it is
     * what runs the position ticker during playback.
     */
    val positionMillis: StateFlow<Long> = player.tickingState
        .map { it.positionMillis }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), 0L)

    private val sleepTimerConfirmations = SleepTimerConfirmations(snackbars)

    private val visiblePanels = MutableStateFlow(emptySet<NowPlayingPanel>())
    private val retryLyrics = MutableStateFlow(0)
    private val retryRelated = MutableStateFlow(0)

    private fun visibility(panel: NowPlayingPanel): Flow<Boolean> =
        visiblePanels.map { panel in it }.distinctUntilChanged()

    // Lyrics and related songs reload when the device goes offline or back online.
    val lyrics: StateFlow<LyricsUiState> = combine(
        currentSongId,
        visibility(NowPlayingPanel.Lyrics),
        retryLyrics,
        offlineView.isOffline,
    ) { id, visible, _, offline -> id.takeIf { visible }?.let { it to offline } }
        .flatMapLatest { request -> if (request == null) flowOf(null) else loadLyrics(request.first, request.second) }
        // Keep showing the last lyrics while the panel is hidden, so reopening does not flash.
        .holdLastNonNull(LyricsUiState.Loading)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), LyricsUiState.Loading)

    /** Index of the synced lyric line playing now, or -1. Runs only while synced lyrics are visible. */
    val activeLyricLine: StateFlow<Int> = combine(
        lyrics,
        visibility(NowPlayingPanel.Lyrics),
    ) { state, visible -> ((state as? LyricsUiState.Loaded)?.content as? LyricsContent.Synced).takeIf { visible } }
        .distinctUntilChanged()
        .flatMapLatest { synced ->
            if (synced == null) {
                flowOf(-1)
            } else {
                // The next-line timer runs only while the position moves, not while buffering.
                val samples = player.tickingState.map { state ->
                    PlaybackSample(
                        positionMillis = state.positionMillis,
                        isPlaying = state.isPlaying && !state.isBuffering,
                        speed = state.speed,
                    )
                }
                LyricSync.activeLines(samples, synced.starts, synced.offsetMillis)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), -1)

    /** Text size of synced and unsynced lyrics; see [stepLyricsSize]. */
    val lyricsSize: StateFlow<LyricsSize> = preferences.preferences
        .map { it.lyricsSize }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), LyricsSize.Default)

    /** Song ID to starred, for related songs favorited or unfavorited from their menu. */
    private val starredRelated = MutableStateFlow(emptyMap<String, Boolean>())

    private val markedSong: Flow<CurrentSong?> = player.state.map { it.currentSong }.distinctUntilChanged()

    /** Songs similar to the current artist's, without the current song (see [shownWhile]). */
    val related: StateFlow<RelatedUiState> = combine(
        currentSong.map { it?.artistId to (it != null) }.distinctUntilChanged(),
        visibility(NowPlayingPanel.Related),
        retryRelated,
        offlineView.isOffline,
    ) { (artistId, known), visible, _, offline -> RelatedRequest(artistId, known, visible, offline) }
        .flatMapLatest { request ->
            when {
                !request.visible -> flowOf(null)

                request.artistId == null ->
                    flowOf(if (request.known) RelatedUiState.Unavailable else RelatedUiState.Loading)

                else -> relatedPanel(request.artistId, request.offline) { artistId ->
                    loadOrNull("related songs") { artists.similarSongs(artistId, RELATED_COUNT) }
                }
            }
        }
        .holdLastNonNull(RelatedUiState.Loading)
        .combine(starredRelated) { related, starred -> related.withStars(starred) }
        .combine(combine(markedSong, offlineView.songAvailability, ::Pair)) { related, (current, availability) ->
            related.shownWhile(current, availability)
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), RelatedUiState.Loading)

    /** Which panels are on screen; lyrics and related songs load only for those. */
    fun setVisiblePanels(panels: Set<NowPlayingPanel>) {
        visiblePanels.value = panels
    }

    fun retryLyrics() = retryLyrics.value++

    fun retryRelated() = retryRelated.value++

    fun togglePlayPause() = playback.togglePlayPause()

    fun skipToNext() = playback.skipToNext()

    fun skipToPrevious() = playback.skipToPrevious()

    fun skipTo(timelineIndex: Int) = playback.skipTo(timelineIndex)

    fun seekTo(positionMillis: Long) = playback.seekTo(positionMillis)

    fun cycleRepeatMode() = playback.setRepeatMode(uiState.value.repeatMode.next())

    fun toggleFavorite() = playback.toggleFavorite()

    /** Favorites the song shown, on a double-tap of its art. Never unfavorites: that stays with [toggleFavorite]. */
    fun favoriteCurrent() {
        uiState.value.track?.let { favorites.favorite(it.songId) }
    }

    /** Starts the sleep timer and confirms it, with Cancel; Cancel works after Now Playing collapses. */
    fun setSleepTimer(choice: SleepTimerChoice) {
        playback.setSleepTimer(choice.toSleepTimer(System.currentTimeMillis()))
        sleepTimerConfirmations.confirm(choice) { playback.setSleepTimer(null) }
    }

    /**
     * "+15 min" on the running timer; confirms the new time left, with Cancel, like starting one.
     * Does nothing when no timer runs.
     */
    fun extendSleepTimer() {
        val running = uiState.value.sleepTimer ?: return
        val now = System.currentTimeMillis()
        val extended = running.extendedBy15Min(now)
        playback.setSleepTimer(extended)
        sleepTimerConfirmations.confirm(SleepTimerChoice.Minutes(extended.minutesLeft(now))) {
            playback.setSleepTimer(null)
        }
    }

    fun cancelSleepTimer() {
        playback.setSleepTimer(null)
        sleepTimerConfirmations.takeDown()
    }

    /**
     * Replaces the queue with an instant mix seeded by the current track. Like every play intent
     * ([PlayIntents]), it is refused offline and reports why it did not start.
     */
    fun startInstantMix() {
        val songId = uiState.value.track?.songId ?: return
        viewModelScope.launch { playIntents.instantMix(InstantMixSeed.OfLibrarySong(songId)) }
    }

    /** Plays the related songs from [index]. */
    fun playRelated(index: Int) {
        val songs = (related.value as? RelatedUiState.Loaded)?.songs ?: return
        // Gone while its menu was open.
        if (index !in songs.indices) return
        viewModelScope.launch { playIntents.play(PlayTarget.Songs(songs, index)) }
    }

    /** A song menu's action, on the current song (the art's long-press) or a related one ([MediaActionHandler]). */
    fun onSongAction(song: Song, action: MediaAction, host: MediaActionHost) {
        val starring = action == MediaAction.Favorite || action == MediaAction.Unfavorite
        // The current song's heart is the player's: toggling it there updates the queue's rows too.
        if (starring && song.id == uiState.value.track?.songId) return toggleFavorite()
        if (starring) starredRelated.update { it + (song.id to (action == MediaAction.Favorite)) }
        viewModelScope.launch {
            val failure = mediaActions.song(song, action, host) ?: return@launch
            if (failure == MediaActionFailure.FavoriteFailed) {
                starredRelated.update { it + (song.id to song.isStarred) }
            }
            snackbars.post(SnackbarText.of(failure.text))
        }
    }

    /** Opens the current song's details sheet, which the shell shows. */
    fun showInfo() {
        uiState.value.track?.let { songInfo.open(it.songId) }
    }

    fun queue(songs: List<Song>, placement: QueuePlacement) {
        viewModelScope.launch { playIntents.play(PlayTarget.Songs(songs), placement) }
    }

    /** Saves the queue, in play order, as a new playlist called [name]. */
    fun saveQueueAsPlaylist(name: String) {
        val songIds = player.state.value.queue.map { it.songId }
        if (name.isBlank() || songIds.isEmpty()) return
        viewModelScope.launch {
            val message = try {
                playlists.createPlaylist(name.trim(), songIds)
                SnackbarText.of(R.string.feature_nowplaying_queue_saved, name.trim())
            } catch (_: RemoteException) {
                SnackbarText.of(R.string.feature_nowplaying_queue_save_failed)
            }
            snackbars.post(message)
        }
    }

    /** Saves the queue to the server now, whatever the queue sync setting. */
    fun saveQueueToServer() = queueTransfers.save()

    /** Fetches the saved queue, which asks before it replaces this one ([NowPlayingUiState.queueLoadOffer]). */
    fun loadQueueFromServer() = queueTransfers.load()

    fun confirmQueueLoad() = queueTransfers.confirmLoad()

    fun cancelQueueLoad() = queueTransfers.cancelLoad()

    fun clearQueue() = playback.clearQueue()

    /** Stores [speed], one of the presets; the playback service applies it to the player. */
    fun setPlaybackSpeed(speed: Float) {
        chosenSpeed.value = speed
        chosenSpeedJob?.cancel()
        chosenSpeedJob = viewModelScope.launch {
            // Until the player plays at it, or answers with another speed.
            player.state.map { it.speed }.distinctUntilChanged().withIndex()
                .first { (index, playing) -> playing == speed || index > 0 }
            chosenSpeed.value = null
        }
        viewModelScope.launch { preferences.update { it.copy(playbackSpeed = speed) } }
    }

    /** Stores the lyrics' text size [steps] larger, or smaller when negative, within [LyricsSize]'s ends. */
    fun stepLyricsSize(steps: Int) {
        viewModelScope.launch { preferences.update { it.copy(lyricsSize = it.lyricsSize.stepped(steps)) } }
    }

    private fun loadLyrics(songId: String, offline: Boolean): Flow<LyricsUiState> = flow {
        emit(LyricsUiState.Loading)
        emit(lyricsUiState(loadOrNull("lyrics") { lyricsRepository.lyrics(songId) }, offline))
    }

    private inline fun <T> loadOrNull(what: String, block: () -> T): T? = remoteOutcome(block)
        .also { outcome -> outcome.exceptionOrNull()?.let { Log.w(TAG, "Could not load $what", it) } }
        .getOrNull()

    private companion object {
        const val TAG = "NowPlayingViewModel"
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val RELATED_COUNT = 30
    }
}

private data class RelatedRequest(val artistId: String?, val known: Boolean, val visible: Boolean, val offline: Boolean)

/** Emits [initial], then every non-null upstream value: null means "keep the last value". */
private fun <T : Any> Flow<T?>.holdLastNonNull(initial: T): Flow<T> = flow {
    emit(initial)
    collect { if (it != null) emit(it) }
}.distinctUntilChanged()
