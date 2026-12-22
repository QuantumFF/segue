package com.quantumff.segue.core.designsystem.component

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.theme.SegueThemeConfig
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Tapping the current tab at its root: the scroll to the top, and where a screen reader goes. */
@RunWith(RobolectricTestRunner::class)
class TabReselectTest {
    @get:Rule
    val compose = createComposeRule()

    private val reselections = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var listening by mutableStateOf(true)

    private val list = LazyListState(firstVisibleItemIndex = 500, firstVisibleItemScrollOffset = 7)
    private val grid = LazyGridState(firstVisibleItemIndex = 501)

    private fun showList(state: LazyListState = list, reduceMotion: Boolean = false) = show(reduceMotion) {
        val firstRow = rememberScreenReaderFocus()
        val reducesMotion = LocalReduceMotion.current
        if (listening) {
            TabReselectEffect(reselections) {
                state.scrollToTop(reducesMotion)
                firstRow.request()
            }
        }
        LazyColumn(Modifier.testTag("list"), state) {
            items(1_000) { index ->
                Text(
                    "Row $index",
                    Modifier
                        .then(if (index == 0) Modifier.screenReaderFocus(firstRow) else Modifier)
                        .clickable {}
                        .height(64.dp),
                )
            }
        }
    }

    private fun showGrid(reduceMotion: Boolean = false) = show(reduceMotion) {
        val reducesMotion = LocalReduceMotion.current
        TabReselectEffect(reselections) { grid.scrollToTop(reducesMotion) }
        LazyVerticalGrid(GridCells.Fixed(3), state = grid) {
            items(1_000) { Text("Cell $it", Modifier.height(120.dp)) }
        }
    }

    private fun show(reduceMotion: Boolean, content: @Composable () -> Unit) {
        compose.setContent { SegueTheme(SegueThemeConfig(reduceMotion = reduceMotion), content = content) }
    }

    private fun reselect() {
        compose.runOnIdle { assertThat(reselections.tryEmit(Unit)).isTrue() }
    }

    /** The first visible index of each frame of the scroll a re-select starts, up to where it rests. */
    private fun indicesWhileScrolling(state: ScrollableState, index: () -> Int): List<Int> {
        compose.mainClock.autoAdvance = false
        reselections.tryEmit(Unit)
        val indices = mutableListOf<Int>()
        repeat(FRAMES) {
            compose.mainClock.advanceTimeByFrame()
            indices += compose.runOnUiThread(index)
        }
        assertThat(state.isScrollInProgress).isFalse()
        return indices.distinct()
    }

    @Test
    fun `far down a list, it jumps near the top and animates the rest`() {
        showList()

        val indices = indicesWhileScrolling(list) { list.firstVisibleItemIndex }

        assertThat(indices.first { it != 500 }).isAtMost(10)
        assertThat(indices.size).isAtLeast(4)
        assertThat(indices.last()).isEqualTo(0)
        assertThat(list.firstVisibleItemScrollOffset).isEqualTo(0)
    }

    @Test
    fun `far down a grid, it jumps near the top and animates the rest`() {
        showGrid()

        val indices = indicesWhileScrolling(grid) { grid.firstVisibleItemIndex }

        assertThat(indices.first { it != 501 }).isAtMost(10)
        assertThat(indices.size).isAtLeast(3)
        assertThat(indices.last()).isEqualTo(0)
        assertThat(grid.firstVisibleItemScrollOffset).isEqualTo(0)
    }

    @Test
    fun `with reduce motion a list goes to the top at once`() {
        showList(reduceMotion = true)

        assertThat(indicesWhileScrolling(list) { list.firstVisibleItemIndex } - 500).containsExactly(0)
    }

    @Test
    fun `with reduce motion a grid goes to the top at once`() {
        showGrid(reduceMotion = true)

        assertThat(indicesWhileScrolling(grid) { grid.firstVisibleItemIndex } - 501).containsExactly(0)
    }

    @Test
    fun `at the top nothing moves`() {
        val atTop = LazyListState()
        showList(atTop)
        compose.mainClock.autoAdvance = false

        reselections.tryEmit(Unit)

        repeat(FRAMES) {
            compose.mainClock.advanceTimeByFrame()
            compose.runOnUiThread {
                assertThat(atTop.firstVisibleItemIndex to atTop.firstVisibleItemScrollOffset).isEqualTo(0 to 0)
            }
        }
    }

    @Test
    fun `a touch that stops the scroll doesn't stop the next one`() {
        showList()
        compose.mainClock.autoAdvance = false
        reselections.tryEmit(Unit)
        repeat(4) { compose.mainClock.advanceTimeByFrame() }
        compose.onNodeWithTag("list").performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(0f, -60f)) }
            up()
        }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { assertThat(list.canScrollBackward).isTrue() }

        reselect()

        compose.runOnIdle { assertThat(list.canScrollBackward).isFalse() }
    }

    @Test
    fun `a screen reader goes to the first row, every time`() {
        turnOnScreenReader()
        showList()
        reselect()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Row 0").assertIsFocused()

        val focusChanges = mutableListOf<Boolean>()
        compose.mainClock.autoAdvance = false
        reselections.tryEmit(Unit)
        repeat(FRAMES) {
            compose.mainClock.advanceTimeByFrame()
            focusChanges += compose.onNodeWithText("Row 0").fetchSemanticsNode()
                .config.getOrElse(SemanticsProperties.Focused) { false }
        }

        // Compose reports focus to screen readers every 100ms, and only when it changed.
        assertThat(focusChanges.count { !it } * FRAME_MILLIS).isAtLeast(100)
        assertThat(focusChanges.last()).isTrue()
    }

    @Test
    fun `a move to the first row that is cut short leaves its focus reported`() {
        turnOnScreenReader()
        showList(LazyListState())
        reselect()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Row 0").assertIsFocused()

        compose.mainClock.autoAdvance = false
        reselections.tryEmit(Unit)
        repeat(5) { compose.mainClock.advanceTimeByFrame() }
        compose.onNodeWithText("Row 0").assertIsNotFocused()
        listening = false
        compose.mainClock.autoAdvance = true

        compose.onNodeWithText("Row 0").assertIsFocused()
    }

    @Test
    fun `without a screen reader nothing is focused`() {
        showList()

        reselect()
        compose.mainClock.advanceTimeBy(1_000)

        compose.onNodeWithText("Row 0").assert(SemanticsMatcher.expectValue(SemanticsProperties.Focused, false))
        compose.runOnIdle { assertThat(list.canScrollBackward).isFalse() }
    }

    private fun turnOnScreenReader() {
        val manager = RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
    }

    private companion object {
        const val FRAME_MILLIS = 16

        /** Long enough for the scroll to finish. */
        const val FRAMES = 150
    }
}
