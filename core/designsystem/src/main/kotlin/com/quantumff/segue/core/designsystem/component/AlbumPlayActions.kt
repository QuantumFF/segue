package com.quantumff.segue.core.designsystem.component

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.QueuePlacement

/**
 * "Shuffle albums" and "Play albums" for a list of albums, for the line above it (DESIGN.md §5.9): a
 * shuffle icon, the round play button, Play next, Add to queue, and a ⋮. A tap on the first two plays
 * now, replacing the queue. The ⋮ queues the albums shuffled; a long press on a button opens its own ways
 * to queue.
 *
 * @param showQueueButtons false where they don't fit: Play next and Add to queue are then in the ⋮.
 */
@Composable
fun AlbumPlayActions(
    onPlay: (order: AlbumOrder, placement: QueuePlacement) -> Unit,
    modifier: Modifier = Modifier,
    showQueueButtons: Boolean = roomForQueueButtons(),
) {
    val shuffleRows = listOf(
        PlacementRow(SegueIcons.PlayNext, R.string.ds_action_shuffle_next, AlbumOrder.Shuffled, QueuePlacement.Next),
        PlacementRow(
            SegueIcons.AddToQueue,
            R.string.ds_action_shuffle_to_queue,
            AlbumOrder.Shuffled,
            QueuePlacement.End,
        ),
    )
    val playRows = listOf(
        PlacementRow(SegueIcons.PlayNext, R.string.ds_action_play_next, AlbumOrder.InOrder, QueuePlacement.Next),
        PlacementRow(SegueIcons.AddToQueue, R.string.ds_action_add_to_queue, AlbumOrder.InOrder, QueuePlacement.End),
    )
    val replace = { order: AlbumOrder -> onPlay(order, QueuePlacement.Replace) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        PlayAction(
            description = stringResource(R.string.ds_action_shuffle_albums),
            rows = shuffleRows,
            onPlay = onPlay,
            onClick = { replace(AlbumOrder.Shuffled) },
        ) {
            Icon(
                imageVector = SegueIcons.ShuffleAlbums,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(SegueSizes.icon),
            )
        }
        PlayAction(
            description = stringResource(R.string.ds_play_albums),
            rows = playRows,
            onPlay = onPlay,
            onClick = { replace(AlbumOrder.InOrder) },
        ) {
            Box(
                modifier = Modifier
                    .size(PLAY_CIRCLE)
                    .background(SegueTheme.colors.play, SegueShapes.full),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SegueIcons.PlayFilled,
                    contentDescription = null,
                    tint = SegueTheme.colors.onPlay,
                    modifier = Modifier.size(SegueSizes.iconSmall),
                )
            }
        }
        if (showQueueButtons) {
            playRows.forEach { row ->
                SegueIconButton(
                    icon = row.icon,
                    contentDescription = stringResource(row.label),
                    onClick = { onPlay(row.order, row.placement) },
                )
            }
        }
        var menuOpen by remember { mutableStateOf(false) }
        Box {
            SegueIconButton(
                icon = SegueIcons.MoreVertical,
                contentDescription = stringResource(R.string.ds_album_queue_options),
                onClick = { menuOpen = true },
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val rows = if (showQueueButtons) shuffleRows else playRows + shuffleRows
            PlacementMenu(menuOpen, rows, onPlay, onDismissRequest = { menuOpen = false })
        }
    }
}

/**
 * How wide [AlbumPlayActions] is where it picks its own buttons, for a slot that keeps its place while they
 * are gone.
 */
@Composable
fun albumPlayActionsWidth(): Dp = SegueSizes.touchTarget * if (roomForQueueButtons()) ALL_BUTTONS else ALL_BUTTONS - 2

/** Shuffle, play, Play next, Add to queue and ⋮. */
private const val ALL_BUTTONS = 5

/** Whether every button fits beside a count, which grows with the text. */
@Composable
private fun roomForQueueButtons(): Boolean {
    val density = LocalDensity.current
    val width = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    return width >= SegueSizes.touchTarget * ALL_BUTTONS + COUNT_WIDTH * density.fontScale + SegueSpacing.lg * 2
}

/** Room for "1,234 albums" at the default text size. */
private val COUNT_WIDTH = 80.dp

/** One of the menu's ways to queue the albums. */
private class PlacementRow(
    val icon: ImageVector,
    @param:StringRes val label: Int,
    val order: AlbumOrder,
    val placement: QueuePlacement,
)

/** A 48 button around [content]; a long press opens a menu of its [rows]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayAction(
    description: String,
    rows: List<PlacementRow>,
    onPlay: (order: AlbumOrder, placement: QueuePlacement) -> Unit,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .size(SegueSizes.touchTarget)
            .clip(SegueShapes.full)
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuOpen = true
                },
                onLongClickLabel = stringResource(R.string.ds_queue_options, description),
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        content()
        PlacementMenu(menuOpen, rows, onPlay, onDismissRequest = { menuOpen = false })
    }
}

@Composable
private fun PlacementMenu(
    expanded: Boolean,
    rows: List<PlacementRow>,
    onPlay: (order: AlbumOrder, placement: QueuePlacement) -> Unit,
    onDismissRequest: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = SegueShapes.lg,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        rows.forEach { row ->
            PlacementItem(row.icon, stringResource(row.label)) {
                onDismissRequest()
                onPlay(row.order, row.placement)
            }
        }
    }
}

/** The play circle, a little smaller than its 48 target so the count line stays light. */
private val PLAY_CIRCLE = SegueSizes.detailTopBarPlay

/** A 48-tall menu row with a 20 icon and a `bodyLarge` label (DESIGN.md §5.7). */
@Composable
private fun PlacementItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(SegueSizes.iconSmall)) },
        onClick = onClick,
        modifier = Modifier.heightIn(min = SegueSizes.sheetRow),
    )
}

@PreviewSegueThemes
@Composable
private fun AlbumPlayActionsPreview() {
    SeguePreview {
        AlbumPlayActions(onPlay = { _, _ -> })
    }
}
