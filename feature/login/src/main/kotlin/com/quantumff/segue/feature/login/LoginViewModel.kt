package com.quantumff.segue.feature.login

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.repository.ServerRepository
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.PinnedCertificate
import com.quantumff.segue.core.model.hasHeaderErrors
import com.quantumff.segue.core.model.withoutBlankHeaders
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URI
import java.net.URISyntaxException
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where the login flow is. */
enum class LoginStep {
    /** Entering the server address and credentials. */
    Form,

    /** `ping` and extension detection are running. */
    Checking,

    /** Signed in: leave the login flow. The first library sync shows its progress on Home. */
    Finished,
}

/** Why connecting failed, and which field the message belongs under (DESIGN.md §4.11). */
enum class LoginError(val field: LoginField) {
    MissingUrl(LoginField.Url),
    MissingUsername(LoginField.Username),
    InvalidUrl(LoginField.Url),
    ServerNotFound(LoginField.Url),
    Unreachable(LoginField.Url),
    Tls(LoginField.Url),

    /** The certificate can be reviewed and trusted. */
    UntrustedCertificate(LoginField.Url),

    /** Not the certificate trusted before. It can be reviewed and trusted too. */
    CertificateChanged(LoginField.Url),
    NotSubsonic(LoginField.Url),
    ServerError(LoginField.Url),
    WrongCredentials(LoginField.Password),

    /** The server can't check tokens. The message points at the legacy authentication switch. */
    TokenAuthUnsupported(LoginField.Password),

    /** A custom header can't be sent. The editor shows which, so nothing was tried. */
    InvalidHeaders(LoginField.Advanced),
}

enum class LoginField {
    Url,
    Username,
    Password,
    Advanced,
}

data class LoginUiState(
    val step: LoginStep = LoginStep.Form,
    val error: LoginError? = null,
    /** The HTTP status for [LoginError.NotSubsonic] and [LoginError.ServerError], or the server's message. */
    val errorDetail: String? = null,
    /** Opened from Settings to add another server, so there is somewhere to go back to. */
    val canGoBack: Boolean = false,
    /** Counts failed attempts, so a failure repeating the last [error] is still a new one to show. */
    val failedAttempts: Int = 0,
    /** What the Advanced section is set to. */
    val advanced: AdvancedOptions = AdvancedOptions(),
    /** The "Trust self-signed certificate" switch. On, the review opens by itself. Off, the pin is dropped. */
    val trustSelfSigned: Boolean = false,
    /** The certificate the last attempt refused, if that is why it failed. */
    val certificate: PinnedCertificate? = null,
    /** The review sheet for [certificate] is open. */
    val reviewingCertificate: Boolean = false,
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val serverRepository: ServerRepository,
) : ViewModel() {
    private val canGoBack: Boolean = savedStateHandle.get<Boolean>(KEY_CAN_GO_BACK) ?: false
    private val form = MutableStateFlow(
        LoginUiState(
            canGoBack = canGoBack,
            advanced = AdvancedOptions(legacyAuth = savedStateHandle[KEY_LEGACY_AUTH] ?: false),
            trustSelfSigned = savedStateHandle[KEY_TRUST_SELF_SIGNED] ?: false,
        ),
    )

    /** What the last [connect] was given, to retry once its certificate is trusted. */
    private var lastAttempt: Attempt? = null

    /** The host the pinned certificate was trusted for. */
    private var pinnedHost: String? = null

    val uiState: StateFlow<LoginUiState> = form.asStateFlow()

    fun connect(serverUrl: String, username: String, password: String) {
        if (form.value.step != LoginStep.Form) return
        val error = when {
            serverUrl.isBlank() -> LoginError.MissingUrl
            username.isBlank() -> LoginError.MissingUsername
            form.value.advanced.hasHeaderErrors -> LoginError.InvalidHeaders
            else -> null
        }
        if (error != null) {
            form.update { it.copy(error = error, errorDetail = null, failedAttempts = it.failedAttempts + 1) }
            return
        }
        lastAttempt = Attempt(serverUrl, username, password)
        // A certificate is trusted for one host, never for wherever the address points next.
        if (hostOf(serverUrl) != pinnedHost) {
            form.update { it.copy(advanced = it.advanced.copy(pinnedCertificate = null)) }
        }
        val advanced = form.value.advanced.withoutBlankHeaders()
        form.update {
            it.copy(
                step = LoginStep.Checking,
                error = null,
                errorDetail = null,
                certificate = null,
                reviewingCertificate = false,
            )
        }
        viewModelScope.launch {
            try {
                serverRepository.signIn(serverUrl, username, password, advanced = advanced)
                form.update { it.copy(step = LoginStep.Finished) }
            } catch (e: IllegalArgumentException) {
                fail(LoginError.InvalidUrl, detail = null)
            } catch (e: RemoteException) {
                val certificate = (e as? RemoteException.UntrustedCertificate)?.certificate
                fail(e.toLoginError(advanced), detail = e.detail(), certificate = certificate)
            }
        }
    }

    /** The user changed something in the Advanced section. */
    fun setAdvancedOptions(options: AdvancedOptions) {
        savedStateHandle[KEY_LEGACY_AUTH] = options.legacyAuth
        form.update { it.copy(advanced = options) }
        clearError()
    }

    fun setTrustSelfSigned(trust: Boolean) {
        savedStateHandle[KEY_TRUST_SELF_SIGNED] = trust
        form.update {
            it.copy(
                trustSelfSigned = trust,
                reviewingCertificate = trust && it.certificate != null,
                // Off stops trusting what was pinned.
                advanced = if (trust) it.advanced else it.advanced.copy(pinnedCertificate = null),
            )
        }
    }

    /** Opens the review sheet for the refused certificate. */
    fun reviewCertificate() {
        form.update { it.copy(reviewingCertificate = it.certificate != null) }
    }

    fun dismissCertificate() {
        form.update { it.copy(reviewingCertificate = false) }
    }

    /** Pins the reviewed certificate and connects again. */
    fun trustCertificate() {
        val certificate = form.value.certificate ?: return
        val attempt = lastAttempt ?: return
        pinnedHost = hostOf(attempt.serverUrl)
        // A pinned certificate keeps the switch on: turning it off is how to drop it.
        setTrustSelfSigned(true)
        form.update { it.copy(advanced = it.advanced.copy(pinnedCertificate = certificate)) }
        connect(attempt.serverUrl, attempt.username, attempt.password)
    }

    /** The user edited a field: the old message no longer applies. */
    fun clearError() {
        if (form.value.error == null) return
        form.update { it.copy(error = null, errorDetail = null, certificate = null, reviewingCertificate = false) }
    }

    private fun fail(error: LoginError, detail: String?, certificate: PinnedCertificate? = null) {
        form.update {
            it.copy(
                step = LoginStep.Form,
                error = error,
                errorDetail = detail,
                failedAttempts = it.failedAttempts + 1,
                certificate = certificate,
                reviewingCertificate = certificate != null && it.trustSelfSigned,
            )
        }
    }

    /** Not a data class: its `toString` would carry the password. */
    private class Attempt(val serverUrl: String, val username: String, val password: String)

    companion object {
        /** Matches the `canGoBack` property of the login route. */
        const val KEY_CAN_GO_BACK = "canGoBack"

        private const val KEY_LEGACY_AUTH = "legacyAuth"
        private const val KEY_TRUST_SELF_SIGNED = "trustSelfSigned"
    }
}

