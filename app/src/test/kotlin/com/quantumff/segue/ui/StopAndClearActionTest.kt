package com.quantumff.segue.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.RemoteQueueOffer
import com.quantumff.segue.playback.ShellPlayerActions
import com.quantumff.segue.playback.ShellPlayerState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which player surfaces of the shell offer screen readers "Stop and clear queue". */
@RunWith(RobolectricTestRunner::class)
class StopAndClearActionTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var clears = 0
    private val offer = RemoteQueueOffer("Feishin", trackCount = 12, currentTitle = "Nude")
    private val hasStopAndClear = SemanticsMatcher("has the custom action Stop and clear queue") { node ->
        node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().any { it.label == "Stop and clear queue" }
    }

    private fun setShell(layout: ShellLayout, player: ShellPlayerState) {
        val actions = ShellPlayerActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, onStopAndClear = { clears++ })
        compose.setContent {
            SegueTheme { TestShell(rememberSegueAppState(shellLayout = layout), player, playerActions = actions) }
        }
    }

    @Test
    fun `the mini player stops and clears the queue`() {
        setShell(ShellLayout.Compact, testPlayer)

        val node = compose.onNode(hasStopAndClear and hasText(TEST_TRACK)).fetchSemanticsNode()
        val action = node.config[SemanticsActions.CustomActions].single { it.label == "Stop and clear queue" }
        compose.runOnUiThread { assertThat(action.action()).isTrue() }

        assertThat(clears).isEqualTo(1)
    }

    @Test
    fun `the player bar does not offer it`() {
        setShell(ShellLayout.Expanded, testPlayer)

        compose.onNode(hasStopAndClear).assertDoesNotExist()
    }

    @Test
    fun `the continue bar does not offer it`() {
        setShell(ShellLayout.Compact, ShellPlayerState(remoteOffer = offer))

        compose.onNode(hasStopAndClear).assertDoesNotExist()
    }
}
