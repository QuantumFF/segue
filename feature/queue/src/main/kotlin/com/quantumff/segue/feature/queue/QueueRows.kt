package com.quantumff.segue.feature.queue

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.component.SwipeAction
import com.quantumff.segue.core.designsystem.component.SwipeActionBox
import com.quantumff.segue.core.designsystem.component.TrackRow
import com.quantumff.segue.core.designsystem.component.TrackRowState
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing

/**
 * A queue track (Symfonium): a `grip-vertical` drag handle at the left edge, then the shared track row
 * with only the artist under the title, and a line of [progress] along its bottom edge when current.
 * [handleModifier] attaches the reorder gesture to the handle. The ⋮ ([onMoreClick]) is hidden while
 * the row is dragged; its space stays, so the title and duration do not shift. Rows have no fill until
 * they are dragged, so the queue sits on Now Playing's art backdrop.
 *
 * @param narrow the row has little width for its title, so the duration joins the line under it.
 * @param progress how far into the current song playback is, from 0 to 1; read only while drawing.
 */
@Composable
internal fun QueueTrackRow(
    state: TrackRowState,
    isDragging: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    handleModifier: Modifier = Modifier,
    narrow: Boolean = false,
    progress: () -> Float = { 0f },
) {
    val background = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent
    // The album's name would push the artist out of a row this full, and the art stands for it.
    val row = remember(state) { state.copy(album = null) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(background)
            .then(if (state.isCurrent) Modifier.progressLine(progress) else Modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        TrackRow(
            state = row,
            onClick = onClick,
            onMoreClick = onMoreClick.takeUnless { isDragging },
            modifier = Modifier.padding(
                start = HANDLE_INSET,
                // Without the ⋮ the row's end padding grows from xs to lg; this makes up the rest.
                end = if (isDragging) SegueSizes.overflowButton + SegueSpacing.xs - SegueSpacing.lg else 0.dp,
            ),
            durationInSubtitle = narrow,
        )
        // Over the row's own start padding, so the art begins where the handle's target ends.
        DragHandle(stringResource(R.string.feature_queue_reorder), handleModifier)
    }
}

/** A 2 tall line of [progress] along the bottom edge, under the title and duration. */
@Composable
private fun Modifier.progressLine(progress: () -> Float): Modifier {
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = PROGRESS_TRACK_ALPHA)
    return drawBehind {
        val start = PROGRESS_START.toPx()
        val width = size.width - start - PROGRESS_END.toPx()
        val height = SegueSizes.progressLine.toPx()
        val top = size.height - height - PROGRESS_BOTTOM.toPx()
        val corner = CornerRadius(height / 2)
        val mirrored = layoutDirection == LayoutDirection.Rtl
        fun line(color: Color, length: Float) {
            val left = if (mirrored) size.width - start - length else start
            drawRoundRect(color, Offset(left, top), Size(length, height), corner)
        }
        line(track, width)
        line(color, width * progress())
    }
}

/**
 * "N played": the collapsed history at the top of the queue. Tap to expand or collapse; screen
 * readers hear which it is.
 */
@Composable
internal fun HistoryRow(history: QueueListItem.History, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val state = stringResource(
        if (history.expanded) R.string.feature_queue_history_expanded else R.string.feature_queue_history_collapsed,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SegueSizes.touchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { stateDescription = state }
            .padding(horizontal = SegueSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = SegueIcons.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(SegueSizes.iconSmall),
        )
        Spacer(Modifier.width(SegueSpacing.md))
        Text(
            text = pluralStringResource(R.plurals.feature_queue_played, history.count, history.count),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = SegueIcons.ChevronDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(SegueSizes.iconSmall)
                .graphicsLayer { rotationZ = if (history.expanded) HALF_TURN else 0f },
        )
    }
}

@Composable
private fun DragHandle(label: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(SegueSizes.touchTarget)
            .padding(start = HANDLE_ICON_START),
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

/**
 * Symfonium's queue swipes (DESIGN.md §4.8): right = play next (`list-start`, `primary`), left =
 * remove (`trash`, `error`), which slides the row out. Both trigger at 40% of the width, with a
 * haptic tick at the threshold.
 */
@Composable
internal fun QueueSwipeBox(
    onPlayNext: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val error = MaterialTheme.colorScheme.error
    val playNextLabel = stringResource(R.string.feature_queue_play_next)
    val removeLabel = stringResource(R.string.feature_queue_remove)
    SwipeActionBox(
        start = remember(primary, playNextLabel) { SwipeAction(SegueIcons.PlayNext, primary, playNextLabel) },
        onStart = onPlayNext,
        end = remember(error, removeLabel) { SwipeAction(SegueIcons.Remove, error, removeLabel, dismisses = true) },
        onEnd = onRemove,
        modifier = modifier,
        enabled = enabled,
        content = content,
    )
}

private const val HALF_TURN = 180f
private const val PROGRESS_TRACK_ALPHA = 0.1f

/** How far the track row starts from the edge: its own start padding makes up the rest of the handle's 48. */
private val HANDLE_INSET = SegueSizes.touchTarget - SegueSpacing.lg

/** Puts the grip's dots, 6 inside their icon, on the header's 16 margin. */
private val HANDLE_ICON_START = 10.dp

/** Where the title starts: the handle, the art and the gap after it. */
private val PROGRESS_START = SegueSizes.touchTarget + SegueSizes.trackRowArt + SegueSpacing.md

/** Where the ⋮ starts: its button and the row's end padding. */
private val PROGRESS_END = SegueSizes.overflowButton + SegueSpacing.xs
private val PROGRESS_BOTTOM = SegueSpacing.xxs
