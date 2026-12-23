package com.quantumff.segue.feature.nowplaying

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged

/**
 * Now Playing over the shell. It slides up from the bottom with the `player` spring and slides back
 * down when it collapses (DESIGN.md §2.5, §4.7). It is not a destination, so the screen behind it
 * stays composed, and is drawn while it slides or is dragged down ([NowPlayingPull.coversShell]).
 *
 * @param onAlbumClick, [onArtistClick], [onPlaylistClick] and [onGenreClick] should collapse Now
 *   Playing before navigating.
 * @param queueContent the Queue panel.
 * @param start the panel and menu shown each time it opens.
 * @param opening counts the openings: a new one starts Now Playing over as [start] asks, even while
 *   it is still sliding down from the last.
 * @param pull lets a swipe up on the mini player open it under the finger.
 */
@Composable
fun NowPlayingOverlay(
    visible: Boolean,
    onCollapse: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onGenreClick: (String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    queueContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    start: NowPlayingStart = NowPlayingStart.Default,
    opening: Int = 0,
    pull: NowPlayingPull = rememberNowPlayingPull(open = visible),
) {
    NowPlayingOverlay(visible = visible, opening = opening, modifier = modifier, pull = pull) { dismiss ->
        NowPlayingScreen(
            onCollapse = onCollapse,
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onPlaylistClick = onPlaylistClick,
            onGenreClick = onGenreClick,
            onAddToPlaylist = onAddToPlaylist,
            queueContent = queueContent,
            start = start,
            dismiss = dismiss,
        )
    }
}

/** [content] sliding in and out, composed afresh for each [opening]. It moves itself by the [DismissMotion] it gets. */
@Composable
internal fun NowPlayingOverlay(
    visible: Boolean,
    opening: Int,
    modifier: Modifier = Modifier,
    pull: NowPlayingPull = rememberNowPlayingPull(open = visible),
    content: @Composable (DismissMotion) -> Unit,
) {
    LaunchedEffect(pull, visible) { pull.settle(visible) }
    Box(modifier.fillMaxSize().onSizeChanged { pull.heightPx = it.height.toFloat() }) {
        if (visible || pull.isShown) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    translationY = (1f - pull.openFraction).coerceAtLeast(0f) * size.height
                    alpha = pull.presence
                },
            ) {
                key(opening) {
                    val dismiss = remember { DismissMotion() }
                    DisposableEffect(pull, dismiss) {
                        pull.dismiss = dismiss
                        onDispose { if (pull.dismiss === dismiss) pull.dismiss = null }
                    }
                    content(dismiss)
                }
            }
        }
    }
}
