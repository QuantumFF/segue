package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.art.CoverArt
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewData
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.theme.tabularNumbers
import com.quantumff.segue.core.designsystem.util.formatDuration

/** UI state for one track row (DESIGN.md §5.2). */
@Immutable
data class TrackRowState(
    val id: String,
    val title: String,
    val artist: String,
    val album: String?,
    val durationSeconds: Long,
    val trackNumber: Int? = null,
    val coverArtId: String? = null,
    val explicit: Boolean = false,
    /** A small heart on the art, or before the duration in a numbered row or while selecting (DESIGN.md §5.2). */
    val isFavorite: Boolean = false,
    val download: DownloadBadgeState? = null,
    /** The queue's current track: title and number in `primary`. */
    val isCurrent: Boolean = false,
    /** Animates the equalizer; only meaningful with [isCurrent]. */
    val isPlaying: Boolean = false,
    /** False while offline and not downloaded: 38% alpha, not clickable. */
    val isAvailable: Boolean = true,
    /** The artist where the row leaves it out, for screen readers. */
    val spokenArtist: String? = null,
)

/** This row without its done check, where the page's hero has one for all of them (DESIGN.md §4.3). */
fun TrackRowState.withoutDoneCheck(): TrackRowState =
    if (download == DownloadBadgeState.Done) copy(download = null) else this

/** What the leading slot shows. */
enum class TrackRowLeading {
    /** 40 art, radius `sm`. Default outside album context. */
    Art,

    /** Track number, 32 wide. Album context; the secondary line drops the album name. */
    Number,
}

/**
 * Phone track row: 56 tall (48 when [dense]), horizontal padding 16. It grows with large text. Tap plays.
 * Expanded width shows [TrackTableRow]s instead (DESIGN.md §5.2).
 *
 * With no artist, as for an album's own artist on its page, a [TrackRowLeading.Number] row is one line and
 * as low as a [dense] one.
 *
 * From a font scale of [LARGE_FONT_SCALE] the title takes two lines, and the heart, check and duration go
 * under it, so only ⋮ stands beside it.
 *
 * @param durationInSubtitle the duration leads the secondary line instead of having its own column, which
 *   leaves the title more of a narrow row.
 * @param moreWhenUnavailable ⋮ still works on a row that can't play now, as in the queue, whose menu also
 *   moves and removes it.
 * @param onClick null for a row that can't be tapped or long-pressed, such as a playlist edit row.
 */
