package com.quantumff.segue.feature.nowplaying.lyrics

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.LyricsSize
import com.quantumff.segue.core.testing.compose.hasClickLabel
import com.quantumff.segue.feature.nowplaying.LyricsUiState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LyricsPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val seeks = mutableListOf<Long>()
    private val steps = mutableListOf<Int>()
    private val haptics = CountingHaptics()
    private var activeLine by mutableIntStateOf(10)
    private var size by mutableStateOf(LyricsSize.Default)

    @Test
    fun `a synced line's action is Seek here, which seeks to the line`() {
        activeLine = 0
        show(LyricsContent.Synced(persistentListOf("First line", "Second line"), persistentListOf(0L, 12_000L), 0L))

        compose.onNodeWithText("Second line")
            .assert(
                hasClickLabel("Seek here"),
            )
            .performClick()

        assertThat(seeks).containsExactly(12_000L)
    }

    @Test
    fun `unsynced lines do not seek`() {
        show(LyricsContent.Unsynced(persistentListOf("First line", "Second line")))

        compose.onNodeWithText("Second line").assert(hasClickAction().not())
    }

    @Test
    fun `unsynced lyrics start at the top of the panel`() {
        show(LyricsContent.Unsynced(persistentListOf("First line", "Second line")))

        compose.onNodeWithText("First line").assertTopPositionInRootIsEqualTo(16.dp)
    }

    @Test
    fun `pinching out makes the lyrics larger, a step for each 1_3 times the fingers spread`() {
        show(synced)

        pinchBy(1.35f)

        assertThat(steps).containsExactly(1)
        assertThat(textSizeOf("Line 10")).isEqualTo(29.sp)
        assertThat(haptics.ticks).isEqualTo(1)
    }

    @Test
    fun `pinching less than a step changes nothing`() {
        show(synced)

        pinchBy(1.25f)

        assertThat(steps).isEmpty()
        assertThat(textSizeOf("Line 10")).isEqualTo(24.sp)
        assertThat(haptics.ticks).isEqualTo(0)
    }

    @Test
    fun `pinching in makes the lyrics smaller, and stops at the smallest`() {
        show(synced)

        pinchBy(0.4f)
        pinchBy(0.4f)

        assertThat(steps).containsExactly(-1)
        assertThat(textSizeOf("Line 10")).isEqualTo(20.sp)
        assertThat(haptics.ticks).isEqualTo(1)
    }

    @Test
    fun `one long pinch takes several steps, and stops at the largest`() {
        show(synced)

        pinchBy(4f)

        assertThat(steps).containsExactly(2)
        assertThat(textSizeOf("Line 10")).isEqualTo(35.sp)
        assertThat(haptics.ticks).isEqualTo(2)
    }

    @Test
    fun `past the largest size, pinching back steps down after one step's worth`() {
        size = LyricsSize.ExtraLarge
        show(synced)

        compose.onRoot().performTouchInput {
            fingersDown(START_SPREAD)
            spreadTo(START_SPREAD * 3)
            spreadTo(START_SPREAD * 3 / 1.45f)
            fingersUp()
        }
        compose.waitForIdle()

        assertThat(textSizeOf("Line 10")).isEqualTo(29.sp)
    }

    @Test
    fun `unsynced lyrics are pinched too`() {
        show(LyricsContent.Unsynced(persistentListOf("First line", "Second line")))

        pinchBy(1.35f)

        assertThat(steps).containsExactly(1)
        assertThat(textSizeOf("First line")).isEqualTo(29.sp)
    }

    @Test
    fun `the active line stays at 35 percent of the height when the size changes`() {
        show(synced)
        assertActiveLineInPlace()

        compose.onRoot().performTouchInput {
            fingersDown(START_SPREAD)
            // Exactly on the step, where the lines are at their own scale again.
            spreadTo(START_SPREAD * 1.3001f)
        }
        compose.waitForIdle()
        assertThat(textSizeOf("Line 10")).isEqualTo(29.sp)
        assertActiveLineInPlace()

        compose.onRoot().performTouchInput { fingersUp() }
        compose.waitForIdle()
        assertActiveLineInPlace()
    }

    @Test
    fun `the active line is in place in the first frame at the new size, even mid-glide to it`() {
        activeLine = 7
        show(synced)
        compose.mainClock.autoAdvance = false
        activeLine = 10
        compose.mainClock.advanceTimeBy(100)
        assertThat(topOf("Line 10")).isGreaterThan(compose.onRoot().fetchSemanticsNode().size.height * 0.35f + 5f)

        compose.runOnUiThread {
            size = LyricsSize.ExtraLarge
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()

        assertThat(textSizeOf("Line 10")).isEqualTo(35.sp)
        // It is still growing to full size, about its middle, which puts its top a little lower.
        assertActiveLineInPlace(tolerance = 3f)
        compose.mainClock.advanceTimeBy(1_000)
        assertActiveLineInPlace()
    }

    @Test
    fun `the lines follow the fingers up to 6 percent, and settle on release`() {
        show(synced)
        val rest = widthOf("Line 10")

        compose.onRoot().performTouchInput {
            fingersDown(START_SPREAD)
            spreadTo(START_SPREAD * 1.03f)
        }
        assertThat(widthOf("Line 10") / rest).isWithin(SCALE_TOLERANCE).of(1.03f)
        compose.onRoot().performTouchInput { spreadTo(START_SPREAD * 1.25f) }
        assertThat(widthOf("Line 10") / rest).isWithin(SCALE_TOLERANCE).of(1.06f)
        compose.onRoot().performTouchInput { spreadTo(START_SPREAD * 0.8f) }
        assertThat(widthOf("Line 10") / rest).isWithin(SCALE_TOLERANCE).of(0.94f)

        compose.onRoot().performTouchInput { fingersUp() }
        compose.waitForIdle()
        assertThat(widthOf("Line 10") / rest).isWithin(SCALE_TOLERANCE).of(1f)
    }

    @Test
    fun `with reduce motion the lines do not follow the fingers, and the size still steps`() {
        show(synced, reduceMotion = true)
        val rest = widthOf("Line 10")

        compose.onRoot().performTouchInput {
            fingersDown(START_SPREAD)
            spreadTo(START_SPREAD * 1.25f)
        }
        assertThat(widthOf("Line 10")).isEqualTo(rest)

        compose.onRoot().performTouchInput {
            spreadTo(START_SPREAD * 1.35f)
            fingersUp()
        }
        compose.waitForIdle()
        assertThat(textSizeOf("Line 10")).isEqualTo(29.sp)
    }

    @Test
    fun `a pinch does not pause the follow or seek`() {
        show(synced)

        pinchBy(1.35f)

        compose.onNodeWithText("Sync").assertDoesNotExist()
        assertThat(seeks).isEmpty()
    }

    @Test
    fun `a pinch whose first finger moved before the second landed does not pause the follow`() {
        show(synced)

        compose.onRoot().performTouchInput {
            down(0, center)
            repeat(5) { moveBy(0, Offset(0f, -20f)) }
        }
        compose.onNodeWithText("Sync").assertExists()
        compose.onRoot().performTouchInput {
            down(1, center + Offset(100f, 0f))
            moveBy(1, Offset(5f, 0f))
            fingersUp()
        }
        compose.waitForIdle()

        compose.onNodeWithText("Sync").assertDoesNotExist()
        assertActiveLineInPlace()
    }

    @Test
    fun `scrolling with one finger still scrolls the lyrics and pauses the follow`() {
        show(synced)
        val before = topOf("Line 10")

        compose.onRoot().performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(0f, -20f)) }
        }

        assertThat(topOf("Line 10")).isLessThan(before)
        compose.onNodeWithText("Sync").assertExists()
        assertThat(steps).isEmpty()
        compose.onRoot().performTouchInput { up() }
    }

    @Test
    fun `accessibility services can make the lyrics larger and smaller`() {
        size = LyricsSize.Large
        show(synced)

        assertThat(performSizeAction("Larger lyrics")).isTrue()
        assertThat(size).isEqualTo(LyricsSize.ExtraLarge)
        assertThat(performSizeAction("Larger lyrics")).isFalse()
        assertThat(performSizeAction("Smaller lyrics")).isTrue()

        assertThat(steps).containsExactly(1, -1).inOrder()
        assertThat(textSizeOf("Line 10")).isEqualTo(29.sp)
    }

    private val synced = LyricsContent.Synced(
        lines = List(40) { "Line $it" }.toImmutableList(),
        starts = List(40) { it * 1_000L }.toImmutableList(),
        offsetMillis = 0L,
    )

    private fun pinchBy(spread: Float) {
        compose.onRoot().performTouchInput {
            fingersDown(START_SPREAD)
            spreadTo(START_SPREAD * spread)
            fingersUp()
        }
        compose.waitForIdle()
    }

    private fun TouchInjectionScope.fingersDown(apart: Float) {
        down(0, center - Offset(apart / 2, 0f))
        down(1, center + Offset(apart / 2, 0f))
    }

    /** Moves both fingers, in small moves, until they are [apart]. */
    private fun TouchInjectionScope.spreadTo(apart: Float) {
        val from = currentPosition(1)!!.x - currentPosition(0)!!.x
        repeat(MOVES) {
            val now = from + (apart - from) * (it + 1) / MOVES
            updatePointerTo(0, center - Offset(now / 2, 0f))
            updatePointerTo(1, center + Offset(now / 2, 0f))
            move()
        }
    }

    private fun TouchInjectionScope.fingersUp() {
        up(0)
        up(1)
    }

    private fun assertActiveLineInPlace(tolerance: Float = 1f) {
        val height = compose.onRoot().fetchSemanticsNode().size.height
        assertThat(topOf("Line 10")).isWithin(tolerance).of(height * 0.35f)
    }

    private fun topOf(line: String) = compose.onNodeWithText(line).fetchSemanticsNode().boundsInRoot.top

    private fun widthOf(line: String): Float {
        // Unclipped: a full-width line scaled up runs past the panel.
        val node = compose.onNodeWithText(line).fetchSemanticsNode()
        val root = node.layoutInfo.coordinates.findRootCoordinates()
        return root.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = false).width
    }

    private fun textSizeOf(line: String): TextUnit {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(line).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.single().layoutInput.style.fontSize
    }

    private fun performSizeAction(label: String): Boolean {
        val action = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
            .fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
        return compose.runOnIdle { action.action() }.also { compose.waitForIdle() }
    }

    /** Plays the ViewModel's part: steps change the stored size. */
    private fun show(content: LyricsContent, reduceMotion: Boolean = false) {
        compose.setContent {
            SegueTheme(systemDark = true) {
                CompositionLocalProvider(
                    LocalReduceMotion provides reduceMotion,
                    LocalHapticFeedback provides haptics,
                ) {
                    LyricsPanel(
                        state = LyricsUiState.Loaded(content),
                        activeLine = { activeLine },
                        onSeek = { seeks += it },
                        onRetry = {},
                        size = size,
                        onStepSize = {
                            steps += it
                            size = size.stepped(it)
                        },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private class CountingHaptics : HapticFeedback {
        var ticks = 0

        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            ticks++
        }
    }

    private companion object {
        const val START_SPREAD = 100f
        const val MOVES = 10
        const val SCALE_TOLERANCE = 0.005f
    }
}
