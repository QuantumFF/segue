package com.quantumff.segue.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.SectionIndex
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

/** What a [FastScroller]'s thumb is doing. */
@Stable
class FastScrollerState {
    /**
     * Whether a finger that landed on the thumb is still down. Its long-press belongs to the thumb,
     * so an item under it should ignore one.
     */
    var isHeld: Boolean by mutableStateOf(false)
        internal set

    internal val alpha = Animatable(0f)

    /** Where the finger has dragged the thumb to; null when the thumb follows the list. */
    internal var dragged by mutableStateOf<Float?>(null)

    /** The initial in the bubble; null when there is no bubble. */
    internal var initial by mutableStateOf<String?>(null)
}

/**
 * The fast scroller of a name-sorted list (DESIGN.md §4.2), drawn over the lazy list or grid in
 * [content]. While the list scrolls, a thumb shows on the right edge. Dragging it goes through the
 * whole list, with a bubble showing the initial at that point.
 *
 * Only a drag that starts on the visible thumb is the scroller's, whichever way it goes; everything
 * else, a tap on the thumb included, reaches [content].
 *
 * @param sections where each initial starts, or null for a list without a fast scroller. Short lists don't show one.
 * @param adapter the scroll position of the list, from [rememberFastScrollAdapter].
 * @param contentPadding the list's content padding, whose top and bottom the thumb keeps clear of.
 */
