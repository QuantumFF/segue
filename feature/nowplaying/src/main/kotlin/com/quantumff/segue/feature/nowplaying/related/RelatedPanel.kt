package com.quantumff.segue.feature.nowplaying.related

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.ErrorState
import com.quantumff.segue.core.designsystem.component.InlineSpinner
import com.quantumff.segue.core.designsystem.component.TrackRow
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueBaseColors
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.feature.nowplaying.R
import com.quantumff.segue.feature.nowplaying.RelatedUiState
import com.quantumff.segue.feature.nowplaying.sheet.SongMenu
import com.quantumff.segue.feature.nowplaying.trackRows

/** What the related panel can ask for. */
internal class RelatedActions(
    val onPlay: (index: Int) -> Unit,
    val onAddToQueue: (List<Song>) -> Unit,
    /** An action of a row's context sheet. */
    val onSongAction: (Song, MediaAction) -> Unit,
    val onRetry: () -> Unit,
)

/**
 * Related panel (DESIGN.md §4.7): songs similar to the current artist (`getSimilarSongs2`) as track
 * rows, with "Play all" and "Add to queue" at the top. Tap plays from that song; ⋮ or a long-press opens
 * its context sheet.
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

@Composable
private fun RelatedSongs(state: RelatedUiState.Loaded, actions: RelatedActions, modifier: Modifier = Modifier) {
    val songs = state.songs
    val rows = remember(state) { state.trackRows() }
    var menuFor by remember { mutableStateOf<Song?>(null) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = SegueSpacing.lg)) {
        item(key = "actions", contentType = "actions") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SegueSpacing.lg, vertical = SegueSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm),
            ) {
                FilledTonalButton(onClick = { actions.onPlay(0) }) {
                    Icon(SegueIcons.Play, contentDescription = null, modifier = Modifier.padding(end = SegueSpacing.sm))
                    Text(stringResource(R.string.feature_nowplaying_related_play_all))
                }
                OutlinedButton(
                    onClick = { actions.onAddToQueue(songs) },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                ) {
                    Icon(
                        SegueIcons.AddToQueue,
                        contentDescription = null,
                        modifier = Modifier.padding(end = SegueSpacing.sm),
                    )
                    Text(stringResource(R.string.feature_nowplaying_related_add_to_queue))
                }
            }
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
                onAction = { actions.onSongAction(song, it) },
                onDismissRequest = { menuFor = null },
            )
        }
    }
}
