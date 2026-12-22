package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.art.CoverArt
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** The item a sheet is about, shown by [SheetHeader]: 48 art, title, muted subtitle. */
@Immutable
data class ContextMenuHeader(
    val title: String,
    val subtitle: String?,
    val coverArtId: String?,
    val circularArt: Boolean = false,
    /** Drawn in line with the rows' icons instead of the art, for a sheet about no single item. */
    val icon: ImageVector? = null,
)

/**
 * The shared sheet header (DESIGN.md §5.7): [header]'s 48 art, its title as the sheet's heading and
 * its muted subtitle, then [trailing] (such as a spinner). The divider below is the caller's.
 */
@Composable
fun SheetHeader(header: ContextMenuHeader, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = SegueSpacing.lg, vertical = SegueSpacing.sm)
            // A heading beside an icon is shorter than the art.
            .heightIn(min = SegueSizes.iconSmall + SegueSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (header.icon == null) {
            CoverArt(
                coverArtId = header.coverArtId,
                displaySize = SegueSizes.sheetHeaderArt,
                shape = if (header.circularArt) SegueShapes.full else SegueShapes.sm,
                placeholderIcon = if (header.circularArt) SegueIcons.Artist else SegueIcons.Disc3,
                modifier = Modifier.size(SegueSizes.sheetHeaderArt),
            )
            Spacer(Modifier.width(SegueSpacing.md))
        } else {
            Icon(
                imageVector = header.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(SegueSizes.iconSmall),
            )
            Spacer(Modifier.width(SegueSpacing.lg))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = header.title,
                style = with(MaterialTheme.typography) { if (header.icon == null) titleSmall else titleMedium },
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            header.subtitle?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(SegueSpacing.sm))
            trailing()
        }
    }
}

/**
 * The drag handle of every sheet: M3's 32 x 4 bar with less space around it, so the sheet's header
 * sits close to its top edge (Symfonium). M3 makes it a button that closes the sheet, so it has
 * M3's name too.
 */
@Composable
fun SheetDragHandle(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.ds_sheet_drag_handle)
    Box(
        modifier
            .semantics { contentDescription = label }
            .padding(top = SegueSpacing.md, bottom = SegueSpacing.sm)
            .size(width = SegueSpacing.xxl, height = SegueSpacing.xs)
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = HANDLE_ALPHA), SegueShapes.full),
    )
}

private const val HANDLE_ALPHA = 0.4f

/** One menu row. [id] identifies the action for the caller; [destructive] items use `error`. */
@Immutable
data class ContextMenuItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    /** Rows next to each other in different groups are set apart by a gap and a divider. */
    val group: Int = 0,
    /** Shown as a button in the row across the top of the sheet instead of a row (DESIGN.md §5.7). */
    val quick: Boolean = false,
)

/**
 * Phone context menu (DESIGN.md §5.7): a `ModalBottomSheet` on `surfaceContainerHigh`, top
 * radius `xl`, drag handle, then [ContextMenuContent]. Item order is the caller's (§5.7 lists it).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextMenuSheet(
    header: ContextMenuHeader,
    items: ImmutableList<ContextMenuItem>,
    onItemClick: (ContextMenuItem) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = SegueShapes.sheetTop,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = SegueSizes.noElevation,
        dragHandle = { SheetDragHandle() },
        modifier = modifier,
    ) {
        ContextMenuContent(
            header = header,
            items = items,
            onItemClick = onItemClick,
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

/**
 * The sheet body without the sheet, so it can be previewed and reused in dropdowns. The header
 * stays fixed; the rows scroll when they don't fit, such as in landscape or at large font sizes.
 */
@Composable
fun ContextMenuContent(
    header: ContextMenuHeader,
    items: ImmutableList<ContextMenuItem>,
    onItemClick: (ContextMenuItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        SheetHeader(header)
        val quick = items.filter { it.quick }
        val rows = items.filterNot { it.quick }
        if (quick.isNotEmpty()) QuickActions(quick, onItemClick)
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            // Under the buttons it lines up with them, as the dividers between groups do.
            modifier = if (quick.isEmpty()) Modifier else Modifier.padding(horizontal = SegueSpacing.lg),
        )
        // Only the rows scroll, so the header stays put when the sheet is taller than the window.
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(SegueSpacing.xs))
            rows.forEachIndexed { index, item ->
                if (index > 0 && rows[index - 1].group != item.group) GroupDivider()
                ContextMenuRow(item = item, onClick = { onItemClick(item) })
            }
            Spacer(Modifier.height(SegueSpacing.sm))
        }
    }
}

/** Symfonium's buttons across the top of a sheet: equal widths, a 20 icon over its label. */
@Composable
private fun QuickActions(items: List<ContextMenuItem>, onItemClick: (ContextMenuItem) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SegueSpacing.lg)
            .padding(top = SegueSpacing.xs, bottom = SegueSpacing.md)
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm),
    ) {
        items.forEach { item ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = SegueSizes.quickAction)
                    .clip(SegueShapes.lg)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable(role = Role.Button) { onItemClick(item) }
                    .padding(horizontal = SegueSpacing.xs, vertical = SegueSpacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SegueSpacing.xs, Alignment.CenterVertically),
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SegueSizes.iconSmall),
                )
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun GroupDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(horizontal = SegueSpacing.lg, vertical = SegueSpacing.xs),
    )
}

@Composable
private fun ContextMenuRow(item: ContextMenuItem, onClick: () -> Unit) {
    val color = if (item.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SegueSizes.sheetRow)
            .clickable(onClick = onClick)
            .padding(horizontal = SegueSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = if (item.destructive) color else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(SegueSizes.iconSmall),
        )
        Spacer(Modifier.width(SegueSpacing.lg))
        Text(text = item.label, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

@PreviewSegueThemes
@Composable
private fun ContextMenuContentPreview() {
    SeguePreview {
        ContextMenuContent(
            header = ContextMenuHeader(title = "Nude", subtitle = "Radiohead · In Rainbows", coverArtId = null),
            items = persistentListOf(
                ContextMenuItem(id = "next", label = "Play next", icon = SegueIcons.PlayNext, quick = true),
                ContextMenuItem(id = "queue", label = "Add to queue", icon = SegueIcons.AddToQueue, quick = true),
                ContextMenuItem(id = "mix", label = "Instant mix", icon = SegueIcons.Related),
                ContextMenuItem(id = "playlist", label = "Add to playlist", icon = SegueIcons.AddToPlaylist, group = 1),
                ContextMenuItem(id = "remove", label = "Remove download", icon = SegueIcons.Remove, destructive = true),
            ),
            onItemClick = {},
        )
    }
}
