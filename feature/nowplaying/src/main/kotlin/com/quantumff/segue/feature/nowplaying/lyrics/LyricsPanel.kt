package com.quantumff.segue.feature.nowplaying.lyrics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.ErrorState
import com.quantumff.segue.core.designsystem.component.InlineSpinner
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.LyricsSize
import com.quantumff.segue.feature.nowplaying.LyricsUiState
import com.quantumff.segue.feature.nowplaying.NowPlayingMotion
import com.quantumff.segue.feature.nowplaying.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Lyrics panel (DESIGN.md §4.7). Synced lyrics hold the active line at 35% of the panel height,
 * at full opacity and scale; other lines are dimmed and slightly smaller. Scrolling by hand pauses
 * the follow until the "Sync" chip is tapped or 5s pass. Tapping a line ("Seek here") seeks to it. With reduce
 * motion on, lines only fade, all at full size, and the list jumps to the active line.
 *
 * Lines fade out over the top and bottom [EDGE_FADE] of the panel, synced and unsynced alike. Unsynced
 * ones start right under what stands over the panel, and fade at the top only once scrolled.
 *
 * Pinching the lyrics changes their text size in steps ([LyricsZoom]).
 *
 * @param size the stored text size.
 * @param onStepSize stores a text size this many steps larger, or smaller when negative.
 * @param activeLine read here only, so line changes recompose just this panel.
 */
@Composable
internal fun LyricsPanel(
    state: LyricsUiState,
    activeLine: () -> Int,
    onSeek: (Long) -> Unit,
    onRetry: () -> Unit,
    size: LyricsSize,
    onStepSize: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Kept here, so a size just chosen holds when the song changes.
    val zoom = rememberLyricsZoom(size, onStepSize)
    when (state) {
        LyricsUiState.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { InlineSpinner() }

        LyricsUiState.Error -> ErrorState(
            title = stringResource(R.string.feature_nowplaying_lyrics_error),
            message = null,
            onRetryClick = onRetry,
            modifier = modifier,
        )

        LyricsUiState.Offline -> EmptyState(
            icon = SegueIcons.Offline,
            title = stringResource(R.string.feature_nowplaying_lyrics_offline_title),
            message = stringResource(R.string.feature_nowplaying_lyrics_offline_message),
            modifier = modifier,
        )

        is LyricsUiState.Loaded -> when (val content = state.content) {
            null -> EmptyState(
                icon = SegueIcons.Lyrics,
                title = stringResource(R.string.feature_nowplaying_lyrics_empty_title),
                message = stringResource(R.string.feature_nowplaying_lyrics_empty_message),
                modifier = modifier,
            )

            is LyricsContent.Synced -> SyncedLyrics(content, activeLine(), onSeek, zoom, modifier)

            is LyricsContent.Unsynced -> UnsyncedLyrics(content, zoom, modifier)
        }
    }
}

@Composable
private fun SyncedLyrics(
    content: LyricsContent.Synced,
    activeLine: Int,
    onSeek: (Long) -> Unit,
    zoom: LyricsZoom,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val motion = NowPlayingMotion.lyricLines(LocalReduceMotion.current)
    var following by remember(content) { mutableStateOf(true) }
    // Whether the drag in progress is what paused the follow.
    var pausedByDrag by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> if (!zoom.pinching) {
                    pausedByDrag = following
                    following = false
                }

                is DragInteraction.Stop, is DragInteraction.Cancel -> pausedByDrag = false
            }
        }
    }
    // Resume following 5s after the list comes to rest (drag and fling both done). A new scroll
    // restarts the wait.
    LaunchedEffect(listState, following) {
        if (following) return@LaunchedEffect
        snapshotFlow { listState.isScrollInProgress }.collectLatest { scrolling ->
            if (!scrolling) {
                delay(RESUME_FOLLOW_MILLIS)
                following = true
            }
        }
    }
    LaunchedEffect(activeLine, following) {
        if (!following) return@LaunchedEffect
        // The top content padding is 35% of the panel: aligning an item to the start holds it there.
        val line = activeLine.coerceAtLeast(0)
        if (motion.smoothScroll) listState.animateScrollToItem(line) else listState.scrollToItem(line)
    }

    val textSize = zoom.size.textSize
    KeepActiveLine(listState, textSize, activeLine, following)

    val seekHere = stringResource(R.string.feature_nowplaying_lyrics_seek_here)
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .pinchLyrics(
                zoom,
                onPinchStart = {
                    // The first finger can start a scroll before the second lands. That was no scroll.
                    if (pausedByDrag) following = true
                },
            ),
    ) {
        val anchor = maxHeight * ACTIVE_LINE_POSITION
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = anchor, bottom = maxHeight - anchor),
            modifier = Modifier
                .fillMaxSize()
                .fadeEdges()
                .followFingers(zoom),
        ) {
            itemsIndexed(content.lines) { index, line ->
                val active = index == activeLine
                val alpha by animateFloatAsState(
                    targetValue = if (active) 1f else INACTIVE_ALPHA,
                    animationSpec = SegueMotion.lyric(),
                    label = "lyricAlpha",
                )
                val scale by animateFloatAsState(
                    targetValue = motion.scale(active),
                    animationSpec = SegueMotion.lyric(),
                    label = "lyricScale",
                )
                Text(
                    text = line,
                    style = lyricStyle(textSize),
                    color = SegueTheme.colors.onArt,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            this.alpha = alpha
                            scaleX = scale
                            scaleY = scale
                            // About the text's own edge, so every line starts at the same margin.
                            transformOrigin = TransformOrigin(SegueSpacing.xl.toPx() / size.width, 0.5f)
                        }
                        .clickable(onClickLabel = seekHere) {
                            following = true
                            onSeek((content.starts[index] - content.offsetMillis).coerceAtLeast(0))
                        }
                        .padding(horizontal = SegueSpacing.xl, vertical = SYNCED_LINE_GAP / 2),
                )
            }
        }
        AnimatedVisibility(
            visible = !following,
            enter = fadeIn(SegueMotion.medium()),
            exit = fadeOut(SegueMotion.medium()),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(SegueSpacing.lg),
        ) {
            SuggestionChip(
                onClick = { following = true },
                label = { Text(stringResource(R.string.feature_nowplaying_lyrics_sync)) },
                icon = { Icon(SegueIcons.Refresh, contentDescription = null) },
                colors = SuggestionChipDefaults.suggestionChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    labelColor = MaterialTheme.colorScheme.onSurface,
                    iconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                border = null,
            )
        }
    }
}

