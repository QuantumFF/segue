package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.lazy.LazyLayoutScrollScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyLayoutScrollScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import kotlin.math.roundToInt

/** A lazy list or grid as a [FastScroller] sees it. */
@Stable
interface FastScrollAdapter {
    val isScrollInProgress: Boolean

    /**
     * How the list is laid out and scrolled right now; null before it has shown any items. It changes
     * with every scrolled pixel, so read it in layout or draw, not in composition.
     */
    fun metrics(): FastScrollMetrics?

    /**
     * Holds the list's scroll, as a finger on it does, while [block] runs. [block] is given a way to
     * put an item at the top of the list, an offset in pixels further.
     */
    suspend fun scroll(block: suspend (snapTo: (FastScrollTarget) -> Unit) -> Unit)
}

/** The item to put at the top of the list, scrolled [offset] pixels past its start. */
@Immutable
data class FastScrollTarget(val index: Int, val offset: Int)

/**
 * A list of [itemCount] items in rows of [columns], [rowPitch] pixels from one to the next, seen
 * through [viewport] pixels and scrolled [scrolled] pixels down, or to the end if [atEnd]. Items
 * still to load count like any other.
 *
 * It maps the thumb's place, as a fraction of its way down the track, to the list and back. As with
 * any scrollbar, both ends of the track are ends of the list, and halfway shows the middle item in
 * the middle of the screen.
 */
@Immutable
data class FastScrollMetrics(
    val itemCount: Int,
    val columns: Int,
    val rowPitch: Float,
    val viewport: Float,
    val scrolled: Float,
    val atEnd: Boolean = false,
) {
    private val scrollRange: Float get() = (rowsOf(itemCount) * rowPitch - viewport).coerceAtLeast(0f)

    /** The thumb's place for where the list is. */
    val fraction: Float
        get() = when {
            scrollRange == 0f -> 0f
            atEnd -> 1f
            else -> (scrolled / scrollRange).coerceIn(0f, 1f)
        }

    /** The item the thumb points at from [fraction]: it is on screen, level with the thumb, at [targetAt]. */
    fun itemAt(fraction: Float): Int = (fraction * itemCount).toInt().coerceIn(0, (itemCount - 1).coerceAtLeast(0))

    /** Where the list goes for the thumb at [fraction]; the first item of a row, never past the last item. */
    fun targetAt(fraction: Float): FastScrollTarget {
        // The list stops at its end by itself, wherever that is exactly.
        if (fraction >= 1f) return FastScrollTarget((itemCount - 1).coerceAtLeast(0), 0)
        val top = fraction.coerceAtLeast(0f) * scrollRange
        val row = (top / rowPitch).toInt().coerceIn(0, (rowsOf(itemCount) - 1).coerceAtLeast(0))
        return FastScrollTarget(row * columns, (top - row * rowPitch).roundToInt())
    }

    /** How many screens [count] items fill. */
    fun viewportsOf(count: Int): Float = rowsOf(count) * rowPitch / viewport

    private fun rowsOf(count: Int): Int = (count + columns - 1) / columns
}

@Composable
fun rememberFastScrollAdapter(state: LazyListState): FastScrollAdapter = remember(state) { ListAdapter(state) }

/** A grid's items must each span one column. */
@Composable
fun rememberFastScrollAdapter(state: LazyGridState): FastScrollAdapter = remember(state) { GridAdapter(state) }

private class ListAdapter(private val state: LazyListState) : FastScrollAdapter {
    override val isScrollInProgress: Boolean get() = state.isScrollInProgress

    override fun metrics(): FastScrollMetrics? {
        val info = state.layoutInfo
        val first = info.visibleItemsInfo.firstOrNull() ?: return null
        val last = info.visibleItemsInfo.last()
        return fastScrollMetrics(
            itemCount = info.totalItemsCount,
            columns = 1,
            first = Row(first.index, first.offset, first.size + info.mainAxisItemSpacing),
            last = Row(last.index, last.offset, last.size + info.mainAxisItemSpacing),
            viewport = info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding,
            atEnd = !state.canScrollForward,
        )
    }

    override suspend fun scroll(block: suspend (snapTo: (FastScrollTarget) -> Unit) -> Unit) =
        state.scroll(MutatePriority.UserInput) {
            val list = LazyLayoutScrollScope(state, this)
            block { list.snapToItem(it.index, it.offset) }
        }
}

private class GridAdapter(private val state: LazyGridState) : FastScrollAdapter {
    override val isScrollInProgress: Boolean get() = state.isScrollInProgress

    override fun metrics(): FastScrollMetrics? {
        val info = state.layoutInfo
        val first = info.visibleItemsInfo.firstOrNull() ?: return null
        val last = info.visibleItemsInfo.last()
        val columns = info.maxSpan.coerceAtLeast(1)
        return fastScrollMetrics(
            itemCount = info.totalItemsCount,
            columns = columns,
            first = Row(first.index / columns, first.offset.y, first.size.height + info.mainAxisItemSpacing),
            last = Row(last.index / columns, last.offset.y, last.size.height + info.mainAxisItemSpacing),
            viewport = info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding,
            atEnd = !state.canScrollForward,
        )
    }

    override suspend fun scroll(block: suspend (snapTo: (FastScrollTarget) -> Unit) -> Unit) =
        state.scroll(MutatePriority.UserInput) {
            val grid = LazyLayoutScrollScope(state, this)
            block { grid.snapToItem(it.index, it.offset) }
        }
}

/** A visible row: its place in the list, its top from the top of the content area, and its height with the gap after it. */
private class Row(val row: Int, val top: Int, val pitch: Int)

@Suppress("LongParameterList")
private fun fastScrollMetrics(
    itemCount: Int,
    columns: Int,
    first: Row,
    last: Row,
    viewport: Int,
    atEnd: Boolean,
): FastScrollMetrics? {
    val pitch = if (last.row > first.row) {
        (last.top - first.top).toFloat() / (last.row - first.row)
    } else {
        first.pitch.toFloat()
    }
    if (pitch <= 0f || viewport <= 0) return null
    return FastScrollMetrics(itemCount, columns, pitch, viewport.toFloat(), first.row * pitch - first.top, atEnd)
}
