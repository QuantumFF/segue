package com.quantumff.segue.core.designsystem.advanced

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.AdvancedOptions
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

    private var trustSelfSigned by mutableStateOf(false)

    private val trustSwitch get() = compose.onNode(isToggleable() and hasText("Trust self-signed certificate"))

    private val legacySwitch get() = compose.onNode(isToggleable() and hasText("Use legacy authentication"))

    @Test
    fun `the legacy authentication row is one switch`() {
        setEditor()

        legacySwitch.assertIsOff()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .performClick()

        legacySwitch.assertIsOn()
        assertThat(options).isEqualTo(AdvancedOptions(legacyAuth = true))
    }

    @Test
    fun `the switch carries the warning about the reversible password`() {
        setEditor()

        legacySwitch.assert(hasText(reversible))
        compose.onNode(hasText(exposed), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `an http address gets the stronger warning`() {
        address = "  HTTP://music.local:4533"
        setEditor()

        legacySwitch.assert(hasText(exposed))
        compose.onNode(hasText(reversible), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `the trust switch explains the flow and is not an option of the account`() {
        setEditor()

        trustSwitch.assertIsOff()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assert(
                hasText(
                    "If the server's certificate isn't trusted, Segue shows its fingerprint. " +
                        "Check it, then trust that one certificate.",
                ),
            )
            .performClick()

        trustSwitch.assertIsOn()
        assertThat(trustSelfSigned).isTrue()
        assertThat(options).isEqualTo(AdvancedOptions())
    }

    private fun setEditor() {
        compose.setContent {
            SegueTheme {
                AdvancedOptionsEditor(
                    options = options,
                    onOptionsChange = { options = it },
                    serverAddress = address,
                    trustSelfSigned = trustSelfSigned,
                    onTrustSelfSignedChange = { trustSelfSigned = it },
                )
            }
        }
    }
}
