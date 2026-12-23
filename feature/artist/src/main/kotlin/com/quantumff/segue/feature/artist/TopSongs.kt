package com.quantumff.segue.feature.artist

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.quantumff.segue.core.designsystem.R as DesignR
import com.quantumff.segue.core.designsystem.component.MediaContextMenu
import com.quantumff.segue.core.designsystem.component.SelectableTrack
import com.quantumff.segue.core.designsystem.component.TrackRow
import com.quantumff.segue.core.designsystem.component.TrackRowLeading
import com.quantumff.segue.core.designsystem.component.TrackRowState
import com.quantumff.segue.core.designsystem.component.TrackSelectionState
import com.quantumff.segue.core.designsystem.component.TrackSwipeBox
import com.quantumff.segue.core.designsystem.component.TrackTableRow
import com.quantumff.segue.core.designsystem.component.extraScreenMargin
import com.quantumff.segue.core.designsystem.model.toMenuHeader
import com.quantumff.segue.core.designsystem.model.toTrackRowState
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.CurrentSong
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActions
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SongAvailability
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/** How many songs the artist page shows; the header opens all of them. */
internal const val TOP_SONGS_PREVIEW = 5

/**
 * Whether the artist page shows the server's [top] songs. It shows the library's most played instead when there
 * are none, or when offline none of the rows it would show can play. Null [top] is still being fetched: online
 * the page waits for it, so the section doesn't change under a finger.
 */
internal fun showsTopSongs(top: List<Song>?, availability: SongAvailability): Boolean = when {
    top == null -> !availability.isOffline
    availability.isOffline -> top.take(TOP_SONGS_PREVIEW).any(availability::isAvailable)
    else -> top.isNotEmpty()
}

/**
 * All of an artist's songs: the server's [top] songs in its order, then the rest of the [library]'s, which come
 * most played first. Offline only the downloaded ones.
 */
internal fun artistSongs(top: List<Song>, library: List<Song>, availability: SongAvailability): ImmutableList<Song> =
    (top.asIn(library) + library)
        .distinctBy { it.id }
        .filter(availability::isAvailable)
        .toImmutableList()

/** These server songs, each as the [library] has it if it does, so its heart follows a change made anywhere. */
internal fun List<Song>.asIn(library: List<Song>): List<Song> {
    val inLibrary = library.associateBy { it.id }
    return map { inLibrary[it.id] ?: it }
}

/** What the rows of [artistName]'s top songs show besides the songs. */
internal data class TopSongRows(
    val artistName: String?,
    val availability: SongAvailability,
    val currentSong: CurrentSong?,
) {
    /**
     * [song]'s row: its download badge, whether it is available, and whether it is playing. The page's own
     * artist is left out, so the second line is the album, which [asTable] has a column of its own.
     */
    fun row(song: Song, asTable: Boolean): TrackRowState {
        val row = song.toTrackRowState(availability, currentSong)
        return when {
            !isUnshown(song) -> row
            asTable -> row.copy(artist = "")
            else -> row.copy(artist = row.album.orEmpty(), album = null)
        }
    }

    /** Whether [song]'s row leaves its artist out because the page already names them. */
    fun isUnshown(song: Song): Boolean =
        !artistName.isNullOrBlank() && song.artist.equals(artistName, ignoreCase = true)
}

/** The rows of [songs] that can be picked, in order. */
internal fun TopSongRows.selectable(songs: List<Song>): ImmutableList<SelectableTrack> =
    songs.mapIndexed { index, song ->
        SelectableTrack(topSongKey(index, song), song, availability.isAvailable(song))
    }.toImmutableList()

/** A top song row's key in its list, which names it in the selection too. */
private fun topSongKey(index: Int, song: Song) = "top-$index-${song.id}"

/**
 * An artist's songs, the top ones on their page and all of them in the full list: track rows with art
 * on the side [margin], or with [asTable] a table (DESIGN.md §5.2). They swipe, and a long-press starts multi-select.
 */
