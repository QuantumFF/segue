package com.quantumff.segue.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.art.ArtNoise
import com.quantumff.segue.core.designsystem.art.BlurredArt
import com.quantumff.segue.core.designsystem.art.CoverArt
import com.quantumff.segue.core.designsystem.component.LARGE_FONT_SCALE
import com.quantumff.segue.core.designsystem.component.isShortWindow
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShadows
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.theme.tabularNumbers
import com.quantumff.segue.core.model.Album
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** How a feature card is laid out: by the width it gets, and whether the window is short. */
internal enum class FeaturedStyle(val art: Dp) {
    /** A phone's card: the text beside art as tall as the card, its last lines ending before the play button. */
    Phone(art = 128.dp),

    /** A card with width to spare: larger art, as tall as the card, a larger title and the genre. */
    Roomy(art = 168.dp),

    /**
     * In a short window, such as a phone in landscape, the card is a strip: one title line, with the
     * play button beside the text instead of under it.
     */
    Strip(art = 80.dp),
}

/** [perView] cards of one [style] side by side, with the next one peeking. */
internal data class FeaturedCards(val style: FeaturedStyle, val perView: Int)

/** The feature cards for a carousel [width] wide with [margin] at its sides. */
internal fun featuredCards(width: Dp, margin: Dp, short: Boolean): FeaturedCards {
    val room = width - margin * 2 - SegueSpacing.gutter
    val min = if (short) STRIP_MIN_WIDTH else ROOMY_MIN_WIDTH
    val perView = ((room + SegueSpacing.gutter) / (min + SegueSpacing.gutter)).toInt()
    val style = when {
        short -> FeaturedStyle.Strip
        perView >= 1 -> FeaturedStyle.Roomy
        else -> FeaturedStyle.Phone
    }
    return FeaturedCards(style, perView.coerceAtLeast(1))
}

/**
 * Feishin feature carousel (DESIGN.md §4.1): a pager of random albums on pre-blurred art, about
 * 160 tall on a phone and 200 on a wide screen, page spacing 12, the next card peeking. No
 * auto-advance. One card fills a phone, over pager
 * dots; a wide window shows two or more whole cards, and like the rows below it needs no dots.
 */
