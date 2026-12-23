package com.quantumff.segue.feature.nowplaying

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.play.SongInfoRequests
import com.quantumff.segue.core.data.repository.LyricsRepository
import com.quantumff.segue.core.data.repository.PlayQueueRemoteRepository
import com.quantumff.segue.core.data.repository.QueueSnapshotRepository
import com.quantumff.segue.core.data.repository.SongFileInfoRepository
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.Lyrics
import com.quantumff.segue.core.model.LyricsSize
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.QueueSnapshot
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.RemotePlayQueue
import com.quantumff.segue.core.model.SongFileInfo
import com.quantumff.segue.core.playback.PlaybackController
import com.quantumff.segue.core.playback.QueueControls
import com.quantumff.segue.core.playback.sync.QueueSyncEngine
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.play.FakePlayerStateSource
import com.quantumff.segue.core.testing.play.RecordingPlayIntents
import com.quantumff.segue.core.testing.play.mediaActionHandler
import com.quantumff.segue.core.testing.repository.FakeArtistRepository
import com.quantumff.segue.core.testing.repository.FakeLibraryRepository
import com.quantumff.segue.core.testing.repository.FakePlaylistRepository
import com.quantumff.segue.core.testing.repository.FakeStarRatingRepository
import com.quantumff.segue.core.testing.repository.FakeUserPreferencesRepository
import com.quantumff.segue.core.testing.repository.offlineLibraryView
import java.io.IOException
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Now Playing's speed: the ⋮ menu's Speed sheet stores the chosen preset, and the playback service
 * applies it. And the lyrics' text size, which is stored too, and saving and loading the server's
 * queue. The real [PlaybackController] is never connected: these tests send it no commands.
 */
