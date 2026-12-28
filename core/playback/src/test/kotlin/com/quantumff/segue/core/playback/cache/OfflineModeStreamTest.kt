package com.quantumff.segue.core.playback.cache

import android.content.Context
import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.session.ServerCallFactory
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Offline mode on a phone with a connection: the stream cache plays, the server is left alone. */
@RunWith(RobolectricTestRunner::class)
class OfflineModeStreamTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val client = OkHttpClient()
    private val calls = object : ServerCallFactory {
        override fun newCall(request: Request) = client.newCall(request)
    }
    private val offlineMode = FakeOfflineModeRepository()
    private lateinit var cache: SimpleCache
    private lateinit var source: DataSource

    @Before
    fun setUp() {
        server.start()
        val database = StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        cache = SimpleCache(folder.newFolder(), NoOpCacheEvictor(), database)
        source = StreamCacheModule.cacheDataSourceFactory(cache, calls, offlineMode).createDataSource()
    }

    @After
    fun tearDown() {
        cache.release()
        server.close()
    }

    private fun read(songId: String): String {
        val uri = Uri.parse(server.url("/rest/stream?id=$songId").toString())
        try {
            source.open(DataSpec.Builder().setUri(uri).setKey(songId).build())
            return DataSourceUtil.readToEnd(source).decodeToString()
        } finally {
            source.close()
        }
    }

    @Test
    fun `a song that is not in the cache fails as without a network, and is not asked for`() {
        offlineMode.setOfflineMode(true)

        val error = assertThrows(DataSourceException::class.java) { read("1") }

        assertThat(error.reason).isEqualTo(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `a cached song still plays, and others stream again once Offline mode is off`() {
        server.enqueue(MockResponse.Builder().body("audio").build())
        assertThat(read("1")).isEqualTo("audio")

        offlineMode.setOfflineMode(true)
        assertThat(read("1")).isEqualTo("audio")

        offlineMode.setOfflineMode(false)
        server.enqueue(MockResponse.Builder().body("more").build())
        assertThat(read("2")).isEqualTo("more")
        assertThat(server.requestCount).isEqualTo(2)
    }
}