@Composable
fun TrackRow(
    state: TrackRowState,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    leading: TrackRowLeading = TrackRowLeading.Art,
    dense: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null,
    selection: SelectionState = SelectionState.Off,
    onLongClickLabel: String? = null,
    durationInSubtitle: Boolean = false,
    moreWhenUnavailable: Boolean = false,
) {
    val titleColor = if (state.isCurrent) SegueTheme.accentText else MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val isSelected = selection == SelectionState.Selected
    val largeText = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val durationBelow = durationInSubtitle || largeText
    val duration = formatDuration(state.durationSeconds)
    val subtitle = if (leading == TrackRowLeading.Number || state.album == null) {
        state.artist
    } else {
        "${state.artist} · ${state.album}"
    }
    val secondLine = listOfNotNull(
        duration.takeIf { durationBelow },
        subtitle.ifEmpty { null },
    ).joinToString(" · ")
    val oneLine = secondLine.isEmpty()
    // The selection mark fills the art, and a heart over its corner would cut into it.
    val isHeartOnArt = leading == TrackRowLeading.Art && selection == SelectionState.Off
    // Beside large text a mark at its usual size is a speck.
    val markModifier = if (largeText) Modifier.size(SegueSizes.iconSmall) else Modifier
    val marks: @Composable () -> Unit = {
        if (state.isFavorite && !isHeartOnArt) {
            Icon(
                imageVector = SegueIcons.HeartFilled,
                contentDescription = stringResource(R.string.ds_is_favorite),
                tint = MaterialTheme.colorScheme.primary,
                modifier = markModifier.size(SegueSizes.favoriteBadgeIcon),
            )
        }
        state.download?.let { DownloadBadge(it, markModifier) }
    }
    val hasMarks = (state.isFavorite && !isHeartOnArt) || state.download != null
    // An explicit state replaces Compose's own "Selected", so a selected playing row says both.
    val playingState = stringResource(if (isSelected) R.string.ds_selected_now_playing else R.string.ds_now_playing)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (dense || oneLine) SegueSizes.trackRowDense else SegueSizes.trackRow)
            .selectableRow(selection)
            .then(
                if (onClick != null) {
                    Modifier.rowClickable(state.isAvailable, onClick, onLongClick, onLongClickLabel)
                } else {
                    Modifier
                },
            )
            .then(if (state.isCurrent) Modifier.semantics { stateDescription = playingState } else Modifier)
            .then(if (state.isAvailable) Modifier else Modifier.alpha(SegueAlpha.DISABLED))
            .padding(start = SegueSpacing.lg, end = if (onMoreClick == null) SegueSpacing.lg else SegueSpacing.xs)
            // Only shows once large text fills the row; there it also sets the rows apart from their own lines.
            .padding(vertical = if (largeText) SegueSpacing.sm else SegueSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (leading) {
            TrackRowLeading.Art -> Box(contentAlignment = Alignment.Center) {
                CoverArt(
                    coverArtId = state.coverArtId,
                    displaySize = SegueSizes.trackRowArt,
                    shape = SegueShapes.sm,
                    modifier = Modifier.size(SegueSizes.trackRowArt),
                )
                if (selection != SelectionState.Off) {
                    SelectionArtOverlay(selection, SegueShapes.sm, Modifier.size(SegueSizes.trackRowArt))
                } else if (state.isCurrent) {
                    Box(
                        modifier = Modifier
                            .size(SegueSizes.trackRowArt)
                            .background(MaterialTheme.colorScheme.scrim, SegueShapes.sm),
                    )
                    EqualizerBars(animating = state.isPlaying, color = SegueTheme.colors.onArt)
                }
                if (state.isFavorite && isHeartOnArt) {
                    FavoriteBadge(Modifier.align(Alignment.TopEnd).padding(SegueSpacing.xxs), small = true)
                }
            }

            TrackRowLeading.Number -> Box(
                // Wider for a large three-digit number.
                modifier = Modifier.widthIn(min = SegueSizes.trackNumberWidth),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (selection != SelectionState.Off) {
                    SelectionMark(selected = isSelected)
                } else if (state.isCurrent) {
                    EqualizerBars(animating = state.isPlaying)
                } else {
                    Text(
                        text = state.trackNumber?.toString().orEmpty(),
                        style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                        color = muted,
                        textAlign = TextAlign.Start,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.width(SegueSpacing.md))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.explicit && oneLine) {
                    ExplicitBadge()
                    Spacer(Modifier.width(SegueSpacing.xs))
                }
                Text(
                    text = state.title,
                    modifier = Modifier.spokenTitle(state),
                    style = MaterialTheme.typography.titleSmall,
                    color = titleColor,
                    // One line of large text holds only a word or two.
                    maxLines = if (largeText) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!oneLine) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (largeText) SegueSpacing.sm else SegueSpacing.xs),
                ) {
                    if (largeText) marks()
                    if (state.explicit) ExplicitBadge()
                    Text(
                        text = secondLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (hasMarks && !largeText) {
            Spacer(Modifier.width(SegueSpacing.sm))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm),
            ) { marks() }
        }
        if (!durationBelow) {
            Spacer(Modifier.width(SegueSpacing.sm))
            Text(
                text = duration,
                style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                color = muted,
            )
        }
        if (onMoreClick != null) {
            IconButton(
                onClick = onMoreClick,
                enabled = state.isAvailable || moreWhenUnavailable,
                modifier = Modifier.size(SegueSizes.overflowButton),
            ) {
                Icon(
                    imageVector = SegueIcons.MoreVertical,
                    contentDescription = stringResource(R.string.ds_more_options),
                    tint = muted,
                    modifier = Modifier.size(SegueSizes.iconSmall),
                )
            }
        }
    }
}

/** Adds the artist to what screen readers say for the title, where the row leaves it out. */
internal fun Modifier.spokenTitle(state: TrackRowState): Modifier = if (state.spokenArtist == null) {
    this
} else {
    semantics { contentDescription = "${state.title}, ${state.spokenArtist}" }
}

@PreviewSegueThemes
@Composable
private fun TrackRowPreview() {
    SeguePreview {
        Column {
            PreviewData.tracks.forEach { TrackRow(state = it, onClick = {}, onMoreClick = {}) }
            TrackRow(state = PreviewData.tracks.first(), onClick = {}, selection = SelectionState.Selected)
            PreviewData.tracks.forEach {
                TrackRow(state = it, onClick = {}, leading = TrackRowLeading.Number, onMoreClick = {})
            }
        }
    }
}
