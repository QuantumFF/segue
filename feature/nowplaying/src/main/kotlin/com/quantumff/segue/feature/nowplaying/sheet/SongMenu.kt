package com.quantumff.segue.feature.nowplaying.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.quantumff.segue.core.designsystem.component.ContextMenuHeader
import com.quantumff.segue.core.designsystem.component.MediaContextMenu
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActions
import com.quantumff.segue.core.model.Song

/** A song's context sheet (DESIGN.md §5.7), the same as in the library: the current song's or a related one's. */
@Composable
internal fun SongMenu(
    song: Song,
    isStarred: Boolean,
    isCurrent: Boolean,
    onAction: (MediaAction) -> Unit,
    onDismissRequest: () -> Unit,
) {
    MediaContextMenu(
        header = ContextMenuHeader(
            title = song.title,
            subtitle = listOfNotNull(song.artist, song.album).joinToString(" · ").ifEmpty { null },
            coverArtId = song.coverArtId,
        ),
        actions = remember(isStarred, isCurrent, song.albumId, song.artistId) {
            MediaActions.song(
                isStarred = isStarred,
                hasAlbum = song.albumId != null,
                hasArtist = song.artistId != null,
                isPlaying = isCurrent,
            )
        },
        onAction = onAction,
        onDismissRequest = onDismissRequest,
    )
}
