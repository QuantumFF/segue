package com.quantumff.segue.core.network

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.network.auth.SecureRandomSaltGenerator
import com.quantumff.segue.core.network.di.NetworkModule
import okhttp3.OkHttpClient
import org.junit.Test

class SubsonicClientFactoryTest {
    private val shared = OkHttpClient()
    private val factory = SubsonicClientFactory({ shared }, NetworkModule.json(), SecureRandomSaltGenerator())
    private val config = SubsonicServerConfig("https://music.example", "me", "secret")

    @Test
    fun `every account has its own client, sharing one connection pool and dispatcher`() {
        val first = factory.create(config).callFactory as OkHttpClient
        val second = factory.create(config.copy(username = "other")).callFactory as OkHttpClient

        assertThat(first).isNotSameInstanceAs(second)
        assertThat(first).isNotSameInstanceAs(shared)
        assertThat(first.connectionPool).isSameInstanceAs(shared.connectionPool)
        assertThat(second.dispatcher).isSameInstanceAs(shared.dispatcher)
    }
}
