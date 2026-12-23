package com.quantumff.segue.core.designsystem.advanced

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.PinnedCertificate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AdvancedOptionsEditorTest {
    @get:Rule
    val compose = createComposeRule()

    private var options by mutableStateOf(AdvancedOptions())
    private var address by mutableStateOf("https://music.example.com")

    private val reversible = "Your password is sent in a reversible form. HTTPS is strongly recommended."
    private val exposed = "This address uses http://, so anyone on the network can read your password."

    private val legacySwitch get() = compose.onNode(isToggleable() and hasText("Use legacy authentication"))

    @Test
    fun `an http address gets the stronger warning`() {
        address = "  HTTP://music.local:4533"
        setEditor()

        legacySwitch.assert(hasText(exposed))
        compose.onNode(hasText(reversible), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `a pinned certificate is shown, and can be dropped`() {
        val pin = PinnedCertificate("key", "CN=music.home", "CN=home CA", 1_805_112_000_000, "a1b2")
        options = AdvancedOptions(pinnedCertificate = pin, legacyAuth = true)
        setEditor()

        compose.onNode(hasText("Pinned certificate")).assertExists()
        compose.onNode(hasText("CN=music.home"), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("A1:B2"), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("Stop trusting this certificate")).performClick()

        assertThat(options).isEqualTo(AdvancedOptions(legacyAuth = true))
        compose.onNode(hasText("Pinned certificate")).assertDoesNotExist()
    }

    private fun setEditor() {
        compose.setContent {
            SegueTheme {
                AdvancedOptionsEditor(
                    options = options,
                    onOptionsChange = { options = it },
                    serverAddress = address,
                    trustSelfSigned = false,
                    onTrustSelfSignedChange = {},
                )
            }
        }
    }
}
