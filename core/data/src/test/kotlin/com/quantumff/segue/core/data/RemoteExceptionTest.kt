package com.quantumff.segue.core.data

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.network.SubsonicException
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
    fun `a wrong password is not about tokens`() {
        val mapped = SubsonicException.WrongCredentials("no").toRemoteException() as RemoteException.AuthFailed

        assertThat(mapped.tokenAuthUnsupported).isFalse()
    }
}
