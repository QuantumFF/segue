package com.quantumff.segue.core.designsystem.component

import android.graphics.Rect
import android.view.View
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.InitialCount
import com.quantumff.segue.core.model.sectionIndex
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(qualifiers = "w400dp-h800dp-mdpi")
@RunWith(RobolectricTestRunner::class)
class FastScrollerTest {
    @get:Rule
    val compose = createComposeRule()

    private val list = LazyListState()
    private val grid = LazyGridState()
    private val state = FastScrollerState()
    private val ticks = mutableListOf<HapticFeedbackType>()
    private val events = mutableListOf<String>()
    private lateinit var view: View
    private var itemCount by mutableIntStateOf(ITEMS)

    /** 200 each of A to E. */
    private val sections = sectionIndex("abcde".map { InitialCount("$it", 200) })

    @Test
    fun `dragging the thumb halfway shows the middle item and its initial`() {
        showList()
        scrollALittle()

        scroller().performTouchInput { dragThumbTo(0.5f) }
        compose.waitForIdle()

        compose.onNodeWithText("Item 500").assertIsDisplayed()
        bubble("C").assertIsDisplayed()
        // The bubble says 500, level with the thumb, and not the item at the top.
        assertThat(list.firstVisibleItemIndex).isIn(490..499)
        assertThat(ticks).containsExactly(HapticFeedbackType.SegmentFrequentTick)

        scroller().performTouchInput { up() }
        compose.waitForIdle()
        bubble("C").assertDoesNotExist()
        compose.onNodeWithText("Item 500").assertIsDisplayed()
    }

    @Test
    fun `the last place of a drag counts even when the finger lifts at once`() {
        showList()
        scrollALittle()

        scroller().performTouchInput {
            dragThumbTo(0.5f)
            up()
        }
        compose.waitForIdle()

        compose.onNodeWithText("Item 500").assertIsDisplayed()
        // The thumb can be grabbed again where it was left.
        scroller().performTouchInput { dragThumbTo(1f, from = 0.5f) }
        compose.waitForIdle()
        compose.onNodeWithText("Item 999").assertIsDisplayed()
        scroller().performTouchInput { up() }
    }

    @Test
    fun `an index longer than the list never scrolls out of range`() {
        showList()
        scrollALittle()
        itemCount = 600

        scroller().performTouchInput { dragThumbTo(1f) }
        compose.waitForIdle()

        compose.onNodeWithText("Item 599").assertIsDisplayed()
        scroller().performTouchInput { up() }
    }

    @Test
    fun `taps on the track and on the thumb reach the row under them`() {
        showList()
        scrollALittle()
        val index = list.firstVisibleItemIndex
        val offset = list.firstVisibleItemScrollOffset

        // The thumb sits at the top of its track; the second tap is on the track, the third left of the thumb.
        listOf(Offset(395f, 20f), Offset(395f, 400f), Offset(340f, 20f)).forEach { tap ->
            scroller().performTouchInput {
                down(tap)
                up()
            }
            compose.waitForIdle()
        }

        assertThat(events).hasSize(3)
        assertThat(events.all { it.startsWith("click") }).isTrue()
        assertThat(list.firstVisibleItemIndex).isEqualTo(index)
        assertThat(list.firstVisibleItemScrollOffset).isEqualTo(offset)
    }

    @Test
    fun `a second finger during a drag does not pinch the grid`() {
        showGrid()
        scrollALittle()

        scroller().performTouchInput {
            dragThumbTo(0.3f)
            down(1, Offset(100f, 400f))
            moveBy(1, Offset(50f, 50f))
            moveBy(0, Offset(0f, 50f))
            up(1)
            up(0)
        }
        compose.waitForIdle()

        assertThat(events).isEmpty()
    }

    @Test
    fun `the thumb's area is kept from the back gesture while it shows and the list is still`() {
        showList()
        assertThat(view.systemGestureExclusionRects).isEmpty()

        scroller().performTouchInput { scrollDown() }
        compose.waitForIdle()
        assertThat(state.alpha.value).isEqualTo(1f)
        assertThat(view.systemGestureExclusionRects).isEmpty()

        scroller().performTouchInput { up() }
        compose.waitForIdle()
        assertThat(view.systemGestureExclusionRects).containsExactly(Rect(352, 0, 400, 48))

        scroller().performTouchInput {
            dragThumbTo(0.5f)
            up()
        }
        compose.waitForIdle()
        assertThat(view.systemGestureExclusionRects).containsExactly(Rect(352, 376, 400, 424))

        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertThat(state.alpha.value).isEqualTo(0f)
        assertThat(view.systemGestureExclusionRects).isEmpty()
    }

    private fun scroller() = compose.onNodeWithTag(SCROLLER)

    private fun bubble(initial: String) = compose.onNodeWithText(initial, useUnmergedTree = true)

    /** Shows the thumb, leaving the list within a pixel or so of its top, and the thumb at the top of the track. */
    private fun scrollALittle() {
        scroller().performTouchInput {
            scrollDown()
            up()
        }
        compose.waitForIdle()
    }

    /** One finger down, the list scrolled a little under it. */
    private fun TouchInjectionScope.scrollDown() {
        down(Offset(100f, 400f))
        repeat(5) { moveBy(Offset(0f, -6f)) }
    }

    /** Grabs the thumb where it is at [from] of its way and takes it to [fraction], still down. */
    private fun TouchInjectionScope.dragThumbTo(fraction: Float, from: Float = 0f) {
        val travel = height - 48f
        down(Offset(width - 5f, 24f + from * travel))
        moveTo(Offset(width - 5f, 24f + (from + (fraction - from) / 2) * travel))
        moveTo(Offset(width - 5f, 24f + fraction * travel))
    }

    private fun showList() = show {
        FastScroller(sections, rememberFastScrollAdapter(list), PaddingValues(), Modifier.testTag(SCROLLER), state) {
            LazyColumn(Modifier.fillMaxSize(), list) {
                items(itemCount) { Item(it) }
            }
        }
    }

    private fun showGrid() = show {
        FastScroller(sections, rememberFastScrollAdapter(grid), PaddingValues(), Modifier.testTag(SCROLLER), state) {
            Box(
                Modifier.pinchToResize(
                    growLabel = "Larger",
                    shrinkLabel = "Smaller",
                    onPinch = { _, _, _ -> events.add("pinch") },
                    onPinchEnd = {},
                    onGrow = { false },
                    onShrink = { false },
                ),
            ) {
                LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), grid) {
                    items(itemCount) { Item(it) }
                }
            }
        }
    }

    @Composable
    private fun Item(index: Int) {
        Text(
            "Item $index",
            Modifier
                .fillMaxWidth()
                .height(50.dp)
                .combinedClickable(onLongClick = { events += "long $index" }, onClick = { events += "click $index" }),
        )
    }

    private fun show(content: @Composable () -> Unit) {
        val haptics = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                ticks += hapticFeedbackType
            }
        }
        compose.setContent {
            view = LocalView.current
            SegueTheme {
                CompositionLocalProvider(LocalHapticFeedback provides haptics, content = content)
            }
        }
    }

    private companion object {
        const val SCROLLER = "scroller"
        const val ITEMS = 1_000
    }
}
