package com.quantumff.segue.sample

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.AlbumListType
import com.quantumff.segue.core.network.SubsonicClient
import com.quantumff.segue.core.network.SubsonicClientFactory
import com.quantumff.segue.core.network.SubsonicException
import com.quantumff.segue.core.network.SubsonicServerConfig
import com.quantumff.segue.core.network.auth.SaltGenerator
import java.io.File
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Asks the sample server through the client Segue uses for every server. */
class SampleServerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val http = OkHttpClient()
    private lateinit var stateFile: File
    private lateinit var server: SampleServer
    private lateinit var client: SubsonicClient

    @Before
    fun setUp() {
        stateFile = File(folder.root, "state.json")
        start()
    }

    @After
    fun tearDown() = server.close()

    private fun start() {
        server = SampleServer(stateFile) { id, size -> "$id at $size".toByteArray() }
        val config = SubsonicServerConfig(server.start(port = 0), "sample", "sample")
        client =
            SubsonicClientFactory({ http }, Json { ignoreUnknownKeys = true }, SaltGenerator { "salt" }).create(config)
    }

    private fun restart() {
        server.close()
        start()
    }

    @Test
    fun `every listed album can be opened and has the songs it says`() = runTest {
        val listed = client.getAlbumList2(AlbumListType.AlphabeticalByName, size = 500, offset = 0)

        assertThat(listed).hasSize(SampleLibrary.albums.size)
        listed.forEach { album -> assertThat(client.getAlbum(album.id).song).hasSize(album.songCount) }
        assertThat(SampleLibrary.songs.map { it.id }).containsNoDuplicates()
    }

    @Test
    fun `every artist in the index can be opened`() = runTest {
        val artists = client.getArtists().index.flatMap { it.artist }

        assertThat(artists).hasSize(SampleLibrary.artists.size)
        artists.forEach { assertThat(client.getArtist(it.id).album).hasSize(it.albumCount) }
    }

    @Test
    fun `favorites and playlists outlive the server`() = runTest {
        val song = SampleLibrary.songs.first().id
        client.star(songIds = listOf(song))
        client.createPlaylist("Made in a test", listOf(song))

        restart()

        assertThat(client.getSong(song).starred).isNotNull()
        val playlist = client.getPlaylists().single { it.name == "Made in a test" }
        assertThat(client.getPlaylist(playlist.id).entry.map { it.id }).containsExactly(song)
    }

    @Test
    fun `an unknown album is not found`() = runTest {
        val failure = runCatching { client.getAlbum("al-nonesuch") }.exceptionOrNull()

        assertThat(failure).isInstanceOf(SubsonicException.NotFound::class.java)
    }

    @Test
    fun `audio read in parts is the same as read whole`() {
        val song = SampleLibrary.songs.first()
        val whole = audio(song.id, range = null)
        val parts = audio(song.id, "bytes=0-99") + audio(song.id, "bytes=100-9999") + audio(song.id, "bytes=10000-")

        assertThat(whole.size.toLong()).isEqualTo(song.size)
        assertThat(String(whole, 0, 4)).isEqualTo("RIFF")
        assertThat(parts.contentEquals(whole)).isTrue()
    }

    private fun audio(id: String, range: String?): ByteArray {
        val request = Request.Builder().url(client.streamUrl(id))
        range?.let { request.header("Range", it) }
        return http.newCall(request.build()).execute().use { it.body.bytes() }
    }
}
