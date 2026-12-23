package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing

/**
 * Section header (DESIGN.md §5.3): 48 tall, `titleLarge`, on the screen's side margin
 * ([horizontalPadding]). With [onSeeAllClick] a chevron follows the title and the whole header, apart
 * from the extra icon, is one button that opens the full list. [extraIcon] adds one more action at the end (the Explore refresh). While
 * [extraIconLoading] the icon turns into the inline spinner (DESIGN.md §5.8) in the same 48 slot, so
 * the header does not shift; [extraIconEnabled] false greys it out and ignores taps (as while Offline).
 * [trailing] is an action in words at the end instead, such as a text button.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    onSeeAllClick: (() -> Unit)? = null,
    extraIcon: ImageVector? = null,
    extraIconDescription: String? = null,
    onExtraIconClick: () -> Unit = {},
    extraIconLoading: Boolean = false,
    extraIconEnabled: Boolean = true,
    horizontalPadding: Dp = SegueSpacing.screenMarginCompact,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SegueSizes.sectionHeader)
            // The extra icon's 48 slot reaches the edge on a phone, as the rows' ⋮ do.
            .padding(end = if (extraIcon == null) SegueSpacing.none else extraScreenMargin(horizontalPadding)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = SegueSizes.sectionHeader)
                .then(
                    if (onSeeAllClick == null) {
                        Modifier
                    } else {
                        Modifier.clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.ds_see_all),
                            onClick = onSeeAllClick,
                        )
                    },
                )
                .padding(start = horizontalPadding, end = SegueSpacing.sm)
                // Only shows once large text fills the header.
                .padding(vertical = SegueSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .semantics { heading() },
            )
            if (onSeeAllClick != null) {
                Spacer(Modifier.width(SegueSpacing.xs))
                Icon(
                    imageVector = SegueIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(SegueSizes.iconSmall),
                )
            }
        }
        if (extraIcon != null && extraIconLoading) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .semantics { extraIconDescription?.let { contentDescription = it } },
                contentAlignment = Alignment.Center,
            ) {
                InlineSpinner()
            }
        } else if (extraIcon != null) {
            IconButton(
                onClick = onExtraIconClick,
                enabled = extraIconEnabled,
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                Icon(
                    imageVector = extraIcon,
                    contentDescription = extraIconDescription,
                    modifier = Modifier.size(SegueSizes.iconSmall),
                )
            }
        }
        trailing?.invoke()
    }
}

@PreviewSegueThemes
@Composable
private fun SectionHeaderPreview() {
    SeguePreview {
        Column {
            SectionHeader(title = "Recently played", onSeeAllClick = {})
            SectionHeader(title = "Top songs")
            SectionHeader(
                title = "Explore",
                onSeeAllClick = {},
                extraIcon = SegueIcons.Refresh,
                extraIconDescription = stringResource(R.string.ds_refresh),
            )
            SectionHeader(
                title = "Explore",
                onSeeAllClick = {},
                extraIcon = SegueIcons.Refresh,
                extraIconLoading = true,
            )
            SectionHeader(
                title = "Explore",
                onSeeAllClick = {},
                extraIcon = SegueIcons.Refresh,
                extraIconEnabled = false,
            )
        }
    }
}
