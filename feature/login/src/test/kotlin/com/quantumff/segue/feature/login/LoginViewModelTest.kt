package com.quantumff.segue.feature.login

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.CustomHeader
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.repository.FakeServerRepository
import java.io.IOException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlinx.collections.immutable.toImmutableList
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
