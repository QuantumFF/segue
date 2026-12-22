package com.quantumff.segue.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.quantumff.segue.core.designsystem.component.AlbumPlayActions
import com.quantumff.segue.core.designsystem.component.ChipLabel
import com.quantumff.segue.core.designsystem.component.PickerSheet
import com.quantumff.segue.core.designsystem.component.SegueFilterChip
import com.quantumff.segue.core.designsystem.component.SegueSortChip
import com.quantumff.segue.core.designsystem.component.fadeTrailingEdge
import com.quantumff.segue.core.designsystem.component.screenMargin
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueBreakpoints
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.tabularNumbers
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.AlbumSortOrder
import com.quantumff.segue.core.model.ArtistSortOrder
import com.quantumff.segue.core.model.LibraryTab
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.SongSortOrder
import java.text.NumberFormat
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

internal enum class LibraryPicker {
    Sort,
    Year,
    Genre,
}

/**
 * Filter row (DESIGN.md §4.2): the tab's sort and filter chips, the item count and, on Albums, shuffle
 * and play for the albums shown (§5.9).
 *
 * On a wide window it is one toolbar row. A phone has no room for that, so there the chips take the
 * whole width and the rest goes on its own line under them. A tab without chips has only that line.
 */
@Composable
internal fun FilterRow(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    onPickerClick: (LibraryPicker) -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = itemCountLabel(state)
    val play: (@Composable () -> Unit)? = if (state.tab == LibraryTab.Albums && (state.albumCount ?: 0) > 0) {
        {
            FadingAlbumPlayActions(
                visible = state.selection == null,
                onPlay = { order, placement -> onEvent(LibraryEvent.PlayAlbums(order, placement)) },
            )
        }
    } else {
        null
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val margin = screenMargin(maxWidth)
        val hasChips = tabSort(state) != null
        if (hasChips && maxWidth >= SegueBreakpoints.medium) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChips(state, onEvent, onPickerClick, margin, Modifier.weight(1f))
                if (count !=
                    null
                ) {
                    ItemCount(count, Modifier.padding(end = if (play == null) margin else SegueSpacing.sm))
                }
                if (play != null) Box(Modifier.padding(end = margin - ICON_BUTTON_INSET)) { play() }
            }
        } else {
            Column {
                if (hasChips) FilterChips(state, onEvent, onPickerClick, margin, Modifier.fillMaxWidth())
                if (count != null) CountLine(count, margin, isFirst = !hasChips, play = play)
            }
        }
    }
}

/**
 * The [count] line above a list, ending in the list's [play] buttons when it has them. [isFirst] is the
 * line right under the tabs, which needs the room above it that chips would bring.
 */
@Composable
internal fun CountLine(count: String, margin: Dp, isFirst: Boolean = false, play: (@Composable () -> Unit)? = null) {
    if (play == null) {
        ItemCount(
            count = count,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = margin)
                .padding(top = if (isFirst) SegueSpacing.md else SegueSpacing.none, bottom = SegueSpacing.xs),
        )
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = margin, end = margin - ICON_BUTTON_INSET),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ItemCount(count, Modifier.weight(1f))
            play()
        }
    }
}

/** [AlbumPlayActions] that fades but keeps its place while not [visible], so the list below never moves. */
@Composable
internal fun FadingAlbumPlayActions(
    visible: Boolean,
    onPlay: (order: AlbumOrder, placement: QueuePlacement) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.size(width = SegueSizes.touchTarget * ACTION_COUNT, height = SegueSizes.touchTarget)) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(SegueMotion.medium()),
            exit = fadeOut(SegueMotion.medium()),
        ) {
            AlbumPlayActions(onPlay = onPlay)
        }
    }
}

/** Shuffle, play and ⋮. */
private const val ACTION_COUNT = 3

/** From the edge of a 48 button to its 24 icon: takes it off the margin so the icon itself sits there. */
private val ICON_BUTTON_INSET = (SegueSizes.touchTarget - SegueSizes.icon) / 2

