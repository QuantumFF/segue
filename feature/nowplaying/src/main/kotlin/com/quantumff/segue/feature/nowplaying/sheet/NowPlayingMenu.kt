package com.quantumff.segue.feature.nowplaying.sheet

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import com.quantumff.segue.core.designsystem.component.ContextMenuHeader
import com.quantumff.segue.core.designsystem.component.ContextMenuItem
import com.quantumff.segue.core.designsystem.component.ContextMenuSheet
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.model.SleepTimer
import com.quantumff.segue.feature.nowplaying.NowPlayingTrack
import com.quantumff.segue.feature.nowplaying.R
import com.quantumff.segue.feature.nowplaying.component.sleepTimerLabel
import kotlinx.collections.immutable.toImmutableList

/** Rows of the Now Playing ⋮ menu. */
internal enum class NowPlayingMenuAction {
    SleepTimer,
    Speed,
    InstantMix,
    AddToPlaylist,
    SaveQueueAsPlaylist,
    SaveQueueToServer,
    LoadQueueFromServer,
    GoToAlbum,
    GoToArtist,
    Info,
    ClearQueue,
}

/**
 * The ⋮ menu (DESIGN.md §4.7): the player's own actions, with the current track's most used ones, headed
 * by that track like every other song's sheet. The track's own context sheet is on its art's long-press.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NowPlayingMenu(
    track: NowPlayingTrack,
    speed: Float,
    sleepTimer: SleepTimer?,
    onAction: (NowPlayingMenuAction) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val labels = NowPlayingMenuAction.entries.associateWith { stringResource(it.label) }
    val values = mapOf(
        NowPlayingMenuAction.SleepTimer to sleepTimerLabel(sleepTimer),
        NowPlayingMenuAction.Speed to speedLabel(speed),
    )
    val items = remember(track.albumId, track.artists, labels, values) {
        NowPlayingMenuAction.entries
            .filter { action ->
                when (action) {
                    NowPlayingMenuAction.GoToAlbum -> track.albumId != null
                    NowPlayingMenuAction.GoToArtist -> track.artists.isNotEmpty()
                    else -> true
                }
            }
            .map {
                ContextMenuItem(
                    id = it.name,
                    label = labels.getValue(it),
                    icon = it.icon,
                    destructive = it == NowPlayingMenuAction.ClearQueue,
                    group = it.group,
                    value = values[it],
                )
            }
            .toImmutableList()
    }
    ContextMenuSheet(
        header = ContextMenuHeader(
            title = track.title,
            subtitle = listOfNotNull(track.artist, track.album).joinToString(" · ").ifEmpty { null },
            coverArtId = track.coverArtId,
        ),
        items = items,
        onItemClick = { item ->
            onDismissRequest()
            onAction(NowPlayingMenuAction.valueOf(item.id))
        },
        onDismissRequest = onDismissRequest,
    )
}

/** The sheet's groups (DESIGN.md §5.7): playing, playlists, going somewhere, then what takes something away. */
private val NowPlayingMenuAction.group: Int
    get() = when (this) {
        NowPlayingMenuAction.SleepTimer, NowPlayingMenuAction.Speed, NowPlayingMenuAction.InstantMix -> 0

        NowPlayingMenuAction.AddToPlaylist,
        NowPlayingMenuAction.SaveQueueAsPlaylist,
        NowPlayingMenuAction.SaveQueueToServer,
        NowPlayingMenuAction.LoadQueueFromServer,
        -> 1

        NowPlayingMenuAction.GoToAlbum, NowPlayingMenuAction.GoToArtist, NowPlayingMenuAction.Info -> 2

        NowPlayingMenuAction.ClearQueue -> 3
    }

private val NowPlayingMenuAction.label: Int
    get() = when (this) {
        NowPlayingMenuAction.SleepTimer -> R.string.feature_nowplaying_menu_sleep_timer
        NowPlayingMenuAction.Speed -> R.string.feature_nowplaying_menu_speed
        NowPlayingMenuAction.InstantMix -> com.quantumff.segue.core.designsystem.R.string.ds_action_instant_mix
        NowPlayingMenuAction.AddToPlaylist -> com.quantumff.segue.core.designsystem.R.string.ds_action_add_to_playlist
        NowPlayingMenuAction.SaveQueueAsPlaylist -> R.string.feature_nowplaying_menu_save_queue
        NowPlayingMenuAction.SaveQueueToServer -> R.string.feature_nowplaying_menu_save_queue_to_server
        NowPlayingMenuAction.LoadQueueFromServer -> R.string.feature_nowplaying_menu_load_queue_from_server
        NowPlayingMenuAction.GoToAlbum -> com.quantumff.segue.core.designsystem.R.string.ds_action_go_to_album
        NowPlayingMenuAction.GoToArtist -> com.quantumff.segue.core.designsystem.R.string.ds_action_go_to_artist
        NowPlayingMenuAction.Info -> com.quantumff.segue.core.designsystem.R.string.ds_action_info
        NowPlayingMenuAction.ClearQueue -> R.string.feature_nowplaying_menu_clear_queue
    }

private val NowPlayingMenuAction.icon
    get() = when (this) {
        NowPlayingMenuAction.SleepTimer -> SegueIcons.Timer
        NowPlayingMenuAction.Speed -> SegueIcons.Speed
        NowPlayingMenuAction.InstantMix -> SegueIcons.Related
        NowPlayingMenuAction.AddToPlaylist -> SegueIcons.AddToPlaylist
        NowPlayingMenuAction.SaveQueueAsPlaylist -> SegueIcons.UpNext
        NowPlayingMenuAction.SaveQueueToServer -> SegueIcons.UploadQueue
        NowPlayingMenuAction.LoadQueueFromServer -> SegueIcons.DownloadQueue
        NowPlayingMenuAction.GoToAlbum -> SegueIcons.Disc3
        NowPlayingMenuAction.GoToArtist -> SegueIcons.Artist
        NowPlayingMenuAction.Info -> SegueIcons.Info
        NowPlayingMenuAction.ClearQueue -> SegueIcons.Remove
    }
