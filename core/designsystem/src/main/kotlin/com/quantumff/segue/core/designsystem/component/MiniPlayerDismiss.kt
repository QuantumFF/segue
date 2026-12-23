package com.quantumff.segue.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a drag on the mini player does, decided once by the way the finger first moves. */
internal enum class SwipeDirection {
    /** Skips: the track swipe's. */
    Horizontal,

    /** Dismisses. */
    Down,

    /** Pulls Now Playing open: [MiniPlayerPull]. */
    Up,
}

/** What a swipe up on the mini player pulls open under the finger: Now Playing. Distances are in px, up. */
@Stable
interface MiniPlayerPull {
    fun start()

    /** The finger moved up by [upPx], or down if negative. */
    fun dragBy(upPx: Float)

    /** The finger lifted, moving up at [upPxPerSecond]: open, or fall back. */
    fun release(upPxPerSecond: Float)

    /** The system took the gesture away: fall back. */
    fun cancel()
}

/** The direction of a finger that has moved by [drag], or null while it is within [slopPx] of its start. */
internal fun lockSwipeDirection(drag: Offset, slopPx: Float): SwipeDirection? = when {
    drag.getDistance() < slopPx || drag == Offset.Zero -> null
    abs(drag.x) >= abs(drag.y) -> SwipeDirection.Horizontal
    drag.y > 0f -> SwipeDirection.Down
    else -> SwipeDirection.Up
}

/**
 * DESIGN.md §5.5: whether the mini player, released [offsetPx] down at [velocityPx] per second, is
 * dismissed: past half its height, or flung down. A fling back up cancels, however far it went.
 */
internal fun settlesDismissed(offsetPx: Float, velocityPx: Float, heightPx: Float, flingPx: Float): Boolean = when {
    heightPx <= 0f || velocityPx <= -flingPx -> false
    else -> offsetPx >= heightPx * DISMISS_THRESHOLD || (offsetPx > 0f && velocityPx >= flingPx)
}

/**
 * The mini player's swipe down (DESIGN.md §5.5): it follows the finger and fades, then slides out
 * and calls back, or springs back. Offset and fade are read in the draw phase only, so dragging
 * does not recompose.
 */
@Stable
internal class MiniPlayerDismiss(private val scope: CoroutineScope, private val haptics: HapticFeedback) {
    private val offset = Animatable(0f)

    /** Reduce motion's fade in place, on top of the fade that comes with the offset. */
    private val presence = Animatable(1f)
    private var settleJob: Job? = null
    private var draggedPx = 0f
    private var pastThreshold = false

    /** From the release until the mini player comes back: touches do nothing meanwhile. */
    private var dismissed = false
    private var longPressed = false

    /** The finger is still down after a long press, so moving it no longer swipes. */
    fun onLongPress() {
        longPressed = true
    }

    /**
     * Watches in the initial pass, so a swipe that starts on a button is taken before the button
     * clicks. Horizontal drags are left for the track swipe below.
     */
    suspend fun AwaitPointerEventScope.awaitSwipe(
        flingPx: Float,
        reduceMotion: () -> Boolean,
        onDismiss: (() -> Unit)?,
        pull: MiniPlayerPull?,
    ) {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (dismissed) return consumeUntilUp(down)
        longPressed = false
        val (start, direction) = lockedSwipe(down) ?: return
        when {
            direction == SwipeDirection.Up && pull != null -> awaitPull(down, start, pull)

            direction == SwipeDirection.Down && onDismiss != null ->
                awaitDismiss(down, start, flingPx, reduceMotion, onDismiss)
        }
        consumeUntilUp()
    }

    private suspend fun AwaitPointerEventScope.awaitDismiss(
        down: PointerInputChange,
        start: PointerInputChange,
        flingPx: Float,
        reduceMotion: () -> Boolean,
        onDismiss: () -> Unit,
    ) {
        val heightPx = size.height.toFloat()
        var released = false
        try {
            settleJob?.cancel()
            draggedPx = offset.value
            dragBy((start.position.y - down.position.y - viewConfiguration.touchSlop).coerceAtLeast(0f), heightPx)
            val velocity = trackDrag(down, start) { dragBy(it, heightPx) } ?: return
            released = true
            release(velocity, heightPx, flingPx, reduceMotion, onDismiss)
        } finally {
            if (!released) springBack(0f)
        }
    }

    private suspend fun AwaitPointerEventScope.awaitPull(
        down: PointerInputChange,
        start: PointerInputChange,
        pull: MiniPlayerPull,
    ) {
        var released = false
        try {
            pull.start()
            pull.dragBy((down.position.y - start.position.y - viewConfiguration.touchSlop).coerceAtLeast(0f))
            val velocity = trackDrag(down, start) { pull.dragBy(-it) } ?: return
            released = true
            pull.release(-velocity)
        } finally {
            if (!released) pull.cancel()
        }
    }

