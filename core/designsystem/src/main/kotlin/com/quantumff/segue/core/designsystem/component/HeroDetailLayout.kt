package com.quantumff.segue.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewData
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing

/**
 * Album, artist and playlist detail layout (DESIGN.md §4.3): a [HeroHeader] as the first list
 * item and a [DetailTopBar] overlaid on top. The bar starts transparent and collapses (fades to the
 * tint, shows the title and a play button) once the hero title scrolls under it. The bar's play
 * button shows Pause while [isPlaying]: the page is the playing queue source. [topBarActions] stay
 * in the bar, in reach however far the list is scrolled. While [isSelecting] the bar keeps only Back and
 * the title, so the selection toolbar's Play and ⋮ are the only ones (DESIGN.md §5.10).
 *
 * Without [showHero], as in a playlist's edit mode, the hero is folded to the collapsed bar and the list
 * starts right under it. Rows already past the hero don't move when it folds or comes back.
 * Bottom padding includes [LocalShellContentPadding].
 */
@Composable
fun HeroDetailLayout(
    hero: HeroHeaderState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** For the list itself, such as [dragToSelect]. */
    listModifier: Modifier = Modifier,
    heroStyle: HeroStyle = HeroStyle.Tint,
    onPlayClick: (() -> Unit)? = null,
    isPlaying: Boolean = false,
    onMoreClick: (() -> Unit)? = null,
    onSubtitleClick: (() -> Unit)? = null,
    heroActions: @Composable RowScope.() -> Unit = {},
    heroSecondaryActions: (@Composable RowScope.() -> Unit)? = null,
    topBarActions: @Composable RowScope.() -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    isSelecting: Boolean = false,
    showHero: Boolean = true,
    /** Extra space under the last item, e.g. [FloatingSelectionToolbarInset] under an [overlay] toolbar. */
    extraBottomPadding: Dp = 0.dp,
    /** Drawn over the list, under the top bar: e.g. [TrackSelectionOverlay]. */
    overlay: @Composable BoxScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    var titleBottom by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    // The bar's bottom edge: status bar plus the 56 bar.
    val topBarPx = WindowInsets.statusBars.getTop(density) + with(density) { SegueSizes.topBar.roundToPx() }
    val fold = remember(listState) { HeroFold(listState) }
    // Before this frame's layout, so the list never shows at the place it had with the other hero.
    SideEffect { fold.show(showHero, topBarPx) }
    val collapsed by remember(topBarPx) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 ||
                (titleBottom > 0 && listState.firstVisibleItemScrollOffset > titleBottom - topBarPx)
        }
    }
    val barCollapsed = collapsed || !showHero
    val barColor = hero.tint ?: MaterialTheme.colorScheme.surfaceContainerHigh
    val shellPadding = LocalShellContentPadding.current
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = shellPadding.calculateBottomPadding() + extraBottomPadding),
            modifier = listModifier.fillMaxSize(),
        ) {
            item(key = HERO_KEY, contentType = HERO_KEY) {
                if (showHero) {
                    HeroHeader(
                        state = hero,
                        modifier = Modifier.onSizeChanged { fold.heroHeight = it.height },
                        style = heroStyle,
                        onSubtitleClick = onSubtitleClick,
                        onTitleBottomChange = { titleBottom = it },
                        actions = heroActions,
                        secondaryActions = heroSecondaryActions,
                    )
                } else {
                    Spacer(Modifier.height(with(density) { topBarPx.toDp() }))
                }
            }
            content()
        }
        overlay()
        BarFade(visible = barCollapsed, color = barColor, top = with(density) { topBarPx.toDp() })
        DetailTopBar(
            title = hero.title,
            collapsed = barCollapsed,
            onBackClick = onBackClick,
            containerColor = barColor,
            onPlayClick = onPlayClick.takeUnless { isSelecting },
            isPlaying = isPlaying,
            onMoreClick = onMoreClick.takeUnless { isSelecting },
            actions = { if (!isSelecting) topBarActions() },
        )
    }
}

/**
 * The collapsed bar's [color] running out over the rows under it, so they slip under the bar instead of being
 * cut by its edge. It comes and goes with the bar's own fade.
 */
@Composable
private fun BarFade(visible: Boolean, color: Color, top: Dp) {
    val fraction by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = SegueMotion.medium(),
        label = "barFade",
    )
    val brush = remember(color) {
        Brush.verticalGradient(*BarFadeStops.map { (at, alpha) -> at to color.copy(alpha = alpha) }.toTypedArray())
    }
    Spacer(
        Modifier
            .padding(top = top)
            .fillMaxWidth()
            .height(BAR_FADE_HEIGHT)
            .drawBehind { drawRect(brush, alpha = fraction) },
    )
}

/**
 * Keeps [list]'s rows where they are when the hero folds to the top bar's height and when it comes back. Folding
 * a hero that is still on screen moves the first row up to the bar; coming back then restores that place,
 * unless the list was scrolled in between.
 */
private class HeroFold(private val list: LazyListState) {
    /** The hero's height, in px; 0 until it was laid out. */
    var heroHeight = 0
    private var shown = true

    /** How far the hero was scrolled when it folded with some of it left below the bar. */
    private var offsetToRestore: Int? = null

    fun show(show: Boolean, barHeight: Int) {
        if (show == shown) return
        shown = show
        val offset = list.firstVisibleItemScrollOffset
        // Past the hero, the list holds on to its first row by key.
        if (list.firstVisibleItemIndex > 0 || heroHeight == 0) {
            offsetToRestore = null
            return
        }
        val hidden = heroHeight - barHeight
        if (show) {
            list.requestScrollToItem(0, offsetToRestore?.takeIf { offset == 0 } ?: (offset + hidden))
            offsetToRestore = null
        } else {
            offsetToRestore = offset.takeIf { it < hidden }
            list.requestScrollToItem(0, (offset - hidden).coerceAtLeast(0))
        }
    }
}

private const val HERO_KEY = "hero"

private val BAR_FADE_HEIGHT = SegueSpacing.md

/** The fade's alpha down its height. It falls off early, so it hardly tints art that rests 8 under the bar. */
private val BarFadeStops = listOf(0f to 1f, 0.35f to 0.55f, 0.7f to 0.15f, 1f to 0f)

@PreviewSegueThemes
@Composable
private fun HeroDetailLayoutPreview() {
    SeguePreview {
        HeroDetailLayout(
            hero = HeroHeaderState(
                overline = "Album",
                title = "In Rainbows",
                subtitle = "Radiohead",
                metadata = "2007 · 10 songs · 42 min",
                coverArtId = null,
            ),
            onBackClick = {},
            onMoreClick = {},
            heroActions = {
                HeroPills(onPlay = {}, onPlayNext = {}, onAddToQueue = {})
                SegueIconButton(icon = SegueIcons.Shuffle, contentDescription = null, onClick = {})
            },
        ) {
            items(PreviewData.tracks.size) { index ->
                TrackRow(state = PreviewData.tracks[index], onClick = {}, leading = TrackRowLeading.Number)
            }
        }
    }
}
