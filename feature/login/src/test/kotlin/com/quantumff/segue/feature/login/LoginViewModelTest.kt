package com.quantumff.segue.feature.login

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.CustomHeader
import com.quantumff.segue.core.model.PinnedCertificate
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.repository.FakeServerRepository
import java.io.IOException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class LoginViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val servers = FakeServerRepository()

    private fun viewModel(canGoBack: Boolean = false) =
        LoginViewModel(SavedStateHandle(mapOf(LoginViewModel.KEY_CAN_GO_BACK to canGoBack)), servers)

    @Test
    fun blankAddressIsRejectedWithoutCallingTheServer() = runTest {
        val viewModel = viewModel()
        viewModel.uiState.test {
            skipItems(1)
            viewModel.connect(" ", "demo", "demo")
            assertThat(awaitItem().error).isEqualTo(LoginError.MissingUrl)
        }
        assertThat(servers.signIns).isEmpty()
    }

    @Test
    fun connectingAgainWithTheAddressStillBlankIsANewFailure() = runTest {
        val viewModel = viewModel()
        viewModel.uiState.test {
            skipItems(1)
            viewModel.connect(" ", "demo", "demo")
            val first = awaitItem()
            viewModel.connect(" ", "demo", "demo")
            val second = awaitItem()
            assertThat(second.error).isEqualTo(LoginError.MissingUrl)
            assertThat(second).isNotEqualTo(first)
        }
    }

    @Test
    fun blankUsernameIsRejected() = runTest {
        val viewModel = viewModel()
        viewModel.uiState.test {
            skipItems(1)
            viewModel.connect("demo.navidrome.org", "", "demo")
            val state = awaitItem()
            assertThat(state.error).isEqualTo(LoginError.MissingUsername)
            assertThat(state.error?.field).isEqualTo(LoginField.Username)
        }
    }

    @Test
    fun successLeavesForHomeWithoutASyncStep() = runTest {
        val viewModel = viewModel()
        viewModel.uiState.test {
            assertThat(awaitItem().step).isEqualTo(LoginStep.Form)
            viewModel.connect("https://demo.navidrome.org", "demo", "demo")

            val steps = mutableListOf<LoginStep>()
            do steps += awaitItem().step while (steps.last() != LoginStep.Finished)
            // Checking, then straight out: the first sync shows on Home instead.
            assertThat(steps).containsExactly(LoginStep.Checking, LoginStep.Finished).inOrder()
        }
        assertThat(servers.signIns.single()).isEqualTo(Triple("https://demo.navidrome.org", "demo", "demo"))
    }

    @Test
    fun wrongPasswordShowsUnderThePasswordField() = assertErrorFor(
        RemoteException.AuthFailed(IOException("Wrong username or password")),
        LoginError.WrongCredentials,
    ) { assertThat(it.error?.field).isEqualTo(LoginField.Password) }

    @Test
    fun theLegacyAuthenticationSwitchReachesTheSignIn() = runTest {
        val viewModel = viewModel()

        viewModel.setAdvancedOptions(AdvancedOptions(legacyAuth = true))
        viewModel.connect("demo.navidrome.org", "demo", "demo")
        advanceUntilIdle()

        assertThat(servers.signInOptions.single()).isEqualTo(AdvancedOptions(legacyAuth = true))
    }

    @Test
    fun legacyAuthenticationIsStillOnAfterTheProcessIsRecreated() = runTest {
        val savedState = SavedStateHandle()
        LoginViewModel(savedState, servers).setAdvancedOptions(AdvancedOptions(legacyAuth = true))

        val restored = LoginViewModel(savedState, servers)

        assertThat(restored.uiState.value.advanced.legacyAuth).isTrue()
    }

    @Test
    fun aServerThatCannotCheckTokensPointsAtLegacyAuthentication() = assertErrorFor(
        RemoteException.AuthFailed(IOException("41"), tokenAuthUnsupported = true),
        LoginError.TokenAuthUnsupported,
    )

    @Test
    fun withLegacyAuthenticationOnARefusalShowsTheServersMessage() = runTest {
        servers.signInError =
            RemoteException.AuthFailed(IOException("Subsonic error 42"), tokenAuthUnsupported = true)
        val viewModel = viewModel()
        viewModel.setAdvancedOptions(AdvancedOptions(legacyAuth = true))

        viewModel.connect("demo.navidrome.org", "demo", "demo")
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.error).isEqualTo(LoginError.ServerError)
    }

    @Test
    fun changingAnOptionClearsTheError() = runTest {
        val viewModel = viewModel()
        viewModel.connect(" ", "demo", "demo")

        viewModel.setAdvancedOptions(AdvancedOptions(legacyAuth = true))

        assertThat(viewModel.uiState.value.error).isNull()
    }

    @Test
    fun aBadHeaderBlocksConnecting() = runTest {
        val viewModel = viewModel()
        viewModel.setAdvancedOptions(headers(CustomHeader("Host", "elsewhere")))

        viewModel.connect("demo.navidrome.org", "demo", "demo")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.error).isEqualTo(LoginError.InvalidHeaders)
        assertThat(state.step).isEqualTo(LoginStep.Form)
        assertThat(state.failedAttempts).isEqualTo(1)
        assertThat(servers.signIns).isEmpty()
    }

    @Test
    fun validHeadersReachTheSignInWithoutEmptyRows() = runTest {
        val viewModel = viewModel()
        viewModel.setAdvancedOptions(headers(CustomHeader("X-Token ", "t0ken"), CustomHeader("", "")))

        viewModel.connect("demo.navidrome.org", "demo", "demo")
        advanceUntilIdle()

        assertThat(servers.signInOptions.single()).isEqualTo(headers(CustomHeader("X-Token", "t0ken")))
    }

    @Test
    fun headersAreNeverWrittenToSavedState() = runTest {
        val savedState = SavedStateHandle()

        LoginViewModel(savedState, servers).setAdvancedOptions(headers(CustomHeader("X-Token", "t0ken")))

        assertThat(savedState.keys().map { savedState.get<Any>(it).toString() }.joinToString()).doesNotContain("t0ken")
    }

    private fun headers(vararg headers: CustomHeader) =
        AdvancedOptions(customHeaders = headers.toList().toImmutableList())

    @Test
    fun unknownHostReadsAsServerNotFound() = assertErrorFor(
        RemoteException.Unreachable(IOException(UnknownHostException("nope.example"))),
        LoginError.ServerNotFound,
    )

    @Test
    fun certificateFailureReadsAsTls() = assertErrorFor(
        RemoteException.Unreachable(IOException(SSLHandshakeException("PKIX path building failed"))),
        LoginError.Tls,
    )

    @Test
    fun http404ReadsAsNotASubsonicServer() = assertErrorFor(
        RemoteException.Unreachable(IOException("HTTP 404"), httpCode = 404),
        LoginError.NotSubsonic,
    ) { assertThat(it.errorDetail).isEqualTo("HTTP 404") }

    @Test
    fun timeoutReadsAsUnreachable() = assertErrorFor(
        RemoteException.Unreachable(IOException("timeout")),
        LoginError.Unreachable,
    )

    @Test
    fun malformedAddressReadsAsInvalidUrl() = assertErrorFor(
        IllegalArgumentException("Not a valid server address"),
        LoginError.InvalidUrl,
    )

    @Test
    fun editingAFieldClearsTheError() = runTest {
        servers.signInError = RemoteException.Unreachable(IOException("timeout"))
        val viewModel = viewModel()
        viewModel.uiState.test {
            skipItems(1)
            viewModel.connect("demo.navidrome.org", "demo", "demo")
            var state = awaitItem()
            while (state.error == null) state = awaitItem()

            viewModel.clearError()
            assertThat(awaitItem().error).isNull()
        }
    }

    @Test
    fun canGoBackComesFromTheRoute() = runTest {
        viewModel(canGoBack = true).uiState.test {
            assertThat(awaitItem().canGoBack).isTrue()
        }
    }

    @Test
    fun anUntrustedCertificateShowsUnderTheAddressAndCanBeReviewed() = runTest {
        servers.signInError = untrusted()
        val viewModel = viewModel()

        viewModel.connect("music.example.com", "demo", "demo")
        advanceUntilIdle()

        val failed = viewModel.uiState.value
        assertThat(failed.error).isEqualTo(LoginError.UntrustedCertificate)
        assertThat(failed.error?.field).isEqualTo(LoginField.Url)
        assertThat(failed.certificate).isEqualTo(certificate)
        assertThat(failed.reviewingCertificate).isFalse()

        viewModel.reviewCertificate()

        assertThat(viewModel.uiState.value.reviewingCertificate).isTrue()
    }

    @Test
    fun withTrustSelfSignedOnTheReviewOpensByItself() = runTest {
        servers.signInError = untrusted()
        val viewModel = viewModel()
        viewModel.setTrustSelfSigned(true)

        viewModel.connect("music.example.com", "demo", "demo")
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.reviewingCertificate).isTrue()
    }

    @Test
    fun turningTrustSelfSignedOnReviewsTheCertificateThatJustFailed() = runTest {
        servers.signInError = untrusted()
        val viewModel = viewModel()
        viewModel.connect("music.example.com", "demo", "demo")
        advanceUntilIdle()

        viewModel.setTrustSelfSigned(true)

        assertThat(viewModel.uiState.value.reviewingCertificate).isTrue()
        assertThat(viewModel.uiState.value.error).isEqualTo(LoginError.UntrustedCertificate)
    }

    @Test
    fun acceptingPinsTheCertificateAndRetries() = runTest {
        servers.signInError = untrusted()
        val viewModel = viewModel()
        viewModel.connect("music.example.com", "demo", "secret")
        advanceUntilIdle()
        viewModel.reviewCertificate()
        servers.signInError = null

        viewModel.trustCertificate()
        advanceUntilIdle()

        assertThat(servers.signIns.last()).isEqualTo(Triple("music.example.com", "demo", "secret"))
        assertThat(servers.signInOptions.map { it.pinnedCertificate }).containsExactly(null, certificate).inOrder()
        assertThat(viewModel.uiState.value.step).isEqualTo(LoginStep.Finished)
        assertThat(viewModel.uiState.value.reviewingCertificate).isFalse()
    }

    @Test
    fun dismissingTheReviewNeitherPinsNorRetries() = runTest {
        servers.signInError = untrusted()
        val viewModel = viewModel()
        viewModel.connect("music.example.com", "demo", "demo")
        advanceUntilIdle()
        viewModel.reviewCertificate()

        viewModel.dismissCertificate()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.reviewingCertificate).isFalse()
        assertThat(state.advanced.pinnedCertificate).isNull()
        // The error and its "Review certificate" stay.
        assertThat(state.certificate).isEqualTo(certificate)
        assertThat(servers.signIns).hasSize(1)
    }

    @Test
    fun aPinIsKeptForItsHostWhateverElseChanges() = runTest {
        val viewModel = viewModelThatTrusted("music.example.com")

        viewModel.connect("https://Music.example.com/navidrome", "demo", "demo")
        advanceUntilIdle()

        assertThat(servers.signInOptions.last().pinnedCertificate).isEqualTo(certificate)
    }

    @Test
    fun changingTheHostDropsThePin() = runTest {
        val viewModel = viewModelThatTrusted("music.example.com")

        viewModel.connect("other.example.com", "demo", "demo")
        advanceUntilIdle()

        assertThat(servers.signInOptions.last().pinnedCertificate).isNull()
        assertThat(viewModel.uiState.value.advanced.pinnedCertificate).isNull()
    }

    @Test
    fun turningTrustSelfSignedOffDropsThePin() = runTest {
        val viewModel = viewModelThatTrusted("music.example.com")
        assertThat(viewModel.uiState.value.trustSelfSigned).isTrue()

        viewModel.setTrustSelfSigned(false)

        assertThat(viewModel.uiState.value.advanced.pinnedCertificate).isNull()
    }

    @Test
    fun aChangedCertificateHasItsOwnError() = assertErrorFor(
        untrusted(changed = true),
        LoginError.CertificateChanged,
    ) { assertThat(it.certificate).isEqualTo(certificate) }

    @Test
    fun editingAFieldDropsTheRefusedCertificate() = runTest {
        servers.signInError = untrusted()
        val viewModel = viewModel()
        viewModel.connect("music.example.com", "demo", "demo")
        advanceUntilIdle()

        viewModel.clearError()

        assertThat(viewModel.uiState.value.certificate).isNull()
    }

    @Test
    fun theTrustSwitchIsStillOnAfterTheProcessIsRecreated() {
        val savedState = SavedStateHandle()
        LoginViewModel(savedState, servers).setTrustSelfSigned(true)

        assertThat(LoginViewModel(savedState, servers).uiState.value.trustSelfSigned).isTrue()
    }

    private val certificate = PinnedCertificate("key", "CN=music", "CN=music", 0, "whole")

    private fun untrusted(changed: Boolean = false) =
        RemoteException.UntrustedCertificate(certificate, changed, IOException(SSLHandshakeException("no")))

    /** Signed in at [address] after trusting its certificate, and back on the form. */
    private fun TestScope.viewModelThatTrusted(address: String): LoginViewModel {
        val viewModel = viewModel()
        servers.signInError = untrusted()
        viewModel.connect(address, "demo", "demo")
        advanceUntilIdle()
        // The retry fails on the password, so the form is still there to edit.
        servers.signInError = RemoteException.AuthFailed(IOException("40"))
        viewModel.trustCertificate()
        advanceUntilIdle()
        return viewModel
    }

    private fun assertErrorFor(error: Throwable, expected: LoginError, extra: (LoginUiState) -> Unit = {}) = runTest {
        servers.signInError = error
        val viewModel = viewModel()
        viewModel.uiState.test {
            skipItems(1)
            viewModel.connect("demo.navidrome.org", "demo", "demo")
            var state = awaitItem()
            while (state.error == null) state = awaitItem()
            assertThat(state.error).isEqualTo(expected)
            assertThat(state.step).isEqualTo(LoginStep.Form)
            extra(state)
        }
    }
}
