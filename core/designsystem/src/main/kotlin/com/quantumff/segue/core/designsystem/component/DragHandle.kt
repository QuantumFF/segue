package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing

/**
 * The `grip-vertical` at the left edge of a [TrackRow] that can be reordered, in the queue and in a playlist's
 * edit mode (DESIGN.md §4.5, §4.8). Draw it over the row, which starts [DragHandleInset] in; [modifier] takes
 * the drag gesture. [label] is null where the row itself has actions that move it.
 */
@Composable
fun DragHandle(label: String?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(SegueSizes.touchTarget)
            .padding(start = ICON_START),
        contentAlignment = Alignment.CenterStart,
    ) {
        Icon(
            imageVector = SegueIcons.DragHandle,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(SegueSizes.iconSmall),
        )
    }
}

/** How far a row with a [DragHandle] starts from the edge: its own start padding makes up the rest of the 48. */
val DragHandleInset = SegueSizes.touchTarget - SegueSpacing.lg

/** Puts the grip's dots, 6 inside their icon, on the page's 16 margin. */
private val ICON_START = 10.dp
