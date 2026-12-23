package com.quantumff.segue.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.tabularNumbers
import com.quantumff.segue.core.model.MediaAction

/** What the [SelectionToolbar] shows: how many items are picked, and whether all are favorites. */
@Immutable
data class SelectionToolbarState(val count: Int, val allFavorites: Boolean)

/**
 * Multi-select's toolbar (DESIGN.md §5.10, Symfonium): a 56 tall pill with close, the count, Play, Play
 * next, Add to queue, Favorite and ⋮. The buttons call [onAction]; ⋮ calls [onMoreClick].
 */
@Composable
fun SelectionToolbar(
    state: SelectionToolbarState,
    onClose: () -> Unit,
    onAction: (MediaAction) -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spokenCount = LocalResources.current
        .getQuantityString(R.plurals.ds_selected_count, state.count, state.count)
    Row(
        modifier = modifier
            .height(SegueSizes.selectionToolbar)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, SegueShapes.full)
            .border(SegueSizes.hairline, MaterialTheme.colorScheme.outlineVariant, SegueShapes.full)
            .padding(horizontal = SegueSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SegueIconButton(
            icon = SegueIcons.Close,
            contentDescription = stringResource(R.string.ds_clear_selection),
            onClick = onClose,
        )
        Text(
            text = state.count.toString(),
            style = MaterialTheme.typography.titleMedium.tabularNumbers(),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .widthIn(min = SegueSpacing.xl)
                .padding(end = SegueSpacing.xs)
                .semantics {
                    contentDescription = spokenCount
                    liveRegion = LiveRegionMode.Polite
                },
        )
        SegueIconButton(
            icon = SegueIcons.PlayFilled,
            contentDescription = stringResource(R.string.ds_play_selected),
            onClick = { onAction(MediaAction.Play) },
        )
        SegueIconButton(
            icon = SegueIcons.PlayNext,
            contentDescription = stringResource(R.string.ds_play_selected_next),
            onClick = { onAction(MediaAction.PlayNext) },
        )
        SegueIconButton(
            icon = SegueIcons.AddToQueue,
            contentDescription = stringResource(R.string.ds_queue_selected),
            onClick = { onAction(MediaAction.AddToQueue) },
        )
        SegueIconButton(
            icon = if (state.allFavorites) SegueIcons.HeartFilled else SegueIcons.Heart,
            contentDescription = stringResource(
                if (state.allFavorites) R.string.ds_action_unfavorite else R.string.ds_favorite_selected,
            ),
            onClick = { onAction(if (state.allFavorites) MediaAction.Unfavorite else MediaAction.Favorite) },
            tint = if (state.allFavorites) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        SegueIconButton(
            icon = SegueIcons.MoreVertical,
            contentDescription = stringResource(R.string.ds_selection_options),
            onClick = onMoreClick,
        )
    }
}

/**
 * [SelectionToolbar] floating at the bottom center of this box, 12 above the mini player and navigation
 * bar ([LocalShellContentPadding]), while [state] is not null. The shell's snackbars rise above it. Lists
 * under it add [FloatingSelectionToolbarInset] to their bottom padding while it shows.
 */
@Composable
fun BoxScope.FloatingSelectionToolbar(
    state: SelectionToolbarState?,
    onClose: () -> Unit,
    onAction: (MediaAction) -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bottom = LocalShellContentPadding.current.calculateBottomPadding()
    val reduceMotion = LocalReduceMotion.current
    // Kept while the toolbar leaves, so it doesn't change on the way out.
    var last by remember { mutableStateOf(state) }
    if (state != null && state != last) last = state
    AnimatedVisibility(
        visible = state != null,
        enter = if (reduceMotion) {
            fadeIn(SegueMotion.medium())
        } else {
            fadeIn(SegueMotion.medium()) + slideInVertically(SegueMotion.medium()) { it / 2 }
        },
        exit = if (reduceMotion) {
            fadeOut(SegueMotion.medium())
        } else {
            fadeOut(SegueMotion.medium()) + slideOutVertically(SegueMotion.medium()) { it / 2 }
        },
        modifier = modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = bottom + SegueSpacing.md),
    ) {
        last?.let { SelectionToolbar(it, onClose, onAction, onMoreClick) }
    }
    if (state != null) LiftShellSnackbars(FloatingSelectionToolbarInset)
}

/** Extra bottom padding for a list under a [FloatingSelectionToolbar]: the toolbar and a gap on each side. */
val FloatingSelectionToolbarInset: Dp = SegueSizes.selectionToolbar + SegueSpacing.md * 2

@PreviewSegueThemes
@Composable
private fun SelectionToolbarPreview() {
    SeguePreview {
        Box(Modifier.padding(SegueSpacing.lg)) {
            SelectionToolbar(
                state = SelectionToolbarState(count = 3, allFavorites = false),
                onClose = {},
                onAction = {},
                onMoreClick = {},
            )
        }
    }
}
