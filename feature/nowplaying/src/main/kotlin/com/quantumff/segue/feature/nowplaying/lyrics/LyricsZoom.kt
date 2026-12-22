package com.quantumff.segue.feature.nowplaying.lyrics

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.quantumff.segue.core.designsystem.component.pinchToResize
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.model.LyricsSize
import com.quantumff.segue.feature.nowplaying.R
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Synced lyrics' text size (DESIGN.md §4.7). In sp, so the system font size applies on top. */
internal val LyricsSize.syncedTextSize: TextUnit get() = (SYNCED_SP * multiplier).roundToInt().sp

/** Unsynced lyrics' text size (DESIGN.md §4.7). */
internal val LyricsSize.unsyncedTextSize: TextUnit get() = (UNSYNCED_SP * multiplier).roundToInt().sp

/**
 * The pinch on the lyrics (DESIGN.md §4.7): their text [size] while the stored one catches up, and
 * how far the lines follow the fingers.
 */
@Stable
internal class LyricsZoom(stored: State<LyricsSize>, private val scope: CoroutineScope) {
    private val stored by stored

    // Set by each composition of the panel.
    var reduceMotion = false
    var onStep: (steps: Int) -> Unit = {}

    /** The size pinched or stepped to, until it is the stored one. */
    private var chosen by mutableStateOf<LyricsSize?>(null)

    /** The size to show the lyrics at. */
    val size: LyricsSize get() = chosen ?: stored

    /** From the second finger landing until the last one lifts. */
    var pinching = false
        private set

    /** How much the lines are scaled to follow the fingers; 1 at rest. */
    var scale by mutableFloatStateOf(1f)
        private set

    private var sizeBefore = LyricsSize.Default
    private var settling: Job? = null

    /** How far the fingers have spread since the pinch began or last changed the size. */
    private var spread = 1f

    /** The fingers spread by [zoom] more. Returns whether that changed the size. */
    fun pinch(zoom: Float): Boolean {
        if (!pinching) {
            pinching = true
            settling?.cancel()
            sizeBefore = size
            spread = 1f
        }
        val before = size
        spread *= zoom
        while (spread >= STEP_SPREAD && size != LyricsSize.entries.last()) {
            spread /= STEP_SPREAD
            chosen = size.stepped(1)
        }
        while (spread <= 1 / STEP_SPREAD && size != LyricsSize.entries.first()) {
            spread *= STEP_SPREAD
            chosen = size.stepped(-1)
        }
        // Past the last size, more spread is not kept, so pinching back takes one step's worth.
        if (size == LyricsSize.entries.last()) spread = spread.coerceAtMost(MAX_SCALE)
        if (size == LyricsSize.entries.first()) spread = spread.coerceAtLeast(MIN_SCALE)
        if (!reduceMotion) scale = spread.coerceIn(MIN_SCALE, MAX_SCALE)
        return size != before
    }

    /** The fingers lifted: keeps the size and settles the lines at it. */
    fun release() {
        pinching = false
        keep(size.ordinal - sizeBefore.ordinal)
        settling = scope.launch {
            animate(scale, 1f, animationSpec = SegueMotion.player()) { value, _ -> scale = value }
        }
    }

    /** An accessibility step. Returns whether it changed the size. */
    fun step(steps: Int): Boolean {
        val to = size.stepped(steps)
        if (pinching || to == size) return false
        chosen = to
        keep(steps)
        return true
    }

    /** Lets go of the chosen size once the stored one has caught up. */
    fun catchUp() {
        if (!pinching && chosen == stored) chosen = null
    }

    private fun keep(steps: Int) {
        if (steps != 0) onStep(steps)
        catchUp()
    }
}

@Composable
internal fun rememberLyricsZoom(stored: LyricsSize, onStep: (steps: Int) -> Unit): LyricsZoom {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val latestStored = rememberUpdatedState(stored)
    val zoom = remember { LyricsZoom(latestStored, scope) }
    SideEffect {
        zoom.reduceMotion = reduceMotion
        zoom.onStep = onStep
    }
    LaunchedEffect(stored) { zoom.catchUp() }
    return zoom
}

/** Pinching here, or the "Larger lyrics" and "Smaller lyrics" actions, changes the lyrics' text size. */
@Composable
internal fun Modifier.pinchLyrics(zoom: LyricsZoom, onPinchStart: () -> Unit = {}): Modifier = this
    .pinchToResize(
        growLabel = stringResource(R.string.feature_nowplaying_lyrics_larger),
        shrinkLabel = stringResource(R.string.feature_nowplaying_lyrics_smaller),
        onPinch = { _, _, spread ->
            if (!zoom.pinching) onPinchStart()
            zoom.pinch(spread)
        },
        onPinchEnd = zoom::release,
        onGrow = { zoom.step(1) },
        onShrink = { zoom.step(-1) },
    )
    // The scaled lines stay inside the panel.
    .clipToBounds()

/** Scales the lines with the fingers, about the active line's place, so that line stays there. */
internal fun Modifier.followFingers(zoom: LyricsZoom): Modifier = graphicsLayer {
    scaleX = zoom.scale
    scaleY = zoom.scale
    transformOrigin = TransformOrigin(0f, ACTIVE_LINE_POSITION)
}

private const val SYNCED_SP = 24
private const val UNSYNCED_SP = 18

/** How far the fingers spread (or close) for each step. */
private const val STEP_SPREAD = 1.3f
private const val MIN_SCALE = 0.94f
private const val MAX_SCALE = 1.06f
