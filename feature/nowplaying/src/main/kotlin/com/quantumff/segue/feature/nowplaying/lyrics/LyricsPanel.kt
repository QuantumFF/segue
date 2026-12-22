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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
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

    val textSize = zoom.size.syncedTextSize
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
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = textSize,
                        fontWeight = FontWeight.Bold,
                        lineHeight = SYNCED_LINE_HEIGHT,
                    ),
                    color = SegueTheme.colors.onArt,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            this.alpha = alpha
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .clickable(onClickLabel = seekHere) {
                            following = true
                            onSeek((content.starts[index] - content.offsetMillis).coerceAtLeast(0))
                        }
                        .padding(horizontal = SegueSpacing.xl, vertical = SegueSpacing.sm),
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
    LazyColumn(
        contentPadding = PaddingValues(vertical = SegueSpacing.xl),
        modifier = modifier
            .fillMaxSize()
            .pinchLyrics(zoom)
            .followFingers(zoom),
    ) {
        itemsIndexed(content.lines) { _, line ->
            Text(
                text = line,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = zoom.size.unsyncedTextSize,
                    fontWeight = FontWeight.Medium,
                    lineHeight = UNSYNCED_LINE_HEIGHT,
                ),
                color = SegueTheme.colors.onArt,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SegueSpacing.xl, vertical = SegueSpacing.xxs),
            )
        }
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
private const val RESUME_FOLLOW_MILLIS = 5_000L
private val SYNCED_LINE_HEIGHT = 1.25.em
private val UNSYNCED_LINE_HEIGHT = 1.4.em
