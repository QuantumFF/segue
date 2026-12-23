package com.quantumff.segue.core.designsystem.advanced

import android.view.View
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.CustomHeader
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CustomHeadersSettingTest {
    @get:Rule
    val compose = createComposeRule()

    private var options by mutableStateOf(AdvancedOptions())

    private val names get() = compose.onAllNodes(hasSetTextAction() and hasText("Header name"))
    private val values get() = compose.onAllNodes(hasSetTextAction() and hasText("Value"))

    @Test
    fun `a header can be added and edited`() {
        setEditor()
        names.assertCountEquals(0)

        click(hasText("Add header"))
        names[0].performScrollTo().performTextReplacement("X-Token")
        values[0].performScrollTo().performTextReplacement("t0ken")

        assertThat(options.customHeaders).containsExactly(CustomHeader("X-Token", "t0ken"))
    }

    @Test
    fun `a hidden value is not in what accessibility services are handed`() {
        options = twoHeaders()
        lateinit var view: View
        setEditor { view = LocalView.current }
        val id = values[0].fetchSemanticsNode().id

        val info = compose.runOnIdle { view.accessibilityNodeProvider.createAccessibilityNodeInfo(id)!! }

        assertThat(info.isPassword).isTrue()
        assertThat(info.text.toString()).isEqualTo("•••••")
        assertThat(info.toString()).doesNotContain("first")
    }

    @Test
    fun `removing a header never leaves the next one's value revealed`() {
        options = twoHeaders()
        setEditor()
        click(hasContentDescription("Show value of X-One"))

        click(hasContentDescription("Remove header X-One"))

        assertThat(shown(0)).isEqualTo("••••••")
    }

    private fun twoHeaders() = AdvancedOptions(
        customHeaders = persistentListOf(CustomHeader("X-One", "first"), CustomHeader("X-Two", "second")),
    )

    private fun click(matcher: SemanticsMatcher) {
        compose.onNode(matcher).performScrollTo().performClick()
    }

    /** What the value field draws, and what a screen reader can read from it. */
    private fun shown(index: Int): String? =
        values[index].fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun setEditor(probe: @Composable () -> Unit = {}) {
        compose.setContent {
            probe()
            SegueTheme {
                AdvancedOptionsEditor(
                    options = options,
                    onOptionsChange = { options = it },
                    serverAddress = "https://music.example.com",
                    trustSelfSigned = false,
                    onTrustSelfSignedChange = {},
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            }
        }
    }
}
