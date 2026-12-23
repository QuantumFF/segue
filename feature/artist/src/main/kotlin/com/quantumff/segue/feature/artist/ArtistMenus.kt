package com.quantumff.segue.feature.artist

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.quantumff.segue.core.designsystem.R as DesignR
import com.quantumff.segue.core.designsystem.component.ContextMenuHeader
import com.quantumff.segue.core.designsystem.component.ContextMenuItem
import com.quantumff.segue.core.designsystem.component.ContextMenuSheet
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.model.toMenuHeader
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.QueuePlacement
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * The artist page's ⋮ (DESIGN.md §4.4). It repeats the hero's buttons, and adds "Play albums", which the
 * menus of artists elsewhere don't have. Null [onPlayAlbumsClick] means the page lists no albums, so it
 * offers neither that nor Shuffle albums.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArtistMenu(
    artist: Artist,
    isDownloaded: Boolean,
    onAction: (MediaAction) -> Unit,
    onInstantMixClick: () -> Unit,
    onPlayAlbumsClick: (() -> Unit)?,
    onDismissRequest: () -> Unit,
) {
    val starred = artist.isStarred
    val items = buildList {
        add(quickItem(MediaAction.Play, stringResource(DesignR.string.ds_play)))
        add(quickItem(MediaAction.PlayNext, stringResource(DesignR.string.ds_action_play_next)))
        add(quickItem(MediaAction.AddToQueue, stringResource(DesignR.string.ds_action_add_to_queue)))
        add(ContextMenuItem(MediaAction.Shuffle.name, stringResource(DesignR.string.ds_shuffle), SegueIcons.Shuffle))
        add(ContextMenuItem(INSTANT_MIX, stringResource(DesignR.string.ds_action_instant_mix), SegueIcons.Related))
        if (onPlayAlbumsClick != null) {
            add(ContextMenuItem(PLAY_ALBUMS, stringResource(DesignR.string.ds_play_albums), SegueIcons.Disc3))
            add(
                ContextMenuItem(
                    id = MediaAction.ShuffleAlbums.name,
                    label = stringResource(DesignR.string.ds_action_shuffle_albums),
                    icon = SegueIcons.ShuffleAlbums,
                ),
            )
        }
        add(
            ContextMenuItem(
                id = (if (starred) MediaAction.Unfavorite else MediaAction.Favorite).name,
                label = stringResource(
                    if (starred) DesignR.string.ds_action_unfavorite else DesignR.string.ds_action_favorite,
                ),
                icon = if (starred) SegueIcons.HeartFilled else SegueIcons.Heart,
                group = LIBRARY_GROUP,
            ),
        )
        add(
            if (isDownloaded) {
                ContextMenuItem(
                    id = MediaAction.RemoveDownload.name,
                    label = stringResource(DesignR.string.ds_action_remove_download),
                    icon = SegueIcons.Remove,
                    destructive = true,
                    group = REMOVE_GROUP,
                )
            } else {
                ContextMenuItem(
                    id = MediaAction.Download.name,
                    label = stringResource(DesignR.string.ds_action_download),
                    icon = SegueIcons.Download,
                    group = LIBRARY_GROUP,
                )
            },
        )
    }.toImmutableList()
    ContextMenuSheet(
        header = artist.toMenuHeader(),
        items = items,
        onItemClick = { item ->
            when (item.id) {
                INSTANT_MIX -> onInstantMixClick()
                PLAY_ALBUMS -> onPlayAlbumsClick?.invoke()
                else -> onAction(MediaAction.valueOf(item.id))
            }
            onDismissRequest()
        },
        onDismissRequest = onDismissRequest,
    )
}

private fun quickItem(action: MediaAction, label: String) = ContextMenuItem(
    id = action.name,
    label = label,
    icon = when (action) {
        MediaAction.PlayNext -> SegueIcons.PlayNext
        MediaAction.AddToQueue -> SegueIcons.AddToQueue
        else -> SegueIcons.PlayFilled
    },
    quick = true,
)

/** "Play albums" from the ⋮: now, next, or at the end of the queue (DESIGN.md §5.9). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayAlbumsSheet(artist: Artist, onPlay: (QueuePlacement) -> Unit, onDismissRequest: () -> Unit) {
    val items = persistentListOf(
        ContextMenuItem(QueuePlacement.Replace.name, stringResource(DesignR.string.ds_play), SegueIcons.PlayFilled),
        ContextMenuItem(
            QueuePlacement.Next.name,
            stringResource(DesignR.string.ds_action_play_next),
            SegueIcons.PlayNext,
        ),
        ContextMenuItem(
            QueuePlacement.End.name,
            stringResource(DesignR.string.ds_action_add_to_queue),
            SegueIcons.AddToQueue,
        ),
    )
    ContextMenuSheet(
        header = ContextMenuHeader(
            title = stringResource(DesignR.string.ds_play_albums),
            subtitle = artist.name,
            coverArtId = artist.coverArtId,
            circularArt = true,
        ),
        items = items,
        onItemClick = { item ->
            onPlay(QueuePlacement.valueOf(item.id))
            onDismissRequest()
        },
        onDismissRequest = onDismissRequest,
    )
}

private const val INSTANT_MIX = "InstantMix"
private const val PLAY_ALBUMS = "PlayAlbums"
private const val LIBRARY_GROUP = 1
private const val REMOVE_GROUP = 2
