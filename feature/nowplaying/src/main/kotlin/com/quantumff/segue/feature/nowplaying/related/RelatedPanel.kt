package com.quantumff.segue.feature.nowplaying.related

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.ErrorState
import com.quantumff.segue.core.designsystem.component.HeroPills
import com.quantumff.segue.core.designsystem.component.InlineSpinner
import com.quantumff.segue.core.designsystem.component.TrackRow
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueBaseColors
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.theme.SegueThemeConfig
import com.quantumff.segue.core.designsystem.theme.ThemeMode
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.feature.nowplaying.R
import com.quantumff.segue.feature.nowplaying.RelatedUiState
import com.quantumff.segue.feature.nowplaying.sheet.SongMenu
import com.quantumff.segue.feature.nowplaying.trackRows

/** What the related panel can ask for. */
internal class RelatedActions(
    val onPlay: (index: Int) -> Unit,
    val onQueue: (List<Song>, QueuePlacement) -> Unit,
    /** An action of a row's context sheet. */
    val onSongAction: (Song, MediaAction) -> Unit,
    val onRetry: () -> Unit,
)

/**
 * Related panel (DESIGN.md §4.7): songs similar to the current artist (`getSimilarSongs2`) as track
 * rows under a "Similar songs" heading with the hero pages' Play, Play next and Add to queue pills, which
 * act on the list. Tap plays from that song; ⋮ or a long-press opens its context sheet.
 */
@Composable
internal fun RelatedPanel(state: RelatedUiState, actions: RelatedActions, modifier: Modifier = Modifier) {
    when (state) {
        RelatedUiState.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { InlineSpinner() }

        RelatedUiState.Error -> ErrorState(
            title = stringResource(R.string.feature_nowplaying_related_error),
            message = null,
            onRetryClick = actions.onRetry,
            modifier = modifier,
        )

        RelatedUiState.Unavailable -> EmptyState(
            icon = SegueIcons.Related,
            title = stringResource(R.string.feature_nowplaying_related_empty_title),
            message = stringResource(R.string.feature_nowplaying_related_unavailable),
            modifier = modifier,
        )

        RelatedUiState.Offline -> EmptyState(
            icon = SegueIcons.Offline,
            title = stringResource(R.string.feature_nowplaying_related_offline_title),
            message = stringResource(R.string.feature_nowplaying_related_offline_message),
            modifier = modifier,
        )

        is RelatedUiState.Loaded -> if (state.songs.isEmpty()) {
            EmptyState(
                icon = SegueIcons.Related,
                title = stringResource(R.string.feature_nowplaying_related_empty_title),
                message = stringResource(R.string.feature_nowplaying_related_empty_message),
                modifier = modifier,
            )
        } else {
            RelatedSongs(state, actions, modifier)
        }
    }
}

/** What the list below is, with the pills that act on it at the end of the line, or under it where they don't fit. */
@Composable
private fun RelatedHeader(onPlay: () -> Unit, onPlayNext: () -> Unit, onAddToQueue: () -> Unit) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SegueSpacing.lg, vertical = SegueSpacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(SegueSpacing.sm),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.feature_nowplaying_related_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(end = SegueSpacing.sm)
                .semantics { heading() },
        )
        // White in every theme, like the player's own buttons on the art.
        SegueTheme(SegueThemeConfig(themeMode = ThemeMode.Dark)) {
            HeroPills(onPlay = onPlay, onPlayNext = onPlayNext, onAddToQueue = onAddToQueue)
        }
    }
}

@Composable
private fun RelatedSongs(state: RelatedUiState.Loaded, actions: RelatedActions, modifier: Modifier = Modifier) {
    val songs = state.songs
    val rows = remember(state) { state.trackRows() }
    var menuFor by remember { mutableStateOf<Song?>(null) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = SegueSpacing.lg)) {
        item(key = "header", contentType = "header") {
            RelatedHeader(
                onPlay = { actions.onPlay(0) },
                onPlayNext = { actions.onQueue(songs, QueuePlacement.Next) },
                onAddToQueue = { actions.onQueue(songs, QueuePlacement.End) },
            )
        }
        itemsIndexed(rows, key = { _, row -> row.id }, contentType = { _, _ -> "song" }) { index, row ->
            val song = songs[index]
            TrackRow(
                state = row,
                onClick = { actions.onPlay(index) },
                onLongClick = { menuFor = song },
                onMoreClick = { menuFor = song },
            )
        }
    }
    menuFor?.let { song ->
        // The panel is re-themed for the art; the sheet sits on an ordinary surface.
        SegueBaseColors {
            SongMenu(
                song = song,
                isStarred = song.isStarred,
                isCurrent = false,
                onAction = { action ->
                    // The row's own tap, which plays on from it; the song alone would play without the rest.
                    if (action == MediaAction.Play) {
                        actions.onPlay(songs.indexOf(song))
                    } else {
                        actions.onSongAction(song, action)
                    }
                },
                onDismissRequest = { menuFor = null },
            )
        }
    }
}
