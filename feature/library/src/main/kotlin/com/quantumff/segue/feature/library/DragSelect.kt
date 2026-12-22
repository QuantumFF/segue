package com.quantumff.segue.feature.library

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.paging.compose.LazyPagingItems
import com.quantumff.segue.core.designsystem.component.DragSelectState
import com.quantumff.segue.core.designsystem.component.dragToSelect
import com.quantumff.segue.core.designsystem.component.indexAt

/**
 * [dragToSelect] for a paged grid of [items], each picked as [toItem] makes it. [startPadding] is
 * the grid's start content padding.
 */
@Composable
internal fun <T : Any> Modifier.dragToSelect(
    state: DragSelectState<LibraryItem>,
    grid: LazyGridState,
    items: LazyPagingItems<T>,
    toItem: (T) -> LibraryItem,
    onPick: (LibraryItem, Boolean) -> Unit,
    startPadding: Dp,
): Modifier {
    val startPx = with(LocalDensity.current) { startPadding.toPx() }
    return dragToSelect(
        state = state,
        scrollable = grid,
        indexAt = { grid.indexAt(it, startPx) },
        itemAt = { items.peekOrNull(it)?.let(toItem) },
        onPick = onPick,
    )
}

/** [dragToSelect] for a paged list of [items], each picked as [toItem] makes it. */
@Composable
internal fun <T : Any> Modifier.dragToSelect(
    state: DragSelectState<LibraryItem>,
    list: LazyListState,
    items: LazyPagingItems<T>,
    toItem: (T) -> LibraryItem,
    onPick: (LibraryItem, Boolean) -> Unit,
): Modifier = dragToSelect(
    state = state,
    scrollable = list,
    indexAt = { list.indexAt(it) },
    itemAt = { items.peekOrNull(it)?.let(toItem) },
    onPick = onPick,
)

/** The loaded item at [index], or null for a placeholder or an index the list no longer has. */
private fun <T : Any> LazyPagingItems<T>.peekOrNull(index: Int): T? =
    if (index in 0 until itemCount) peek(index) else null
