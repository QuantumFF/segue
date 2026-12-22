package com.quantumff.segue.core.data.repository

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.testing.FakeClientProvider
import com.quantumff.segue.core.data.testing.FakeClock
import com.quantumff.segue.core.data.testing.FakeSubsonicClient
import com.quantumff.segue.core.data.testing.SERVER_ID
import com.quantumff.segue.core.data.testing.inMemoryDatabase
import com.quantumff.segue.core.data.testing.libraryWriter
import com.quantumff.segue.core.data.testing.networkAlbum
import com.quantumff.segue.core.data.testing.pendingStars
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.network.SubsonicException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StarRatingRepositoryTest {
    private val db = inMemoryDatabase()
    private val server = FakeSubsonicClient()
    private val clients = FakeClientProvider(server)
    private val pendingStars = pendingStars(db, clients)
    private val flushRequests = mutableListOf<String>()
    private val clock = FakeClock(now = 5_000)

    @Before
    fun setUp() = kotlinx.coroutines.runBlocking {
        libraryWriter(db).writeAlbums(SERVER_ID, listOf(networkAlbum("al")))
    }

    @After
    fun tearDown() = db.close()

    private fun TestScope.repository() = OptimisticStarRatingRepository(
        clients = clients,
        songDao = db.songDao(),
        albumDao = db.albumDao(),
        artistDao = db.artistDao(),
        pendingStars = pendingStars,
        scheduler = { flushRequests += it },
        clock = clock,
        ioDispatcher = StandardTestDispatcher(testScheduler),
    )

    /** The next call can't reach the server. */
    private fun goOffline() {
        server.nextWriteError = SubsonicException.Network(java.io.IOException("offline"))
    }

    private suspend fun song() = db.songDao().observe(SERVER_ID, "al-s1").first()!!

    @Test
    fun `starring updates Room and the server`() = runTest {
        repository().setStarred(MediaKind.Song, "al-s1", starred = true)

        assertThat(song().starredAt).isEqualTo(5_000)
        assertThat(server.starCalls).containsExactly("star songs=[al-s1] albums=[] artists=[]")
    }

    @Test
    fun `favoriting a favorite keeps its date and does not ask the server`() = runTest {
        val repository = repository()
        repository.setStarred(MediaKind.Song, "al-s1", starred = true)
        clock.now = 9_000

        repository.setStarred(MediaKind.Song, "al-s1", starred = true)

        assertThat(song().starredAt).isEqualTo(5_000)
        assertThat(server.starCalls).hasSize(1)
    }

    @Test
    fun `favoriting while the server is unreachable keeps the favorite and reports no failure`() = runTest {
        goOffline()

        repository().setStarred(MediaKind.Song, "al-s1", starred = true)

        assertThat(song().starredAt).isEqualTo(5_000)
        assertThat(server.starCalls).isEmpty()
        assertThat(flushRequests).containsExactly(SERVER_ID)
    }

    @Test
    fun `unfavoriting while unreachable keeps the item unfavorited`() = runTest {
        val repository = repository()
        repository.setStarred(MediaKind.Album, "al", starred = true)
        goOffline()

        repository.setStarred(MediaKind.Album, "al", starred = false)

        assertThat(db.albumDao().observe(SERVER_ID, "al").first()!!.starredAt).isNull()
        pendingStars.flush(SERVER_ID)
        assertThat(server.starCalls.last()).isEqualTo("unstar songs=[] albums=[al] artists=[]")
    }

    @Test
    fun `a waiting favorite is sent once, by a flush in a new process`() = runTest {
        goOffline()
        repository().setStarred(MediaKind.Song, "al-s1", starred = true)

        // Nothing but Room carries over.
        pendingStars(db, clients).flush(SERVER_ID)
        pendingStars(db, clients).flush(SERVER_ID)

        assertThat(server.starCalls).containsExactly("star songs=[al-s1] albums=[] artists=[]")
        assertThat(song().starredAt).isEqualTo(5_000)
    }

    @Test
    fun `a favorite stays waiting while the flush can't reach the server either`() = runTest {
        goOffline()
        repository().setStarred(MediaKind.Song, "al-s1", starred = true)
        goOffline()

        val error = runCatching { pendingStars.flush(SERVER_ID) }.exceptionOrNull()

        assertThat(error).isInstanceOf(RemoteException.Unreachable::class.java)
        assertThat(song().starredAt).isEqualTo(5_000)
        pendingStars.flush(SERVER_ID)
        assertThat(server.starCalls).hasSize(1)
    }

    @Test
    fun `favoriting then unfavoriting offline sends only the unfavorite`() = runTest {
        val repository = repository()
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s1", starred = true)
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s1", starred = false)

        pendingStars.flush(SERVER_ID)

        assertThat(server.starCalls).containsExactly("unstar songs=[al-s1] albums=[] artists=[]")
        assertThat(song().starredAt).isNull()
    }

    @Test
    fun `an answered change replaces one still waiting`() = runTest {
        val repository = repository()
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s1", starred = true)
        repository.setStarred(MediaKind.Song, "al-s1", starred = false)

        pendingStars.flush(SERVER_ID)

        assertThat(server.starCalls).containsExactly("unstar songs=[al-s1] albums=[] artists=[]")
    }

    @Test
    fun `a favorite refused by the flush is dropped, the item goes back, and the rest are sent`() = runTest {
        val repository = repository()
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s1", starred = true)
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s2", starred = true)
        server.nextWriteError = SubsonicException.NotFound("no such song")

        pendingStars.flush(SERVER_ID)
        pendingStars.flush(SERVER_ID)

        assertThat(song().starredAt).isNull()
        assertThat(server.starCalls).containsExactly("star songs=[al-s2] albums=[] artists=[]")
    }

    @Test
    fun `a favorite that gets an HTTP error keeps waiting without holding up the rest`() = runTest {
        val repository = repository()
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s1", starred = true)
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s2", starred = true)
        server.nextWriteError = SubsonicException.Http(403)

        val error = runCatching { pendingStars.flush(SERVER_ID) }.exceptionOrNull()

        // Still reported, so the job tries it again later.
        assertThat((error as RemoteException.Unreachable).httpCode).isEqualTo(403)
        assertThat(server.starCalls).containsExactly("star songs=[al-s2] albums=[] artists=[]")
        assertThat(song().starredAt).isEqualTo(5_000)
        pendingStars.flush(SERVER_ID)
        assertThat(server.starCalls.last()).isEqualTo("star songs=[al-s1] albums=[] artists=[]")
        assertThat(server.starCalls).hasSize(2)
    }

    @Test
    fun `a flush stops at the first change when the server can't be reached or is down behind a proxy`() = runTest {
        val repository = repository()
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s1", starred = true)
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s2", starred = true)

        listOf(SubsonicException.Network(java.io.IOException("offline")), SubsonicException.Http(502)).forEach {
            server.nextWriteError = it
            runCatching { pendingStars.flush(SERVER_ID) }
            assertThat(server.starCalls).isEmpty()
        }
    }

    @Test
    fun `waiting favorites are kept when the login is rejected, and sent after signing in again`() = runTest {
        val repository = repository()
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s1", starred = true)
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s2", starred = true)
        server.nextWriteError = SubsonicException.WrongCredentials("wrong password")

        val error = runCatching { pendingStars.flush(SERVER_ID) }.exceptionOrNull()

        assertThat(error).isInstanceOf(RemoteException.AuthFailed::class.java)
        assertThat(song().starredAt).isEqualTo(5_000)
        assertThat(server.starCalls).isEmpty()
        pendingStars.flush(SERVER_ID)
        assertThat(server.starCalls).containsExactly(
            "star songs=[al-s1] albums=[] artists=[]",
            "star songs=[al-s2] albums=[] artists=[]",
        ).inOrder()
    }

    @Test
    fun `offline changes that end refused go back to the state before the first of them`() = runTest {
        val repository = repository()
        repository.setStarred(MediaKind.Song, "al-s1", starred = true)
        clock.now = 9_000
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s1", starred = false)
        goOffline()
        repository.setStarred(MediaKind.Song, "al-s1", starred = true)
        server.nextWriteError = SubsonicException.Generic("nope")

        pendingStars.flush(SERVER_ID)

        assertThat(song().starredAt).isEqualTo(5_000)
    }

    @Test
    fun `a waiting favorite survives a library refresh, and goes back to what that brought if refused`() = runTest {
        goOffline()
        repository().setStarred(MediaKind.Album, "al", starred = false)
        val starredElsewhere = networkAlbum("al").copy(starred = "2024-01-01T00:00:00Z")

        libraryWriter(db).writeAlbums(SERVER_ID, listOf(starredElsewhere))
        assertThat(db.albumDao().observe(SERVER_ID, "al").first()!!.starredAt).isNull()

        server.nextWriteError = SubsonicException.Generic("nope")
        pendingStars.flush(SERVER_ID)
        assertThat(db.albumDao().observe(SERVER_ID, "al").first()!!.starredAt).isEqualTo(1_704_067_200_000)
    }

    @Test
    fun `waiting favorites go to the account they were made on`() = runTest {
        goOffline()
        repository().setStarred(MediaKind.Song, "al-s1", starred = true)

        pendingStars.flush("other")
        assertThat(server.starCalls).isEmpty()

        db.serverDataDao().deleteServer(SERVER_ID)
        pendingStars.flush(SERVER_ID)
        assertThat(server.starCalls).isEmpty()
    }

    @Test
    fun `a favorite whose caller goes away while it is sent still reaches the server`() = runTest {
        val repository = repository()
        val answer = CompletableDeferred<Unit>()
        server.onStar = { answer.await() }
        val call = launch { repository.setStarred(MediaKind.Song, "al-s1", starred = true) }
        server.starStarted.receive()

        call.cancelAndJoin()
        server.onStar = null

        assertThat(flushRequests).containsExactly(SERVER_ID)
        pendingStars.flush(SERVER_ID)
        assertThat(server.starCalls).containsExactly("star songs=[al-s1] albums=[] artists=[]")
    }

    @Test
    fun `a change made while an earlier one is sent goes out after it, and goes back to it if refused`() = runTest {
        val repository = repository()
        val answer = CompletableDeferred<Unit>()
        server.onStar = { answer.await() }
        val first = launch { repository.setStarred(MediaKind.Song, "al-s1", starred = true) }
        server.starStarted.receive()
        val second = async { runCatching { repository.setStarred(MediaKind.Song, "al-s1", starred = false) } }
        db.songDao().observe(SERVER_ID, "al-s1").first { it?.starredAt == null }
        server.onStar = null
        server.unstarError = SubsonicException.Generic("nope")

        answer.complete(Unit)
        first.join()

        assertThat(second.await().exceptionOrNull()).isInstanceOf(RemoteException.ServerError::class.java)
        assertThat(server.starCalls).containsExactly("star songs=[al-s1] albums=[] artists=[]")
        assertThat(song().starredAt).isEqualTo(5_000)
    }

    @Test
    fun `a refused favorite is rolled back and reported`() = runTest {
        server.nextWriteError = SubsonicException.Generic("nope")

        val error = runCatching { repository().setStarred(MediaKind.Song, "al-s1", starred = true) }.exceptionOrNull()

        assertThat(error).isInstanceOf(RemoteException.ServerError::class.java)
        assertThat(song().starredAt).isNull()
        assertThat(flushRequests).isEmpty()
        pendingStars.flush(SERVER_ID)
        assertThat(server.starCalls).isEmpty()
    }

    @Test
    fun `unstarring an album clears it`() = runTest {
        val repository = repository()
        repository.setStarred(MediaKind.Album, "al", starred = true)
        repository.setStarred(MediaKind.Album, "al", starred = false)

        assertThat(db.albumDao().observe(SERVER_ID, "al").first()!!.starredAt).isNull()
        assertThat(server.starCalls.last()).isEqualTo("unstar songs=[] albums=[al] artists=[]")
    }

    @Test
    fun `rating 0 clears the rating, and a failed rating rolls back`() = runTest {
        val repository = repository()
        repository.setRating(MediaKind.Song, "al-s1", 4)
        assertThat(song().userRating).isEqualTo(4)

        server.nextWriteError = SubsonicException.Generic("nope")
        runCatching { repository.setRating(MediaKind.Song, "al-s1", 0) }
        assertThat(song().userRating).isEqualTo(4)

        repository.setRating(MediaKind.Song, "al-s1", 0)
        assertThat(song().userRating).isNull()
        assertThat(server.starCalls).containsExactly("rate al-s1 4", "rate al-s1 0").inOrder()
    }
}
