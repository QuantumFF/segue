package com.quantumff.segue.core.data.repository

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.session.SubsonicClientProvider
import com.quantumff.segue.core.data.testing.FakeClientProvider
import com.quantumff.segue.core.data.testing.FakeSubsonicClient
import com.quantumff.segue.core.data.testing.SERVER_ID
import com.quantumff.segue.core.data.testing.inMemoryDatabase
import com.quantumff.segue.core.data.testing.libraryWriter
import com.quantumff.segue.core.data.testing.networkAlbum
import com.quantumff.segue.core.data.testing.networkSong
import com.quantumff.segue.core.data.testing.pendingStars
import com.quantumff.segue.core.database.model.PlaylistEntity
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.network.SubsonicClient
import com.quantumff.segue.core.network.SubsonicException
import com.quantumff.segue.core.network.model.NetworkSearchResult3
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SearchRepositoryTest {
    private val db = inMemoryDatabase()
    private val server = FakeSubsonicClient()
    private val offlineMode = FakeOfflineModeRepository()

    @After
    fun tearDown() = db.close()

    private fun TestScope.repository(clients: SubsonicClientProvider = FakeClientProvider(server)) =
        OfflineFirstSearchRepository(
            clients = clients,
            searchDao = db.searchDao(),
            writer = libraryWriter(db),
            playlistDao = db.playlistDao(),
            offlineMode = offlineMode,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )

    @Test
    fun `local matches come first, then server results are merged in and stored`() = runTest {
        libraryWriter(db).writeAlbums(SERVER_ID, listOf(networkAlbum("local", name = "Rainbow Bridge")))
        server.searchResult = NetworkSearchResult3(
            album = listOf(networkAlbum("remote", name = "In Rainbows").copy(song = emptyList())),
            song = listOf(networkSong("remote-song", albumId = "remote", title = "Rainbow")),
        )

        repository().search("rainb").test {
            val local = awaitItem()
            assertThat(local.albums.map { it.id }).containsExactly("local")
            assertThat(local.includesServerResults).isFalse()

            val merged = awaitItem()
            assertThat(merged.albums.map { it.id }).containsExactly("remote", "local").inOrder()
            assertThat(merged.songs.map { it.id }).containsExactly("remote-song")
            assertThat(merged.includesServerResults).isTrue()
            awaitComplete()
        }
        assertThat(db.albumDao().observe(SERVER_ID, "remote").first()).isNotNull()
        assertThat(server.searchQueries).containsExactly("rainb")
    }

    @Test
    fun `server results show a favorite still waiting to be sent`() = runTest {
        libraryWriter(db).writeAlbums(SERVER_ID, listOf(networkAlbum("al", name = "Rainbow Bridge")))
        pendingStars(db, FakeClientProvider(server)).record(SERVER_ID, MediaKind.Album, "al", starredAt = 5_000)
        server.searchResult = NetworkSearchResult3(album = listOf(networkAlbum("al", name = "Rainbow Bridge")))

        repository().search("rainb").test {
            assertThat(awaitItem().albums.single().starredAt).isEqualTo(5_000)
            assertThat(awaitItem().albums.single().starredAt).isEqualTo(5_000)
            awaitComplete()
        }
    }

    @Test
    fun `a failed server search leaves the local results`() = runTest {
        libraryWriter(db).writeAlbums(SERVER_ID, listOf(networkAlbum("local", name = "Rainbow Bridge")))
        server.searchError = SubsonicException.Network(java.io.IOException("offline"))

        repository().search("rainbow").test {
            assertThat(awaitItem().albums).hasSize(1)
            awaitComplete()
        }
    }

    @Test
    fun `signed out, the local results stand`() = runTest {
        libraryWriter(db).writeAlbums(SERVER_ID, listOf(networkAlbum("local", name = "Rainbow Bridge")))
        val signedOut = object : SubsonicClientProvider by FakeClientProvider(server) {
            override suspend fun client(serverId: String): SubsonicClient = throw RemoteException.NotSignedIn()
        }

        repository(signedOut).search("rainbow").test {
            assertThat(awaitItem().albums).hasSize(1)
            awaitComplete()
        }
    }

    @Test
    fun `Offline the server is not asked`() = runTest {
        libraryWriter(db).writeAlbums(SERVER_ID, listOf(networkAlbum("local", name = "Rainbow Bridge")))
        offlineMode.setOfflineMode(true)

        repository().search("rainbow").test {
            assertThat(awaitItem().albums).hasSize(1)
            awaitComplete()
        }
        assertThat(server.searchQueries).isEmpty()
    }

    @Test
    fun `playlists whose names match are found locally and kept when the server results arrive`() = runTest {
        db.playlistDao().upsertAll(
            listOf(
                PlaylistEntity(SERVER_ID, "p1", "Rainy Day"),
                PlaylistEntity(SERVER_ID, "p2", "Workout"),
            ),
        )
        server.searchResult = NetworkSearchResult3()

        repository().search("rain").test {
            assertThat(awaitItem().playlists.map { it.id }).containsExactly("p1")
            val merged = awaitItem()
            assertThat(merged.includesServerResults).isTrue()
            assertThat(merged.playlists.map { it.id }).containsExactly("p1")
            awaitComplete()
        }
        assertThat(repository().searchLocal("work").first().playlists.map { it.id }).containsExactly("p2")
    }
}
