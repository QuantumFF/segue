package com.quantumff.segue.core.network.auth

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.network.SubsonicClient
import com.quantumff.segue.core.network.SubsonicClientFactory
import com.quantumff.segue.core.network.SubsonicServerConfig
import com.quantumff.segue.core.network.SubsonicServerRule
import com.quantumff.segue.core.network.di.NetworkModule
import com.quantumff.segue.core.network.param
import kotlinx.coroutines.test.runTest
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Rule
import org.junit.Test

class LegacyAuthTest {
    @get:Rule
    val rule = SubsonicServerRule()

    private fun client(legacyAuth: Boolean): SubsonicClient =
        SubsonicClientFactory({ OkHttpClient() }, NetworkModule.json(), rule.saltGenerator).create(
            SubsonicServerConfig(
                baseUrl = rule.server.url("/music").toString(),
                username = "admin",
                password = "sésame",
                advanced = AdvancedOptions(legacyAuth = legacyAuth),
            ),
        )

    /** One request of each kind: an API call, then the media URLs, fetched with the account's client. */
    private suspend fun requests(client: SubsonicClient): List<RecordedRequest> {
        repeat(4) { rule.enqueueOk() }
        client.ping()
        listOf(client.streamUrl("1"), client.coverArtUrl("2"), client.downloadUrl("3")).forEach { url ->
            client.callFactory.newCall(Request.Builder().url(url).build()).execute().close()
        }
        return List(4) { rule.takeRequest() }
    }

    @Test
    fun `legacy authentication sends the encoded password and no token or salt`() = runTest {
        requests(client(legacyAuth = true)).forEach { request ->
            val path = request.url.encodedPath
            // The UTF-8 bytes of "sésame" in hex.
            assertWithMessage(path).that(request.param("p")).isEqualTo("enc:73c3a973616d65")
            assertWithMessage(path).that(request.param("t")).isNull()
            assertWithMessage(path).that(request.param("s")).isNull()
            assertWithMessage(path).that(request.param("u")).isEqualTo("admin")
        }
    }

    @Test
    fun `token authentication is used with legacy authentication off`() = runTest {
        requests(client(legacyAuth = false)).forEach { request ->
            val path = request.url.encodedPath
            assertWithMessage(path).that(request.param("p")).isNull()
            val salt = checkNotNull(request.param("s"))
            assertThat(request.param("t")).isEqualTo(SubsonicToken.create("sésame", salt))
        }
    }
}
