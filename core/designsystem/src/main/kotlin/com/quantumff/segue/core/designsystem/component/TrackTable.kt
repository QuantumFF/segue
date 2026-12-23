package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.art.CoverArt
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewData
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueBreakpoints
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.theme.tabularNumbers
import com.quantumff.segue.core.designsystem.util.formatDuration

/**
 * Whether a page lists its tracks as a table (DESIGN.md §5.2): on expanded width. A phone in landscape
 * is that wide too, but has no height to spare for the column header.
 */
@Composable
fun showsTrackTable(): Boolean {
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return width >= SegueBreakpoints.expanded && !isShortWindow()
}

/**
 * The column header of a list of [TrackTableRow]s: 36 tall, uppercase and muted over a divider. Its
 * labels only repeat what each row says, so screen readers skip it. [leading] and [showAlbum] match the
 * rows'.
 */
@Composable
fun TrackTableHeader(
    modifier: Modifier = Modifier,
    leading: TrackRowLeading = TrackRowLeading.Number,
    showAlbum: Boolean = false,
) {
    Column(modifier.fillMaxWidth().clearAndSetSemantics {}) {
        TrackTableColumns(
            minHeight = HeaderHeight,
            leading = {
                if (leading == TrackRowLeading.Number) {
                    Box(Modifier.width(SegueSizes.trackNumberWidth)) { ColumnLabel(NUMBER_LABEL) }
                } else {
                    Spacer(Modifier.width(SegueSizes.trackRowArt))
                }
            },
            title = { ColumnLabel(stringResource(R.string.ds_column_title)) },
            album = if (showAlbum) {
                { ColumnLabel(stringResource(R.string.ds_column_album)) }
            } else {
                null
            },
            duration = { ColumnLabel(stringResource(R.string.ds_column_time), TextAlign.End) },
            favorite = {},
            more = {},
        )
        HorizontalDivider(
            thickness = SegueSizes.hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(horizontal = SegueSpacing.screenMarginWide),
        )
    }
}

/**
 * [TrackTableHeader] held under a detail page's top bar while tracks scroll past it; draw it in
 * [HeroDetailLayout]'s overlay. The list's own header is the item [headerKey], and its rows have
 * [rowContentType].
 */
@Composable
fun BoxScope.PinnedTrackTableHeader(
    listState: LazyListState,
    headerKey: Any,
    rowContentType: Any,
    modifier: Modifier = Modifier,
    leading: TrackRowLeading = TrackRowLeading.Number,
    showAlbum: Boolean = false,
) {
    val density = LocalDensity.current
    val barBottom = WindowInsets.statusBars.getTop(density) + with(density) { SegueSizes.topBar.roundToPx() }
    val headerHeight = with(density) { HeaderHeight.roundToPx() }
    val pinned by remember(listState, headerKey, rowContentType, barBottom, headerHeight) {
        derivedStateOf {
            val visible = listState.layoutInfo.visibleItemsInfo
            val header = visible.firstOrNull { it.key == headerKey }
            // Gone with the last track, so it never heads what follows them.
            (header == null || header.offset < barBottom) &&
                visible.any { it.contentType == rowContentType && it.offset < barBottom + headerHeight } &&
                visible.any { it.contentType == rowContentType && it.offset + it.size > barBottom + headerHeight }
        }
    }
    if (pinned) {
        TrackTableHeader(
            modifier = modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = SegueSizes.topBar)
                .background(MaterialTheme.colorScheme.background),
            leading = leading,
            showAlbum = showAlbum,
        )
    }
}

/**
 * A track as a table row (DESIGN.md §5.2, Feishin): what [TrackRow] shows, in the columns of
 * [TrackTableHeader], with a heart. It grows with large text. While selecting, the heart and ⋮ are gone,
 * but keep their columns.
 *
 * @param showAlbum gives the album its own column, for a list that isn't one album's.
 */