@RunWith(RobolectricTestRunner::class)
class NowPlayingViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val preferences = FakeUserPreferencesRepository()
    private val player = FakePlayerStateSource(TestData.playerOn("s1"))
    private val artists = FakeArtistRepository()
    private val library = FakeLibraryRepository()
    private val playlists = FakePlaylistRepository()

    private val snackbars = Snackbars()
    private val songInfo = SongInfoRequests()
    private val queueControls = FakeQueueTransferControls()
    private val starRatings = FakeStarRatingRepository()

    private val viewModel by lazy {
        NowPlayingViewModel(
            player = player,
            queueControls = queueControls,
            playback = PlaybackController(
                ApplicationProvider.getApplicationContext<Context>(),
                QueueSyncEngine(NoRemoteQueue, NoSnapshot, preferences, TestScope()),
                artists,
                mainDispatcherRule.testDispatcher,
            ),
            favorites = {},
            library = library,
            lyricsRepository = NoLyrics,
            artists = artists,
            fileInfo = NoFileInfo,
            playIntents = RecordingPlayIntents(),
            playlists = playlists,
            snackbars = snackbars,
            offlineView = offlineLibraryView(artists = artists, library = library, playlists = playlists),
            preferences = preferences,
            mediaActions = mediaActionHandler(stars = starRatings, snackbars = snackbars, songInfo = songInfo),
            songInfo = songInfo,
        )
    }

    @Test
    fun `choosing a speed preset stores it and badges the more button`() = runTest {
        backgroundScope.launchCollecting(viewModel.uiState)

        viewModel.setPlaybackSpeed(1.5f)

        assertThat(preferences.preferences.value.playbackSpeed).isEqualTo(1.5f)
        assertThat(viewModel.uiState.value.speed).isEqualTo(1.5f)
        assertThat(viewModel.uiState.value.moreBadge).isTrue()
    }

    @Test
    fun `the speed shown is the one the player plays at`() = runTest {
        preferences.preferences.update { it.copy(playbackSpeed = 1.5f) }
        backgroundScope.launchCollecting(viewModel.uiState)

        // The service has not applied the stored speed (yet): Now Playing says what plays.
        assertThat(viewModel.uiState.value.speed).isEqualTo(1f)
        assertThat(viewModel.uiState.value.moreBadge).isFalse()

        player.state.update { it.copy(speed = 1.5f) }
        assertThat(viewModel.uiState.value.speed).isEqualTo(1.5f)
    }

    @Test
    fun `a chosen speed shows at once, then follows the player`() = runTest {
        backgroundScope.launchCollecting(viewModel.uiState)

        viewModel.setPlaybackSpeed(1.5f)
        assertThat(viewModel.uiState.value.speed).isEqualTo(1.5f)

        player.state.update { it.copy(speed = 1.5f) }
        assertThat(viewModel.uiState.value.speed).isEqualTo(1.5f)

        // Changed from elsewhere, such as a car's controls.
        player.state.update { it.copy(speed = 1.25f) }
        assertThat(viewModel.uiState.value.speed).isEqualTo(1.25f)
    }

    @Test
    fun `stepping the lyrics size stores it, and stops at the largest and smallest`() = runTest {
        backgroundScope.launchCollecting(viewModel.lyricsSize)

        viewModel.stepLyricsSize(1)
        assertThat(preferences.preferences.value.lyricsSize).isEqualTo(LyricsSize.Large)
        assertThat(viewModel.lyricsSize.value).isEqualTo(LyricsSize.Large)

        viewModel.stepLyricsSize(1)
        viewModel.stepLyricsSize(1)
        assertThat(preferences.preferences.value.lyricsSize).isEqualTo(LyricsSize.ExtraLarge)

        viewModel.stepLyricsSize(-3)
        viewModel.stepLyricsSize(-1)
        assertThat(preferences.preferences.value.lyricsSize).isEqualTo(LyricsSize.Small)
        assertThat(viewModel.lyricsSize.value).isEqualTo(LyricsSize.Small)
    }

    @Test
    fun `a related song favorited from its menu shows it, and a failed change is taken back`() = runTest {
        library.songsState.value = listOf(TestData.song("s1", artistId = "ar"))
        artists.similarSongs = listOf(TestData.song("r1"))
        backgroundScope.launchCollecting(viewModel.uiState)
        backgroundScope.launchCollecting(viewModel.related)
        viewModel.setVisiblePanels(setOf(NowPlayingPanel.Related))
        fun related() = (viewModel.related.value as RelatedUiState.Loaded).songs.single()

        viewModel.onSongAction(related(), MediaAction.Favorite, MediaActionHost())
        assertThat(related().isStarred).isTrue()
        assertThat(starRatings.starred).containsExactly(MediaKind.Song to "r1", true)

        starRatings.error = RemoteException.Unreachable(IOException())
        viewModel.onSongAction(related(), MediaAction.Unfavorite, MediaActionHost())
        assertThat(related().isStarred).isTrue()
        assertThat(snackbars.current.value).isNotNull()
    }

    @Test
    fun `loading the server's queue over songs offers it, and replaces them once confirmed`() = runTest {
        player.state.update { it.copy(queue = persistentListOf(checkNotNull(it.currentItem))) }
        queueControls.saved = savedQueue
        backgroundScope.launchCollecting(viewModel.uiState)

        viewModel.loadQueueFromServer()
        assertThat(viewModel.uiState.value.queueLoadOffer)
            .isEqualTo(QueueLoadOffer(songCount = 2, deviceName = "Feishin"))
        assertThat(queueControls.adopted).isEmpty()

        viewModel.confirmQueueLoad()
        assertThat(viewModel.uiState.value.queueLoadOffer).isNull()
        assertThat(queueControls.adopted).containsExactly(savedQueue)
        assertThat(shownSnackbar()).isEqualTo("Loaded 2 songs from the server")
    }

    @Test
    fun `a declined load leaves the queue`() = runTest {
        player.state.update { it.copy(queue = persistentListOf(checkNotNull(it.currentItem))) }
        queueControls.saved = savedQueue
        backgroundScope.launchCollecting(viewModel.uiState)

        viewModel.loadQueueFromServer()
        viewModel.cancelQueueLoad()

        assertThat(viewModel.uiState.value.queueLoadOffer).isNull()
        assertThat(queueControls.adopted).isEmpty()
        assertThat(snackbars.current.value).isNull()
    }

    @Test
    fun `saving and loading the server's queue say how they went`() = runTest {
        viewModel.saveQueueToServer()
        assertThat(shownSnackbar()).isEqualTo("Saved the queue to the server")

        viewModel.loadQueueFromServer()
        assertThat(shownSnackbar()).isEqualTo("No queue is saved on the server")

        queueControls.error = RemoteException.Unreachable(IOException())
        viewModel.saveQueueToServer()
        assertThat(shownSnackbar()).isEqualTo("Could not save the queue to the server")
        viewModel.loadQueueFromServer()
        assertThat(shownSnackbar()).isEqualTo("Could not load the queue from the server")
    }

    @Test
    fun `a load confirmed while a save runs replaces the queue once the save is done`() = runTest {
        player.state.update { it.copy(queue = persistentListOf(checkNotNull(it.currentItem))) }
        queueControls.saved = savedQueue
        backgroundScope.launchCollecting(viewModel.uiState)
        viewModel.loadQueueFromServer()

        val upload = CompletableDeferred<Unit>()
        queueControls.upload = upload
        viewModel.saveQueueToServer()
        viewModel.confirmQueueLoad()
        assertThat(queueControls.adopted).isEmpty()

        upload.complete(Unit)
        assertThat(queueControls.adopted).containsExactly(savedQueue)
    }

    private val savedQueue = RemotePlayQueue(
        songs = persistentListOf(TestData.song("q1"), TestData.song("q2")),
        currentIndex = 0,
        positionMillis = 0,
        changedAt = null,
        changedBy = "Feishin",
    )

    /** The snackbar on screen, which this then dismisses for the next. */
    private fun shownSnackbar(): String {
        val message = checkNotNull(snackbars.current.value)
        snackbars.onDismiss(message)
        return message.text.resolve(ApplicationProvider.getApplicationContext<Context>().resources)
    }

    private fun CoroutineScope.launchCollecting(flow: Flow<*>) = launch(UnconfinedTestDispatcher()) { flow.collect {} }

    /** The server's queue: [saved], or [error] for every request. */
    private class FakeQueueTransferControls : QueueControls {
        var saved: RemotePlayQueue? = null
        var error: RemoteException? = null
        val adopted = mutableListOf<RemotePlayQueue>()

        /** An upload lasts until this completes. */
        var upload = CompletableDeferred(Unit)

        override suspend fun uploadQueue(): Boolean {
            upload.await()
            return error?.let { throw it } ?: true
        }

        override suspend fun fetchRemoteQueue(): RemotePlayQueue? = error?.let { throw it } ?: saved

        override suspend fun adoptDownloadedQueue(queue: RemotePlayQueue): Boolean = adopted.add(queue)

        override fun playItem(timelineIndex: Int) = Unit

        override fun move(from: Int, to: Int) = Unit

        override fun remove(timelineIndex: Int) = Unit

        override fun undoRemove() = Unit

        override fun toggleFavorite(songId: String?) = Unit

        override fun adoptRemoteQueue() = Unit

        override fun dismissRemoteQueue() = Unit
    }

    private object NoLyrics : LyricsRepository {
        override suspend fun lyrics(songId: String): ImmutableList<Lyrics> = persistentListOf()
    }

    private object NoFileInfo : SongFileInfoRepository {
        override suspend fun fileInfo(songId: String) =
            SongFileInfo(path = null, samplingRate = null, bitDepth = null, channelCount = null)
    }

    private object NoRemoteQueue : PlayQueueRemoteRepository {
        override suspend fun fetch(): RemotePlayQueue? = null

        override suspend fun save(songIds: List<String>, currentIndex: Int, positionMillis: Long) = Unit

        override suspend fun deviceClientName(): String = "Segue-test"
    }

    private object NoSnapshot : QueueSnapshotRepository {
        override val snapshot: Flow<QueueSnapshot?> = flowOf(null)

        override suspend fun save(songIds: List<String>, currentIndex: Int, positionMillis: Long, source: QueueSource) =
            Unit

        override suspend fun seenRemoteChange(): Long? = null

        override suspend fun markRemoteChangeSeen(changedAt: Long) = Unit
    }
}
