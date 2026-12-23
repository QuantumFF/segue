package com.quantumff.segue.feature.nowplaying

import androidx.compose.runtime.Immutable
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.Song

/** Every command Now Playing raises, grouped so the screen takes one stable parameter. */
@Immutable
class NowPlayingActions(
    val onCollapse: () -> Unit,
    val onPlayPause: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    /** Skips to a queue item by timeline index (an art swipe). */
    val onSkipTo: (Int) -> Unit,
    val onSeek: (Long) -> Unit,
    val onCycleRepeat: () -> Unit,
    val onToggleFavorite: () -> Unit,
    /** Favorites the current song, never unfavorites it (a double-tap on the art). */
    val onFavorite: () -> Unit,
    val onStartSleepTimer: (SleepTimerChoice) -> Unit,
    val onCancelSleepTimer: () -> Unit,
    /** Plays at a preset speed, from the ⋮ menu's Speed sheet. */
    val onSetSpeed: (Float) -> Unit,
    /** "+15 min" on the running sleep timer. */
    val onExtendSleepTimer: () -> Unit,
    val onInstantMix: () -> Unit,
    val onAlbumClick: (String) -> Unit,
    val onArtistClick: (String) -> Unit,
    /** Opens the album, playlist, artist or genre the queue came from (the top bar's source name). */
    val onSourceClick: (QueueSource) -> Unit,
    val onAddToPlaylist: (List<String>) -> Unit,
    val onVisiblePanelsChange: (Set<NowPlayingPanel>) -> Unit,
    val onRetryLyrics: () -> Unit,
    /** Makes the lyrics' text this many steps larger, or smaller when negative. */
    val onStepLyricsSize: (Int) -> Unit,
    val onRetryRelated: () -> Unit,
    val onPlayRelated: (Int) -> Unit,
    /** An action of a song's context sheet: the current song's, from its art, or a related one's. */
    val onSongAction: (Song, MediaAction) -> Unit,
    /** Opens the current song's details sheet. */
    val onInfo: () -> Unit,
    /** Queues songs next or at the end: the Related panel's. */
    val onQueue: (List<Song>, QueuePlacement) -> Unit,
    val onSaveQueueAsPlaylist: (String) -> Unit,
    val onSaveQueueToServer: () -> Unit,
    val onLoadQueueFromServer: () -> Unit,
    /** Lets the fetched queue ([NowPlayingUiState.queueLoadOffer]) replace this one, or drops it. */
    val onConfirmQueueLoad: () -> Unit,
    val onCancelQueueLoad: () -> Unit,
    val onClearQueue: () -> Unit,
) {
    companion object {
        /** Ignores every command. For previews and tests. */
        val None = NowPlayingActions(
            onCollapse = {},
            onPlayPause = {},
            onPrevious = {},
            onNext = {},
            onSkipTo = {},
            onSeek = {},
            onCycleRepeat = {},
            onToggleFavorite = {},
            onFavorite = {},
            onStartSleepTimer = {},
            onCancelSleepTimer = {},
            onSetSpeed = {},
            onExtendSleepTimer = {},
            onInstantMix = {},
            onAlbumClick = {},
            onArtistClick = {},
            onSourceClick = {},
            onAddToPlaylist = {},
            onVisiblePanelsChange = {},
            onRetryLyrics = {},
            onStepLyricsSize = {},
            onRetryRelated = {},
            onPlayRelated = {},
            onSongAction = { _, _ -> },
            onInfo = {},
            onQueue = { _, _ -> },
            onSaveQueueAsPlaylist = {},
            onSaveQueueToServer = {},
            onLoadQueueFromServer = {},
            onConfirmQueueLoad = {},
            onCancelQueueLoad = {},
            onClearQueue = {},
        )
    }
}