@Suppress("LongParameterList")
internal fun LazyListScope.topSongItems(
    songs: List<Song>,
    rows: TopSongRows,
    selection: TrackSelectionState,
    asTable: Boolean,
    margin: Dp,
    onPlay: (index: Int) -> Unit,
    onMoreClick: (Song) -> Unit,
    onSongAction: (Song, MediaAction) -> Unit,
    onSongSwipe: (Song, QueuePlacement) -> Unit,
) {
    itemsIndexed(songs, key = { index, song -> topSongKey(index, song) }, contentType = { _, _ -> "track" }) {
            index,
            song,
        ->
        val key = topSongKey(index, song)
        val row = remember(song, rows, asTable) { rows.row(song, asTable) }
        val artist = song.artist
        // Screen readers still hear the artist the row leaves out.
        val modifier = if (artist != null && rows.isUnshown(song)) {
            Modifier.semantics { contentDescription = artist }
        } else {
            Modifier
        }
        // Swipes queue the song; while selecting, rows only pick.
        TrackSwipeBox(
            onPlayNext = { onSongSwipe(song, QueuePlacement.Next) },
            onAddToQueue = { onSongSwipe(song, QueuePlacement.End) },
            modifier = Modifier.padding(
                horizontal = if (asTable) SegueSpacing.none else extraScreenMargin(margin),
            ),
            enabled = row.isAvailable && !selection.isActive,
        ) {
            val onClick = { if (selection.isActive) selection.toggle(key) else onPlay(index) }
            val onLongClick = { selection.longPress(index, key) }
            if (asTable) {
                TrackTableRow(
                    state = row,
                    isFavorite = song.isStarred,
                    onClick = onClick,
                    onFavoriteClick = {
                        onSongAction(song, if (song.isStarred) MediaAction.Unfavorite else MediaAction.Favorite)
                    },
                    onMoreClick = { onMoreClick(song) },
                    modifier = modifier,
                    leading = TrackRowLeading.Art,
                    showAlbum = true,
                    onLongClick = onLongClick,
                    selection = selection.stateOf(key),
                    onLongClickLabel = stringResource(DesignR.string.ds_select),
                )
            } else {
                TrackRow(
                    state = row,
                    onClick = onClick,
                    modifier = modifier,
                    onLongClick = onLongClick,
                    onMoreClick = if (selection.isActive) null else ({ onMoreClick(song) }),
                    selection = selection.stateOf(key),
                    onLongClickLabel = stringResource(DesignR.string.ds_select),
                )
            }
        }
    }
}

/**
 * A song's ⋮ on its artist's pages. [onPlay] does what a tap on its row does. It has no Go to artist for the
 * artist whose page this is.
 */
@Composable
internal fun TopSongMenu(
    song: Song,
    artistId: String?,
    onPlay: () -> Unit,
    onAction: (MediaAction) -> Unit,
    onDismissRequest: () -> Unit,
) {
    MediaContextMenu(
        header = song.toMenuHeader(),
        actions = MediaActions.song(
            isStarred = song.isStarred,
            hasAlbum = song.albumId != null,
            hasArtist = song.artistId != null && song.artistId != artistId,
        ),
        onAction = { if (it == MediaAction.Play) onPlay() else onAction(it) },
        onDismissRequest = onDismissRequest,
    )
}

/**
 * These songs after [action] on [changed] of them: Favorite and Unfavorite show in their rows and menus.
 * Nothing else would update a top song that the library doesn't have ([asIn]).
 */
internal fun ImmutableList<Song>.afterAction(action: MediaAction, changed: List<Song>): ImmutableList<Song> {
    val starredAt = when (action) {
        MediaAction.Favorite -> System.currentTimeMillis()
        MediaAction.Unfavorite -> null
        else -> return this
    }
    val ids = changed.map { it.id }.toSet()
    return map { if (it.id in ids) it.copy(starredAt = starredAt) else it }.toImmutableList()
}