@Composable
fun FastScroller(
    sections: SectionIndex?,
    adapter: FastScrollAdapter,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    state: FastScrollerState = remember { FastScrollerState() },
    content: @Composable () -> Unit,
) {
    val track = rememberUpdatedState(Track(sections, contentPadding))
    if (sections != null) {
        ShowWhileScrolling(state, adapter)
        ScrollToThumb(state, adapter, sections)
    }
    Box(modifier.fillMaxSize().pointerInput(state, adapter) { dragThumb(state, adapter, track::value) }) {
        content()
        if (sections != null) {
            val color = MaterialTheme.colorScheme.primary
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    val alpha = state.alpha.value
                    if (alpha == 0f) return@drawBehind
                    val top = track.value.thumbTop(this, size.height, state, adapter) ?: return@drawBehind
                    val width = THUMB_WIDTH.toPx()
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(size.width - THUMB_MARGIN.toPx() - width, top),
                        size = Size(width, THUMB_HEIGHT.toPx()),
                        cornerRadius = CornerRadius(width / 2),
                        alpha = alpha,
                    )
                },
            )
            ThumbGestureExclusion(state, adapter, track::value)
            state.initial?.let { initial ->
                InitialBubble(
                    initial = initial,
                    modifier = Modifier.layout { measurable, constraints ->
                        val bubble = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            val height = constraints.maxHeight
                            val thumb = track.value.thumbTop(this, height.toFloat(), state, adapter) ?: return@layout
                            val top = thumb + (THUMB_HEIGHT.toPx() - bubble.height) / 2
                            bubble.place(
                                x = constraints.maxWidth - SegueSizes.touchTarget.roundToPx() - bubble.width,
                                y = top.toInt().coerceIn(0, (height - bubble.height).coerceAtLeast(0)),
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun InitialBubble(initial: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(SegueSizes.fastScrollBubble)
            .background(MaterialTheme.colorScheme.primary, SegueShapes.full)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onPrimary,
            maxLines = 1,
        )
    }
}

/**
 * Keeps the system's back gesture off the thumb's touch area, so a sideways move there is the
 * thumb's too. Only while the list is still: each move of the area is a call to the window manager,
 * too much for every scrolled frame.
 */
@Composable
private fun ThumbGestureExclusion(state: FastScrollerState, adapter: FastScrollAdapter, track: () -> Track) {
    val still by remember(state, adapter) {
        derivedStateOf { state.alpha.value > 0f && !adapter.isScrollInProgress }
    }
    if (!still) return
    Spacer(
        Modifier
            .layout { measurable, constraints ->
                val top = track().thumbTop(this, constraints.maxHeight.toFloat(), state, adapter)
                // Empty, so nothing is excluded, for a list without a thumb.
                val size = if (top == null) 0 else SegueSizes.touchTarget.roundToPx()
                val area = measurable.measure(Constraints.fixed(size, size))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    area.place(constraints.maxWidth - size, top?.roundToInt() ?: 0)
                }
            }
            .systemGestureExclusion(),
    )
}

/** Fades the thumb in while the list scrolls or a finger holds the thumb, and out a while after. */
@Composable
private fun ShowWhileScrolling(state: FastScrollerState, adapter: FastScrollAdapter) {
    val reduceMotion = LocalReduceMotion.current
    LaunchedEffect(state, adapter, reduceMotion) {
        suspend fun fadeTo(alpha: Float) {
            if (reduceMotion) state.alpha.snapTo(alpha) else state.alpha.animateTo(alpha, SegueMotion.medium())
        }
        // Another list or view starts without the thumb.
        state.alpha.snapTo(0f)
        snapshotFlow { adapter.isScrollInProgress || state.isHeld }.collectLatest { active ->
            if (active) {
                fadeTo(1f)
            } else if (state.alpha.value > 0f) {
                delay(HIDE_DELAY_MS)
                fadeTo(0f)
            }
        }
    }
}

/** Keeps the list where the thumb is dragged to, with a tick at each new initial. */
@Composable
private fun ScrollToThumb(state: FastScrollerState, adapter: FastScrollAdapter, sections: SectionIndex) {
    val latestSections by rememberUpdatedState(sections)
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(state, adapter, haptics) {
        while (true) {
            snapshotFlow { state.dragged != null }.first { it }
            // A job of its own, as something else taking over the list's scroll cancels it.
            launch {
                try {
                    // Held for the whole drag, so the list knows the user is scrolling it.
                    adapter.scroll { snapTo ->
                        // Ends only after the last place the finger got to.
                        snapshotFlow { state.dragged to state.isHeld }.takeWhile { (dragged, held) ->
                            val metrics = adapter.metrics()
                            if (dragged != null && metrics != null) {
                                snapTo(metrics.targetAt(dragged))
                                val initial = latestSections.initialAt(metrics.itemAt(dragged))
                                if (state.initial != null && initial != null && initial != state.initial) {
                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                }
                                state.initial = initial
                            }
                            held
                        }.collect {}
                    }
                } finally {
                    state.dragged = null
                    state.initial = null
                }
            }.join()
        }
    }
}

/**
 * Drags the thumb. On the way down to the list, so once the finger has moved off its spot nothing
 * under it scrolls, swipes, clicks or starts selecting, and the pager around it doesn't either.
 */
private suspend fun PointerInputScope.dragThumb(
    state: FastScrollerState,
    adapter: FastScrollAdapter,
    track: () -> Track,
) = awaitEachGesture {
    val down = awaitFirstDown(pass = PointerEventPass.Initial)
    val thumbTop = track().thumbTop(this, size.height.toFloat(), state, adapter)
    val onThumb = state.alpha.value > 0f &&
        thumbTop != null &&
        down.position.x >= size.width - SegueSizes.touchTarget.toPx() &&
        down.position.y >= thumbTop &&
        down.position.y <= thumbTop + THUMB_HEIGHT.toPx()
    if (!onThumb) return@awaitEachGesture
    val grip = down.position.y - thumbTop
    var taken = false
    var dragging = false
    state.isHeld = true
    try {
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (!taken) {
                // A second finger before the thumb moves is a pinch.
                if (event.changes.count { it.pressed } > 1) break
                val moved = event.changes.first().position - down.position
                // Any direction: a sideways move on the thumb doesn't scroll, but doesn't change tabs either.
                taken = moved.getDistance() >= viewConfiguration.touchSlop
            }
            if (taken) {
                val finger = event.changes.firstOrNull { it.id == down.id && it.pressed }
                if (finger != null) {
                    val y = finger.position.y
                    if (abs(y - down.position.y) >= viewConfiguration.touchSlop) dragging = true
                    if (dragging) {
                        state.dragged = track().fractionAt(this, size.height.toFloat(), y - grip, adapter)
                    }
                }
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
    } finally {
        state.isHeld = false
    }
}

/** Where the thumb can go: between the list's top and bottom [padding]. */
private data class Track(val sections: SectionIndex?, val padding: PaddingValues) {
    /** The thumb's top in a scroller [height] tall; null when the list has no thumb. */
    fun thumbTop(density: Density, height: Float, state: FastScrollerState, adapter: FastScrollAdapter): Float? {
        val metrics = metrics(adapter) ?: return null
        val travel = travel(density, height) ?: return null
        return top(density) + (state.dragged ?: metrics.fraction) * travel
    }

    /** How far down its way the thumb is with its top at [thumbTop]; null when the list has no thumb. */
    fun fractionAt(density: Density, height: Float, thumbTop: Float, adapter: FastScrollAdapter): Float? {
        if (metrics(adapter) == null) return null
        val travel = travel(density, height) ?: return null
        return ((thumbTop - top(density)) / travel).coerceIn(0f, 1f)
    }

    /** Null for a list too short for a thumb. The index and the list are counted apart, so both must be long enough. */
    private fun metrics(adapter: FastScrollAdapter): FastScrollMetrics? {
        val indexed = sections?.itemCount ?: return null
        return adapter.metrics()?.takeIf { it.viewportsOf(minOf(it.itemCount, indexed)) > MIN_VIEWPORTS }
    }

    private fun top(density: Density): Float = with(density) { padding.calculateTopPadding().toPx() }

    private fun travel(density: Density, height: Float): Float? = with(density) {
        val bottom = padding.calculateBottomPadding().toPx()
        (height - top(this) - bottom - THUMB_HEIGHT.toPx()).takeIf { it > 0f }
    }
}

private val THUMB_WIDTH = 4.dp
private val THUMB_HEIGHT = SegueSizes.touchTarget
private val THUMB_MARGIN = SegueSpacing.xxs

/** Lists that fit in this many screens have no thumb. */
private const val MIN_VIEWPORTS = 3

private const val HIDE_DELAY_MS = 1_500L
