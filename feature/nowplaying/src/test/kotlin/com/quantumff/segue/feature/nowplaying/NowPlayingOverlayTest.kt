package com.quantumff.segue.feature.nowplaying

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Each opening of Now Playing starts as asked, even one that interrupts its slide down. */
@RunWith(RobolectricTestRunner::class)
class NowPlayingOverlayTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `reopening while it slides down opens on the panel asked for`() {
        var visible by mutableStateOf(true)
        var opening by mutableIntStateOf(1)
        var start by mutableStateOf(NowPlayingStart(panel = NowPlayingPanel.Lyrics))
        compose.setContent {
            SegueTheme {
                NowPlayingOverlay(visible = visible, opening = opening) {
                    // Like Now Playing: the start is read once, when the screen is first shown.
                    val panel = rememberSaveable { start.panel?.name ?: "none" }
                    Text("Showing $panel")
                }
            }
        }
        compose.onNodeWithText("Showing Lyrics").assertExists()

        compose.mainClock.autoAdvance = false
        visible = false
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Showing Lyrics").assertExists() // Still sliding down.

        start = NowPlayingStart(openMenu = true)
        opening = 2
        visible = true
        compose.mainClock.autoAdvance = true

        compose.onNodeWithText("Showing none").assertExists()
    }

    @Test
    fun `a pull past a fifth of the height, or a fling, opens and a fling back down does not`() {
        assertThat(opensNowPlaying(openFraction = 0.2f, upPxPerSecond = 0f, flingPx = 1000f)).isTrue()
        assertThat(opensNowPlaying(openFraction = 0.19f, upPxPerSecond = 0f, flingPx = 1000f)).isFalse()
        assertThat(opensNowPlaying(openFraction = 0.05f, upPxPerSecond = 1200f, flingPx = 1000f)).isTrue()
        assertThat(opensNowPlaying(openFraction = 0.8f, upPxPerSecond = -1200f, flingPx = 1000f)).isFalse()
    }

    @Test
    fun `a pull shows Now Playing under the finger, then opens it or falls back`() {
        var visible by mutableStateOf(false)
        lateinit var pull: NowPlayingPull
        compose.setContent {
            SegueTheme {
                pull = rememberNowPlayingPull(open = false, onOpen = { visible = true })
                NowPlayingOverlay(visible = visible, opening = 1, pull = pull) { Text("Now Playing") }
            }
        }
        compose.onNodeWithText("Now Playing").assertDoesNotExist()

        fun pullTo(fraction: Float) = compose.runOnIdle {
            pull.start()
            pull.dragBy(pull.heightPx * fraction)
        }
        pullTo(0.1f)
        compose.onNodeWithText("Now Playing").assertExists()
        compose.runOnIdle { pull.release(0f) }
        compose.onNodeWithText("Now Playing").assertDoesNotExist()
        assertThat(visible).isFalse()

        pullTo(0.5f)
        compose.runOnIdle { pull.release(0f) }
        compose.onNodeWithText("Now Playing").assertExists()
        assertThat(visible).isTrue()
        assertThat(pull.openFraction).isWithin(0.001f).of(1f)
    }

    @Test
    fun `the shell is covered only while Now Playing rests fully open`() {
        var visible by mutableStateOf(false)
        lateinit var pull: NowPlayingPull
        lateinit var dismiss: DismissMotion
        compose.setContent {
            SegueTheme {
                pull = rememberNowPlayingPull(open = visible)
                NowPlayingOverlay(visible = visible, opening = 1, pull = pull) { dismiss = it }
            }
        }
        compose.runOnIdle { assertThat(pull.coversShell).isFalse() }

        compose.mainClock.autoAdvance = false
        visible = true
        compose.mainClock.advanceTimeBy(100)
        assertThat(pull.coversShell).isFalse()
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { assertThat(pull.coversShell).isTrue() }

        // A drag down, then the back gesture: either shows the shell from its first pixel.
        compose.runOnIdle {
            runBlocking { dismiss.drag.snapTo(1f) }
            assertThat(pull.coversShell).isFalse()
            runBlocking { dismiss.drag.snapTo(0f) }
            assertThat(pull.coversShell).isTrue()
            runBlocking { dismiss.back.snapTo(0.01f) }
            assertThat(pull.coversShell).isFalse()
            runBlocking { dismiss.back.snapTo(0f) }
        }

        visible = false
        compose.runOnIdle { assertThat(pull.coversShell).isFalse() }
    }
}
