package com.quantumff.segue.core.designsystem.component

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.Dp
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.model.toMenuHeader
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActions
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.Song
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * A track row that can be picked. [key] is the row's key in its lazy list, which tells apart the two
 * rows of a song a playlist holds twice.
 */
data class SelectableTrack(val key: String, val song: Song, val isAvailable: Boolean = true)

/**
 * Multi-select on a page's track rows (DESIGN.md §5.10), by row key in the order picked. It survives
 * rotation and ends when the page leaves the back stack.
 */
@Stable
class TrackSelectionState internal constructor(initial: List<String>) {
    var keys: List<String> by mutableStateOf(initial)
        private set

    internal val drag = DragSelectState<SelectableTrack> { it.key }

    val isActive: Boolean get() = keys.isNotEmpty()

    fun stateOf(key: String): SelectionState = SelectionState.of(selecting = isActive, selected = key in keys)

    /** Picks or drops a row: a tap while selecting. */
    fun toggle(key: String) {
        keys = if (key in keys) keys - key else keys + key
    }

    /** A long-press on row [key], [index]th of the page's tracks: picks or drops it, and a drag may follow. */
    fun longPress(index: Int, key: String) {
        drag.start(index, key, keys.toSet())
        toggle(key)
    }

    fun clear() {
        keys = emptyList()
    }

    internal fun set(key: String, picked: Boolean) {
        if (picked != key in keys) toggle(key)
    }

    /** Forgets picks whose rows are gone, such as a song removed from the playlist. */
    internal fun retain(present: Set<String>) {
        if (keys.any { it !in present }) keys = keys.filter { it in present }
    }

    internal companion object {
        val Saver = listSaver<TrackSelectionState, String>(save = { it.keys }, restore = { TrackSelectionState(it) })
    }
}

@Composable
fun rememberTrackSelectionState(): TrackSelectionState =
    rememberSaveable(saver = TrackSelectionState.Saver) { TrackSelectionState(emptyList()) }

/**
 * Lets a drag that follows a long-press ([TrackSelectionState.longPress]) pick the [tracks] it passes.
 * Apply it to a page's list. Rows that aren't available are skipped.
 *
 * @param topInset how much of the list's top is covered: [collapsedHeroBarHeight] on a page whose bar
 * collapses over its list, nothing on one whose list starts below its bar.
 */
@Composable
fun Modifier.dragToSelectTracks(
    selection: TrackSelectionState,
    list: LazyListState,
    tracks: ImmutableList<SelectableTrack>,
    topInset: Dp = SegueSpacing.none,
): Modifier {
    val indexByKey = remember(tracks) { tracks.withIndex().associate { (index, track) -> track.key to index } }
    return dragToSelect(
        state = selection.drag,
        scrollable = list,
        indexAt = { point -> list.indexAt(point)?.let { list.keyAt(it) }?.let(indexByKey::get) },
        itemAt = { index -> tracks.getOrNull(index)?.takeIf { it.isAvailable } },
        onPick = { track, picked -> selection.set(track.key, picked) },
        topInset = topInset,
    )
}

/** The top bar of a page with a hero, once it has collapsed over the page's list. */
@Composable
fun collapsedHeroBarHeight(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + SegueSizes.topBar

private fun LazyListState.keyAt(index: Int): Any? = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.key

/**
 * The toolbar and ⋮ menus of a page's track selection. One pick's ⋮ is that song's own menu
 * ([onOpenSongMenu]); several get the selection menu, plus Remove from playlist with [canRemove]. Every
 * action gets the picks in the order they were picked and ends selecting, as Back does.
 */
@Composable
fun BoxScope.TrackSelectionOverlay(
    selection: TrackSelectionState,
    tracks: ImmutableList<SelectableTrack>,
    onAction: (tracks: List<SelectableTrack>, action: MediaAction) -> Unit,
    onOpenSongMenu: (SelectableTrack) -> Unit,
    canRemove: Boolean = false,
) {
    val byKey = remember(tracks) { tracks.associateBy { it.key } }
    selection.retain(byKey.keys)
    val picked = selection.keys.mapNotNull(byKey::get)
    var menuOpen by remember { mutableStateOf(false) }
    val run = { action: MediaAction ->
        onAction(picked, action)
        selection.clear()
    }
    BackHandler(enabled = selection.isActive) { selection.clear() }
    FloatingSelectionToolbar(
        state = if (picked.isEmpty()) {
            null
        } else {
            SelectionToolbarState(count = picked.size, allFavorites = picked.all { it.song.isStarred })
        },
        onClose = selection::clear,
        onAction = run,
        onMoreClick = {
            val single = picked.singleOrNull()
            if (single == null) {
                menuOpen = true
            } else {
                selection.clear()
                onOpenSongMenu(single)
            }
        },
    )
    if (picked.isEmpty()) menuOpen = false
    if (menuOpen) {
        val actions = remember(picked, canRemove) {
            val base = MediaActions.selection(
                kind = MediaKind.Song,
                allStarred = picked.all { it.song.isStarred },
                allDownloaded = false,
            )
            (if (canRemove) base + MediaAction.RemoveFromPlaylist else base).toImmutableList()
        }
        MediaContextMenu(
            header = ContextMenuHeader(
                title = pluralStringResource(R.plurals.ds_song_count, picked.size, picked.size),
                subtitle = picked.joinToString { it.song.title },
                coverArtId = picked.first().song.toMenuHeader().coverArtId,
            ),
            actions = actions,
            onAction = run,
            onDismissRequest = { menuOpen = false },
        )
    }
}
