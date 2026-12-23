package com.quantumff.segue.feature.library

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The Library's header, which makes room for the list (DESIGN.md §4.2): scrolling down takes the title
 * bar away, then everything under the tab row, and scrolling up brings them back at once. As the
 * [NestedScrollConnection] of the tabs' pages, it takes each vertical scroll before the list does. A
 * header left partway goes on to its nearer end, at once with [reduceMotion].
 */
@Stable
internal class LibraryHeader(private val scope: CoroutineScope, private val reduceMotion: Boolean) :
    NestedScrollConnection {
    /** How much of the header is hidden, from 0 to 1: a share, so that it stays hidden as its height changes. */
    var hidden by mutableFloatStateOf(0f)
        private set

    /** The height that can hide, in pixels; set by [LibraryHeaderLayout]. */
    var hideable = 0

    /** Whether scrolling leaves the header as it is: while selecting, and with a screen reader. */
    var isHeld = false

    /**
     * Whether the list has scrolled since the header last showed whole. Until it has, the first bit of a
     * scroll is the list's: a list too short to scroll keeps the header, whatever tab body it belongs to.
     */
    private var listScrolls = false

    /** Whether a fling is from before [show], as when leaving a tab mid-fling, and so leaves the header alone. */
    private var ignoresFling = false
    private var moving: Job? = null

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y == 0f) return Offset.Zero
        if (source == NestedScrollSource.UserInput) ignoresFling = false
        if (isHeld || ignoresFling || hideable == 0 || (available.y < 0 && !listScrolls)) return Offset.Zero
        moving?.cancel()
        val before = hidden
        hide((before - available.y / hideable).coerceIn(0f, 1f))
        return Offset(0f, (before - hidden) * hideable)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.y < 0 && !ignoresFling) listScrolls = true
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (!ignoresFling && hidden > 0f && hidden < 1f) moveTo(if (hidden < 0.5f) 0f else 1f)
        return Velocity.Zero
    }

    /** Brings the whole header back. */
    fun show() {
        ignoresFling = true
        if (hidden > 0f) moveTo(0f) else listScrolls = false
    }

    /** Brings back what is hidden of the header, unless it is held. */
    fun showIfFree() {
        if (hidden > 0f && !isHeld) show()
    }

    private fun moveTo(target: Float) {
        moving?.cancel()
        if (reduceMotion) return hide(target)
        moving = scope.launch { animate(hidden, target, animationSpec = SegueMotion.medium()) { at, _ -> hide(at) } }
    }

    private fun hide(share: Float) {
        hidden = share
        if (share == 0f) listScrolls = false
    }
}

/**
 * Remembers the Library's header, held where it is while [isSelecting]. With a screen reader it always
 * shows, as controls that come and go with the scroll are hard to find again.
 */
@Composable
internal fun rememberLibraryHeader(isSelecting: Boolean): LibraryHeader {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val header = remember(scope, reduceMotion) { LibraryHeader(scope, reduceMotion) }
    val hasScreenReader = isTouchExplorationOn()
    SideEffect { header.isHeld = isSelecting || hasScreenReader }
    LaunchedEffect(header, hasScreenReader) { if (hasScreenReader) header.show() }
    return header
}

@Composable
private fun isTouchExplorationOn(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) } ?: return false
    var isOn by remember(manager) { mutableStateOf(manager.isTouchExplorationEnabled) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { isOn = it }
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return isOn
}

/**
 * The Library from top to bottom, under the status bar: the [title] bar, the [tabs], the rows [below]
 * them, and the [pages], which get the height that [header] leaves. The title bar slides out under the
 * status bar until the tabs reach it, then the rows slide out under the tabs.
 */
@Composable
internal fun LibraryHeaderLayout(
    header: LibraryHeader,
    title: @Composable () -> Unit,
    tabs: @Composable () -> Unit,
    below: @Composable () -> Unit,
    pages: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = MaterialTheme.colorScheme.background
    Layout(
        contents = listOf(
            { Box { title() } },
            { Column { below() } },
            // Opaque, as the rows below slide out under it.
            { Box(Modifier.background(background)) { tabs() } },
            { Box(Modifier.nestedScroll(header)) { pages() } },
        ),
        // Nothing slides on into the status bar.
        modifier = modifier.windowInsetsPadding(WindowInsets.statusBars).clipToBounds(),
    ) { (titleSlot, belowSlot, tabsSlot, pagesSlot), constraints ->
        val row = Constraints(minWidth = constraints.maxWidth, maxWidth = constraints.maxWidth)
        val titleBar = titleSlot.single().measure(row)
        val rows = belowSlot.single().measure(row)
        val tabRow = tabsSlot.single().measure(row)
        header.hideable = titleBar.height + rows.height
        val hidden = (header.hidden * header.hideable).roundToInt()
        val titleHidden = minOf(hidden, titleBar.height)
        val rowsHidden = hidden - titleHidden
        val tabsBottom = titleBar.height - titleHidden + tabRow.height
        val pagesTop = tabsBottom + rows.height - rowsHidden
        val page = pagesSlot.single().measure(
            Constraints.fixed(constraints.maxWidth, (constraints.maxHeight - pagesTop).coerceAtLeast(0)),
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            // What is wholly hidden isn't placed, so nothing finds it there.
            if (titleHidden < titleBar.height) titleBar.placeRelative(0, -titleHidden)
            if (rowsHidden < rows.height) rows.placeRelative(0, tabsBottom - rowsHidden)
            tabRow.placeRelative(0, tabsBottom - tabRow.height)
            page.placeRelative(0, pagesTop)
        }
    }
}
