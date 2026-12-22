package com.quantumff.segue.feature.playlist

import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.collections.immutable.ImmutableList

/**
 * Drag-to-reorder for rows of one height, without a library: the dragged row follows the finger
 * (translation only), and each time it passes half a row it swaps with its neighbour. The height is the
 * dragged row's own, read from the list by its key ([rowHeight], in px) when the drag starts. The index
 * is tracked here so fast drags never act on a stale list.
 */
@Stable
internal class DragReorderState(
    private val rowHeight: (key: String) -> Int,
    private val entries: State<ImmutableList<PlaylistEntry>>,
    private val onMove: State<(Int, Int) -> Unit>,
) {
    var draggingKey by mutableStateOf<String?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    private var draggingIndex by mutableIntStateOf(-1)
    private var rowHeightPx = 0

    fun start(key: String) {
        draggingKey = key
        draggingIndex = entries.value.indexOfFirst { it.key == key }
        rowHeightPx = rowHeight(key)
        offset = 0f
    }

    fun drag(deltaY: Float) {
        if (draggingKey == null || draggingIndex < 0 || rowHeightPx <= 0) return
        offset += deltaY
        val move = onMove.value
        val last = entries.value.lastIndex
        if (offset > rowHeightPx / 2f && draggingIndex < last) {
            move(draggingIndex, draggingIndex + 1)
            draggingIndex++
            offset -= rowHeightPx
        } else if (offset < -rowHeightPx / 2f && draggingIndex > 0) {
            move(draggingIndex, draggingIndex - 1)
            draggingIndex--
            offset += rowHeightPx
        }
    }

    /** One step without dragging, for TalkBack's Move up and Move down. */
    fun move(from: Int, to: Int) = onMove.value(from, to)

    fun end() {
        draggingKey = null
        draggingIndex = -1
        offset = 0f
    }
}
