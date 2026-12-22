package com.quantumff.segue.core.network

import android.annotation.SuppressLint
import android.net.http.X509TrustManagerExtensions
import com.quantumff.segue.core.model.PinnedCertificate
import java.net.Socket
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSession
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager
import okhttp3.OkHttpClient
import okio.ByteString.Companion.toByteString

/**
 * Trust on first use for one account: a server whose certificate has the [pinned] public key is
 * accepted, whatever its issuer, name or expiry. Any other certificate gets the checks of the
 * [shared] client, which are the platform's, and a refusal carries its details.
 *
 * Call it for every account, pinned or not. Each call makes a new socket factory and verifier, so
 * OkHttp never reuses one account's connection (or TLS session) for another.
 */
internal fun OkHttpClient.Builder.certificateTrust(
    shared: OkHttpClient,
    pinned: PinnedCertificate?,
): OkHttpClient.Builder {
    val trustManager = AccountTrustManager(checkNotNull(shared.x509TrustManager), pinned)
    val sslContext = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustManager), null) }
    return sslSocketFactory(sslContext.socketFactory, trustManager)
        .hostnameVerifier(AccountHostnameVerifier(shared.hostnameVerifier, pinned))
}

/** The server's certificate was refused. It travels in the cause chain of the handshake's error. */
internal class CertificateRefusal(
    val certificate: PinnedCertificate,
    val pinnedCertificateChanged: Boolean,
    cause: Throwable? = null,
) : CertificateException("Certificate not trusted: ${certificate.subject}", cause)

/**
 * The refusal among an error's causes and suppressed errors. OkHttp tries every address of a host
 * and throws the first failure with the others suppressed, so an unreachable IPv6 address would
 * otherwise hide what the IPv4 one presented.
 */
internal fun Throwable.certificateRefusal(): CertificateRefusal? =
    generateSequence(listOf(this)) { level -> level.flatMap { listOfNotNull(it.cause) + it.suppressed } }
        .take(MAX_ERROR_DEPTH)
        .takeWhile { it.isNotEmpty() }
        .flatten()
        .filterIsInstance<CertificateRefusal>()
        .firstOrNull()

private const val MAX_ERROR_DEPTH = 16

/**
 * Extended, so the platform gets the socket or engine of the handshake and can apply the network
 * security config to its host.
 */
@SuppressLint("CustomX509TrustManager")
private class AccountTrustManager(private val platform: X509TrustManager, private val pinned: PinnedCertificate?) :
    X509ExtendedTrustManager() {
    private val extended = platform as? X509ExtendedTrustManager

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        unlessPinned(chain) { platform.checkServerTrusted(chain, authType) }
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket?) {
        unlessPinned(chain) {
            extended?.checkServerTrusted(chain, authType, socket) ?: platform.checkServerTrusted(chain, authType)
        }
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine?) {
        unlessPinned(chain) {
            extended?.checkServerTrusted(chain, authType, engine) ?: platform.checkServerTrusted(chain, authType)
        }
    }

    /**
     * Android looks this method up by name (`X509TrustManagerExtensions`) to clean a chain, so R8
     * must keep it: see `app/proguard-rules.pro`.
     */
    @Suppress("unused")
    fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, host: String): List<X509Certificate> {
        if (pinned.matches(chain.firstOrNull())) return listOf(chain.first())
        var cleaned = emptyList<X509Certificate>()
        unlessPinned(chain) { cleaned = X509TrustManagerExtensions(platform).checkServerTrusted(chain, authType, host) }
        return cleaned
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
        platform.checkClientTrusted(chain, authType)

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket?) =
        platform.checkClientTrusted(chain, authType)

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine?) =
        platform.checkClientTrusted(chain, authType)

    override fun getAcceptedIssuers(): Array<X509Certificate> = platform.acceptedIssuers

    /** Only the leaf is matched: it is the one whose private key the server proves it holds. */
    private inline fun unlessPinned(chain: Array<X509Certificate>, platformCheck: () -> Unit) {
        val leaf = chain.firstOrNull()
        if (pinned.matches(leaf)) return
        try {
            platformCheck()
        } catch (e: CertificateException) {
            throw if (leaf == null) e else CertificateRefusal(leaf.details(), pinned != null, e)
        }
    }
}

/** A pinned certificate is often for another name than the address, so its key is enough. */
private class AccountHostnameVerifier(private val platform: HostnameVerifier, private val pinned: PinnedCertificate?) :
    HostnameVerifier {
    override fun verify(hostname: String, session: SSLSession): Boolean {
        val leaf = session.peerCertificates.firstOrNull() as? X509Certificate
        if (pinned.matches(leaf) || platform.verify(hostname, session)) return true
        if (leaf == null) return false
        // Thrown, not returned: returning false would lose the certificate's details.
        throw SSLPeerUnverifiedException("Hostname $hostname not verified")
            .apply { initCause(CertificateRefusal(leaf.details(), pinned != null)) }
    }
}

private fun PinnedCertificate?.matches(leaf: X509Certificate?): Boolean =
    this != null && leaf != null && leaf.publicKey.encoded.sha256() == publicKeySha256

private fun X509Certificate.details() = PinnedCertificate(
    publicKeySha256 = publicKey.encoded.sha256(),
    subject = subjectX500Principal.name,
    issuer = issuerX500Principal.name,
    expiresAtEpochMillis = notAfter.time,
    certificateSha256 = encoded.sha256(),
)

private fun ByteArray.sha256(): String = toByteString().sha256().hex()