    /**
     * Reports each vertical move of the finger of [down] after [start] until it lifts, and returns its
     * velocity then, or null if the gesture was taken away.
     */
    private suspend fun AwaitPointerEventScope.trackDrag(
        down: PointerInputChange,
        start: PointerInputChange,
        onDrag: (Float) -> Unit,
    ): Float? {
        val velocity = VelocityTracker().apply {
            addPointerInputChange(down)
            addPointerInputChange(start)
        }
        var change = start
        while (change.pressed) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            change = event.changes.firstOrNull { it.id == down.id } ?: return null
            // Already consumed here means the system cancelled the gesture: that is no release.
            if (change.isConsumed) return null
            velocity.addPointerInputChange(change)
            onDrag(change.position.y - change.previousPosition.y)
            event.consume()
        }
        return velocity.calculateVelocity().y
    }

    /** The change that made the finger of [down] start dragging up or down, or null for any other gesture. */
    private suspend fun AwaitPointerEventScope.lockedSwipe(
        down: PointerInputChange,
    ): Pair<PointerInputChange, SwipeDirection>? {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: return null
            if (!change.pressed || longPressed) return null
            when (val direction = lockSwipeDirection(change.position - down.position, viewConfiguration.touchSlop)) {
                null -> Unit

                SwipeDirection.Horizontal -> return null

                SwipeDirection.Up, SwipeDirection.Down -> {
                    event.consume()
                    return change to direction
                }
            }
        }
    }

    private suspend fun AwaitPointerEventScope.consumeUntilUp(change: PointerInputChange? = null) {
        change?.consume()
        while (currentEvent.changes.any { it.pressed }) awaitPointerEvent(PointerEventPass.Initial).consume()
    }

    private fun PointerEvent.consume() = changes.forEach { it.consume() }

    private fun dragBy(deltaPx: Float, heightPx: Float) {
        draggedPx += deltaPx
        val target = draggedPx.coerceIn(0f, heightPx)
        // Undispatched, so a release in the same frame already sees this move.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { offset.snapTo(target) }
        val past = heightPx > 0f && target >= heightPx * DISMISS_THRESHOLD
        if (past && !pastThreshold) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        pastThreshold = past
    }

    private fun release(
        velocityPx: Float,
        heightPx: Float,
        flingPx: Float,
        reduceMotion: () -> Boolean,
        onDismiss: () -> Unit,
    ) {
        if (!settlesDismissed(offset.value, velocityPx, heightPx, flingPx)) return springBack(velocityPx)
        pastThreshold = false
        dismissed = true
        settleJob = scope.launch {
            val fades = reduceMotion()
            if (fades) {
                presence.animateTo(0f, SegueMotion.medium())
            } else {
                offset.animateTo(heightPx, SegueMotion.medium())
            }
            onDismiss()
            // The empty queue normally removes the mini player now; come back if it did not.
            delay(DISMISS_CONFIRM_TIMEOUT_MILLIS)
            dismissed = false
            if (fades) {
                offset.snapTo(0f)
                presence.animateTo(1f, SegueMotion.medium())
            } else {
                offset.animateTo(0f, SegueMotion.player())
            }
        }
    }

    private fun springBack(velocityPx: Float) {
        pastThreshold = false
        settleJob = scope.launch { offset.animateTo(0f, SegueMotion.player(), velocityPx) }
    }

    fun Modifier.followSwipe(): Modifier = graphicsLayer {
        // The spring back overshoots: the mini player stays on its dock.
        val down = offset.value.coerceAtLeast(0f)
        translationY = down
        alpha = if (size.height > 0f) (1f - down / size.height).coerceIn(0f, 1f) * presence.value else 1f
    }
}

@Composable
internal fun rememberMiniPlayerDismiss(): MiniPlayerDismiss {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    return remember(scope, haptics) { MiniPlayerDismiss(scope, haptics) }
}

/**
 * Swiping down calls [onDismiss], and everything after this modifier follows the finger. Swiping up
 * pulls [pull] open. Without either, that direction does nothing.
 */
@Composable
internal fun Modifier.verticalSwipes(
    dismiss: MiniPlayerDismiss,
    onDismiss: (() -> Unit)?,
    pull: MiniPlayerPull?,
): Modifier {
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val latestPull by rememberUpdatedState(pull)
    val latestReduceMotion by rememberUpdatedState(LocalReduceMotion.current)
    // The pointer input sits outside the layer, so its coordinates hold still while the layer moves.
    val gestures = pointerInput(dismiss) {
        val flingPx = DISMISS_FLING_DP_PER_SECOND.dp.toPx()
        awaitEachGesture {
            with(dismiss) { awaitSwipe(flingPx, { latestReduceMotion }, latestOnDismiss, latestPull) }
        }
    }
    return with(dismiss) { gestures.followSwipe() }
}

private const val DISMISS_THRESHOLD = 0.5f
private const val DISMISS_FLING_DP_PER_SECOND = 1000
private const val DISMISS_CONFIRM_TIMEOUT_MILLIS = 1_500L