@Composable
internal fun FeaturedCarousel(
    albums: ImmutableList<Album>,
    onAlbumClick: (Album) -> Unit,
    onPlayClick: (Album) -> Unit,
    modifier: Modifier = Modifier,
    margin: Dp = SegueSpacing.screenMarginCompact,
) {
    // The pager reads its page count and its pages at different moments. Both come from one state, or a
    // list that grows or shrinks, as when going Offline and back, has it ask for a page of the other list.
    val pages by rememberUpdatedState(albums)
    val pagerState = rememberPagerState { pages.size }
    val short = isShortWindow()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val cards = featuredCards(maxWidth, margin, short)
        val perView = cards.perView.coerceAtMost(albums.size).coerceAtLeast(1)
        Column {
            HorizontalPager(
                state = pagerState,
                key = { pages[it].id },
                // Without a next card, as with one download while Offline, there is none to make room for.
                contentPadding = if (albums.size > perView) {
                    featuredPadding(margin)
                } else {
                    PaddingValues(horizontal = margin)
                },
                pageSize = remember(perView) { CardsPerView(perView) },
                pageSpacing = SegueSpacing.gutter,
                beyondViewportPageCount = 1,
            ) { page ->
                val album = pages.getOrNull(page) ?: return@HorizontalPager
                FeaturedCard(
                    album = album,
                    style = cards.style,
                    onClick = { onAlbumClick(album) },
                    onPlayClick = { onPlayClick(album) },
                )
            }
            if (perView == 1 && albums.size > 1) {
                Spacer(Modifier.height(SegueSpacing.sm))
                PagerDots(
                    count = albums.size,
                    current = { pagerState.currentPage },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

/** [count] pages side by side, sharing the width. */
private class CardsPerView(private val count: Int) : PageSize {
    override fun Density.calculateMainAxisPageSize(availableSpace: Int, pageSpacing: Int): Int =
        (availableSpace - pageSpacing * (count - 1)) / count
}

@Composable
private fun FeaturedCard(album: Album, style: FeaturedStyle, onClick: () -> Unit, onPlayClick: () -> Unit) {
    val onArt = SegueTheme.colors.onArt
    val onArtMuted = SegueTheme.colors.onArtMuted
    val short = style == FeaturedStyle.Strip
    val besidePlay = style.playsBesideText()
    val artShadow = SegueTheme.colors.shadow.copy(alpha = SegueShadows.FEATURE_CAROUSEL_ART_ALPHA)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = cardHeight(style))
            .clip(SegueShapes.md)
            // Black under the art in every theme: the card's text is always light (onArt).
            .background(Color.Black)
            .clickable(onClick = onClick),
    ) {
        BlurredArt(coverArtId = album.coverArtId, alpha = BACKDROP_ALPHA, modifier = Modifier.matchParentSize())
        Spacer(
            Modifier
                .matchParentSize()
                .drawBehind {
                    // A light veil at the top too, so white text stays readable over pale art.
                    drawRect(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = TOP_SHADE_ALPHA), Color.Black.copy(alpha = SHADE_ALPHA)),
                        ),
                    )
                },
        )
        ArtNoise(Modifier.matchParentSize())
        Row(
            modifier = Modifier
                .align(if (short) Alignment.CenterStart else Alignment.TopStart)
                .padding(horizontal = SegueSpacing.lg, vertical = if (short) SegueSpacing.md else SegueSpacing.lg),
            // The text starts at the art's top edge, however long the title or large the font.
            verticalAlignment = if (short) Alignment.CenterVertically else Alignment.Top,
        ) {
            CoverArt(
                coverArtId = album.coverArtId,
                displaySize = style.art,
                shape = SegueShapes.md,
                crossfade = false,
                modifier = Modifier
                    .size(style.art)
                    .shadow(
                        SegueShadows.featureCarouselArt,
                        SegueShapes.md,
                        ambientColor = artShadow,
                        spotColor = artShadow,
                    ),
            )
            Spacer(Modifier.width(SegueSpacing.lg))
            Column(
                Modifier
                    .weight(1f)
                    .then(
                        when {
                            short -> Modifier.padding(end = SegueSizes.touchTarget + SegueSpacing.md)

                            besidePlay -> Modifier

                            // Room under the text for the play button in the bottom-end corner, so the text
                            // keeps its full width yet never runs under the button.
                            else -> Modifier.padding(bottom = PLAY_BUTTON_ROOM)
                        },
                    ),
                verticalArrangement = Arrangement.spacedBy(SegueSpacing.xxs),
            ) {
                Text(
                    text = stringResource(R.string.feature_home_featured).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = onArtMuted,
                )
                FeaturedLines(album, style)
            }
        }
        val playLabel = stringResource(R.string.feature_home_play_album, album.name)
        // White in every theme, where PlayButton turns black in the light one: the card is always dark.
        FilledIconButton(
            onClick = onPlayClick,
            shape = SegueShapes.full,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = onArt, contentColor = Color.Black),
            modifier = Modifier
                .align(if (short) Alignment.CenterEnd else Alignment.BottomEnd)
                // Its lower edge meets the art's.
                .padding(if (short) SegueSpacing.md else SegueSpacing.lg)
                .size(SegueSizes.touchTarget)
                .semantics { contentDescription = playLabel },
        ) {
            Icon(SegueIcons.PlayFilled, contentDescription = null, modifier = Modifier.size(SegueSizes.icon))
        }
    }
}

/**
 * The album's name, artist and facts. Where the play button is beside them, only the lines as low as it end
 * before it. An artist that would be cut there moves up past it, with the name a size smaller, if that takes
 * the name to one line.
 */
