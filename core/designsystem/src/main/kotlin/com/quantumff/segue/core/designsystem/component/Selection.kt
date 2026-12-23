package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme

/** An item's place in multi-select (DESIGN.md §5.10). */
enum class SelectionState {
    /** Nothing is being selected: no mark. */
    Off,

    /** Selecting, and this item isn't picked: an empty circle. */
    Unselected,

    /** Picked: a filled circle with a check. */
    Selected,

    ;

    companion object {
        /** An item's state while [selecting]; [selected] items are picked. */
        fun of(selecting: Boolean, selected: Boolean): SelectionState = when {
            selected -> Selected
            selecting -> Unselected
            else -> Off
        }
    }
}

/**
 * Multi-select's 24 mark: a `primary` circle with an `onPrimary` check when [selected], otherwise an
 * empty circle outlined in [ring]. Over art, [fill] is a dark disc that shows a hairline past the
 * ring, so a white ring stays visible on white art too.
 */
@Composable
internal fun SelectionMark(
    selected: Boolean,
    modifier: Modifier = Modifier,
    ring: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    fill: Color = Color.Transparent,
) {
    if (selected) {
        Box(
            modifier = modifier
                .size(SegueSizes.icon)
                .background(MaterialTheme.colorScheme.primary, SegueShapes.full),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = SegueIcons.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(SegueSizes.badge),
            )
        }
    } else {
        Box(
            modifier
                .size(SegueSizes.icon)
                .background(fill, SegueShapes.full)
                .padding(if (fill == Color.Transparent) SegueSpacing.none else SegueSizes.hairline)
                .border(SegueSizes.selectionRing, ring, SegueShapes.full),
        )
    }
}

/**
 * Multi-select's mark over an item's art while selecting; size it to the art. A picked item's art gets
 * `scrim` in its [shape]. On a card ([corner]) the mark sits at the art's top start; on a row's small art,
 * in the middle.
 */
@Composable
internal fun SelectionArtOverlay(
    state: SelectionState,
    shape: Shape,
    modifier: Modifier = Modifier,
    corner: Boolean = false,
) {
    if (state == SelectionState.Off) return
    val selected = state == SelectionState.Selected
    val scrim = MaterialTheme.colorScheme.scrim
    Box(
        modifier = modifier.then(if (selected || !corner) Modifier.background(scrim, shape) else Modifier),
        contentAlignment = if (corner) Alignment.TopStart else Alignment.Center,
    ) {
        SelectionMark(
            selected = selected,
            ring = SegueTheme.colors.onArt,
            fill = if (corner) SegueTheme.colors.artMark else Color.Transparent,
            modifier = if (corner) Modifier.padding(SegueSpacing.sm) else Modifier,
        )
    }
}

/** A selected row's `primary` @ 16% fill, and whether it is picked for accessibility while selecting. */
@Composable
internal fun Modifier.selectableRow(state: SelectionState): Modifier = when (state) {
    SelectionState.Off -> this

    SelectionState.Unselected -> semantics { selected = false }

    SelectionState.Selected -> semantics { selected = true }
        .background(MaterialTheme.colorScheme.primary.copy(alpha = SegueAlpha.SELECTED))
}

/** Whether a card is picked, for accessibility while selecting; the art carries the visible mark. */
internal fun Modifier.selectableCard(state: SelectionState): Modifier =
    if (state == SelectionState.Off) this else semantics { selected = state == SelectionState.Selected }