private const val HTTP_NOT_FOUND = 404

/** The host and port of an address as typed, which may have no scheme. */
private fun hostOf(address: String): String? {
    val trimmed = address.trim()
    val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
    return try {
        URI(withScheme).rawAuthority?.substringAfter('@')?.lowercase()
    } catch (_: URISyntaxException) {
        null
    }
}

internal fun RemoteException.toLoginError(advanced: AdvancedOptions): LoginError = when (this) {
    is RemoteException.AuthFailed -> when {
        !tokenAuthUnsupported -> LoginError.WrongCredentials

        // Legacy authentication is already on, so there is no switch to point at.
        advanced.legacyAuth -> LoginError.ServerError

        else -> LoginError.TokenAuthUnsupported
    }

    is RemoteException.UntrustedCertificate ->
        if (pinnedCertificateChanged) LoginError.CertificateChanged else LoginError.UntrustedCertificate

    is RemoteException.Unreachable -> when {
        isTlsFailure -> LoginError.Tls
        isUnknownHost -> LoginError.ServerNotFound
        httpCode == HTTP_NOT_FOUND -> LoginError.NotSubsonic
        httpCode != null -> LoginError.ServerError
        else -> LoginError.Unreachable
    }

    // A 200 answer that is not a Subsonic response, such as a web page at the address.
    is RemoteException.ServerError -> if (serverMessage == null) LoginError.NotSubsonic else LoginError.ServerError

    is RemoteException.NotFound -> LoginError.NotSubsonic

    is RemoteException.NotSignedIn -> LoginError.WrongCredentials
}

private fun RemoteException.detail(): String? = when (this) {
    is RemoteException.Unreachable -> httpCode?.let { "HTTP $it" }
    is RemoteException.ServerError -> serverMessage
    else -> null
}
