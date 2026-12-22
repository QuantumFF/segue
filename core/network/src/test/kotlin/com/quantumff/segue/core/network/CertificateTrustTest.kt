package com.quantumff.segue.core.network

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.CustomHeader
import com.quantumff.segue.core.model.PinnedCertificate
import com.quantumff.segue.core.network.auth.SecureRandomSaltGenerator
import com.quantumff.segue.core.network.di.NetworkModule
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.ByteString.Companion.toByteString
import org.junit.After
import org.junit.Test

class CertificateTrustTest {
    private val servers = mutableListOf<MockWebServer>()

    /** A platform that trusts no test certificate. */
    private val shared = OkHttpClient()

    private val selfSigned = certificate("localhost")

    @After
    fun closeServers() = servers.forEach { it.close() }

    @Test
    fun `an untrusted certificate fails with its details`() = runTest {
        val server = server(selfSigned)

        val error = failure { client(server).ping() }

        assertThat(error).isInstanceOf(SubsonicException.UntrustedCertificate::class.java)
        error as SubsonicException.UntrustedCertificate
        assertThat(error.pinnedCertificateChanged).isFalse()
        assertThat(error.certificate).isEqualTo(
            PinnedCertificate(
                publicKeySha256 = selfSigned.certificate.publicKey.encoded.sha256(),
                subject = "CN=localhost",
                issuer = "CN=localhost",
                expiresAtEpochMillis = NOT_AFTER,
                certificateSha256 = selfSigned.certificate.encoded.sha256(),
            ),
        )
    }

    @Test
    fun `a pinned certificate connects, for API and media requests`() = runTest {
        val server = server(selfSigned)
        val client = client(server, pin = pinOf(selfSigned))

        client.ping()
        val media = client.callFactory.newCall(Request.Builder().url(client.coverArtUrl("al-1")).build()).execute()

        assertThat(media.use { it.code }).isEqualTo(200)
    }

    @Test
    fun `a pinned certificate connection sends the custom headers`() = runTest {
        val server = server(selfSigned)

        client(server, pin = pinOf(selfSigned), headers = TOKEN).ping()

        assertThat(server.takeRequest().headers["X-Token"]).isEqualTo("t0ken")
    }

    @Test
    fun `a redirect from HTTPS to HTTP doesn't carry the custom headers`() {
        val plain = MockWebServer()
        plain.enqueue(MockResponse())
        plain.start()
        servers += plain
        val server = MockWebServer()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(selfSigned).build().sslSocketFactory())
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", plain.url("/stream").toString()).build())
        server.start()
        servers += server
        val client = client(server, pin = pinOf(selfSigned), headers = TOKEN)

        client.callFactory.newCall(Request.Builder().url(client.streamUrl("1")).build()).execute().close()

