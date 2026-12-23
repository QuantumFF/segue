package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.art.CoverArt
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewData
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing

/** UI state for an album (or playlist) card or row. [subtitle] is the artist, or the year on artist pages. */
@Immutable
data class AlbumCardState(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverArtId: String?,
    val download: DownloadBadgeState? = null,
    /** A small heart on the art. */
    val isFavorite: Boolean = false,
)

/**
 * Feishin "poster" album card (DESIGN.md §5.1): a square of art (radius `md`), then the title and
 * a muted subtitle. No card surface, no padding. Width comes from [modifier] (grid cell or section
 * size); [artDisplaySize] picks the image size bucket and should match that width.
 *
 * The title may take two lines, since what tells two albums apart is often at its end. Every card keeps
 * room for them, so a row's cards are one height.
 */
@Composable
fun AlbumCard(
    state: AlbumCardState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    artDisplaySize: Dp = SegueSizes.albumCard,
    selection: SelectionState = SelectionState.Off,
    onLongClickLabel: String? = null,
) {
    Column(modifier = modifier.selectableCard(selection).pressableCard(onClick, onLongClick, onLongClickLabel)) {
        Box {
            CoverArt(
                coverArtId = state.coverArtId,
                displaySize = artDisplaySize,
                shape = SegueShapes.md,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            )
            SelectionArtOverlay(selection, SegueShapes.md, Modifier.matchParentSize(), corner = true)
            if (state.isFavorite) CardFavoriteBadge(artDisplaySize)
            state.download?.let {
                DownloadBadge(
                    state = it,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(SegueSpacing.sm),
                )
            }
        }
        Spacer(Modifier.height(SegueSpacing.sm))
        CardText(
            title = state.title,
            subtitle = state.subtitle,
            textAlign = TextAlign.Start,
            titleLines = ALBUM_TITLE_LINES,
        )
    }
}

/** The heart on a card's art, small where the grid is pinched so tight that the full one would cover the art. */
@Composable
private fun BoxScope.CardFavoriteBadge(artSize: Dp) {
    val small = artSize < SmallArt
    FavoriteBadge(
        modifier = Modifier.align(Alignment.TopEnd).padding(if (small) SegueSpacing.xs else SegueSpacing.sm),
        small = small,
    )
}

private val SmallArt = 80.dp

private const val ALBUM_TITLE_LINES = 2

/** An album still to load: [AlbumCard]'s art square, as tall as the card so the grid keeps its place as albums load. */
@Composable
fun AlbumCardPlaceholder(modifier: Modifier = Modifier) {
    CardPlaceholder(SegueShapes.md, ALBUM_TITLE_LINES, modifier)
}

/** Artist variant of the card: circular art and centered text (DESIGN.md §5.1). */
@Immutable
data class ArtistCardState(
    val id: String,
    val name: String,
    val subtitle: String?,
    val coverArtId: String?,
    /** A small heart on the art. */
    val isFavorite: Boolean = false,
)

@Composable
fun ArtistCard(
    state: ArtistCardState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    artDisplaySize: Dp = SegueSizes.artistCircle,
    selection: SelectionState = SelectionState.Off,
    onLongClickLabel: String? = null,
    titleLines: Int = 1,
) {
    Column(
        modifier = modifier.selectableCard(selection).pressableCard(onClick, onLongClick, onLongClickLabel),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            CoverArt(
                coverArtId = state.coverArtId,
                displaySize = artDisplaySize,
                shape = SegueShapes.full,
                placeholderIcon = SegueIcons.Artist,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            )
            SelectionArtOverlay(selection, SegueShapes.full, Modifier.matchParentSize(), corner = true)
            if (state.isFavorite) CardFavoriteBadge(artDisplaySize)
        }
        Spacer(Modifier.height(SegueSpacing.sm))
        CardText(title = state.name, subtitle = state.subtitle, textAlign = TextAlign.Center, titleLines = titleLines)
    }
}

/** An artist still to load: [ArtistCard]'s art circle, as tall as the card with a subtitle. */
@Composable
fun ArtistCardPlaceholder(modifier: Modifier = Modifier, titleLines: Int = 1) {
    CardPlaceholder(SegueShapes.full, titleLines, modifier)
}

@Composable
private fun CardPlaceholder(artShape: Shape, titleLines: Int, modifier: Modifier = Modifier) {
    Column(modifier.clearAndSetSemantics {}) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(artShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        Spacer(Modifier.height(SegueSpacing.sm))
        CardText(title = "", subtitle = "", textAlign = TextAlign.Start, titleLines = titleLines)
    }
}

/**
 * A card's title, up to [titleLines] lines, and its one-line subtitle. At large text a card is too narrow
 * for a title on one line, so it may always take two. Where a title may take two lines, every card keeps
 * room for them under its subtitle, so that the cards of a row, and the rows of a grid, stay one height.
 */
@Composable
private fun CardText(title: String, subtitle: String?, textAlign: TextAlign, titleLines: Int = 1) {
    val titleStyle = MaterialTheme.typography.titleSmall
    val subtitleStyle = MaterialTheme.typography.bodySmall
    val wraps = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val maxLines = if (wraps) maxOf(2, titleLines) else titleLines
    val minHeight = if (maxLines > 1) cardTextHeight(maxLines, hasSubtitle = subtitle != null) else Dp.Unspecified
    Column(Modifier.fillMaxWidth().heightIn(min = minHeight)) {
        Text(
            text = title,
            style = if (maxLines > 1) titleStyle.copy(hyphens = Hyphens.Auto) else titleStyle,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
            modifier = Modifier.fillMaxWidth(),
        )
        if (subtitle != null) {
            Spacer(Modifier.height(SegueSpacing.xxs))
            Text(
                text = subtitle,
                style = subtitleStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun cardTextHeight(titleLines: Int, hasSubtitle: Boolean): Dp = with(LocalDensity.current) {
    val typography = MaterialTheme.typography
    typography.titleSmall.lineHeight.toDp() * titleLines +
        if (hasSubtitle) SegueSpacing.xxs + typography.bodySmall.lineHeight.toDp() else SegueSpacing.none
}

/** How tall the text of an [AlbumCard] is, for a skeleton that keeps its place. */
@Composable
internal fun albumCardTextHeight(): Dp = cardTextHeight(ALBUM_TITLE_LINES, hasSubtitle = true)

/** The font scale from which a card's or tile's title may wrap to a second line. */
const val LARGE_FONT_SCALE = 1.5f

@PreviewSegueThemes
@Composable
private fun AlbumCardPreview() {
    SeguePreview {
        Row(
            horizontalArrangement = Arrangement.spacedBy(SegueSpacing.gutter),
            modifier = Modifier.padding(SegueSpacing.lg),
        ) {
            AlbumCard(state = PreviewData.album, onClick = {}, modifier = Modifier.width(SegueSizes.albumCard))
            AlbumCard(
                state = PreviewData.album,
                onClick = {},
                modifier = Modifier.width(SegueSizes.albumCard),
                selection = SelectionState.Selected,
            )
            ArtistCard(state = PreviewData.artist, onClick = {}, modifier = Modifier.width(SegueSizes.artistCircle))
        }
    }
}