@Composable
fun TrackTableRow(
    state: TrackRowState,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: TrackRowLeading = TrackRowLeading.Number,
    showAlbum: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    selection: SelectionState = SelectionState.Off,
    onLongClickLabel: String? = null,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val selecting = selection != SelectionState.Off
    val playingState = stringResource(
        if (selection == SelectionState.Selected) R.string.ds_selected_now_playing else R.string.ds_now_playing,
    )
    TrackTableColumns(
        minHeight = SegueSizes.trackRow,
        modifier = modifier
            .selectableRow(selection)
            .rowClickable(state.isAvailable, onClick, onLongClick, onLongClickLabel)
            .then(if (state.isCurrent) Modifier.semantics { stateDescription = playingState } else Modifier)
            .then(if (state.isAvailable) Modifier else Modifier.alpha(SegueAlpha.DISABLED)),
        leading = { LeadingCell(state, leading, selection) },
        title = {
            Text(
                text = state.title,
                modifier = Modifier.spokenTitle(state),
                style = MaterialTheme.typography.titleSmall,
                color = if (state.isCurrent) {
                    SegueTheme.accentText
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (state.explicit || state.artist.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.explicit) {
                        ExplicitBadge()
                        Spacer(Modifier.width(SegueSpacing.xs))
                    }
                    MutedCell(state.artist)
                }
            }
        },
        album = if (showAlbum) {
            { MutedCell(state.album.orEmpty()) }
        } else {
            null
        },
        duration = {
            state.download?.let {
                DownloadBadge(it)
                Spacer(Modifier.width(SegueSpacing.sm))
            }
            Text(
                text = formatDuration(state.durationSeconds),
                style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                color = muted,
                textAlign = TextAlign.End,
                maxLines = 1,
            )
        },
        favorite = {
            if (!selecting) {
                IconButton(onClick = onFavoriteClick, enabled = state.isAvailable) {
                    Icon(
                        imageVector = if (isFavorite) SegueIcons.HeartFilled else SegueIcons.Heart,
                        contentDescription = stringResource(
                            if (isFavorite) R.string.ds_action_unfavorite else R.string.ds_action_favorite,
                        ),
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else muted,
                        modifier = Modifier.size(SegueSizes.iconSmall),
                    )
                }
            } else if (isFavorite) {
                Icon(
                    imageVector = SegueIcons.HeartFilled,
                    contentDescription = stringResource(R.string.ds_is_favorite),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(SegueSizes.favoriteBadgeIcon),
                )
            }
        },
        more = {
            if (!selecting) {
                IconButton(onClick = onMoreClick, enabled = state.isAvailable) {
                    Icon(
                        imageVector = SegueIcons.MoreVertical,
                        contentDescription = stringResource(R.string.ds_more_options),
                        tint = muted,
                        modifier = Modifier.size(SegueSizes.iconSmall),
                    )
                }
            }
        },
    )
}

/** The columns a header and its rows share: only the title and album ones stretch. */
@Suppress("LongParameterList")
@Composable
private fun TrackTableColumns(
    minHeight: Dp,
    leading: @Composable () -> Unit,
    title: @Composable () -> Unit,
    album: (@Composable () -> Unit)?,
    favorite: @Composable () -> Unit,
    duration: @Composable RowScope.() -> Unit,
    more: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            // The buttons' targets reach past their icons, whose edges sit on the page's margin.
            .padding(start = SegueSpacing.screenMarginWide, end = SegueSpacing.screenMarginWide - ButtonInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(SegueSpacing.lg))
        Column(Modifier.weight(TITLE_WEIGHT)) { title() }
        if (album != null) {
            Spacer(Modifier.width(SegueSpacing.lg))
            Box(Modifier.weight(ALBUM_WEIGHT)) { album() }
        }
        Spacer(Modifier.width(SegueSpacing.lg))
        // The heart, the check and the time, in the order of TrackRow's.
        Box(Modifier.width(SegueSizes.touchTarget)) { favorite() }
        Row(
            modifier = Modifier.widthIn(min = DurationWidth),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
            content = duration,
        )
        Spacer(Modifier.width(SegueSpacing.sm))
        Box(Modifier.width(SegueSizes.touchTarget)) { more() }
    }
}

@Composable
private fun LeadingCell(state: TrackRowState, leading: TrackRowLeading, selection: SelectionState) {
    Box(
        modifier = Modifier.widthIn(
            min = if (leading == TrackRowLeading.Number) SegueSizes.trackNumberWidth else SegueSizes.trackRowArt,
        ),
        contentAlignment = Alignment.CenterStart,
    ) {
        when {
            leading == TrackRowLeading.Art -> {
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
                        contentAlignment = Alignment.Center,
                    ) {
                        EqualizerBars(
                            animating = state.isPlaying,
                            color = SegueTheme.colors.onArt,
                        )
                    }
                }
            }

            selection != SelectionState.Off -> SelectionMark(selected = selection == SelectionState.Selected)

            state.isCurrent -> EqualizerBars(animating = state.isPlaying)

            else -> Text(
                text = state.trackNumber?.toString().orEmpty(),
                style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MutedCell(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ColumnLabel(text: String, textAlign: TextAlign = TextAlign.Start) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = textAlign,
        maxLines = 1,
    )
}

private const val NUMBER_LABEL = "#"
private const val TITLE_WEIGHT = 2f
private const val ALBUM_WEIGHT = 1.5f

/** DESIGN.md §5.2. */
private val HeaderHeight = 36.dp

/** A download badge, a gap and "1:23:45". */
private val DurationWidth = SegueSizes.touchTarget + SegueSpacing.xl

/** The space between a row button's edge and its icon. */
private val ButtonInset = (SegueSizes.touchTarget - SegueSizes.iconSmall) / 2

@PreviewSegueThemes
@Composable
private fun TrackTablePreview() {
    SeguePreview {
        Column {
            TrackTableHeader(leading = TrackRowLeading.Art, showAlbum = true)
            PreviewData.tracks.forEachIndexed { index, track ->
                TrackTableRow(
                    state = track,
                    isFavorite = index == 0,
                    onClick = {},
                    onFavoriteClick = {},
                    onMoreClick = {},
                    leading = TrackRowLeading.Art,
                    showAlbum = true,
                )
            }
        }
    }
}
