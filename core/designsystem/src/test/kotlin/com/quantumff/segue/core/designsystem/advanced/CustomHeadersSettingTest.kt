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
import androidx.compose.ui.test.assert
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
    fun `removing a header keeps the others`() {
        options = twoHeaders()
        setEditor()

        click(hasContentDescription("Remove header X-One"))

        assertThat(options.customHeaders).containsExactly(CustomHeader("X-Two", "second"))
        names.assertCountEquals(1)
    }

    @Test
    fun `values are hidden until revealed, each on its own`() {
        options = twoHeaders()
        setEditor()
        assertThat(shown(0)).isEqualTo("•••••")
        assertThat(shown(1)).isEqualTo("••••••")
        values[0].assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))

        click(hasContentDescription("Show value of X-One"))

        assertThat(shown(0)).isEqualTo("first")
        assertThat(shown(1)).isEqualTo("••••••")

        click(hasContentDescription("Hide value of X-One"))
        assertThat(shown(0)).isEqualTo("•••••")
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

    @Test
    fun `a bad name or value says why under its field`() {
        options = AdvancedOptions(
            customHeaders = persistentListOf(
                CustomHeader("X Token", "v"),
                CustomHeader("Host", "v"),
                CustomHeader("", "v"),
                CustomHeader("X-Ok", "é"),
            ),
        )
        setEditor()

        names[0].assert(hasText("Use letters, digits and symbols like - or _, with no spaces or colons"))
        names[1].assert(hasText("Segue or the network sets this header, so you can't add it"))
        names[2].assert(hasText("Enter a header name"))
        values[3].assert(hasText("Use plain English letters, digits and symbols on one line"))
    }

    @Test
    fun `a new empty row shows no error`() {
        setEditor()

        click(hasText("Add header"))

        compose.onNode(hasText("Enter a header name")).assertDoesNotExist()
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