@Composable
private fun FeaturedLines(album: Album, style: FeaturedStyle) {
    val type = MaterialTheme.typography
    val large = style.titleStyle()
    val small = if (style == FeaturedStyle.Roomy) type.titleLarge else type.titleMedium
    val besidePlay = style.playsBesideText()
    val buttonTop = cardHeight(style) - SegueSpacing.lg * 2 - SegueSizes.touchTarget
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints {
        val width = constraints.maxWidth
        fun fits(text: String, textStyle: TextStyle, room: Int) =
            measurer.measure(text, textStyle, softWrap = false).size.width <= room
        val title = remember(album, width, style, large, small, density, measurer) {
            val besideButton = width - with(density) { PLAY_BUTTON_ROOM.roundToPx() }
            val artistIsCut = besidePlay && !fits(album.name, large, width) &&
                album.artist?.let { fits(it, type.bodyMedium, besideButton) } == false
            when {
                // Hyphens for a word too long for the smaller size too.
                !album.name.split(' ').all { fits(it, large, width) } -> small

                artistIsCut && fits(album.name, small, width) -> small

                else -> large
            }
        }
        val gap = SegueSpacing.xxs
        val lines = if (style == FeaturedStyle.Strip || fits(album.name, title, width)) 1 else 2
        val artistBottom = with(density) {
            type.labelSmall.lineHeight.toDp() + title.lineHeight.toDp() * lines + type.bodyMedium.lineHeight.toDp()
        } + gap * 2
        val factsBottom = artistBottom + gap + with(density) { type.bodySmall.lineHeight.toDp() }
        val besideButton = Modifier.padding(end = PLAY_BUTTON_ROOM)
        val facts = listOfNotNull(
            album.year?.toString(),
            pluralStringResource(R.plurals.feature_home_track_count, album.songCount, album.songCount),
            album.genre.takeIf { style == FeaturedStyle.Roomy },
        )
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            Text(
                text = album.name,
                style = title.copy(hyphens = Hyphens.Auto),
                color = SegueTheme.colors.onArt,
                maxLines = lines,
                overflow = TextOverflow.Ellipsis,
            )
            album.artist?.let {
                Text(
                    modifier = if (besidePlay && artistBottom > buttonTop) besideButton else Modifier,
                    text = it,
                    style = type.bodyMedium,
                    color = SegueTheme.colors.onArtMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FeaturedFacts(
                facts = facts,
                stacks = style != FeaturedStyle.Roomy,
                modifier = if (besidePlay && factsBottom > buttonTop) besideButton else Modifier,
            )
        }
    }
}

/** [facts] on one line, or with [stacks] a line each where they don't fit on one, so no fact is split. */
@Composable
private fun FeaturedFacts(facts: List<String>, stacks: Boolean, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall.tabularNumbers()
    BoxWithConstraints(modifier) {
        val line = facts.joinToString(" · ")
        val width = constraints.maxWidth
        val fits = remember(line, style, width, measurer) {
            measurer.measure(line, style, softWrap = false).size.width <= width
        }
        Text(
            text = if (fits || !stacks) line else facts.joinToString("\n"),
            style = style,
            color = SegueTheme.colors.onArtMuted,
            maxLines = if (stacks) Int.MAX_VALUE else 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FeaturedStyle.titleStyle(): TextStyle =
    if (this == FeaturedStyle.Roomy) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge

/**
 * Whether the play button sits beside the text's last lines, which end before it. The title always ends
 * above the button. Large text needs its full width, so there the button goes under it.
 */
@Composable
private fun FeaturedStyle.playsBesideText(): Boolean =
    this == FeaturedStyle.Phone && LocalDensity.current.fontScale < LARGE_FONT_SCALE

@Composable
private fun PagerDots(count: Int, current: () -> Int, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.feature_home_featured_page, current() + 1, count)
    Row(
        modifier = modifier.semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(SegueSpacing.xs + SegueSpacing.xxs),
    ) {
        val selected = MaterialTheme.colorScheme.onSurface
        val unselected = MaterialTheme.colorScheme.outline
        repeat(count) { index ->
            Box(
                Modifier
                    .size(DOT_SIZE)
                    .drawBehind { drawCircle(if (index == current()) selected else unselected) },
            )
        }
    }
}

/** Lines the first card up with the sections below on [margin], and lets the next one peek that far past the gutter. */
internal fun featuredPadding(margin: Dp) = PaddingValues(start = margin, end = margin + SegueSpacing.gutter)

/**
 * What [style]'s art needs, or a two-line title (one in a [FeaturedStyle.Strip]) at a larger font size.
 * Every card takes it whatever its own title needs, so neighboring cards are the same height.
 */
@Composable
internal fun cardHeight(style: FeaturedStyle): Dp {
    val short = style == FeaturedStyle.Strip
    val type = MaterialTheme.typography
    val text = with(LocalDensity.current) {
        type.labelSmall.lineHeight.toDp() + style.titleStyle().lineHeight.toDp() * (if (short) 1 else 2) +
            type.bodyMedium.lineHeight.toDp() + type.bodySmall.lineHeight.toDp()
    } + SegueSpacing.xxs * 3
    return when {
        short -> maxOf(style.art, text) + SegueSpacing.md * 2
        style.playsBesideText() -> maxOf(style.art, text) + SegueSpacing.lg * 2
        else -> maxOf(style.art, text + PLAY_BUTTON_ROOM) + SegueSpacing.lg * 2
    }
}

/** What the text keeps free for the play button, beside or under it: the button and a gap. */
private val PLAY_BUTTON_ROOM = SegueSizes.touchTarget + SegueSpacing.xs
private val ROOMY_MIN_WIDTH = 440.dp
private val STRIP_MIN_WIDTH = 320.dp
private val DOT_SIZE = 6.dp
private const val BACKDROP_ALPHA = 0.8f
private const val SHADE_ALPHA = 0.6f
private const val TOP_SHADE_ALPHA = 0.25f

@PreviewSegueThemes
@Composable
private fun FeaturedCarouselPreview() {
    SeguePreview {
        FeaturedCarousel(
            albums = persistentListOf(PreviewAlbums.first(), PreviewAlbums.last()),
            onAlbumClick = {},
            onPlayClick = {},
        )
    }
}
