package com.quantumff.segue.feature.nowplaying

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.play.SongInfoRequests
import com.quantumff.segue.core.data.repository.LyricsRepository
import com.quantumff.segue.core.data.repository.PlayQueueRemoteRepository
import com.quantumff.segue.core.data.repository.QueueSnapshotRepository
import com.quantumff.segue.core.data.repository.SongFileInfoRepository
import com.quantumff.segue.core.data.snackbar.SnackbarMessage
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.Lyrics
import com.quantumff.segue.core.model.LyricsSize
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.QueueSnapshot
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.RemotePlayQueue
import com.quantumff.segue.core.model.SleepTimer
import com.quantumff.segue.core.model.SongFileInfo
import com.quantumff.segue.core.playback.PlaybackController
import com.quantumff.segue.core.playback.media.isStarred
import com.quantumff.segue.core.playback.media.toMediaItem
import com.quantumff.segue.core.playback.service.FavoriteToggle
import com.quantumff.segue.core.playback.service.QueueEditor
import com.quantumff.segue.core.playback.service.SeguePlayer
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Now Playing's speed: the ⋮ menu's Speed sheet stores the chosen preset, and the playback service
 * applies it. And its double-tap favorite, through the service's own [FavoriteToggle], and the lyrics' text size, which is
 * stored too. The real [PlaybackController] is never connected: these tests send it no commands.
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
    private val starRatings = FakeStarRatingRepository()

    /** The playback service's player, on "s1"; [player] shows its hearts. */
    private val exo = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build()
        .apply { setMediaItem(TestData.song("s1").toMediaItem()) }

    private val favoriteToggle = CoroutineScope(mainDispatcherRule.testDispatcher).let { scope ->
        val editor = QueueEditor(SeguePlayer(exo), offline = { null })
        FavoriteToggle(exo, editor, starRatings, snackbars, callScope = scope, playerScope = scope) {
            val starred = checkNotNull(exo.currentMediaItem).isStarred
            player.state.update { it.copy(currentItem = it.currentItem?.copy(isStarred = starred)) }
        }
    }

    @After
    fun tearDown() = exo.release()

    private val viewModel by lazy {
        NowPlayingViewModel(
            player = player,
            playback = PlaybackController(
                ApplicationProvider.getApplicationContext<Context>(),
                QueueSyncEngine(NoRemoteQueue, NoSnapshot, preferences, TestScope()),
                artists,
                mainDispatcherRule.testDispatcher,
            ),
            favorites = favoriteToggle::favorite,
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
    fun `at normal speed with no sleep timer, the more button has no badge`() = runTest {
        backgroundScope.launchCollecting(viewModel.uiState)

        assertThat(viewModel.uiState.value.speed).isEqualTo(1f)
        assertThat(viewModel.uiState.value.moreBadge).isFalse()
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
    fun `a chosen speed the player answers with another speed shows the player's`() = runTest {
        backgroundScope.launchCollecting(viewModel.uiState)

        viewModel.setPlaybackSpeed(2f)
        player.state.update { it.copy(speed = 1.75f) }

        assertThat(viewModel.uiState.value.speed).isEqualTo(1.75f)
    }

    @Test
    fun `a running sleep timer badges the more button at normal speed`() = runTest {
        player.state.value = TestData.playerOn("s1").copy(sleepTimer = SleepTimer.EndOfTrack)
        backgroundScope.launchCollecting(viewModel.uiState)

        assertThat(viewModel.uiState.value.moreBadge).isTrue()
    }

    @Test
    fun `favorite current stars an unstarred song`() = runTest {
        backgroundScope.launchCollecting(viewModel.uiState)

        viewModel.favoriteCurrent()

        assertThat(viewModel.uiState.value.track?.isStarred).isTrue()
        assertThat(starRatings.starred[MediaKind.Song to "s1"]).isTrue()
    }

    @Test
    fun `favorite current leaves a favorite starred`() = runTest {
        backgroundScope.launchCollecting(viewModel.uiState)

        viewModel.favoriteCurrent()
        viewModel.favoriteCurrent()

        assertThat(viewModel.uiState.value.track?.isStarred).isTrue()
        assertThat(starRatings.starred[MediaKind.Song to "s1"]).isTrue()
    }

    @Test
    fun `favorite current reverts and says so when it can't be saved`() = runTest {
        starRatings.error = RemoteException.Unreachable(IOException("offline"))
        backgroundScope.launchCollecting(viewModel.uiState)

        viewModel.favoriteCurrent()

        assertThat(viewModel.uiState.value.track?.isStarred).isFalse()
        val message = checkNotNull(snackbars.current.value)
        assertThat(message.text.resolve(ApplicationProvider.getApplicationContext<Context>().resources))
            .isEqualTo("Couldn't update favorites")
        assertThat(message.duration).isEqualTo(SnackbarMessage.Duration.Short)
    }

    @Test
    fun `the lyrics show at the stored size`() = runTest {
        preferences.preferences.update { it.copy(lyricsSize = LyricsSize.Large) }
        backgroundScope.launchCollecting(viewModel.lyricsSize)

        assertThat(viewModel.lyricsSize.value).isEqualTo(LyricsSize.Large)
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
    fun `Info opens the current song's details`() = runTest {
        backgroundScope.launchCollecting(viewModel.uiState)

        viewModel.showInfo()

        assertThat(songInfo.songId.value).isEqualTo("s1")
    }

    private fun CoroutineScope.launchCollecting(flow: Flow<*>) = launch(UnconfinedTestDispatcher()) { flow.collect {} }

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
