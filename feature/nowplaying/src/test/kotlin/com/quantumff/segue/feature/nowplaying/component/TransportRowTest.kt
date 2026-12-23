package com.quantumff.segue.feature.nowplaying.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.RepeatMode
import com.quantumff.segue.core.model.SleepTimer
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TransportRowTest {
    @get:Rule
    val compose = createComposeRule()

    private var repeatMode by mutableStateOf(RepeatMode.Off)
    private var sleepTimer by mutableStateOf<SleepTimer?>(null)
    private var sleepTimerClicks = 0

    @Test
    fun `repeat is named Repeat and announces its mode`() {
        show()

        listOf(RepeatMode.Off to "Off", RepeatMode.All to "All", RepeatMode.One to "One").forEach { (mode, state) ->
            repeatMode = mode
            compose.waitForIdle()
            compose.onNode(hasContentDescription("Repeat"))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state))
        }
    }

    @Test
    fun `the sleep timer balances repeat, announces what it is set to and opens its sheet`() {
        show()
        val button = compose.onNodeWithContentDescription("Sleep timer")
        button.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Off"))

        sleepTimer = SleepTimer.EndOfTrack
        compose.waitForIdle()
        button.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "End of song")).performClick()

        assertThat(sleepTimerClicks).isEqualTo(1)
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val repeat = compose.onNodeWithContentDescription("Repeat").getUnclippedBoundsInRoot()
        val bounds = button.getUnclippedBoundsInRoot()
        assertThat((bounds.left - root.left).value).isWithin(1f).of((root.right - repeat.right).value)
    }

    private fun show() = compose.setContent {
        SegueTheme {
            TransportRow(
                isPlaying = false,
                isBuffering = false,
                repeatMode = repeatMode,
                onPreviousClick = {},
                onPlayPauseClick = {},
                onNextClick = {},
                onRepeatClick = {},
                sleepTimer = sleepTimer,
                onSleepTimerClick = { sleepTimerClicks++ },
            )
        }
    }
}
