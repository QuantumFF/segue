package com.quantumff.segue.feature.login

import android.view.View
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.CustomHeader
import com.quantumff.segue.core.model.PinnedCertificate
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class LoginSemanticsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun fieldsDeclareAutofillContentTypes() {
        setLogin(LoginUiState())

        assertThat(contentHints("Server address")).contains("url")
        assertThat(contentHints("Username")).contains(View.AUTOFILL_HINT_USERNAME)
        assertThat(contentHints("Password")).contains(View.AUTOFILL_HINT_PASSWORD)
    }

    @Test
    fun wrongCredentialsMoveFocusToPassword() {
        val state = mutableStateOf(LoginUiState(step = LoginStep.Checking))
        setLogin(state)

        state.value = LoginUiState(error = LoginError.WrongCredentials)

        compose.onNode(field("Password")).assertIsFocused()
    }

    @Test
    fun aRepeatedErrorMovesFocusBackAndIsAnnouncedAgain() {
        val state = mutableStateOf(LoginUiState())
        setLogin(state)
        state.value = LoginUiState(error = LoginError.MissingUrl, failedAttempts = 1)
        val firstError = errorNode("Enter your server address")
        compose.onNode(field("Username")).performSemanticsAction(SemanticsActions.RequestFocus)

        // Connect again with the address still blank: the same error.
        state.value = LoginUiState(error = LoginError.MissingUrl, failedAttempts = 2)

        compose.onNode(field("Server address")).assertIsFocused()
        // A new live region node, so screen readers read it again as they did the first time.
        assertThat(errorNode("Enter your server address")).isNotEqualTo(firstError)
    }

    @Test
    fun aRefusedCertificateOffersItsReviewWithoutTakingFocus() {
        setLogin(
            LoginUiState(
                error = LoginError.UntrustedCertificate,
                certificate = PinnedCertificate("key", "CN=music", "CN=music", 0, "whole"),
                failedAttempts = 1,
            ),
        )

        errorNode("Secure connection failed. The server's certificate is not trusted.")
        compose.onNode(hasText("Review certificate") and hasClickAction()).assertExists()
        // No focus, so no keyboard over the button.
        compose.onNode(field("Server address")).assertIsNotFocused()
    }

    @Test
    fun aHeaderErrorOpensAdvancedAndSaysWhyConnectingStopped() {
        val state = mutableStateOf(LoginUiState())
        setLogin(state)

        state.value = LoginUiState(
            error = LoginError.InvalidHeaders,
            failedAttempts = 1,
            advanced = AdvancedOptions(customHeaders = persistentListOf(CustomHeader("Host", "x"))),
        )

        errorNode("Fix the custom headers to connect")
        compose.onNodeWithText("Segue or the network sets this header, so you can't add it").assertExists()
        compose.onNode(field("Server address")).assertIsNotFocused()
    }

    /** The id of the live region showing [message]. */
    private fun errorNode(message: String): Int = compose.onNode(
        hasText(message) and SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite),
        useUnmergedTree = true,
    ).fetchSemanticsNode().id

    private fun field(label: String) = hasText(label) and hasSetTextAction()

    /** The autofill hints a password manager reads from the field labelled [label]. */
    private fun contentHints(label: String): List<String> {
        val node = compose.onNode(field(label)).fetchSemanticsNode()
        val type = node.config.getOrNull(SemanticsProperties.ContentType) ?: return emptyList()
        // Compose keeps `ContentType.contentHints` internal; its JVM getter is public.
        val hints = Class.forName("androidx.compose.ui.autofill.ContentType_androidKt")
            .getMethod("getContentHints", ContentType::class.java)
            .invoke(null, type) as Array<*>
        return hints.map { it.toString() }
    }

    private fun setLogin(state: LoginUiState) = setLogin(mutableStateOf(state))

    private fun setLogin(state: State<LoginUiState>) {
        compose.setContent {
            SegueTheme { Login(state.value) }
        }
    }

    @Composable
    private fun Login(state: LoginUiState) {
        LoginScreen(
            uiState = state,
            serverUrl = TextFieldState(),
            username = TextFieldState(),
            password = TextFieldState(),
            onConnectClick = {},
            onBackClick = {},
            onAdvancedChange = {},
            onTrustSelfSignedChange = {},
            onReviewCertificateClick = {},
        )
    }
}
