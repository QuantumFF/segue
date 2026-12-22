package com.quantumff.segue.core.data

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.PinnedCertificate
import com.quantumff.segue.core.network.SubsonicException
import javax.net.ssl.SSLHandshakeException
import org.junit.Test

class RemoteExceptionTest {
    @Test
    fun `a server that cannot check tokens says so`() {
        // Subsonic errors 41 and 42.
        listOf(
            SubsonicException.TokenAuthNotSupported("no"),
            SubsonicException.AuthMechanismNotSupported("no"),
        ).forEach { error ->
            val mapped = error.toRemoteException() as RemoteException.AuthFailed

            assertThat(mapped.tokenAuthUnsupported).isTrue()
        }
    }

    @Test
    fun `a refused certificate keeps its details and is still unreachable`() {
        val certificate = PinnedCertificate("key", "CN=music", "CN=me", 0, "whole")

        val mapped = SubsonicException.UntrustedCertificate(certificate, true, SSLHandshakeException("no"))
            .toRemoteException()

        assertThat(mapped).isInstanceOf(RemoteException.UntrustedCertificate::class.java)
        mapped as RemoteException.UntrustedCertificate
        assertThat(mapped.certificate).isEqualTo(certificate)
        assertThat(mapped.pinnedCertificateChanged).isTrue()
        // Background work retries it like any server it cannot reach.
        assertThat(mapped).isInstanceOf(RemoteException.Unreachable::class.java)
        assertThat(mapped.isTlsFailure).isTrue()
    }

    @Test
    fun `a wrong password is not about tokens`() {
        val mapped = SubsonicException.WrongCredentials("no").toRemoteException() as RemoteException.AuthFailed

        assertThat(mapped.tokenAuthUnsupported).isFalse()
    }
}
