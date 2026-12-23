package com.quantumff.segue.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.quantumff.segue.core.designsystem.component.AlbumCard
import com.quantumff.segue.core.designsystem.component.AlbumCardPlaceholder
import com.quantumff.segue.core.designsystem.component.AlbumGridCells
import com.quantumff.segue.core.designsystem.component.ChipLabel
import com.quantumff.segue.core.designsystem.component.ScreenReaderFocus
import com.quantumff.segue.core.designsystem.component.SelectionState
import com.quantumff.segue.core.designsystem.component.screenReaderFocus
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.model.toBadgeState
import com.quantumff.segue.core.designsystem.model.toCardState
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.DownloadStatus
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf

/**
 * Paged album grid (DESIGN.md §4.2): [AlbumGridCells] unless [columns] says otherwise,
 * gutter 12, side margin 16. Every card keeps room for a two-line title. Placeholders keep the scroll position stable while pages load.
 * [selected] albums carry multi-select's mark. [artDisplaySize] should match the cell width. A
 * [zoom] glides the cards to their new places when a pinch changes the columns.
 */
@Composable
internal fun PagedAlbumGrid(
    albums: LazyPagingItems<Album>,
    onAlbumClick: (Album) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onAlbumLongClick: ((index: Int, album: Album) -> Unit)? = null,
    downloads: ImmutableMap<String, DownloadStatus> = persistentMapOf(),
    state: LazyGridState = rememberLazyGridState(),
    selected: ImmutableSet<String> = persistentSetOf(),
    onAlbumLongClickLabel: String? = null,
    columns: GridCells = AlbumGridCells,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(SegueSpacing.gutter),
    artDisplaySize: Dp = SegueSizes.albumGridCell,
    zoom: GridZoom? = null,
    firstItemFocus: ScreenReaderFocus? = null,
) {
    LazyVerticalGrid(
        columns = columns,
        state = state,
        contentPadding = contentPadding,
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = Arrangement.spacedBy(SegueSpacing.md),
        modifier = modifier,
    ) {
        items(
            count = albums.itemCount,
            key = albums.itemKey { it.id },
            contentType = albums.itemContentType { "album" },
        ) { index ->
            val album = albums[index]
            val placement = if (zoom == null) Modifier else Modifier.reflow(zoom, index)
            if (album == null) {
                AlbumCardPlaceholder(placement, titleLines = 2)
            } else {
                val download = downloads[album.id]
                AlbumCard(
                    state = remember(album, download) { album.toCardState(download = download?.toBadgeState()) },
                    onClick = { onAlbumClick(album) },
                    onLongClick = onAlbumLongClick?.let { { it(index, album) } },
                    artDisplaySize = artDisplaySize,
                    selection = SelectionState.of(selected.isNotEmpty(), album.id in selected),
                    onLongClickLabel = onAlbumLongClickLabel,
                    titleLines = 2,
                    modifier = if (firstItemFocus == null) placement else placement.focusIfFirst(index, firstItemFocus),
                )
            }
        }
    }
}

/** Marks the item at [index] as where [focus] moves a screen reader, if it's the first. */
internal fun Modifier.focusIfFirst(index: Int, focus: ScreenReaderFocus): Modifier =
    if (index == 0) screenReaderFocus(focus) else this

/** A filter-row chip that opens a picker: label plus a chevron, styled like [com.quantumff.segue.core.designsystem.component.SegueFilterChip]. */
@Composable
internal fun DropdownChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { ChipLabel(label) },
        trailingIcon = {
            Icon(
                imageVector = SegueIcons.ChevronDown,
                contentDescription = null,
                tint = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(FilterChipDefaults.IconSize),
            )
        },
        shape = SegueShapes.full,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = Color.Transparent,
            borderWidth = SegueSizes.hairline,
            selectedBorderWidth = SegueSizes.hairline,
        ),
        modifier = modifier.heightIn(min = SegueSizes.chip),
    )
}
