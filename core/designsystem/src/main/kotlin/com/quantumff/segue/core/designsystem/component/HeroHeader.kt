package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.zIndex
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.art.ArtNoise
import com.quantumff.segue.core.designsystem.art.BlurredArt
import com.quantumff.segue.core.designsystem.art.CoverArt
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueShadows
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.theme.tabularNumbers
import kotlin.math.roundToInt

/** The "Hero style" setting (DESIGN.md §5.4). */
enum class HeroStyle {
    /** Gradient from the art tint to `background`. The default for album, artist, playlist. */
    Tint,

    /** Pre-blurred art at 70% under `background` gradients (Feishin `albumBackground`). */
    BlurredArt,
}

/** UI state for a hero header. [tint] comes from [com.quantumff.segue.core.designsystem.art.ArtColors]. */
@Immutable
data class HeroHeaderState(
    val overline: String,
    val title: String,
    val subtitle: String?,
    val metadata: String?,
    val coverArtId: String?,
    val tint: Color? = null,
    /** Artists get circular art (DESIGN.md §4.4). */
    val circularArt: Boolean = false,
    /** Two for a playlist's comment (DESIGN.md §4.5). */
    val subtitleMaxLines: Int = 1,
)

/**
 * Album, artist and playlist hero (DESIGN.md §5.4). Draws behind the status bar. Compact width is
 * centered, with the art between the transparent top bar's buttons; medium and wider (≥ 600dp available)
 * puts the art below that bar on the left and bottom-aligns the text, Feishin style. On short windows
 * (height < 480dp) the art is at most 40% of the window height, and on small phones and in tight panes
 * it gives way to the actions ([heroArtThatFits]). In phone landscape the hero is one compact strip of
 * art thumbnail, text and actions, so tracks show below it ([heroLayout]).
 *
 * @param actions the first action row: [HeroPills] with a button on each side, centered on compact width.
 * @param secondaryActions the second row (rating, favorite), right under the first. Each row wraps when it
 * can't fit on one line. The page's ⋮ is only in the top bar, which is always in reach.
 */
@Composable
fun HeroHeader(
    state: HeroHeaderState,
    modifier: Modifier = Modifier,
    style: HeroStyle = HeroStyle.Tint,
    onSubtitleClick: (() -> Unit)? = null,
    onTitleBottomChange: (Int) -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    secondaryActions: (@Composable RowScope.() -> Unit)? = null,
) {
    val background = MaterialTheme.colorScheme.background
    val tint = state.tint ?: MaterialTheme.colorScheme.surfaceContainerHigh
    var heroCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val latestOnTitleBottomChange by rememberUpdatedState(onTitleBottomChange)
    // The title's bottom edge in the hero, in px: where a detail top bar should start to collapse.
    val onTitlePlace: (LayoutCoordinates) -> Unit = { title ->
        heroCoordinates?.let { hero ->
            latestOnTitleBottomChange((hero.localPositionOf(title, Offset.Zero).y + title.size.height).roundToInt())
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .onPlaced { heroCoordinates = it },
    ) {
        when (style) {
            HeroStyle.Tint -> Spacer(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        // Spans the hero height + 64, so the gradient runs into the content below.
                        val height = size.height + SegueSizes.heroTintOverhang.toPx()
                        drawRect(
                            brush = Brush.verticalGradient(listOf(tint, background), startY = 0f, endY = height),
                            size = Size(size.width, height),
                        )
                    },
            )

            HeroStyle.BlurredArt -> {
                BlurredArt(
                    coverArtId = state.coverArtId,
                    alpha = SegueAlpha.HERO_BLURRED_ART,
                    modifier = Modifier.matchParentSize(),
                )
                Spacer(
                    Modifier
                        .matchParentSize()
                        .drawBehind {
                            drawRect(
                                Brush.verticalGradient(
                                    listOf(background.copy(alpha = SegueAlpha.HERO_BLUR_GRADIENT_TOP), background),
                                ),
                            )
                        },
                )
                ArtNoise(Modifier.matchParentSize())
            }
        }
        BoxWithConstraints(
            Modifier.windowInsetsPadding(WindowInsets.statusBars),
        ) {
            val screenHeight = heroScreenHeight()
            val layout = heroLayout(maxWidth, screenHeight)
            val top = Modifier.padding(top = heroTopPadding(layout))
            val artSize = heroArtThatFits(
                size = heroArtSize(layout, state.circularArt, screenHeight),
                layout = layout,
                width = maxWidth,
                screenHeight = screenHeight,
            )
            when (layout) {
                HeroLayout.Compact -> CompactHero(
                    state = state,
                    artSize = artSize,
                    onSubtitleClick = onSubtitleClick,
                    onTitlePlace = onTitlePlace,
                    actions = actions,
                    secondaryActions = secondaryActions,
                    modifier = top,
                )

                HeroLayout.Wide -> WideHero(
                    state = state,
                    artSize = artSize,
                    onSubtitleClick = onSubtitleClick,
                    onTitlePlace = onTitlePlace,
                    actions = actions,
                    secondaryActions = secondaryActions,
                    modifier = top,
                )

                HeroLayout.Short -> ShortHero(
                    state = state,
                    artSize = artSize,
                    width = maxWidth,
                    onSubtitleClick = onSubtitleClick,
                    onTitlePlace = onTitlePlace,
                    actions = actions,
                    secondaryActions = secondaryActions,
                    modifier = top,
                )
            }
        }
    }
}

