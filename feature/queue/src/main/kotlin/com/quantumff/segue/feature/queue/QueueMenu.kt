package com.quantumff.segue.feature.queue

import androidx.annotation.StringRes
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import com.quantumff.segue.core.designsystem.R as DesignR
import com.quantumff.segue.core.designsystem.component.ContextMenuHeader
import com.quantumff.segue.core.designsystem.component.ContextMenuItem
import com.quantumff.segue.core.designsystem.component.ContextMenuSheet
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueBaseColors
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/** Rows of a queue track's ⋮ menu, in menu order (DESIGN.md §4.8). */
enum class QueueMenuAction {
    /** Plays the row's song, as a tap on the row does. */
    Play,
    PlayNext,
    AddToPlaylist,

    /** Favorite, or Unfavorite when the song is starred. */
    Favorite,
    GoToAlbum,
    GoToArtist,
    Info,
    Remove,
}

/**
 * The items of [track]'s menu, labelled by [label] from a string resource: Play, Play next and Add to
 * playlist are the buttons across its top (Symfonium), and the rest rows. Play is left out for the
 * current track and for a song that can't play offline, Play next where it would not move the track, and
 * Go to album or artist when the song has none. Remove from queue is destructive, so it comes last, in
 * `error`. Related rows form groups (DESIGN.md §5.7).
 */
internal fun queueMenuItems(track: QueueListItem.Track, label: (Int) -> String): ImmutableList<ContextMenuItem> {
    val shown = QueueMenuAction.entries
        .filter { action ->
            when (action) {
                QueueMenuAction.Play -> !track.row.isCurrent && track.row.isAvailable
                QueueMenuAction.PlayNext -> track.canPlayNext
                QueueMenuAction.GoToAlbum -> track.song.albumId != null
                QueueMenuAction.GoToArtist -> track.song.artistId != null
                else -> true
            }
        }
    // The current track has only Add to playlist left of them: a row like the others, not one wide button.
    val quick = shown.filter { it in QUICK_ACTIONS }.takeIf { it.size > 1 }.orEmpty()
    return shown.map { action ->
        ContextMenuItem(
            id = action.name,
            label = label(action.label(track.song.isStarred)),
            icon = action.icon(track.song.isStarred),
            destructive = action == QueueMenuAction.Remove,
            group = action.group,
            quick = action in quick,
        )
    }.toImmutableList()
}

/**
 * A queue track's ⋮ menu: the shared context sheet. It is raised from Now Playing's Queue panel,
 * which draws on the art, so it uses the app's own colors (DESIGN.md §4.7).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QueueTrackMenu(
    track: QueueListItem.Track,
    onAction: (QueueMenuAction) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val resources = LocalResources.current
    val items = remember(track, resources) { queueMenuItems(track, resources::getString) }
    SegueBaseColors {
        ContextMenuSheet(
            header = ContextMenuHeader(
                title = track.row.title,
                subtitle = listOfNotNull(track.row.artist.ifEmpty { null }, track.row.album).joinToString(" · ")
                    .ifEmpty { null },
                coverArtId = track.row.coverArtId,
            ),
            items = items,
            onItemClick = { item ->
                onDismissRequest()
                onAction(QueueMenuAction.valueOf(item.id))
            },
            onDismissRequest = onDismissRequest,
        )
    }
}

/** The buttons across the top of the sheet (DESIGN.md §5.7). */
private val QUICK_ACTIONS = setOf(QueueMenuAction.Play, QueueMenuAction.PlayNext, QueueMenuAction.AddToPlaylist)

/** Playing, the library, going somewhere, then what takes something away. */
private val QueueMenuAction.group: Int
    get() = when (this) {
        QueueMenuAction.Play, QueueMenuAction.PlayNext -> 0
        QueueMenuAction.AddToPlaylist, QueueMenuAction.Favorite -> 1
        QueueMenuAction.GoToAlbum, QueueMenuAction.GoToArtist, QueueMenuAction.Info -> 2
        QueueMenuAction.Remove -> 3
    }

@StringRes
private fun QueueMenuAction.label(starred: Boolean): Int = when (this) {
    QueueMenuAction.Play -> DesignR.string.ds_play
    QueueMenuAction.PlayNext -> DesignR.string.ds_action_play_next
    QueueMenuAction.Remove -> R.string.feature_queue_menu_remove
    QueueMenuAction.AddToPlaylist -> DesignR.string.ds_action_add_to_playlist
    QueueMenuAction.GoToAlbum -> DesignR.string.ds_action_go_to_album
    QueueMenuAction.GoToArtist -> DesignR.string.ds_action_go_to_artist
    QueueMenuAction.Favorite -> if (starred) DesignR.string.ds_action_unfavorite else DesignR.string.ds_action_favorite
    QueueMenuAction.Info -> DesignR.string.ds_action_info
}

private fun QueueMenuAction.icon(starred: Boolean): ImageVector = when (this) {
    QueueMenuAction.Play -> SegueIcons.PlayFilled
    QueueMenuAction.PlayNext -> SegueIcons.PlayNext
    QueueMenuAction.Remove -> SegueIcons.Remove
    QueueMenuAction.AddToPlaylist -> SegueIcons.AddToPlaylist
    QueueMenuAction.GoToAlbum -> SegueIcons.Disc3
    QueueMenuAction.GoToArtist -> SegueIcons.Artist
    QueueMenuAction.Favorite -> if (starred) SegueIcons.HeartFilled else SegueIcons.Heart
    QueueMenuAction.Info -> SegueIcons.Info
}
