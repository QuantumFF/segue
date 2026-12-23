package com.quantumff.segue.feature.nowplaying.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.feature.nowplaying.NowPlayingViewModel
import kotlinx.coroutines.delay

/**
 * The current song's context sheet outside Now Playing: a long press on the mini player opens it
 * (DESIGN.md §5.5).
 *
 * @param onNoSong called instead for a song the library doesn't have, as in another device's queue.
 */
@Composable
fun CurrentSongMenu(
    host: MediaActionHost,
    onNoSong: () -> Unit,
    onDismissRequest: () -> Unit,
    viewModel: NowPlayingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val latestOnNoSong by rememberUpdatedState(onNoSong)
    val song = rememberOpenedSong(state.song)
    if (song == null) {
        // The library answers after the player does, so give it a moment.
        LaunchedEffect(Unit) {
            delay(SONG_TIMEOUT_MILLIS)
            latestOnNoSong()
        }
        return
    }
    SongMenu(
        song = song,
        isStarred = isStarred(song, state.track),
        isCurrent = true,
        onAction = { viewModel.onSongAction(song, it, host) },
        onDismissRequest = onDismissRequest,
    )
}

private const val SONG_TIMEOUT_MILLIS = 400L