/**
 * The space between the status bar and the hero: compact art sits between the top bar's buttons, so more
 * tracks show under it, while the other layouts start below that bar.
 */
internal fun heroTopPadding(layout: HeroLayout): Dp =
    if (layout == HeroLayout.Compact) SegueSpacing.sm else SegueSizes.topBar

/**
 * The hero art's [size], smaller where it would push something out: on compact width it stays clear of the
 * top bar's buttons, and on a small phone both action rows and two tracks show above the mini player.
 * Beside the wide hero's art each action row keeps to one line (DESIGN.md §4.3, §5.4).
 */
internal fun heroArtThatFits(size: Dp, layout: HeroLayout, width: Dp, screenHeight: Dp): Dp = when (layout) {
    HeroLayout.Compact -> min(
        size,
        if (screenHeight < SMALL_PHONE_HEIGHT) {
            COMPACT_ART_MIN
        } else {
            (width - TOP_BAR_BUTTONS * 2).coerceAtLeast(COMPACT_ART_MIN)
        },
    )

    HeroLayout.Wide -> min(
        size,
        width - SegueSpacing.screenMarginWide * 2 - SegueSpacing.xl - (HERO_ACTIONS_WIDTH - ICON_BUTTON_INSET),
    )

    HeroLayout.Short -> size
}

@Composable
private fun CompactHero(
    state: HeroHeaderState,
    artSize: Dp,
    onSubtitleClick: (() -> Unit)?,
    onTitlePlace: (LayoutCoordinates) -> Unit,
    actions: @Composable RowScope.() -> Unit,
    secondaryActions: (@Composable RowScope.() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HeroArt(state, artSize)
        Spacer(Modifier.height(SegueSpacing.md))
        Column(
            modifier = Modifier.padding(horizontal = SegueSpacing.screenMarginCompact),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HeroText(state, MaterialTheme.typography.headlineMedium, TextAlign.Center, onSubtitleClick, onTitlePlace)
        }
        Spacer(Modifier.height(SegueSpacing.md))
        // Half the page's margin: the buttons' targets are wider than their icons, and a 360 wide phone
        // fits the pills and two buttons on one line.
        HeroActions(
            alignment = Alignment.CenterHorizontally,
            actions = actions,
            secondaryActions = secondaryActions,
            modifier = Modifier.fillMaxWidth().padding(horizontal = SegueSpacing.sm),
        )
        // The second row's targets are taller than what they draw, which sets it apart from what follows.
        // The pills fill theirs, so a hero that ends in them, or in its text, needs the gap itself.
        if (secondaryActions == null) Spacer(Modifier.height(SegueSpacing.lg))
    }
}

/**
 * Art on the left, text bottom-aligned on the right in `displaySmall`, with a min height that shrinks
 * with the art. The action rows start at the text's edge by their first icon, not by its touch target.
 */
@Composable
private fun WideHero(
    state: HeroHeaderState,
    artSize: Dp,
    onSubtitleClick: (() -> Unit)?,
    onTitlePlace: (LayoutCoordinates) -> Unit,
    actions: @Composable RowScope.() -> Unit,
    secondaryActions: (@Composable RowScope.() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val fullArt = if (state.circularArt) SegueSizes.heroArtArtist else SegueSizes.heroArtWide
    val minHeight = SegueSizes.heroWideMinHeight - SegueSizes.topBar - (fullArt - artSize)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .padding(horizontal = SegueSpacing.screenMarginWide)
            .padding(bottom = SegueSpacing.lg),
        verticalAlignment = Alignment.Bottom,
    ) {
        HeroArt(state, artSize)
        Spacer(Modifier.width(SegueSpacing.xl))
        Column(Modifier.weight(1f)) {
            HeroText(state, MaterialTheme.typography.displaySmall, TextAlign.Start, onSubtitleClick, onTitlePlace)
            Spacer(Modifier.height(SegueSpacing.lg))
            HeroActions(Alignment.Start, actions, secondaryActions, Modifier.outdentStart(ICON_BUTTON_INSET))
        }
    }
}