@Composable
private fun UnsyncedLyrics(content: LyricsContent.Unsynced, zoom: LyricsZoom, modifier: Modifier = Modifier) {
    val lines = remember(content) { content.lines.asStanzas() }
    val listState = rememberLazyListState()
    BoxWithConstraints(modifier.fillMaxSize().pinchLyrics(zoom)) {
        LazyColumn(
            state = listState,
            // At rest at its end, the last line sits clear of the fade. At the start nothing fades.
            contentPadding = PaddingValues(top = SegueSpacing.sm, bottom = maxHeight * EDGE_FADE),
            modifier = Modifier
                .fillMaxSize()
                .fadeEdges(top = listState::firstItemPassed)
                .followFingers(zoom),
        ) {
            items(lines) { line ->
                if (line.isEmpty()) {
                    // Between two lines' halves of the gap: together they set the stanzas apart.
                    Spacer(Modifier.height(STANZA_GAP - UNSYNCED_LINE_GAP))
                    return@items
                }
                Text(
                    text = line,
                    style = lyricStyle(zoom.size.textSize),
                    color = SegueTheme.colors.onArt,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SegueSpacing.xl, vertical = UNSYNCED_LINE_GAP / 2),
                )
            }
        }
    }
}

/** How much of the first item has scrolled out at the top, from 0 to 1. */
private fun LazyListState.firstItemPassed(): Float {
    val first = layoutInfo.visibleItemsInfo.firstOrNull() ?: return 0f
    if (firstVisibleItemIndex > 0 || first.size == 0) return 1f
    return (firstVisibleItemScrollOffset.toFloat() / first.size).coerceIn(0f, 1f)
}

/** These lines with each run of blank ones as a single empty line, and none at either end. */
internal fun List<String>.asStanzas(): List<String> = map { it.trim() }
    .filterIndexed { index, line -> line.isNotEmpty() || getOrNull(index - 1)?.isNotBlank() == true }
    .dropLastWhile { it.isEmpty() }

@Composable
private fun lyricStyle(size: TextUnit): TextStyle = MaterialTheme.typography.headlineSmall.copy(
    fontSize = size,
    fontWeight = FontWeight.SemiBold,
    lineHeight = LINE_HEIGHT,
)

/**
 * Fades the lines out over the top and bottom [EDGE_FADE] of the panel, whatever is behind them.
 *
 * @param top how much of the top's fade shows, from 0 to 1; read while drawing.
 */
private fun Modifier.fadeEdges(top: () -> Float = { 1f }): Modifier = this
    // Its own layer, so the masks below cut only the lines.
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val fade = size.height * EDGE_FADE
        val topMask = Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, endY = fade)
        val bottomMask = Brush.verticalGradient(
            0f to Color.Transparent,
            1f to Color.Black,
            startY = size.height - fade,
            endY = size.height,
        )
        onDrawWithContent {
            drawContent()
            drawRect(topMask, alpha = top(), size = Size(size.width, fade), blendMode = BlendMode.DstOut)
            drawRect(bottomMask, blendMode = BlendMode.DstOut)
        }
    }

/**
 * When [textSize] changes, moves the active line back to its place in the same frame. While the
 * follow is paused the list keeps the line it shows there instead.
 */
@Composable
private fun KeepActiveLine(listState: LazyListState, textSize: TextUnit, activeLine: Int, following: Boolean) {
    val laidOut = remember(listState) { arrayOf(textSize) }
    // A side effect runs before the list is measured at the new size.
    SideEffect {
        if (laidOut[0] == textSize) return@SideEffect
        laidOut[0] = textSize
        if (following) listState.requestScrollToItem(activeLine.coerceAtLeast(0))
    }
}

internal const val ACTIVE_LINE_POSITION = 0.35f
private const val INACTIVE_ALPHA = 0.35f

/** The share of the panel's height over which lines fade out, at the top and at the bottom. */
private const val EDGE_FADE = 0.15f
private val SYNCED_LINE_GAP = SegueSpacing.xl

/** Closer than synced lines, which stand alone: these are read on from one to the next. */
private val UNSYNCED_LINE_GAP = SegueSpacing.lg

/** Between unsynced stanzas, which the text separates with blank lines. */
private val STANZA_GAP = SegueSpacing.xl
private const val RESUME_FOLLOW_MILLIS = 5_000L
private val LINE_HEIGHT = 1.25.em
