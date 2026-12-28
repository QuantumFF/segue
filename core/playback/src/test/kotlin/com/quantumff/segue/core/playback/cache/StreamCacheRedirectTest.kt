package com.quantumff.segue.core.playback.cache

import android.content.Context
import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.ContentMetadata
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StreamCacheRedirectTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val client = OkHttpClient()
    private val calls = object : ServerCallFactory {
        override fun newCall(request: Request) = client.newCall(request)
    }

    @Test
    fun aRedirectedStreamLeavesNoUrlWithCredentialsInTheCache() {
        server.start()
        val signed = "rest/stream?u=demo&p=enc:736573616d65&id=1"
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/moved/$signed").build())
        server.enqueue(MockResponse.Builder().body("audio").build())
        val database = StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        val cache = SimpleCache(folder.newFolder(), NoOpCacheEvictor(), database)
        val source = StreamCacheModule.cacheDataSourceFactory(
            cache,
            calls,
            FakeOfflineModeRepository(),
        ).createDataSource()

        try {
            source.open(DataSpec.Builder().setUri(Uri.parse(server.url("/$signed").toString())).setKey("1").build())
            assertThat(DataSourceUtil.readToEnd(source).decodeToString()).isEqualTo("audio")
            source.close()

            val metadata = cache.getContentMetadata("1")
            assertThat(metadata.get(ContentMetadata.KEY_REDIRECTED_URI, null as String?)).isNull()
            assertThat(server.requestCount).isEqualTo(2)
        } finally {
            cache.release()
            server.close()
        }
    }
}
