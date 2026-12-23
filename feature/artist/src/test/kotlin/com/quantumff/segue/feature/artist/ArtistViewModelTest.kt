package com.quantumff.segue.feature.artist

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.R as DataR
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.data.snackbar.offline
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.AlbumPlayRequest
import com.quantumff.segue.core.model.AlbumSource
import com.quantumff.segue.core.model.ArtistInfo
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.DownloadStatus
import com.quantumff.segue.core.model.HeroPlayback
import com.quantumff.segue.core.model.InstantMixSeed
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.PinAction
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.PlayTarget
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.SongDownload
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.play.FakePlayerStateSource
import com.quantumff.segue.core.testing.play.RecordingPlayIntents
import com.quantumff.segue.core.testing.play.RecordingPlayerTransport
import com.quantumff.segue.core.testing.play.mediaActionHandler
import com.quantumff.segue.core.testing.repository.FakeArtistRepository
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakeStarRatingRepository
import com.quantumff.segue.core.testing.repository.offlineLibraryView
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class ArtistViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val artists = FakeArtistRepository()
    private val stars = FakeStarRatingRepository()
    private val play = RecordingPlayIntents()
    private val player = FakePlayerStateSource()
    private val transport = RecordingPlayerTransport()
    private val snackbars = Snackbars()

    private val ownAlbum = TestData.album("own", artistId = "artist-1", songCount = 10)
    private val guestAlbum = TestData.album("guest", artistId = "someone-else", songCount = 12)

    private fun viewModel() = ArtistViewModel(
        savedStateHandle = SavedStateHandle(mapOf(ArtistViewModel.ARTIST_ID_KEY to "artist-1")),
        artistRepository = artists,
        starRatingRepository = stars,
        downloadRepository = downloads,
        offlineView = offlineLibraryView(offlineMode, downloads),
        playIntents = play,
        playerState = player,
        transport = transport,
        mediaActions = mediaActionHandler(play, downloads, stars, artists = artists),
        snackbars = snackbars,
    )

    private val downloads = FakeDownloadRepository()
    private val offlineMode = FakeOfflineModeRepository()

    private fun completed(id: String) = SongDownload(id, DownloadState.Completed, progress = 1f)

    private fun seed() {
        artists.artistsState.value = listOf(TestData.artist("artist-1", albumCount = 1))
        artists.albumsByArtist.value = mapOf("artist-1" to listOf(ownAlbum, guestAlbum))
    }

    @Test
    fun albumsAreSplitIntoOwnAndAppearsOn() = runTest {
        seed()
        viewModel().uiState.test {
            val state = awaitItem() as ArtistUiState.Success
            assertThat(state.albums.map { it.id }).containsExactly("own")
            assertThat(state.appearsOn.map { it.id }).containsExactly("guest")
            assertThat(state.trackCount).isEqualTo(22)
        }
    }

    @Test
    fun ownAlbumsAreGroupedByReleaseTypeBeforeAppearsOn() = runTest {
        artists.artistsState.value = listOf(TestData.artist("artist-1", albumCount = 4))
        artists.albumsByArtist.value = mapOf(
            "artist-1" to listOf(
                TestData.album("single", artistId = "artist-1", year = 2022, releaseTypes = listOf("single")),
                TestData.album("lp", artistId = "artist-1", year = 2021, releaseTypes = listOf("album")),
                TestData.album("guest", artistId = "someone-else", year = 2020, releaseTypes = listOf("album")),
                TestData.album("ep", artistId = "artist-1", year = 2019, releaseTypes = listOf("ep")),
                TestData.album("hits", artistId = "artist-1", year = 2018, releaseTypes = listOf("compilation")),
            ),
        )
        viewModel().uiState.test {
            val state = awaitItem() as ArtistUiState.Success
            assertThat(state.albums.map { it.id }).containsExactly("lp")
            assertThat(state.epsAndSingles.map { it.id }).containsExactly("single", "ep").inOrder()
            assertThat(state.compilations.map { it.id }).containsExactly("hits")
            assertThat(state.appearsOn.map { it.id }).containsExactly("guest")
        }
    }

    @Test
    fun withoutReleaseTypesTheOwnAlbumsAreOneAlbumsSectionNewestFirst() = runTest {
        artists.artistsState.value = listOf(TestData.artist("artist-1", albumCount = 3))
        artists.albumsByArtist.value = mapOf(
            "artist-1" to listOf(
                TestData.album("2001", artistId = "artist-1", year = 2001),
                TestData.album("undated", artistId = "artist-1", year = null),
                TestData.album("2015", artistId = "artist-1", year = 2015),
                TestData.album("2008", artistId = "artist-1", year = 2008),
            ),
        )
        viewModel().uiState.test {
            val state = awaitItem() as ArtistUiState.Success
            assertThat(state.albums.map { it.id }).containsExactly("2015", "2008", "2001", "undated").inOrder()
            assertThat(state.epsAndSingles).isEmpty()
            assertThat(state.compilations).isEmpty()
            assertThat(state.appearsOn).isEmpty()
        }
    }

    @Test
    fun topSongsAndInfoFillTheirSections() = runTest {
        seed()
        artists.topSongs = listOf(TestData.song("t1"), TestData.song("t2"))
        artists.info = ArtistInfo("Bio", persistentListOf(TestData.artist("artist-2")))
        viewModel().uiState.test {
            val state = awaitItem() as ArtistUiState.Success
            assertThat(state.topSongs.map { it.id }).containsExactly("t1", "t2").inOrder()
            assertThat(state.similarArtists.map { it.id }).containsExactly("artist-2")
            assertThat(state.biography).isEqualTo("Bio")
        }
    }

    @Test
    fun withoutTopSongsTheLibrarysMostPlayedStandInAndPlayFromATap() = runTest {
        seed()
        val library = persistentListOf(TestData.song("played"), TestData.song("unplayed"))
        artists.songsByArtist.value = mapOf("artist-1" to library)
        val viewModel = viewModel()
        viewModel.uiState.test {
            val state = expectMostRecentItem() as ArtistUiState.Success
            assertThat(state.areTopSongsFromLibrary).isTrue()
            assertThat(state.topSongs).containsExactlyElementsIn(library).inOrder()

            viewModel.playTopSong(index = 1)
            assertThat(play.plays.single().target).isEqualTo(PlayTarget.Songs(library, 1))
        }
    }

    @Test
    fun offlineDownloadedLibrarySongsStandInOnceNoTopSongShownCanPlay() = runTest {
        seed()
        artists.topSongs = List(6) { TestData.song("t$it") }
        artists.songsByArtist.value =
            mapOf("artist-1" to persistentListOf(TestData.song("streamed"), TestData.song("kept")))
        // The sixth top song is downloaded, but the page only shows five.
        downloads.songDownloads.value = persistentMapOf("kept" to completed("kept"), "t5" to completed("t5"))
        viewModel().uiState.test {
            assertThat((expectMostRecentItem() as ArtistUiState.Success).areTopSongsFromLibrary).isFalse()

            offlineMode.isOffline.value = true
            val offline = expectMostRecentItem() as ArtistUiState.Success
            assertThat(offline.areTopSongsFromLibrary).isTrue()
            assertThat(offline.topSongs.map { it.id }).containsExactly("kept")

            downloads.songDownloads.value = persistentMapOf("t0" to completed("t0"))
            val playable = expectMostRecentItem() as ArtistUiState.Success
            assertThat(playable.areTopSongsFromLibrary).isFalse()
            assertThat(playable.topSongs).hasSize(6)
        }
    }

    @Test
    fun aTopSongShowsTheHeartTheLibraryHasForIt() = runTest {
        seed()
        artists.topSongs = listOf(TestData.song("t1"), TestData.song("t2"))
        viewModel().uiState.test {
            fun hearts(state: ArtistUiState) = (state as ArtistUiState.Success).topSongs.map { it.isStarred }
            assertThat(hearts(expectMostRecentItem())).containsExactly(false, false).inOrder()

            // Favorited elsewhere, such as from the player.
            artists.songsByArtist.value =
                mapOf("artist-1" to persistentListOf(TestData.song("t2").copy(starredAt = 1L)))
            assertThat(hearts(expectMostRecentItem())).containsExactly(false, true).inOrder()
        }
    }

    @Test
    fun whileTheTopSongsLoadNothingStandsInForThem() = runTest {
        seed()
        artists.topSongs = listOf(TestData.song("hit"))
        artists.topSongsDelay = 1.seconds
        artists.songsByArtist.value = mapOf("artist-1" to persistentListOf(TestData.song("played")))
        viewModel().uiState.test {
            assertThat((expectMostRecentItem() as ArtistUiState.Success).topSongs).isEmpty()
            assertThat((awaitItem() as ArtistUiState.Success).topSongs.map { it.id }).containsExactly("hit")
        }
    }

    @Test
    fun theCurrentSongsTopSongRowIsMarkedAndFollowsThePlayer() = runTest {
        seed()
        artists.topSongs = listOf(TestData.song("t1"), TestData.song("t2"))
        viewModel().uiState.test {
            fun marks(state: ArtistUiState) = (state as ArtistUiState.Success).let { success ->
                success.topSongs.map { song ->
                    val row = success.topSongRows.row(song, asTable = false)
                    row.isCurrent to row.isPlaying
                }
            }
            assertThat(marks(awaitItem())).containsExactly(false to false, false to false).inOrder()

            player.state.value = TestData.playerOn("t2", isPlaying = true)
            assertThat(marks(awaitItem())).containsExactly(false to false, true to true).inOrder()

            player.state.value = TestData.playerOn("t2", isPlaying = false)
            assertThat(marks(awaitItem())).containsExactly(false to false, true to false).inOrder()

            player.state.value = TestData.playerOn("t1", isPlaying = true)
            assertThat(marks(awaitItem())).containsExactly(true to true, false to false).inOrder()

            player.state.value = TestData.playerOn("elsewhere", isPlaying = true)
            assertThat(marks(awaitItem())).containsExactly(false to false, false to false).inOrder()
        }
    }

    @Test
    fun onlineTheStatusIsOnline() = runTest {
        seed()
        viewModel().uiState.test {
            assertThat((awaitItem() as ArtistUiState.Success).offlineStatus).isEqualTo(OfflineStatus.Online)
        }
    }

    @Test
    fun offlineWithoutANetworkShowsTheDownloadsStatus() = runTest {
        seed()
        offlineMode.isOffline.value = true
        artists.error = RemoteException.Unreachable(IOException("offline"))
        viewModel().uiState.test {
            assertThat((awaitItem() as ArtistUiState.Success).offlineStatus).isEqualTo(OfflineStatus.ShowingDownloads)
        }
    }

    @Test
    fun offlineModeShowsItsOwnStatus() = runTest {
        seed()
        offlineMode.setOfflineMode(true)
        viewModel().uiState.test {
            assertThat(
                (awaitItem() as ArtistUiState.Success).offlineStatus,
            ).isEqualTo(OfflineStatus.ShowingDownloadsInOfflineMode)
        }
    }

    @Test
    fun retryWhileOfflineSaysSoWithoutAskingTheServer() = runTest {
        seed()
        val viewModel = viewModel()
        offlineMode.isOffline.value = true
        val refreshes = artists.refreshed.size

        viewModel.retry()

        assertThat(artists.refreshed).hasSize(refreshes)
        assertThat(snackbars.current.value?.text).isEqualTo(SnackbarText.offline)
    }

    @Test
    fun retryOnlineRefetchesTheArtist() = runTest {
        seed()
        val viewModel = viewModel()
        val refreshes = artists.refreshed.size

        viewModel.retry()

        assertThat(artists.refreshed).hasSize(refreshes + 1)
    }

    @Test
    fun remoteFailuresHideOptionalSectionsAndMarkOffline() = runTest {
        seed()
        artists.info = ArtistInfo("Bio", persistentListOf(TestData.artist("artist-2")))
        artists.error = RemoteException.Unreachable(IOException("offline"))
        viewModel().uiState.test {
            val state = awaitItem() as ArtistUiState.Success
            assertThat(state.offlineStatus).isEqualTo(OfflineStatus.ShowingCachedLibrary)
            assertThat(state.similarArtists).isEmpty()
            assertThat(state.biography).isNull()
            assertThat(state.topSongs).isEmpty()
        }
    }

    @Test
    fun noCachedArtistAndFailedRefreshIsError() = runTest {
        artists.error = RemoteException.Unreachable(IOException("offline"))
        viewModel().uiState.test { assertThat(awaitItem()).isEqualTo(ArtistUiState.Error) }
    }

    @Test
    fun playAlbumsButtonsQueueTheArtistsAlbumsWithTheChosenOrderAndPlacement() = runTest {
        val viewModel = viewModel()

        viewModel.playAlbums(AlbumOrder.InOrder, QueuePlacement.Replace)
        viewModel.playAlbums(AlbumOrder.Shuffled, QueuePlacement.Next)
        viewModel.playAlbums(AlbumOrder.InOrder, QueuePlacement.End)

        val artist = AlbumSource.Artist("artist-1")
        assertThat(play.albumRequests).containsExactly(
            AlbumPlayRequest(artist, AlbumOrder.InOrder, QueuePlacement.Replace),
            AlbumPlayRequest(artist, AlbumOrder.Shuffled, QueuePlacement.Next),
            AlbumPlayRequest(artist, AlbumOrder.InOrder, QueuePlacement.End),
        ).inOrder()
    }

    @Test
    fun playIsTheArtistTopSongsPlayFromATapAndShuffleAlbumsUsesTheArtist() = runTest {
        seed()
        val top = listOf(TestData.song("t1"), TestData.song("t2"))
        artists.topSongs = top
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.play(shuffle = true)
        viewModel.playTopSong(index = 1)
        viewModel.shuffleAlbums()

        val source = QueueSource.Artist("artist-1", "Artist artist-1")
        assertThat(play.plays).containsExactly(
            RecordingPlayIntents.Play(PlayTarget.Artist("artist-1"), QueuePlacement.Replace, shuffle = true, source),
            RecordingPlayIntents.Play(PlayTarget.Songs(top, 1), QueuePlacement.Replace, shuffle = false, source),
        ).inOrder()
        assertThat(play.albumPlays).containsExactly(
            RecordingPlayIntents.AlbumPlay(
                AlbumPlayRequest(AlbumSource.Artist("artist-1"), AlbumOrder.Shuffled),
                source,
            ),
        )
    }

    @Test
    fun theHeroShowsPauseOnlyWhileThisArtistIsThePlayingSource() = runTest {
        seed()
        viewModel().uiState.test {
            fun hero(state: ArtistUiState) = (state as ArtistUiState.Success).heroPlayback
            assertThat(hero(awaitItem())).isEqualTo(HeroPlayback.NotSource)

            player.state.value = playing(QueueSource.Artist("artist-1", "Artist artist-1"), isPlaying = true)
            assertThat(hero(awaitItem())).isEqualTo(HeroPlayback.Playing)

            player.state.value = playing(QueueSource.Artist("artist-1", "Artist artist-1"), isPlaying = false)
            assertThat(hero(awaitItem())).isEqualTo(HeroPlayback.Paused)

            // Ids are unique per kind only: an album with this artist's id is another source.
            player.state.value = playing(QueueSource.Album("artist-1", "Album"), isPlaying = true)
            assertThat(hero(awaitItem())).isEqualTo(HeroPlayback.NotSource)

            player.state.value = playing(QueueSource.Artist("artist-1", "Artist artist-1"), isPlaying = true)
            assertThat(hero(awaitItem())).isEqualTo(HeroPlayback.Playing)

            player.state.value = playing(QueueSource.Artist("artist-2", "Artist artist-2"), isPlaying = true)
            assertThat(hero(awaitItem())).isEqualTo(HeroPlayback.NotSource)
        }
    }

    @Test
    fun heroPlayPausesThePlayingArtistResumesItWhenPausedAndOtherwiseReplacesTheQueue() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        val thisArtist = QueueSource.Artist("artist-1", "Artist artist-1")

        player.state.value = playing(thisArtist, isPlaying = true)
        viewModel.onHeroPlay()
        player.state.value = playing(thisArtist, isPlaying = false)
        viewModel.onHeroPlay()

        assertThat(transport.commands).containsExactly(
            RecordingPlayerTransport.Command.Pause,
            RecordingPlayerTransport.Command.Play,
        ).inOrder()
        assertThat(play.intents).isEmpty()

        player.state.value = playing(QueueSource.InstantMix("Someone"), isPlaying = true)
        viewModel.onHeroPlay()

        assertThat(play.plays).containsExactly(
            RecordingPlayIntents.Play(
                PlayTarget.Artist("artist-1"),
                QueuePlacement.Replace,
                shuffle = false,
                thisArtist,
            ),
        )
        assertThat(transport.commands).hasSize(2)
    }

    @Test
    fun heroPlayAfterThisArtistPlayedToTheEndPlaysThemAgain() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        val thisArtist = QueueSource.Artist("artist-1", "Artist artist-1")

        player.state.value = playing(thisArtist, isPlaying = false).copy(hasEnded = true)
        assertThat((viewModel.uiState.value as ArtistUiState.Success).heroPlayback).isEqualTo(HeroPlayback.NotSource)
        viewModel.onHeroPlay()

        assertThat(play.plays).containsExactly(
            RecordingPlayIntents.Play(
                PlayTarget.Artist("artist-1"),
                QueuePlacement.Replace,
                shuffle = false,
                thisArtist,
            ),
        )
        assertThat(transport.commands).isEmpty()
    }

    /** The player on a song of [source], which is the queue source. */
    private fun playing(source: QueueSource, isPlaying: Boolean) =
        TestData.playerOn("elsewhere", isPlaying).copy(queueSource = source)

    @Test
    fun instantMixIsSeededByTheArtist() = runTest {
        seed()
        val viewModel = viewModel()

        viewModel.startInstantMix()

        assertThat(play.mixes).containsExactly(InstantMixSeed.OfArtist("artist-1", "Artist artist-1"))
        viewModel.uiState.test {
            assertThat((awaitItem() as ArtistUiState.Success).isPreparingPlayback).isFalse()
        }
    }

    @Test
    fun playIsBusyWhileItsIntentResolvesAndIgnoresMoreTaps() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        val gate = CompletableDeferred<Unit>().also { play.gate = it }

        viewModel.play(shuffle = false)

        assertThat(success(viewModel).preparing).isEqualTo(PreparingPlayback.Play)
        assertThat(success(viewModel).isPreparingPlayback).isTrue()
        viewModel.play(shuffle = true)
        viewModel.play(shuffle = false)
        viewModel.startInstantMix()
        assertThat(play.intents).hasSize(1)

        gate.complete(Unit)

        assertThat(success(viewModel).preparing).isEqualTo(PreparingPlayback.None)
        assertThat(success(viewModel).isPreparingPlayback).isFalse()
        viewModel.play(shuffle = true)
        assertThat(play.plays.map { it.shuffle }).containsExactly(false, true).inOrder()
    }

    @Test
    fun shuffleIsTheBusyButtonWhileItsIntentResolves() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        play.gate = CompletableDeferred()

        viewModel.play(shuffle = true)

        assertThat(success(viewModel).preparing).isEqualTo(PreparingPlayback.Shuffle)
    }

    @Test
    fun heroPlayIsTheBusyPlayButton() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        play.gate = CompletableDeferred()

        viewModel.onHeroPlay()

        assertThat(success(viewModel).preparing).isEqualTo(PreparingPlayback.Play)
    }

    @Test
    fun instantMixIsBusyWhileItResolvesAndBlocksPlay() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        play.gate = CompletableDeferred()

        viewModel.startInstantMix()
        viewModel.play(shuffle = false)

        assertThat(success(viewModel).preparing).isEqualTo(PreparingPlayback.InstantMix)
        assertThat(play.plays).isEmpty()
    }

    @Test
    fun theMenusPlayAndShuffleBusyTheirButtons() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        val gate = CompletableDeferred<Unit>().also { play.gate = it }

        viewModel.onArtistAction(MediaAction.Shuffle, MediaActionHost())

        assertThat(success(viewModel).preparing).isEqualTo(PreparingPlayback.Shuffle)
        gate.complete(Unit)
        assertThat(success(viewModel).preparing).isEqualTo(PreparingPlayback.None)
    }

    @Test
    fun playNextAndAddToQueueTakeWhatPlayPlaysAndBusyTheirPills() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        val gate = CompletableDeferred<Unit>().also { play.gate = it }

        viewModel.onArtistAction(MediaAction.PlayNext, MediaActionHost())
        assertThat(success(viewModel).preparing).isEqualTo(PreparingPlayback.PlayNext)
        viewModel.onArtistAction(MediaAction.AddToQueue, MediaActionHost())
        gate.complete(Unit)
        viewModel.onArtistAction(MediaAction.AddToQueue, MediaActionHost())

        assertThat(play.plays.map { it.target }.distinct()).containsExactly(PlayTarget.Artist("artist-1"))
        assertThat(play.plays.map { it.placement }).containsExactly(QueuePlacement.Next, QueuePlacement.End).inOrder()
    }

    @Test
    fun theSelectionIsQueuedInTheOrderPicked() = runTest {
        val viewModel = viewModel()
        val picked = listOf(TestData.song("t2"), TestData.song("t1"))

        viewModel.onSelectionAction(picked, MediaAction.AddToQueue, MediaActionHost())

        assertThat(play.plays).containsExactly(
            RecordingPlayIntents.Play(PlayTarget.Songs(picked), QueuePlacement.End, false),
        )
    }

    private fun success(viewModel: ArtistViewModel) = viewModel.uiState.value as ArtistUiState.Success

    @Test
    fun toggleStarStarsTheArtist() = runTest {
        seed()
        val viewModel = viewModel()
        viewModel.uiState.test {
            awaitItem()
            viewModel.toggleArtistStar()
            assertThat(stars.starred[MediaKind.Artist to "artist-1"]).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun swipingATrackQueuesItWithoutAConfirmation() = runTest {
        val viewModel = viewModel()
        val song = TestData.song("s1")

        viewModel.onSongSwipe(song, QueuePlacement.Next)
        viewModel.onSongSwipe(song, QueuePlacement.End)

        assertThat(play.plays).containsExactly(
            RecordingPlayIntents.Play(PlayTarget.Songs(listOf(song)), QueuePlacement.Next, false, confirm = false),
            RecordingPlayIntents.Play(PlayTarget.Songs(listOf(song)), QueuePlacement.End, false, confirm = false),
        ).inOrder()
    }

    @Test
    fun menusGoThroughTheMediaActionHandler() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        val opened = mutableListOf<String>()

        viewModel.onSongAction(
            TestData.song("t1"),
            MediaAction.GoToAlbum,
            MediaActionHost(onAlbumClick = {
                opened += it
            }),
        )
        viewModel.onSongAction(TestData.song("t1"), MediaAction.Download, MediaActionHost())
        viewModel.onArtistAction(MediaAction.Play, MediaActionHost())

        assertThat(opened).containsExactly("album-1")
        assertThat(downloads.pins.value.keys).containsExactly(PinKind.Song to "t1")
        assertThat(play.plays.single().target).isEqualTo(PlayTarget.Artist("artist-1"))
    }

    @Test
    fun heroDownloadConfirmsWithTheArtistNameAndRemovingDeletesOnceTheSnackbarIsGone() = runTest {
        seed()
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        val name = "Artist artist-1"

        viewModel.download()
        val downloading = checkNotNull(snackbars.current.value)
        assertThat(downloading.text).isEqualTo(SnackbarText.of(DataR.string.core_data_downloading_name, name))
        snackbars.onDismiss(downloading)

        viewModel.onPinAction(PinAction.Remove)
        assertThat(downloads.pins.value).isEmpty()
        val removed = checkNotNull(snackbars.current.value)
        assertThat(removed.text).isEqualTo(SnackbarText.of(DataR.string.core_data_download_removed, name))
        assertThat(downloads.deleted).isEmpty()

        snackbars.onDismiss(removed)
        assertThat(downloads.deleted).containsExactly(PinKind.Artist to "artist-1")
    }

    @Test
    fun theDownloadSheetRetriesResumesAndPausesTheArtistsPin() = runTest {
        seed()
        downloads.pins.value = mapOf((PinKind.Artist to "artist-1") to DownloadStatus.Failed)
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.onPinAction(PinAction.Retry)
        viewModel.onPinAction(PinAction.Pause)
        viewModel.onPinAction(PinAction.Resume)

        assertThat(downloads.resumed).containsExactly(PinKind.Artist to "artist-1", PinKind.Artist to "artist-1")
        assertThat(downloads.paused).containsExactly(PinKind.Artist to "artist-1")
    }
}
