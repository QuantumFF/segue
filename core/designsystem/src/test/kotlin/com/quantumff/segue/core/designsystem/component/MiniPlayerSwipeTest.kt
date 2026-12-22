package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.preview.PreviewData
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The mini player's gestures (DESIGN.md §5.5): what each one does, and what it leaves alone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiniPlayerSwipeTest {
    @get:Rule
    val compose = createComposeRule()

    private val done = mutableListOf<String>()
    private val pull = object : MiniPlayerPull {
        var upPx = 0f

        override fun start() {
            done += "pull"
        }

        override fun dragBy(upPx: Float) {
            this.upPx += upPx
        }

        override fun release(upPxPerSecond: Float) {
            done += "release"
        }

        override fun cancel() {
            done += "cancel"
        }
    }
    private val haptics = mutableListOf<HapticFeedbackType>()
    private val track = PreviewData.miniPlayer

    private val player get() = compose.onNodeWithTag(PLAYER)
    private val title get() = compose.onNodeWithText(track.title, useUnmergedTree = true)

    private fun show(reduceMotion: Boolean = false) {
        val recorder = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                haptics += hapticFeedbackType
            }
        }
        compose.setContent {
            SegueTheme {
                CompositionLocalProvider(
                    LocalReduceMotion provides reduceMotion,
                    LocalHapticFeedback provides recorder,
                ) {
                    Box(Modifier.testTag(PLAYER).background(Color.Red)) {
                        MiniPlayer(
                            state = track,
                            progress = { 0f },
                            onClick = { done += "open" },
                            onPlayPauseClick = { done += "play/pause" },
                            onNextClick = { done += "next" },
                            onLongClick = { done += "menu" },
                            previous = track.copy(title = "Previous"),
                            next = track.copy(title = "Next"),
                            onSwipeToPrevious = { done += "skip" },
                            onSwipeToNext = { done += "skip" },
                            onStopAndClear = { done += "dismiss" },
                            pull = pull,
                        )
                    }
                }
            }
        }
    }

    /** Drags by each offset in turn, slowly enough that only the distance counts, then lifts. */
    private fun SemanticsNodeInteraction.drag(first: Offset, second: Offset? = null, third: Offset? = null) =
        performTouchInput {
            down(center)
            listOfNotNull(first, second, third).forEach { slowlyBy(it) }
            up()
        }

    private fun TouchInjectionScope.slowlyBy(offset: Offset) {
        repeat(STEPS) { moveBy(offset / STEPS.toFloat(), delayMillis = 50) }
        advanceEventTime(200)
    }

    private fun TouchInjectionScope.dp(value: Int) = value.dp.toPx()

    private fun down(dp: Int) = Offset(0f, dp * compose.density.density)

    private fun right(dp: Int) = Offset(dp * compose.density.density, 0f)

    @Test
    fun `a long downward drag dismisses`() {
        show()

        player.drag(down(80))
        compose.waitForIdle()

        assertThat(done).containsExactly("dismiss")
    }

    @Test
    fun `a short downward drag springs back with nothing changed`() {
        show()
        val rest = title.getBoundsInRoot()

        player.drag(down(30))
        compose.waitForIdle()

        assertThat(done).isEmpty()
        assertThat(haptics).isEmpty()
        assertThat(title.getBoundsInRoot()).isEqualTo(rest)
    }

    @Test
    fun `a quick downward fling dismisses, and one back up cancels`() {
        show()

        player.performTouchInput {
            down(center)
            slowlyBy(Offset(0f, dp(60)))
            repeat(4) { moveBy(Offset(0f, -dp(8)), delayMillis = 4) }
            up()
        }
        compose.waitForIdle()
        assertThat(done).isEmpty()

        player.performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(0f, dp(8)), delayMillis = 4) }
            up()
        }
        compose.waitForIdle()
        assertThat(done).containsExactly("dismiss")
    }

    @Test
    fun `the mini player follows the finger and fades`() {
        show()
        val rest = title.getBoundsInRoot()
        assertThat(opacity()).isGreaterThan(0.8f)

        player.performTouchInput {
            down(center)
            slowlyBy(Offset(0f, viewConfiguration.touchSlop + dp(32)))
        }
        compose.waitForIdle()

        assertThat((title.getBoundsInRoot().top - rest.top).value).isWithin(1f).of(32f)
        assertThat(opacity()).isWithin(0.1f).of(0.5f)
    }

    @Test
    fun `crossing the threshold ticks once`() {
        show()

        player.drag(down(60), down(10))

        assertThat(haptics).containsExactly(HapticFeedbackType.GestureThresholdActivate)
    }

    @Test
    fun `a horizontal drag skips without dismissing, wherever it goes next`() {
        show()

        title.drag(right(-20), Offset(-width() * 0.6f, 80 * compose.density.density))
        compose.waitForIdle()

        assertThat(done).containsExactly("skip")
    }

    @Test
    fun `a downward drag dismisses without skipping, wherever it goes next`() {
        show()

        title.drag(down(25), Offset(-width() * 0.6f, 60 * compose.density.density))
        compose.waitForIdle()

        assertThat(done).containsExactly("dismiss")
    }

    @Test
    fun `an upward drag pulls Now Playing open and nothing else, wherever it goes next`() {
        show()

        title.drag(down(-25), down(100), right(-300))
        compose.waitForIdle()

        assertThat(done).containsExactly("pull", "release").inOrder()
    }

    @Test
    fun `an upward drag from a button follows the finger without clicking it`() {
        show()

        compose.onNodeWithContentDescription("Next").drag(down(-200))
        compose.waitForIdle()

        assertThat(done).containsExactly("pull", "release").inOrder()
        val slop = 18f * compose.density.density
        assertThat(pull.upPx).isWithin(slop).of(200f * compose.density.density)
    }

    @Test
    fun `a downward swipe from a button dismisses without clicking it`() {
        show()
        val button = compose.onNodeWithContentDescription("Next")

        // Ends still over the button's 48dp, where a tap would count.
        button.performTouchInput {
            down(topCenter + Offset(0f, 2f))
            repeat(5) { moveBy(Offset(0f, dp(8)), delayMillis = 4) }
            up()
        }
        compose.waitForIdle()

        assertThat(done).containsExactly("dismiss")
    }

    @Test
    fun `taps and a long press still work`() {
        show()

        title.performTouchInput { click() }
        compose.onNodeWithContentDescription("Next").performTouchInput { click() }
        compose.onNodeWithContentDescription("Pause").performTouchInput { click() }
        title.performTouchInput { longClick() }

        assertThat(done).containsExactly("open", "next", "play/pause", "menu").inOrder()
    }

    @Test
    fun `moving down after a long press does not dismiss`() {
        show()

        title.performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            slowlyBy(Offset(0f, dp(80)))
            up()
        }
        compose.waitForIdle()

        assertThat(done).containsExactly("menu")
    }

    @Test
    fun `a cancelled touch springs back`() {
        show()
        val rest = title.getBoundsInRoot()

        player.performTouchInput {
            down(center)
            slowlyBy(Offset(0f, dp(80)))
            cancel()
        }
        compose.waitForIdle()

        assertThat(done).isEmpty()
        assertThat(title.getBoundsInRoot()).isEqualTo(rest)
    }

    @Test
    fun `dismissed, it ignores touches until it comes back when the queue was not cleared`() {
        show()
        val rest = title.getBoundsInRoot()
        compose.mainClock.autoAdvance = false

        player.drag(down(80))
        compose.mainClock.advanceTimeBy(500)
        assertThat(done).containsExactly("dismiss")
        assertThat(opacity()).isLessThan(0.1f)
        player.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(3_000)

        assertThat(done).containsExactly("dismiss")
        assertThat(title.getBoundsInRoot()).isEqualTo(rest)
        assertThat(opacity()).isGreaterThan(0.8f)
    }

    @Test
    fun `with reduce motion it fades out in place`() {
        show(reduceMotion = true)
        val rest = title.getBoundsInRoot()
        compose.mainClock.autoAdvance = false

        player.drag(down(60))
        compose.mainClock.advanceTimeByFrame()
        val released = title.getBoundsInRoot()
        compose.mainClock.advanceTimeBy(500)

        assertThat(done).containsExactly("dismiss")
        assertThat(title.getBoundsInRoot()).isEqualTo(released)
        assertThat(opacity()).isLessThan(0.1f)
        compose.mainClock.advanceTimeBy(3_000)
        assertThat(title.getBoundsInRoot()).isEqualTo(rest)
        assertThat(opacity()).isGreaterThan(0.8f)
    }

    private fun width() = player.fetchSemanticsNode().size.width.toFloat()

    /** Roughly how opaque the mini player's bottom edge is: it is light, and the red behind has no green. */
    private fun opacity(): Float {
        val image = player.captureToImage().asAndroidBitmap()
        return Color(image.getPixel(2, image.height - 3)).green
    }

    private companion object {
        const val PLAYER = "player"
        const val STEPS = 10
    }
}
