package com.quantumff.segue.core.network

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.CustomHeader
import com.quantumff.segue.core.network.di.NetworkModule
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Rule
import org.junit.Test

class CustomHeadersTest {
    @get:Rule
    val rule = SubsonicServerRule()

    private val secrets = arrayOf(
        CustomHeader("CF-Access-Client-Secret", "s3cret"),
        CustomHeader("Authorization", "Basic Z2F0ZTp3YXk="),
    )

    private fun client(vararg headers: CustomHeader): SubsonicClient =
        SubsonicClientFactory({ OkHttpClient() }, NetworkModule.json(), rule.saltGenerator).create(
            SubsonicServerConfig(
                baseUrl = rule.server.url("/music").toString(),
                username = "admin",
                password = "sesame",
                advanced = AdvancedOptions(customHeaders = headers.toList().toImmutableList()),
            ),
        )

    private fun SubsonicClient.fetch(url: String) =
        callFactory.newCall(Request.Builder().url(url).build()).execute().close()

    private fun assertHasSecrets(request: RecordedRequest) {
        val path = request.url.encodedPath
        assertWithMessage(path).that(request.headers["CF-Access-Client-Secret"]).isEqualTo("s3cret")
        assertWithMessage(path).that(request.headers["Authorization"]).isEqualTo("Basic Z2F0ZTp3YXk=")
    }

    private fun assertHasNoSecrets(request: RecordedRequest) {
        assertThat(request.headers["CF-Access-Client-Secret"]).isNull()
        assertThat(request.headers["Authorization"]).isNull()
    }

    private fun redirect(to: String) = MockResponse.Builder().code(302).addHeader("Location", to).build()

    @Test
    fun `headers are sent with API, stream, cover art and download requests`() = runTest {
        repeat(4) { rule.enqueueOk() }
        val client = client(*secrets)

        client.ping()
        listOf(client.streamUrl("1"), client.coverArtUrl("2"), client.downloadUrl("3")).forEach { client.fetch(it) }

        val requests = List(4) { rule.takeRequest() }
        assertThat(requests.map { it.url.pathSegments.last() })
            .containsExactly("ping.view", "stream.view", "getCoverArt.view", "download.view").inOrder()
        requests.forEach(::assertHasSecrets)
    }

    @Test
    fun `a redirect on the same server keeps the headers`() {
        rule.server.enqueue(redirect("/elsewhere"))
        rule.enqueueOk()
        val client = client(*secrets)

        client.fetch(client.streamUrl("1"))

        List(2) { rule.takeRequest() }.forEach(::assertHasSecrets)
    }

    @Test
    fun `a redirect to another host or port doesn't get the headers`() {
        MockWebServer().use { other ->
            other.start()
            val anotherPort = other.url("/stream")
            val anotherHost = anotherPort.newBuilder()
                .host(if (rule.server.hostName == "127.0.0.1") "localhost" else "127.0.0.1")
                .build()
            val client = client(*secrets)

            listOf(anotherPort, anotherHost).forEach { target ->
                rule.server.enqueue(redirect(target.toString()))
                other.enqueue(MockResponse())

                client.fetch(client.streamUrl("1"))

                assertHasSecrets(rule.takeRequest())
                assertHasNoSecrets(other.takeRequest())
            }
        }
    }

    @Test
    fun `the headers stay with the server's address, over HTTPS or better`() {
        fun covered(server: String, hop: String) = hop.toHttpUrl().isOn(server.toHttpUrl())

        assertThat(covered("https://music.example/nd/", "https://music.example/other")).isTrue()
        assertThat(covered("http://music.example/", "https://music.example/")).isTrue()
        assertThat(covered("http://music.example:4533/", "https://music.example:4533/")).isTrue()

        assertThat(covered("https://music.example/", "http://music.example/")).isFalse()
        assertThat(covered("https://music.example:8443/", "http://music.example:8443/")).isFalse()
        assertThat(covered("https://music.example/", "https://cdn.music.example/")).isFalse()
        assertThat(covered("https://music.example/", "https://music.example:8443/")).isFalse()
        assertThat(covered("http://music.example:4533/", "https://music.example/")).isFalse()
    }

    @Test
    fun `a header replaces the one OkHttp would send`() {
        rule.enqueueOk()
        val client = client(CustomHeader("user-agent", "Gate/1"), CustomHeader("Cookie", "a=b"))

        client.fetch(client.streamUrl("1"))

        val request = rule.takeRequest()
        assertThat(request.headers.values("User-Agent")).containsExactly("Gate/1")
        assertThat(request.headers.values("Cookie")).containsExactly("a=b")
    }

    @Test
    fun `a header that can't be sent is left out instead of failing the request`() {
        rule.enqueueOk()
        val client = client(
            CustomHeader("Bad Name", "v"),
            CustomHeader("X-Accent", "sésame"),
            CustomHeader("Host", "elsewhere.example"),
            CustomHeader("", ""),
            CustomHeader("X-Fine", "yes"),
        )

        client.fetch(client.streamUrl("1"))

        val request = rule.takeRequest()
        assertThat(request.headers["X-Fine"]).isEqualTo("yes")
        assertThat(request.headers["X-Accent"]).isNull()
        assertThat(request.headers["Host"]).isEqualTo("${rule.server.hostName}:${rule.server.port}")
    }
}
