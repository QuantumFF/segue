package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.OfflineStatus

/** A chip's text. Its vertical padding fits inside the chip's height, and keeps large text off the border. */
@Composable
fun ChipLabel(label: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = modifier.padding(vertical = SegueSpacing.xs),
    )
}

/**
 * Filter chip (DESIGN.md §5.6): 32 tall, radius `full`, `labelMedium`. Unselected is
 * `surfaceContainerHigh` with an `outlineVariant` border; selected is filled with `primary` (Feishin) with a leading check, or
 * a leading ✕ when [excluded] (it hides what it names).
 */
@Composable
fun SegueFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    excluded: Boolean = false,
) {
    val state = if (selected && excluded) stringResource(R.string.ds_filter_excluded) else null
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { ChipLabel(label) },
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = if (excluded) SegueIcons.Close else SegueIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            }
        } else {
            null
        },
        shape = SegueShapes.full,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = Color.Transparent,
            borderWidth = SegueSizes.hairline,
            selectedBorderWidth = SegueSizes.hairline,
        ),
        modifier = modifier
            .heightIn(min = SegueSizes.chip)
            .then(if (state != null) Modifier.semantics { stateDescription = state } else Modifier),
    )
}

/**
 * Choice chip (DESIGN.md §5.6), for a row where exactly one is always on, such as Search's kinds: a
 * [SegueFilterChip] that fills with `primary` when [selected], with no check.
 */
@Composable
fun SegueChoiceChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { ChipLabel(label) },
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
        modifier = modifier
            .heightIn(min = SegueSizes.chip)
            .semantics { role = Role.RadioButton },
    )
}

/**
 * Sort chip (DESIGN.md §4.2 filter row): looks like an unselected [SegueFilterChip] with a trailing
 * chevron, and opens the sort picker. It is a dropdown, not a filter, so TalkBack hears "Change
 * sort" and never a selected state.
 */
@Composable
fun SegueSortChip(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = SegueSizes.chip)
            .clip(SegueShapes.full)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(SegueSizes.hairline, MaterialTheme.colorScheme.outlineVariant, SegueShapes.full)
            .clickable(
                role = Role.DropdownList,
                onClickLabel = stringResource(R.string.ds_change_sort),
                onClick = onClick,
            )
            .padding(start = SegueSpacing.lg, end = SegueSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChipLabel(label, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(SegueSpacing.sm))
        Icon(
            imageVector = SegueIcons.ChevronDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(FilterChipDefaults.IconSize),
        )
    }
}

/**
 * Feishin pill for genres and hero metadata (DESIGN.md §5.6): 28 tall, radius `full`,
 * `background` @ 50%, 1dp `outlineVariant` border, `labelMedium`, 12 horizontal padding. With
 * [onClick] it is a button with a 48dp touch target, so it takes a 48dp slot.
 */
