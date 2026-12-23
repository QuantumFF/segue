package com.quantumff.segue.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.playback.ShellPlayerActions
import com.quantumff.segue.playback.ShellPlayerState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Swiping the mini player down, and what is left on screen after it and after Undo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SwipeToDismissTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var clears = 0
    private var player by mutableStateOf(testPlayer)

    private val track get() = compose.onNodeWithText(TEST_TRACK, useUnmergedTree = true)

    private fun setShell() {
        val clear = {
            clears++
            player = ShellPlayerState()
        }
        val actions = ShellPlayerActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, onStopAndClear = clear)
        compose.setContent {
            SegueTheme {
                TestShell(rememberSegueAppState(shellLayout = ShellLayout.Compact), player, playerActions = actions)
            }
        }
    }

    private fun SemanticsNodeInteraction.swipeDownSlowly() = performTouchInput {
        down(center)
        repeat(10) { moveBy(Offset(0f, 8.dp.toPx()), delayMillis = 50) }
        up()
    }

    @Test
    fun `a dismissed mini player is gone, and Undo brings it back at rest`() {
        setShell()
        val rest = track.getBoundsInRoot()

        track.swipeDownSlowly()
        compose.waitForIdle()
        assertThat(clears).isEqualTo(1)
        track.assertDoesNotExist()

        player = testPlayer
        compose.waitForIdle()
        assertThat(track.getBoundsInRoot()).isEqualTo(rest)
    }

    @Test
    fun `an Undo while the mini player's place still closes brings it back at rest`() {
        setShell()
        val rest = track.getBoundsInRoot()
        compose.mainClock.autoAdvance = false
        track.swipeDownSlowly()
        while (clears == 0) compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(50)
        track.assertDoesNotExist()

        compose.runOnUiThread { player = testPlayer }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        assertThat(track.getBoundsInRoot()).isEqualTo(rest)
    }
}
