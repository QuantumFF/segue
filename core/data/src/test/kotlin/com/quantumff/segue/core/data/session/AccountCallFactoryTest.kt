package com.quantumff.segue.core.data.session

import androidx.datastore.core.DataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.download.DownloadFiles
import com.quantumff.segue.core.data.download.HttpSongDownloader
import com.quantumff.segue.core.data.testing.inMemoryDatabase
import com.quantumff.segue.core.database.model.DownloadEntity
import com.quantumff.segue.core.datastore.AccountsDataSource
import com.quantumff.segue.core.datastore.StoredAccountsSerializer
import com.quantumff.segue.core.datastore.crypto.AesGcmPasswordCipher
import com.quantumff.segue.core.datastore.crypto.PasswordCipher
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.CustomHeader
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.Server
import com.quantumff.segue.core.model.StreamingQuality
import com.quantumff.segue.core.network.SubsonicClient
import com.quantumff.segue.core.network.SubsonicClientFactory
import com.quantumff.segue.core.network.auth.SecureRandomSaltGenerator
import com.quantumff.segue.core.network.di.NetworkModule
import java.io.File
import java.io.IOException
import javax.crypto.KeyGenerator
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Requests to a server go through the client of the account they were signed for. Each client here
 * marks its requests with its account and the options it was built with.
 */
@RunWith(RobolectricTestRunner::class)
class AccountCallFactoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val db = inMemoryDatabase()
    private val shared = OkHttpClient()
    private val factory = SubsonicClientFactory({ shared }, NetworkModule.json(), SecureRandomSaltGenerator())
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse.Builder().addHeader("Content-Type", "audio/flac").body("music").build()
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
        db.close()
    }

    private class Env(
        val accounts: AccountsDataSource,
        val clients: AccountClientProvider,
        val calls: ServerCallFactory,
    )

    private fun TestScope.env(): Env {
        val dataStore = DataStoreFactory.create(StoredAccountsSerializer, scope = backgroundScope) {
            File(tmp.root, "accounts.json")
        }
        val accounts = AccountsDataSource(dataStore, AesGcmPasswordCipher { key })
        val creator = SubsonicClientCreator { config ->
            val real = factory.create(config)
            val mark = "${config.username} ${config.advanced.customHeaders.joinToString { it.value }}".trim()
            object : SubsonicClient by real {
                override val callFactory = Call.Factory { request ->
                    real.callFactory.newCall(request.newBuilder().header(CLIENT, mark).build())
                }
            }
        }
        val clients = AccountClientProvider(accounts, creator, Dispatchers.IO)
        return Env(accounts, clients, AccountCallFactory(accounts, clients, { shared }))
    }

    private fun account(id: String, path: String = "/", username: String = id) =
        Server(id = id, name = id, baseUrl = server.url(path).toString().trimEnd('/'), username = username)

    private fun headers(value: String) = AdvancedOptions(customHeaders = persistentListOf(CustomHeader("X", value)))

    private fun Env.signedStream(serverId: String): String = runBlocking { clients.client(serverId).streamUrl("s1") }

    private fun Env.signedCover(serverId: String): String =
        runBlocking { clients.client(serverId).coverArtUrl("c1", 256) }

    private fun Env.send(url: String) = calls.newCall(Request.Builder().url(url).build()).execute().close()

    /** Which client sent the request for [url]. */
    private fun Env.clientFor(url: String): String? {
        send(url)
        return server.takeRequest().headers[CLIENT]
    }

    private fun Env.assertFails(url: String) =
        assertThat(runCatching { send(url) }.exceptionOrNull()).isInstanceOf(IOException::class.java)

    @Test
    fun `a request signed for one account keeps its client after switching to another`() = runTest {
        val env = env()
        env.accounts.upsert(account("alice"), "a")
        env.accounts.upsert(account("bob"), "b")
        env.accounts.setActive("alice")
        val stream = env.signedStream("alice")
        val cover = env.signedCover("alice")

        env.accounts.setActive("bob")

        assertThat(env.clientFor(stream)).isEqualTo("alice")
        assertThat(env.clientFor(cover)).isEqualTo("alice")
        assertThat(env.clientFor(env.signedStream("bob"))).isEqualTo("bob")
    }

    @Test
    fun `accounts on one host under nested paths each get their own client`() = runTest {
        val env = env()
        listOf("root" to "/", "music" to "/music", "deeper" to "/music/two").forEach { (id, path) ->
            env.accounts.upsert(account(id, path, username = "me"), "pw", headers(id))
        }

        assertThat(env.clientFor(env.signedStream("root"))).isEqualTo("me root")
        assertThat(env.clientFor(env.signedStream("music"))).isEqualTo("me music")
        assertThat(env.clientFor(env.signedStream("deeper"))).isEqualTo("me deeper")
    }

    @Test
    fun `changing an account's options gives its next request a new client`() = runTest {
        val env = env()
        env.accounts.upsert(account("alice"), "a")
        val url = env.signedStream("alice")
        val before = env.clients.client("alice")
        assertThat(env.clients.client("alice")).isSameInstanceAs(before)
        assertThat(env.clientFor(url)).isEqualTo("alice")

        env.accounts.upsert(account("alice"), "a", headers("new"))

        assertThat(env.clients.client("alice")).isNotSameInstanceAs(before)
        assertThat(env.clientFor(url)).isEqualTo("alice new")
    }

    @Test
    fun `a request that matches no account fails without reaching the server`() = runTest {
        val env = env()
        env.accounts.upsert(account("alice", "/music"), "a")
        val signed = env.signedStream("alice")

        env.assertFails(signed.replace("u=alice", "u=mallory"))
        env.assertFails(signed.replace("/music/", "/other/"))
        env.assertFails(signed.replace("/music/rest/", "/music/nested/rest/"))
        env.assertFails(server.url("/music/rest/stream.view").toString())
        env.assertFails(server.url("/cover.jpg").toString())

        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `a request for an account with unreadable options fails`() = runTest {
        val env = env()
        env.accounts.upsert(account("alice"), "a")
        val url = env.signedStream("alice")
        // Options that were encrypted with a key this device no longer has.
        val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val unreadable = object : PasswordCipher by AesGcmPasswordCipher({ key }) {
            private var writes = 0

            override fun encrypt(plaintext: String) =
                AesGcmPasswordCipher { if (writes++ == 0) key else otherKey }.encrypt(plaintext)
        }
        val dataStore = DataStoreFactory.create(StoredAccountsSerializer, scope = backgroundScope) {
            File(tmp.root, "unreadable.json")
        }
        val accounts = AccountsDataSource(dataStore, unreadable)
        accounts.upsert(account("alice"), "a", AdvancedOptions(legacyAuth = true))
        val clients = AccountClientProvider(accounts, { factory.create(it) }, Dispatchers.IO)

        Env(accounts, clients, AccountCallFactory(accounts, clients, { shared })).assertFails(url)

        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `a download uses the client of the account it belongs to`() = runTest {
        val env = env()
        env.accounts.upsert(account("alice"), "a")
        env.accounts.upsert(account("bob"), "b")
        env.accounts.setActive("bob")
        val downloader = HttpSongDownloader(
            clients = env.clients,
            songDao = db.songDao(),
            files = DownloadFiles(tmp.newFolder("downloads")),
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )

        val row = DownloadEntity("alice", "s1", DownloadState.Downloading, updatedAt = 0)
        downloader.download(row, StreamingQuality.Original, { _, _ -> }, { true })

        assertThat(server.takeRequest().headers[CLIENT]).isEqualTo("alice")
    }

    private companion object {
        const val CLIENT = "X-Client"
    }
}