/**
 * Phone landscape: one strip, no taller than the art thumbnail or the text, so tracks show under it.
 * The art, then the text in `titleLarge`, then the actions at the end. The actions take what they need
 * of the window's [width], leaving the text at least [SHORT_TEXT_MIN_WIDTH], and wrap past that.
 */
@Composable
private fun ShortHero(
    state: HeroHeaderState,
    artSize: Dp,
    width: Dp,
    onSubtitleClick: (() -> Unit)?,
    onTitlePlace: (LayoutCoordinates) -> Unit,
    actions: @Composable RowScope.() -> Unit,
    secondaryActions: (@Composable RowScope.() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val margin = SegueSpacing.screenMarginWide
    val actionsMaxWidth = width - margin * 2 - artSize - SegueSpacing.lg * 2 - SHORT_TEXT_MIN_WIDTH
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = margin)
            .padding(bottom = SegueSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeroArt(state, artSize)
        Spacer(Modifier.width(SegueSpacing.lg))
        Column(Modifier.weight(1f)) {
            HeroText(
                state = state,
                titleStyle = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Start,
                onSubtitleClick = onSubtitleClick,
                onTitlePlace = onTitlePlace,
                titleMaxLines = SHORT_TITLE_MAX_LINES,
            )
        }
        Spacer(Modifier.width(SegueSpacing.lg))
        HeroActions(
            alignment = Alignment.End,
            actions = actions,
            secondaryActions = secondaryActions,
            modifier = Modifier.widthIn(max = actionsMaxWidth.coerceAtLeast(SegueSizes.touchTarget)),
        )
    }
}

/**
 * The hero's one or two action rows. Each wraps onto another line when its buttons don't fit, on a
 * narrow phone or beside the short hero's art, so no button is squeezed (DESIGN.md §5.4).
 */
@Composable
private fun HeroActions(
    alignment: Alignment.Horizontal,
    actions: @Composable RowScope.() -> Unit,
    secondaryActions: (@Composable RowScope.() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = alignment) {
        HeroActionRow(alignment, actions)
        secondaryActions?.let { HeroActionRow(alignment, it) }
    }
}

@Composable
private fun HeroActionRow(alignment: Alignment.Horizontal, content: @Composable RowScope.() -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(HeroActionGap, alignment),
        verticalArrangement = Arrangement.spacedBy(SegueSpacing.sm),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        HeroActionsScope(this, alignment).content()
    }
}

/** A hero action row's scope, which knows where the hero's rows start, for [HeroButtonsUnderPills]. */
internal class HeroActionsScope(row: RowScope, val alignment: Alignment.Horizontal) : RowScope by row

/** Starts this [by] further out than its parent, and lets it be that much wider. */
private fun Modifier.outdentStart(by: Dp): Modifier = layout { measurable, constraints ->
    val px = by.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + px))
    layout((placeable.width - px).coerceAtLeast(0), placeable.height) { placeable.placeRelative(-px, 0) }
}

@Composable
private fun HeroArt(state: HeroHeaderState, size: Dp) {
    val shape = if (state.circularArt) SegueShapes.full else SegueShapes.md
    val shadowColor = SegueTheme.colors.shadow.copy(alpha = SegueShadows.HERO_ART_ALPHA)
    CoverArt(
        coverArtId = state.coverArtId,
        displaySize = size,
        shape = shape,
        crossfade = false,
        placeholderIcon = if (state.circularArt) SegueIcons.Artist else SegueIcons.Disc3,
        modifier = Modifier
            .size(size)
            .shadow(SegueShadows.heroArt, shape, ambientColor = shadowColor, spotColor = shadowColor),
    )
}

/**
 * The subtitle as a link to the album's artist: a button TalkBack announces as "Go to artist", with
 * a 48dp touch target that overlaps the title and metadata rather than pushing them apart. It sits above
 * the metadata, which would otherwise take a strip off the target accessibility services see.
 */