        assertThat(server.takeRequest().headers["X-Token"]).isEqualTo("t0ken")
        assertThat(plain.takeRequest().headers["X-Token"]).isNull()
    }

    @Test
    fun `a pinned certificate connects although its name does not match the address`() = runTest {
        val elsewhere = certificate("elsewhere.example")
        val server = server(elsewhere)

        client(server, pin = pinOf(elsewhere)).ping()

        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `a different untrusted certificate fails with certificate changed`() = runTest {
        val replacement = certificate("localhost")
        val server = server(replacement)

        val error = failure { client(server, pin = pinOf(selfSigned)).ping() }

        error as SubsonicException.UntrustedCertificate
        assertThat(error.pinnedCertificateChanged).isTrue()
        assertThat(error.certificate.publicKeySha256).isEqualTo(replacement.certificate.publicKey.encoded.sha256())
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `one account's pin does not let another account reach the server`() = runTest {
        val server = server(selfSigned)
        val pinned = client(server, pin = pinOf(selfSigned))
        val other = client(server, username = "other")

        // The pinned account's connection is left open in the shared pool.
        pinned.ping()
        val error = failure { other.ping() }

        assertThat(error).isInstanceOf(SubsonicException.UntrustedCertificate::class.java)
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `a certificate the platform trusts connects without a pin, and with an old one`() = runTest {
        val root = authority()
        val server = server(certificate("localhost", signedBy = root))
        val platform = platformTrusting(root)

        client(server, platform = platform).ping()
        client(server, platform = platform, pin = pinOf(selfSigned)).ping()

        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `a trusted certificate for another name is untrusted`() = runTest {
        val root = authority()
        val leaf = certificate("elsewhere.example", signedBy = root)
        val server = server(leaf)

        val error = failure { client(server, platform = platformTrusting(root)).ping() }

        error as SubsonicException.UntrustedCertificate
        assertThat(error.certificate.subject).isEqualTo("CN=elsewhere.example")
        assertThat(error.pinnedCertificateChanged).isFalse()
    }

    @Test
    fun `an expired certificate from a trusted authority is untrusted`() = runTest {
        val root = authority()
        val expired = certificate("localhost", signedBy = root, notAfter = EXPIRED)
        val server = server(expired)

        val error = failure { client(server, platform = platformTrusting(root)).ping() }

        error as SubsonicException.UntrustedCertificate
        assertThat(error.certificate.expiresAtEpochMillis).isEqualTo(EXPIRED)
    }

    @Test
    fun `only the server's own key is matched, never its authority's`() = runTest {
        val root = authority()
        val server = server(certificate("localhost", signedBy = root))

        val error = failure { client(server, pin = pinOf(root)).ping() }

        assertThat((error as SubsonicException.UntrustedCertificate).pinnedCertificateChanged).isTrue()
    }

    private fun server(leaf: HeldCertificate): MockWebServer {
        val server = MockWebServer()
        val certificates = HandshakeCertificates.Builder().heldCertificate(leaf).build()
        server.useHttps(certificates.sslSocketFactory())
        repeat(RESPONSES) {
            server.enqueue(MockResponse.Builder().body(OK).build())
        }
        server.start()
        servers += server
        return server
    }

    private fun platformTrusting(root: HeldCertificate): OkHttpClient {
        val certificates = HandshakeCertificates.Builder().addTrustedCertificate(root.certificate).build()
        return OkHttpClient.Builder()
            .sslSocketFactory(certificates.sslSocketFactory(), certificates.trustManager)
            .build()
    }

    private fun client(
        server: MockWebServer,
        pin: PinnedCertificate? = null,
        username: String = "admin",
        platform: OkHttpClient = shared,
        headers: CustomHeader? = null,
    ): SubsonicClient {
        val config = SubsonicServerConfig(
            baseUrl = "https://localhost:${server.port}",
            username = username,
            password = "sesame",
            advanced = AdvancedOptions(
                pinnedCertificate = pin,
                customHeaders = listOfNotNull(headers).toImmutableList(),
            ),
        )
        return SubsonicClientFactory({ platform }, NetworkModule.json(), SecureRandomSaltGenerator()).create(config)
    }

    private fun certificate(
        name: String,
        signedBy: HeldCertificate? = null,
        notAfter: Long = NOT_AFTER,
    ): HeldCertificate = HeldCertificate.Builder()
        .commonName(name)
        .addSubjectAlternativeName(name)
        .validityInterval(NOT_BEFORE, notAfter)
        .apply { signedBy?.let(::signedBy) }
        .build()

    private fun authority(): HeldCertificate = HeldCertificate.Builder()
        .commonName("Test Authority")
        .certificateAuthority(0)
        .duration(1, TimeUnit.DAYS)
        .build()

    private fun pinOf(held: HeldCertificate): PinnedCertificate {
        val certificate: X509Certificate = held.certificate
        return PinnedCertificate(
            publicKeySha256 = certificate.publicKey.encoded.sha256(),
            subject = "CN=pinned",
            issuer = "CN=pinned",
            expiresAtEpochMillis = certificate.notAfter.time,
            certificateSha256 = certificate.encoded.sha256(),
        )
    }

    private fun ByteArray.sha256(): String = toByteString().sha256().hex()

    private suspend fun failure(call: suspend () -> Unit): Throwable =
        checkNotNull(runCatching { call() }.exceptionOrNull()) { "The call succeeded" }

    private companion object {
        val TOKEN = CustomHeader("X-Token", "t0ken")
        const val OK = """{"subsonic-response":{"status":"ok","version":"1.16.1"}}"""
        const val RESPONSES = 3
        const val NOT_BEFORE = 1_600_000_000_000L
        const val EXPIRED = 1_700_000_000_000L
        const val NOT_AFTER = 4_000_000_000_000L
    }
}
