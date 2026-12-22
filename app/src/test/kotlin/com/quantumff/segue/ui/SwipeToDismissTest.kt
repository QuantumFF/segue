package com.quantumff.segue.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.RemoteQueueOffer
import com.quantumff.segue.playback.ShellPlayerActions
import com.quantumff.segue.playback.ShellPlayerState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Swiping the shell's player surfaces down, and what is left on screen after it and after Undo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SwipeToDismissTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var clears = 0
    private var player by mutableStateOf(testPlayer)
    private val offer = RemoteQueueOffer("Feishin", trackCount = 12, currentTitle = "Nude")

    private val track get() = compose.onNodeWithText(TEST_TRACK, useUnmergedTree = true)
    private val banner get() = compose.onNodeWithText("Continue from Feishin")

    private fun setShell(layout: ShellLayout, start: ShellPlayerState = testPlayer, reduceMotion: Boolean = false) {
        player = start
        val clear = {
            clears++
            player = ShellPlayerState(remoteOffer = player.remoteOffer)
        }
        val actions = ShellPlayerActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, onStopAndClear = clear)
        compose.setContent {
            SegueTheme {
                CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
                    TestShell(rememberSegueAppState(shellLayout = layout), player, playerActions = actions)
                }
            }
        }
    }

    private fun SemanticsNodeInteraction.swipeDownSlowly() = performTouchInput {
        down(center)
        repeat(10) { moveBy(Offset(0f, 8.dp.toPx()), delayMillis = 50) }
        up()
    }

    private fun SemanticsNodeInteraction.top(): Dp = getBoundsInRoot().top

    @Test
    fun `a dismissed mini player is gone, and Undo brings it back at rest`() {
        setShell(ShellLayout.Compact)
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
        setShell(ShellLayout.Compact)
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

    @Test
    fun `the continue bar glides into the dismissed mini player's place`() {
        setShell(ShellLayout.Compact, testPlayer.copy(remoteOffer = offer))
        val before = banner.top()
        compose.mainClock.autoAdvance = false

        track.swipeDownSlowly()
        while (clears == 0) compose.mainClock.advanceTimeByFrame()
        assertThat(banner.top()).isEqualTo(before)
        compose.mainClock.advanceTimeBy(60)

        assertThat(banner.top()).isGreaterThan(before)
        assertThat(banner.top()).isLessThan(before + 64.dp)
        compose.mainClock.advanceTimeBy(500)
        assertThat((banner.top() - before).value).isWithin(1f).of(64f)
    }

    @Test
    fun `with reduce motion, Undo fades the mini player in without moving it`() {
        setShell(ShellLayout.Compact, testPlayer.copy(remoteOffer = offer), reduceMotion = true)
        val rest = track.getBoundsInRoot()
        val bannerRest = banner.top()
        track.swipeDownSlowly()
        compose.waitForIdle()
        track.assertDoesNotExist()
        compose.mainClock.autoAdvance = false

        compose.runOnUiThread {
            player = testPlayer.copy(remoteOffer = offer)
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeBy(80)

        assertThat(track.getBoundsInRoot()).isEqualTo(rest)
        assertThat(banner.top()).isEqualTo(bannerRest)
    }

    @Test
    fun `the screen shows where the medium layout's mini player was swiped from`() {
        setShell(ShellLayout.Medium)
        val slotTop = compose.onRoot().getBoundsInRoot().bottom - 64.dp
        assertThat(colorAt(slotTop + 8.dp)).isNotEqualTo(colorAt(slotTop - 8.dp))

        track.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, 5.dp.toPx()), delayMillis = 50) }
        }
        compose.waitForIdle()

        assertThat(colorAt(slotTop + 8.dp)).isEqualTo(colorAt(slotTop - 8.dp))
    }

    @Test
    fun `the continue bar does not react to a swipe down`() {
        setShell(ShellLayout.Compact, testPlayer.copy(remoteOffer = offer))
        val rest = banner.getBoundsInRoot()

        banner.swipeDownSlowly()
        compose.waitForIdle()

        assertThat(clears).isEqualTo(0)
        assertThat(banner.getBoundsInRoot()).isEqualTo(rest)
    }

    @Test
    fun `the expanded player bar does not react to a swipe down`() {
        setShell(ShellLayout.Expanded)
        val rest = track.getBoundsInRoot()

        track.swipeDownSlowly()
        compose.waitForIdle()

        assertThat(clears).isEqualTo(0)
        assertThat(track.getBoundsInRoot()).isEqualTo(rest)
    }

    /** The color at [y] down the window's right edge, clear of any text. */
    private fun colorAt(y: Dp): Int {
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        return image.getPixel(image.width - 3, (y.value * compose.density.density).toInt())
    }
}
