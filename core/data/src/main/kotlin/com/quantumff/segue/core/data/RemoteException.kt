package com.quantumff.segue.core.data

import com.quantumff.segue.core.model.PinnedCertificate
import com.quantumff.segue.core.network.SubsonicException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Why a call that needs the server failed. Repositories throw these instead of network types, so
 * features can show a message without depending on core:network.
 */
sealed class RemoteException(message: String?, cause: Throwable? = null) : Exception(message, cause) {
    /** No active account, or its password can no longer be read. Sign in again. */
    class NotSignedIn : RemoteException("Not signed in")

    /**
     * The server rejected the credentials. Sign in again. [tokenAuthUnsupported] means the server
     * can't check tokens (Subsonic errors 41 and 42), so legacy authentication may work.
     */
    class AuthFailed(cause: Throwable, val tokenAuthUnsupported: Boolean = false) :
        RemoteException(cause.message, cause)

    /**
     * No connection, a timeout, a TLS failure, or a non-Subsonic HTTP error such as a proxy's 502.
     * [httpCode] is set for HTTP errors; a 404 usually means the address is not a Subsonic server.
     * Retrying later may work.
     */
    open class Unreachable(cause: Throwable, val httpCode: Int? = null) : RemoteException(cause.message, cause) {
        /** The TLS handshake or certificate check failed, for example a self-signed certificate. */
        val isTlsFailure: Boolean
            get() = generateSequence(cause) { it.cause }.any {
                it is javax.net.ssl.SSLException || it is java.security.cert.CertificateException
            }

        /** The host name did not resolve. */
        val isUnknownHost: Boolean
            get() = generateSequence(cause) { it.cause }.any { it is java.net.UnknownHostException }
    }

    /**
     * The server's certificate is not trusted, or is for another name. [certificate] describes it,
     * and can be pinned in the account's advanced options to trust it.
     * [pinnedCertificateChanged] means the account had pinned a different one.
     */
    class UntrustedCertificate(
        val certificate: PinnedCertificate,
        val pinnedCertificateChanged: Boolean,
        cause: Throwable,
    ) : Unreachable(cause)

    class NotFound(cause: Throwable) : RemoteException(cause.message, cause)

    /** The server refused or failed the request. [serverMessage] is its explanation, if any. */
    class ServerError(val serverMessage: String?, cause: Throwable) : RemoteException(serverMessage, cause)
}

/**
 * Whether what answered was not the server, such as a Wi-Fi sign-in page. The request never reached
 * it, so it refused nothing.
 */
internal val RemoteException.isNotFromServer: Boolean
    get() = this is RemoteException.ServerError && cause is SubsonicException.Malformed

internal fun SubsonicException.toRemoteException(): RemoteException = when (this) {
    is SubsonicException.Api -> when {
        isAuthError -> RemoteException.AuthFailed(
            this,
            tokenAuthUnsupported = this is SubsonicException.TokenAuthNotSupported ||
                this is SubsonicException.AuthMechanismNotSupported,
        )

        this is SubsonicException.NotFound -> RemoteException.NotFound(this)

        else -> RemoteException.ServerError(serverMessage, this)
    }

    is SubsonicException.UntrustedCertificate ->
        RemoteException.UntrustedCertificate(certificate, pinnedCertificateChanged, this)

    is SubsonicException.Network -> RemoteException.Unreachable(this)

    is SubsonicException.Http -> RemoteException.Unreachable(this, httpCode = httpCode)

    is SubsonicException.Malformed -> RemoteException.ServerError(message, this)
}

/** Runs a server call, translating [SubsonicException] into [RemoteException]. */
internal inline fun <T> remote(block: () -> T): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: SubsonicException) {
    throw e.toRemoteException()
}
