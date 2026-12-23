package com.quantumff.segue.feature.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.component.MiniPlayerPull
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * How far open Now Playing is. A swipe up on the mini player pulls it open under the finger
 * (DESIGN.md §5.5); every other way of opening or closing it animates the same position.
 */
@Stable
class NowPlayingPull internal constructor(
    open: Boolean,
    private val scope: CoroutineScope,
    private val flingPx: Float,
    private val onStart: () -> Unit,
    private val onOpen: () -> Unit,
) : MiniPlayerPull {
    private val position = Animatable(if (open) 1f else 0f)
    private val fade = Animatable(1f)
    private var pulling by mutableStateOf(false)
    private var releaseVelocity = 0f

    /** The height Now Playing opens over. */
    internal var heightPx = 0f

    /** 0 closed, 1 open. The `player` spring overshoots. */
    internal val openFraction: Float get() = position.value
    internal val presence: Float get() = fade.value
    internal val isShown: Boolean by derivedStateOf { pulling || position.value > 0f }

    /** How a gesture has moved the open Now Playing; null while there is none. */
    internal var dismiss: DismissMotion? by mutableStateOf(null)

    /**
     * Now Playing rests fully open, so nothing of the shell shows and it need not be drawn. False from
     * the first pixel of a drag down or the back gesture, in the same frame.
     */
    val coversShell: Boolean by derivedStateOf {
        position.value == 1f && !position.isRunning && fade.value == 1f && dismiss?.isAtRest == true
    }

    override fun start() {
        // One still sliding down from the last opening is caught where it is.
        onStart()
        pulling = true
        scope.launch(start = CoroutineStart.UNDISPATCHED) { fade.snapTo(1f) }
    }

    override fun dragBy(upPx: Float) {
        if (heightPx <= 0f) return
        val target = (position.value + upPx / heightPx).coerceIn(0f, 1f)
        // Undispatched, so a release in the same frame already sees this move.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { position.snapTo(target) }
    }

    override fun release(upPxPerSecond: Float) {
        if (opensNowPlaying(position.value, upPxPerSecond, flingPx)) {
            releaseVelocity = upPxPerSecond / heightPx
            pulling = false
            onOpen()
        } else {
            fallBack(if (heightPx > 0f) upPxPerSecond / heightPx else 0f)
        }
    }

    override fun cancel() = fallBack(0f)

    private fun fallBack(velocity: Float) {
        pulling = false
        scope.launch { position.animateTo(0f, PositionSpring, velocity) }
    }

    /** Slides to open, or down and away. */
    internal suspend fun settle(open: Boolean) {
        val velocity = releaseVelocity
        releaseVelocity = 0f
        coroutineScope {
            if (open) {
                launch { fade.animateTo(1f, SegueMotion.medium()) }
                position.animateTo(1f, PositionSpring, velocity)
            } else if (position.value > 0f) {
                launch { fade.animateTo(0f, SegueMotion.longExit()) }
                position.animateTo(0f, SegueMotion.longExit())
            }
        }
        if (!open) fade.snapTo(1f)
    }
}

/**
 * Whether a pull released [openFraction] of the way up, moving up at [upPxPerSecond], opens Now
 * Playing: past a fifth of the height, or flung up. A fling back down cancels, however far it went.
 */
internal fun opensNowPlaying(openFraction: Float, upPxPerSecond: Float, flingPx: Float): Boolean = when {
    upPxPerSecond <= -flingPx -> false
    else -> openFraction >= OPEN_FRACTION || (openFraction > 0f && upPxPerSecond >= flingPx)
}

/**
 * @param open whether Now Playing starts open, with no slide.
 * @param onStart called as a pull starts, before Now Playing shows.
 * @param onOpen called when a pull is let go far enough to open.
 */
@Composable
fun rememberNowPlayingPull(open: Boolean, onStart: () -> Unit = {}, onOpen: () -> Unit = {}): NowPlayingPull {
    val scope = rememberCoroutineScope()
    val flingPx = with(LocalDensity.current) { OPEN_FLING_DP_PER_SECOND.dp.toPx() }
    val latestOnStart by rememberUpdatedState(onStart)
    val latestOnOpen by rememberUpdatedState(onOpen)
    return remember(scope, flingPx) {
        NowPlayingPull(open, scope, flingPx, onStart = { latestOnStart() }, onOpen = { latestOnOpen() })
    }
}

private const val OPEN_FRACTION = 0.2f
private const val OPEN_FLING_DP_PER_SECOND = 1000

/** The `player` spring (DESIGN.md §2.5), settling within a pixel of a tall screen. */
private val PositionSpring = spring(dampingRatio = 0.85f, stiffness = 400f, visibilityThreshold = 0.0003f)
