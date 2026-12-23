package com.quantumff.segue.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.playback.ShellPlayerActions
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The mini player offers screen readers "Stop and clear queue". */
@RunWith(RobolectricTestRunner::class)
class StopAndClearActionTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var clears = 0
    private val hasStopAndClear = SemanticsMatcher("has the custom action Stop and clear queue") { node ->
        node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().any { it.label == "Stop and clear queue" }
    }

    private fun setShell() {
        val actions = ShellPlayerActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, onStopAndClear = { clears++ })
        compose.setContent {
            SegueTheme { TestShell(rememberSegueAppState(shellLayout = ShellLayout.Compact), playerActions = actions) }
        }
    }

    @Test
    fun `the mini player stops and clears the queue`() {
        setShell()

        val node = compose.onNode(hasStopAndClear and hasText(TEST_TRACK)).fetchSemanticsNode()
        val action = node.config[SemanticsActions.CustomActions].single { it.label == "Stop and clear queue" }
        compose.runOnUiThread { assertThat(action.action()).isTrue() }

        assertThat(clears).isEqualTo(1)
    }
}