@Composable
private fun ItemCount(count: String, modifier: Modifier = Modifier) {
    Text(
        text = count,
        style = MaterialTheme.typography.labelMedium.tabularNumbers(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** The chips of the tab on show, scrolling sideways when they don't fit. */
@Composable
private fun FilterChips(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    onPickerClick: (LibraryPicker) -> Unit,
    margin: Dp,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    Row(
        modifier = modifier
            .heightIn(min = SegueSizes.touchTarget)
            .fadeTrailingEdge(scroll)
            .horizontalScroll(scroll)
            .padding(horizontal = margin),
        horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (state.tab) {
            LibraryTab.Albums -> AlbumFilterChips(state, onEvent, onPickerClick)

            LibraryTab.Artists -> {
                SortChip(state, onClick = { onPickerClick(LibraryPicker.Sort) })
                FavoritesDownloadedChips(state, LibraryTab.Artists, onEvent)
            }

            LibraryTab.Songs -> {
                // First, so the tab's main action never scrolls out of sight on a narrow screen.
                if (state.showsShuffleAll) {
                    ActionChip(
                        label = stringResource(R.string.feature_library_shuffle_all),
                        icon = SegueIcons.Shuffle,
                        onClick = { onEvent(LibraryEvent.ShuffleAll) },
                    )
                }
                SortChip(state, onClick = { onPickerClick(LibraryPicker.Sort) })
                FavoritesDownloadedChips(state, LibraryTab.Songs, onEvent)
            }

            else -> Unit
        }
    }
}

@Composable
private fun RowScope.AlbumFilterChips(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    onPickerClick: (LibraryPicker) -> Unit,
) {
    SortChip(state, onClick = { onPickerClick(LibraryPicker.Sort) })
    FavoritesDownloadedChips(state, LibraryTab.Albums, onEvent)
    DropdownChip(
        label = state.albumFilter.year?.toString() ?: stringResource(R.string.feature_library_filter_year),
        selected = state.albumFilter.year != null,
        onClick = { onPickerClick(LibraryPicker.Year) },
    )
    DropdownChip(
        label = state.albumFilter.genre ?: stringResource(R.string.feature_library_filter_genre),
        selected = state.albumFilter.genre != null,
        onClick = { onPickerClick(LibraryPicker.Genre) },
    )
}

/** The sort chip of the tab on show, labelled with its sort; it opens that tab's sort picker. */
@Composable
private fun SortChip(state: LibraryUiState, onClick: () -> Unit) {
    val sort = tabSort(state) ?: return
    SegueSortChip(label = stringResource(sort.currentLabel), onClick = onClick)
}

/**
 * The Favorites and Downloaded chips of [tab], shared by every tab that has them (DESIGN.md §4.2).
 * Each cycles through on, inverted and off; offline locks Downloaded on, since only downloaded
 * music plays.
 */
@Composable
private fun FavoritesDownloadedChips(state: LibraryUiState, tab: LibraryTab, onEvent: (LibraryEvent) -> Unit) {
    val chips = state.chipFilters(tab) ?: return
    SegueFilterChip(
        label = stringResource(R.string.feature_library_filter_favorites),
        selected = chips.favorites != null,
        excluded = chips.favorites == false,
        onClick = { onEvent(LibraryEvent.CycleFavorites(tab)) },
    )
    SegueFilterChip(
        label = stringResource(R.string.feature_library_filter_downloaded),
        selected = chips.shownDownloaded != null,
        excluded = chips.shownDownloaded == false,
        lockedOffline = chips.isOffline,
        onClick = { onEvent(LibraryEvent.CycleDownloaded(tab)) },
    )
}

/** A one-shot action in the filter row ("Shuffle all"), shaped like the filter chips. */
@Composable
private fun ActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AssistChip(
        onClick = onClick,
        label = { ChipLabel(label) },
        leadingIcon = {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
        },
        shape = SegueShapes.full,
        colors = AssistChipDefaults.assistChipColors(
            labelColor = MaterialTheme.colorScheme.onSurface,
            leadingIconContentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = AssistChipDefaults.assistChipBorder(
            enabled = true,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            borderWidth = SegueSizes.hairline,
        ),
        modifier = modifier.heightIn(min = SegueSizes.chip),
    )
}

@Composable
private fun itemCountLabel(state: LibraryUiState): String? {
    val format = NumberFormat.getIntegerInstance()
    return when (state.tab) {
        LibraryTab.Albums -> state.albumCount?.let {
            pluralStringResource(R.plurals.feature_library_album_count, it, format.format(it))
        }

        LibraryTab.Artists -> state.artistCount?.let {
            pluralStringResource(R.plurals.feature_library_artist_count, it, format.format(it))
        }

        LibraryTab.Songs -> state.songCount?.let {
            pluralStringResource(R.plurals.feature_library_song_count, it, format.format(it))
        }

        LibraryTab.Playlists -> state.playlists?.size?.let {
            pluralStringResource(R.plurals.feature_library_playlist_count, it, format.format(it))
        }

        LibraryTab.Genres -> state.genres.size.takeIf { state.isLoaded }?.let {
            pluralStringResource(R.plurals.feature_library_genre_count, it, format.format(it))
        }

        LibraryTab.Downloads -> null
    }
}

@Composable
internal fun LibraryPickerSheet(
    picker: LibraryPicker,
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val any = stringResource(R.string.feature_library_filter_any)
    when (picker) {
        LibraryPicker.Sort -> tabSort(state)?.SortPickerSheet(onEvent, onDismissRequest)

        // A null option is "Any": no filter.
        LibraryPicker.Year -> PickerSheet(
            title = stringResource(R.string.feature_library_filter_year),
            options = (listOf(null) + state.years).toImmutableList(),
            selected = state.albumFilter.year,
            label = { it?.toString() ?: any },
            onSelect = { onEvent(LibraryEvent.SetYearFilter(it)) },
            onDismissRequest = onDismissRequest,
        )

        LibraryPicker.Genre -> PickerSheet(
            title = stringResource(R.string.feature_library_filter_genre),
            options = (listOf(null) + state.genres.map { it.name }).toImmutableList(),
            selected = state.albumFilter.genre,
            label = { it ?: any },
            onSelect = { onEvent(LibraryEvent.SetGenreFilter(it)) },
            onDismissRequest = onDismissRequest,
        )
    }
}

/**
 * A tab's sort chip: the [current] sort, the sorts its picker offers and the event that picks one.
 * A tab that gains a sort adds a branch to [tabSort].
 */
private class TabSort<S : Enum<S>>(
    private val current: S,
    private val options: ImmutableList<S>,
    private val label: (S) -> Int,
    private val event: (S) -> LibraryEvent,
) {
    val currentLabel: Int get() = label(current)

    @Composable
    fun SortPickerSheet(onEvent: (LibraryEvent) -> Unit, onDismissRequest: () -> Unit) {
        PickerSheet(
            title = stringResource(R.string.feature_library_sort),
            options = options,
            selected = current,
            label = { stringResource(label(it)) },
            onSelect = { onEvent(event(it)) },
            onDismissRequest = onDismissRequest,
        )
    }
}

/** The sort of the tab on show; null for a tab without one. */
private fun tabSort(state: LibraryUiState): TabSort<*>? = when (state.tab) {
    LibraryTab.Albums ->
        TabSort(state.albumSort, AlbumSortOrder.entries.toImmutableList(), { it.label }, LibraryEvent::SetAlbumSort)

    LibraryTab.Artists ->
        TabSort(state.artistSort, ArtistSortOrder.entries.toImmutableList(), { it.label }, LibraryEvent::SetArtistSort)

    LibraryTab.Songs ->
        TabSort(state.songSort, SongSortOrder.entries.toImmutableList(), { it.label }, LibraryEvent::SetSongSort)

    LibraryTab.Playlists, LibraryTab.Genres, LibraryTab.Downloads -> null
}

internal val AlbumSortOrder.label: Int
    get() = when (this) {
        AlbumSortOrder.Name -> R.string.feature_library_sort_name
        AlbumSortOrder.Artist -> R.string.feature_library_sort_artist
        AlbumSortOrder.RecentlyAdded -> R.string.feature_library_sort_recently_added
        AlbumSortOrder.Year -> R.string.feature_library_sort_year
    }

internal val ArtistSortOrder.label: Int
    get() = when (this) {
        ArtistSortOrder.Name -> R.string.feature_library_sort_name
        ArtistSortOrder.RecentlyAdded -> R.string.feature_library_sort_recently_added
        ArtistSortOrder.AlbumCount -> R.string.feature_library_sort_album_count
    }

internal val SongSortOrder.label: Int
    get() = when (this) {
        SongSortOrder.Title -> R.string.feature_library_sort_title
        SongSortOrder.Artist -> R.string.feature_library_sort_artist
        SongSortOrder.Album -> R.string.feature_library_sort_album
        SongSortOrder.RecentlyAdded -> R.string.feature_library_sort_recently_added
        SongSortOrder.Year -> R.string.feature_library_sort_year
        SongSortOrder.PlayCount -> R.string.feature_library_sort_play_count
    }