@Composable
private fun Modifier.artistLink(onClick: () -> Unit): Modifier = zIndex(1f).overflowingTouchTarget(
    Modifier.clickable(
        role = Role.Button,
        onClickLabel = stringResource(R.string.ds_action_go_to_artist),
        onClick = onClick,
    ),
)

@Composable
private fun ColumnScope.HeroText(
    state: HeroHeaderState,
    titleStyle: TextStyle,
    textAlign: TextAlign,
    onSubtitleClick: (() -> Unit)?,
    onTitlePlace: (LayoutCoordinates) -> Unit = {},
    titleMaxLines: Int = TITLE_MAX_LINES,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text = state.overline.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = muted,
        textAlign = textAlign,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(SegueSpacing.xs))
    Text(
        text = state.title,
        style = titleStyle,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = titleMaxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { heading() }
            .onPlaced(onTitlePlace),
    )
    state.subtitle?.let { subtitle ->
        Spacer(Modifier.height(SegueSpacing.xs))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = state.subtitleMaxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onSubtitleClick != null) Modifier.artistLink(onSubtitleClick) else Modifier),
        )
    }
    state.metadata?.let { metadata ->
        Spacer(Modifier.height(SegueSpacing.xxs))
        Text(
            text = metadata,
            style = MaterialTheme.typography.bodySmall.tabularNumbers(),
            color = muted,
            // One line would cut most of it off for someone who reads enlarged text.
            maxLines = if (LocalDensity.current.fontScale > 1f) LARGE_TEXT_METADATA_LINES else 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private const val TITLE_MAX_LINES = 3
private const val SHORT_TITLE_MAX_LINES = 2
private const val LARGE_TEXT_METADATA_LINES = 2

/** Between the buttons of one hero action row. */
internal val HeroActionGap = SegueSpacing.xs

/** Two buttons at one end of the detail top bar, as many as it has beside the art (an owner's playlist). */
private val TOP_BAR_BUTTONS = SegueSpacing.xs + SegueSizes.touchTarget * 2

/** Windows shorter than this get the smallest compact art, so tracks show under both action rows. */
private val SMALL_PHONE_HEIGHT = 700.dp

/** The compact hero's smallest art, as big as the "Compact headers" one (DESIGN.md §4.3). */
private val COMPACT_ART_MIN = 120.dp

/**
 * The widest action row, the first: the three pills with a button on each side. The last gap is slack: each
 * part rounds to whole pixels, so a row given exactly its width in dp can come out a pixel over and wrap.
 */
private val HERO_ACTIONS_WIDTH = SegueSizes.touchTarget * 2 + SegueSizes.heroPillWidth * 3 + SegueSpacing.sm * 2 +
    HeroActionGap * 2 + SegueSpacing.xs

/** The space between an icon button's edge and its icon. */
private val ICON_BUTTON_INSET = (SegueSizes.touchTarget - SegueSizes.icon) / 2

/** The narrowest the short hero's text gets beside its actions before they wrap. */
private val SHORT_TEXT_MIN_WIDTH = 160.dp

private val PreviewHero = HeroHeaderState(
    overline = "Album",
    title = "In Rainbows",
    subtitle = "Radiohead",
    metadata = "2007 · 10 songs · 42 min",
    coverArtId = null,
)

@PreviewSegueThemes
@Composable
private fun HeroHeaderTintPreview() {
    SeguePreview {
        HeroHeader(
            state = PreviewHero,
            actions = {
                SegueIconButton(icon = SegueIcons.Shuffle, contentDescription = null, onClick = {})
                HeroPills(onPlay = {}, onPlayNext = {}, onAddToQueue = {})
                SegueIconButton(icon = SegueIcons.Download, contentDescription = null, onClick = {})
            },
            secondaryActions = {
                RatingBar(rating = 4, onRatingChange = {})
                SegueIconButton(icon = SegueIcons.Heart, contentDescription = null, onClick = {})
            },
        )
    }
}

@PreviewSegueThemes
@Composable
private fun HeroHeaderBlurredArtistPreview() {
    SeguePreview {
        HeroHeader(
            state = PreviewHero.copy(overline = "Artist", title = "Radiohead", subtitle = null, circularArt = true),
            style = HeroStyle.BlurredArt,
            actions = {
                HeroPills(onPlay = {}, onPlayNext = {}, onAddToQueue = {})
                SegueIconButton(icon = SegueIcons.ShuffleAlbums, contentDescription = null, onClick = {})
            },
        )
    }
}
