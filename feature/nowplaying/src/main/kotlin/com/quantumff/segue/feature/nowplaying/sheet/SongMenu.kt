package com.quantumff.segue.feature.nowplaying.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.quantumff.segue.core.designsystem.component.ContextMenuHeader
import com.quantumff.segue.core.designsystem.component.MediaContextMenu
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActions
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.feature.nowplaying.NowPlayingTrack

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

/**
 * The song a menu opened for, the first that [current] is. It stays when the next song starts, so a tap
 * never acts on a song other than the one the menu names.
 */
@Composable
internal fun rememberOpenedSong(current: Song?): Song? {
    var opened by remember { mutableStateOf(current) }
    if (opened == null) opened = current
    return opened
}

/** [song]'s heart. The player's own is ahead of the library's while a favorite saves. */
internal fun isStarred(song: Song, current: NowPlayingTrack?): Boolean =
    if (current?.songId == song.id) current.isStarred else song.isStarred
