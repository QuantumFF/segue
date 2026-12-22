package com.quantumff.segue.core.designsystem.component

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.focusable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/**
 * Runs [onReselect] each time the screen's tab is tapped while its root is showing (DESIGN.md §3).
 * A new tap replaces one still running, and a touch that stops a scroll in [onReselect] ends only
 * that run.
 */
@Composable
fun TabReselectEffect(reselections: Flow<Unit>, onReselect: suspend () -> Unit) {
    val currentOnReselect by rememberUpdatedState(onReselect)
    LaunchedEffect(reselections) {
        // Not collect: a stopped scroll throws a cancellation, which would end the collection too.
        reselections.collectLatest { currentOnReselect() }
    }
}

/** Scrolls to the top quickly: from far down it jumps most of the way. Instant with [reduceMotion]. */
suspend fun LazyListState.scrollToTop(reduceMotion: Boolean) {
    if (reduceMotion) {
        scrollToItem(0)
    } else {
        if (firstVisibleItemIndex > ANIMATED_ITEMS) scrollToItem(ANIMATED_ITEMS)
        animateScrollToItem(0)
    }
}

/** Scrolls to the top quickly: from far down it jumps most of the way. Instant with [reduceMotion]. */
suspend fun LazyGridState.scrollToTop(reduceMotion: Boolean) {
    if (reduceMotion) {
        scrollToItem(0)
    } else {
        if (firstVisibleItemIndex > ANIMATED_ITEMS) scrollToItem(ANIMATED_ITEMS)
        animateScrollToItem(0)
    }
}

/** Moves a screen reader to the element marked with [Modifier.screenReaderFocus]. */
@Stable
class ScreenReaderFocus internal constructor(private val accessibilityManager: AccessibilityManager?) {
    internal val requester = FocusRequester()

    /** The element takes input focus only once asked to, so it is never an extra stop for a keyboard. */
    internal var isFocusable by mutableStateOf(false)
        private set

    /** The element says it isn't focused, whether it is or not. */
    internal var hidesFocus by mutableStateOf(false)
        private set

    /** Does nothing without a screen reader, or while the element isn't composed. */
    suspend fun request() {
        if (accessibilityManager?.isTouchExplorationEnabled != true) return
        // The element can still have input focus, though the screen reader has moved on, and only a
        // change brings the screen reader back: say it is unfocused until that is reported, then focused.
        hidesFocus = true
        isFocusable = true
        try {
            delay(FOCUS_REPORT_MILLIS)
            requester.requestFocus()
        } finally {
            hidesFocus = false
        }
    }

    /**
     * As [request], for an element marked with [Modifier.screenReaderReport] that has just been given
     * input focus: brings the screen reader to it even if it had that focus before.
     */
    internal suspend fun reportAgain() {
        if (accessibilityManager?.isTouchExplorationEnabled != true) return
        hidesFocus = true
        try {
            delay(FOCUS_REPORT_MILLIS)
        } finally {
            hidesFocus = false
        }
    }
}

@Composable
fun rememberScreenReaderFocus(): ScreenReaderFocus {
    val context = LocalContext.current
    return remember(context) { ScreenReaderFocus(context.getSystemService(AccessibilityManager::class.java)) }
}

/**
 * Marks the element [focus] moves a screen reader to. Put it on what the screen reader reads, such
 * as a title or a row, and before `clickable`. Compose has no direct way to move a screen reader,
 * but it follows input focus.
 */
fun Modifier.screenReaderFocus(focus: ScreenReaderFocus): Modifier = screenReaderReport(focus)
    .focusRequester(focus.requester)
    .focusable(enabled = focus.isFocusable)

/** Lets [focus] report the focus of an element that takes input focus by itself, such as a text field. */
internal fun Modifier.screenReaderReport(focus: ScreenReaderFocus): Modifier =
    // Outermost, so its `focused` replaces the ones after it.
    then(if (focus.hidesFocus) Modifier.semantics { focused = false } else Modifier)

/** The last items of a scroll to the top, which it animates. */
private const val ANIMATED_ITEMS = 10

/** Compose reports semantics changes to screen readers every 100ms; twice that is sure to cover one. */
private const val FOCUS_REPORT_MILLIS = 200L