@Composable
fun Pill(label: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .then(if (onClick != null) Modifier.touchTargetClickable(interactions, onClick = onClick) else Modifier)
            .heightIn(min = SegueSizes.pill)
            .clip(SegueShapes.full)
            .background(MaterialTheme.colorScheme.background.copy(alpha = SegueAlpha.PILL_FILL))
            .border(SegueSizes.hairline, MaterialTheme.colorScheme.outlineVariant, SegueShapes.full)
            .then(if (onClick != null) Modifier.indication(interactions, ripple()) else Modifier)
            .padding(horizontal = SegueSpacing.md),
        contentAlignment = Alignment.Center,
    ) {
        ChipLabel(label, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Small status chip under a top bar, e.g. "Offline · showing cached library" (DESIGN.md §5.8).
 * `surfaceContainerHighest`, a leading icon. With [onClick] it is a button with a 48dp touch target
 * that TalkBack announces with [onClickLabel] ("Retry"); without one it only informs.
 */
@Composable
fun StatusChip(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = SegueIcons.Offline,
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .then(if (onClick != null) Modifier.touchTargetClickable(interactions, onClickLabel, onClick) else Modifier)
            .heightIn(min = SegueSizes.chip)
            .clip(SegueShapes.full)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(if (onClick != null) Modifier.indication(interactions, ripple()) else Modifier)
            .padding(horizontal = SegueSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(FilterChipDefaults.IconSize),
        )
        Spacer(Modifier.width(SegueSpacing.sm))
        ChipLabel(label, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * The offline status chip under a screen's top bar or tab row (DESIGN.md §5.8), with copy for each
 * [status]: "Offline · downloads only", "Offline mode · downloads only" or "Offline · showing
 * cached library". Nothing shows while [OfflineStatus.Online].
 *
 * A tap calls [onOpenOfflineModeSetting] in Offline mode, which only the user can turn off (Settings
 * at Downloads & storage), and [onRetry] otherwise. Without the callback for its status the chip
 * only informs.
 */
@Composable
fun OfflineStatusChip(
    status: OfflineStatus,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onOpenOfflineModeSetting: (() -> Unit)? = null,
) {
    val label = when (status) {
        OfflineStatus.Online -> return
        OfflineStatus.ShowingCachedLibrary -> R.string.ds_offline_cached
        OfflineStatus.ShowingDownloads -> R.string.ds_offline_downloads
        OfflineStatus.ShowingDownloadsInOfflineMode -> R.string.ds_offline_mode_downloads
    }
    OfflineChip(status, stringResource(label), onRetry, onOpenOfflineModeSetting, modifier)
}

/**
 * [OfflineStatusChip] and the Downloaded filter in one, first in a filter row (DESIGN.md §5.8): "Offline ·
 * downloads only", or "Offline mode · downloads only". Offline holds that filter on, as only downloaded
 * music plays, so TalkBack hears a selected chip that is "On while offline". A tap does what the status
 * chip's does. Nothing shows unless [OfflineStatus.isShowingDownloads].
 */
@Composable
fun OfflineFilterChip(
    status: OfflineStatus,
    onRetry: () -> Unit,
    onOpenOfflineModeSetting: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!status.isShowingDownloads) return
    val label = if (status == OfflineStatus.ShowingDownloadsInOfflineMode) {
        R.string.ds_offline_mode_downloads
    } else {
        R.string.ds_offline_downloads
    }
    val state = stringResource(R.string.ds_filter_locked_offline)
    OfflineChip(
        status = status,
        label = stringResource(label),
        onRetry = onRetry,
        onOpenOfflineModeSetting = onOpenOfflineModeSetting,
        modifier = modifier.semantics {
            selected = true
            stateDescription = state
        },
    )
}

/** A chip whose tap leaves [status] behind: the Offline mode setting where that is why, else a retry. */
@Composable
private fun OfflineChip(
    status: OfflineStatus,
    label: String,
    onRetry: (() -> Unit)?,
    onOpenOfflineModeSetting: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val opensSetting = status.opensOfflineModeSetting
    StatusChip(
        label = label,
        modifier = modifier,
        onClickLabel = stringResource(if (opensSetting) R.string.ds_open_settings else R.string.ds_retry),
        onClick = if (opensSetting) onOpenOfflineModeSetting else onRetry,
    )
}

@PreviewSegueThemes
@Composable
private fun ChipsPreview() {
    SeguePreview {
        Column(Modifier.padding(SegueSpacing.lg), verticalArrangement = Arrangement.spacedBy(SegueSpacing.sm)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm)) {
                SegueSortChip(label = "Recently added", onClick = {})
                SegueFilterChip(label = "Favorites", selected = true, onClick = {})
                SegueFilterChip(label = "Downloaded", selected = true, excluded = true, onClick = {})
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm)) {
                SegueChoiceChip(label = "All", selected = true, onClick = {})
                SegueChoiceChip(label = "Songs", selected = false, onClick = {})
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm)) {
                Pill(label = "Alternative", onClick = {})
                Pill(label = "Rock", onClick = {})
            }
            OfflineStatusChip(OfflineStatus.ShowingDownloads)
            OfflineStatusChip(OfflineStatus.ShowingDownloadsInOfflineMode)
            OfflineFilterChip(OfflineStatus.ShowingDownloads, onRetry = {}, onOpenOfflineModeSetting = {})
        }
    }
}
