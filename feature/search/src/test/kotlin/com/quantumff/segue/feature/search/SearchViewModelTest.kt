package com.quantumff.segue.feature.search

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.repository.SearchRepository
import com.quantumff.segue.core.data.snackbar.SnackbarMessage
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.CurrentSong
import com.quantumff.segue.core.model.DownloadOverview
import com.quantumff.segue.core.model.DownloadedLibrary
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActionFailure
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.PinnedDownload
import com.quantumff.segue.core.model.PlayTarget
import com.quantumff.segue.core.model.PlayerUiState
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.SearchResult
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.play.FakePlayerStateSource
import com.quantumff.segue.core.testing.play.RecordingPlayIntents
import com.quantumff.segue.core.testing.play.mediaActionHandler
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeLibraryRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakeStarRatingRepository
import com.quantumff.segue.core.testing.repository.FakeUserPreferencesRepository
import com.quantumff.segue.core.testing.repository.offlineLibraryView
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val search = ScriptedSearchRepository()
    private val preferences = FakeUserPreferencesRepository()
    private val starRating = FakeStarRatingRepository()
    private val library = FakeLibraryRepository()
    private val downloads = FakeDownloadRepository()
    private val offline = FakeOfflineModeRepository()
    private val play = RecordingPlayIntents()
    private val player = FakePlayerStateSource()
    private val snackbars = Snackbars()

    private val song = TestData.song("s1")
    private val local = SearchResult(
        artists = persistentListOf(TestData.artist("a1")),
        albums = persistentListOf(),
        songs = persistentListOf(song),
        includesServerResults = false,
    )
    private val server = local.copy(
        albums = persistentListOf(TestData.album("al1")),
        includesServerResults = true,
    )

    private fun TestScope.viewModel(): SearchViewModel {
        val viewModel = SearchViewModel(
            search,
            preferences,
            offlineLibraryView(offline, downloads, library = library),
            play,
            mediaActionHandler(play, downloads, starRating),
            player,
            RecentSearchRemovals(preferences, snackbars, this),
        )
        backgroundScope.launch { viewModel.uiState.collect {} }
        return viewModel
    }

    @Test
    fun offlineShowsDownloadedLocalResultsAndSkipsTheServer() = runTest(mainDispatcherRule.testDispatcher) {
        offline.isOffline.value = true
        downloads.downloadedLibrary.value = DownloadedLibrary(songIds = setOf("s2"), artistIds = setOf("a1"))
        search.script["rad"] = listOf(
            local.copy(songs = persistentListOf(song, TestData.song("s2"))),
            server,
        )
        val viewModel = viewModel()
        viewModel.onQueryChange("rad")
        advanceUntilIdle()

        val results = viewModel.uiState.value.results as SearchResults.Ready
        assertThat(search.queries).isEmpty()
        assertThat(results.offline).isTrue()
        assertThat(results.serverPending).isFalse()
        assertThat(results.result.songs.map { it.id }).containsExactly("s2")
        assertThat(results.result.artists.map { it.id }).containsExactly("a1")
    }

    @Test
    fun fastTypingIsDebouncedIntoOneQuery() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel()
        viewModel.onQueryChange("r")
        advanceTimeBy(100)
        viewModel.onQueryChange("ra")
        advanceTimeBy(100)
        viewModel.onQueryChange("rad")
        advanceUntilIdle()

        assertThat(search.queries).containsExactly("rad")
    }

    @Test
    fun blankQueryShowsRecentSearchesAndGenres() = runTest(mainDispatcherRule.testDispatcher) {
        preferences.recentSearches.value = persistentListOf("radiohead")
        library.genresState.value = listOf(TestData.genre("Rock"))
        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.results).isEqualTo(SearchResults.Idle)
        assertThat(state.recentSearches).containsExactly("radiohead")
        assertThat(state.genres.map { it.name }).containsExactly("Rock")
        assertThat(search.queries).isEmpty()
    }

    @Test
    fun everyKeystrokeSearchesLocallyAtOnce() = runTest(mainDispatcherRule.testDispatcher) {
        search.script["ra"] = listOf(local)
        val viewModel = viewModel()
        viewModel.onQueryChange("r")
        runCurrent()
        viewModel.onQueryChange("ra")
        runCurrent()

        assertThat(search.localQueries).containsExactly("r", "ra").inOrder()
        assertThat(search.queries).isEmpty()
        assertThat((viewModel.uiState.value.results as SearchResults.Ready).result).isEqualTo(local)
    }

    @Test
    fun localResultsShowFirstThenServerResults() = runTest(mainDispatcherRule.testDispatcher) {
        search.script["rad"] = listOf(local, server)
        val viewModel = viewModel()
        viewModel.onQueryChange("rad")
        runCurrent()

        val first = viewModel.uiState.value.results as SearchResults.Ready
        assertThat(first.result).isEqualTo(local)
        assertThat(first.serverPending).isTrue()

        advanceUntilIdle()
        val second = viewModel.uiState.value.results as SearchResults.Ready
        assertThat(second.result).isEqualTo(server)
        assertThat(second.serverPending).isFalse()
        assertThat(second.offline).isFalse()
    }

    @Test
    fun serverFailureLeavesOfflineLocalResults() = runTest(mainDispatcherRule.testDispatcher) {
        search.script["rad"] = listOf(local)
        val viewModel = viewModel()
        viewModel.onQueryChange("rad")
        advanceUntilIdle()

        val ready = viewModel.uiState.value.results as SearchResults.Ready
        assertThat(ready.result).isEqualTo(local)
        assertThat(ready.offline).isTrue()
        assertThat(ready.serverPending).isFalse()
    }

    @Test
    fun playlistsFilterListsThePlaylistsWhoseNamesMatch() = runTest(mainDispatcherRule.testDispatcher) {
        val mix = TestData.playlist("p1", name = "Rainy Mix")
        search.script["rain"] = listOf(local.copy(playlists = persistentListOf(mix)))
        val viewModel = viewModel()
        viewModel.onQueryChange("rain")
        viewModel.onFilterChange(SearchFilter.Playlists)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(SearchFilter.entries).containsExactly(
            SearchFilter.All,
            SearchFilter.Songs,
            SearchFilter.Albums,
            SearchFilter.Artists,
            SearchFilter.Playlists,
        ).inOrder()
        assertThat(state.filter).isEqualTo(SearchFilter.Playlists)
        assertThat((state.results as SearchResults.Ready).result.playlists).containsExactly(mix)
    }

    @Test
    fun allShowsPlaylistsAfterAlbumsOnlyWhenPlaylistsMatch() = runTest(mainDispatcherRule.testDispatcher) {
        search.script["rad"] = listOf(local, server.copy(playlists = persistentListOf(TestData.playlist("p1"))))
        val viewModel = viewModel()
        viewModel.onQueryChange("rad")
        runCurrent()

        assertThat(viewModel.uiState.value.allSections)
            .containsExactly(SearchFilter.Artists, SearchFilter.Songs).inOrder()

        advanceUntilIdle()
        assertThat(viewModel.uiState.value.allSections).containsExactly(
            SearchFilter.Artists,
            SearchFilter.Albums,
            SearchFilter.Playlists,
            SearchFilter.Songs,
        ).inOrder()
    }

    @Test
    fun offlineShowsOnlyPinnedPlaylists() = runTest(mainDispatcherRule.testDispatcher) {
        offline.isOffline.value = true
        downloads.overview.value = DownloadOverview(
            pins = persistentListOf(PinnedDownload(PinKind.Playlist, "p2", "p2", null, 1, 1, 0, 0, 1f, 1)),
        )
        search.script["mix"] = listOf(
            SearchResult.Empty.copy(
                playlists = persistentListOf(TestData.playlist("p1"), TestData.playlist("p2")),
            ),
        )
        val viewModel = viewModel()
        viewModel.onQueryChange("mix")
        advanceUntilIdle()

        val results = viewModel.uiState.value.results as SearchResults.Ready
        assertThat(results.result.playlists.map { it.id }).containsExactly("p2")
    }

    @Test
    fun filterChipChangesAndResetsWhenQueryIsCleared() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel()
        viewModel.onQueryChange("rad")
        viewModel.onFilterChange(SearchFilter.Songs)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.filter).isEqualTo(SearchFilter.Songs)

        viewModel.onQueryChange("")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.filter).isEqualTo(SearchFilter.All)
        assertThat(viewModel.uiState.value.results).isEqualTo(SearchResults.Idle)
    }

    @Test
    fun submitAndOpeningAResultSaveTheQuery() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel()
        viewModel.onQueryChange("  radiohead ")
        viewModel.onSubmit()
        viewModel.onQueryChange("nude")
        viewModel.onResultOpened()
        advanceUntilIdle()

        assertThat(preferences.recentSearches.value).containsExactly("nude", "radiohead").inOrder()
    }

    @Test
    fun recentSearchCanBeReusedAndRemoved() = runTest(mainDispatcherRule.testDispatcher) {
        preferences.recentSearches.value = persistentListOf("radiohead", "bjork")
        val viewModel = viewModel()
        viewModel.onRecentSearchClick("bjork")
        viewModel.onRemoveRecentSearch("radiohead")
        advanceUntilIdle()

        assertThat(viewModel.query.value).isEqualTo("bjork")
        assertThat(search.queries).containsExactly("bjork")
        assertThat(viewModel.uiState.value.recentSearches).containsExactly("bjork")
    }

    /** The snackbar showing now. */
    private val shown: SnackbarMessage get() = checkNotNull(snackbars.current.value)

    @Test
    fun removingARecentSearchOffersUndoThatPutsItBackInPlace() = runTest(mainDispatcherRule.testDispatcher) {
        preferences.recentSearches.value = persistentListOf("abba", "blur", "cream")
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onRemoveRecentSearch("blur")
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.recentSearches).containsExactly("abba", "cream").inOrder()
        assertThat(shown.text).isEqualTo(SnackbarText.of(R.string.feature_search_removed))

        snackbars.onAction(shown)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.recentSearches).containsExactly("abba", "blur", "cream").inOrder()
        assertThat(snackbars.current.value).isNull()
    }

    @Test
    fun undoAfterTwoQuickRemovalsPutsTheLastOneBackInPlace() = runTest(mainDispatcherRule.testDispatcher) {
        preferences.recentSearches.value = persistentListOf("abba", "blur", "cream", "dido")
        val viewModel = viewModel()
        advanceUntilIdle()

        // The second removal comes before the first one shows in the list.
        viewModel.onRemoveRecentSearch("blur")
        viewModel.onRemoveRecentSearch("cream")
        snackbars.onAction(shown)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.recentSearches).containsExactly("abba", "cream", "dido").inOrder()
    }

    @Test
    fun aDismissedUndoLeavesTheRecentSearchRemoved() = runTest(mainDispatcherRule.testDispatcher) {
        preferences.recentSearches.value = persistentListOf("abba", "blur")
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onRemoveRecentSearch("abba")
        advanceUntilIdle()
        snackbars.onDismiss(shown)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.recentSearches).containsExactly("blur")
    }

    @Test
    fun aNewerRemovalTakesDownTheOlderUndo() = runTest(mainDispatcherRule.testDispatcher) {
        preferences.recentSearches.value = persistentListOf("abba", "blur", "cream")
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onRemoveRecentSearch("abba")
        advanceUntilIdle()
        val first = shown
        viewModel.onRemoveRecentSearch("cream")
        advanceUntilIdle()

        assertThat(shown).isNotSameInstanceAs(first)
        snackbars.onAction(shown)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.recentSearches).containsExactly("blur", "cream").inOrder()
    }

    @Test
    fun clearRemovesEveryRecentSearch() = runTest(mainDispatcherRule.testDispatcher) {
        preferences.recentSearches.value = persistentListOf("abba", "blur")
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onClearRecentSearches()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.recentSearches).isEmpty()
    }

    @Test
    fun playIntentIndexesIntoTheResultSongs() = runTest(mainDispatcherRule.testDispatcher) {
        val other = TestData.song("s2")
        search.script["rad"] = listOf(server.copy(songs = listOf(song, other).toImmutableList()))
        val viewModel = viewModel()
        viewModel.onQueryChange("rad")
        advanceUntilIdle()

        // The screen plays uiState.songs from the tapped index.
        assertThat(viewModel.uiState.value.songs.map { it.id }).containsExactly("s1", "s2").inOrder()
    }

    @Test
    fun swipingATrackQueuesItWithoutAConfirmation() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel()
        val song = TestData.song("s1")

        viewModel.onSongSwipe(song, QueuePlacement.Next)
        viewModel.onSongSwipe(song, QueuePlacement.End)
        advanceUntilIdle()

        assertThat(play.plays).containsExactly(
            RecordingPlayIntents.Play(PlayTarget.Songs(listOf(song)), QueuePlacement.Next, false, confirm = false),
            RecordingPlayIntents.Play(PlayTarget.Songs(listOf(song)), QueuePlacement.End, false, confirm = false),
        ).inOrder()
    }

    @Test
    fun favoriteToggleUpdatesResultsAndRollsBackOnFailure() = runTest(mainDispatcherRule.testDispatcher) {
        search.script["rad"] = listOf(server)
        val viewModel = viewModel()
        viewModel.onQueryChange("rad")
        advanceUntilIdle()

        viewModel.onSongAction(song, MediaAction.Favorite, MediaActionHost())
        advanceUntilIdle()
        assertThat(starRating.starred[MediaKind.Song to "s1"]).isTrue()
        assertThat(viewModel.uiState.value.songs.single().isStarred).isTrue()

        starRating.error = RemoteException.NotSignedIn()
        viewModel.onSongAction(viewModel.uiState.value.songs.single(), MediaAction.Unfavorite, MediaActionHost())
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.songs.single().isStarred).isTrue()
        assertThat(viewModel.uiState.value.message).isEqualTo(MediaActionFailure.FavoriteFailed)

        viewModel.onMessageDismiss()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.message).isNull()
    }

    @Test
    fun aFavoriteFromAnAlbumOrArtistMenuShowsInTheResults() = runTest(mainDispatcherRule.testDispatcher) {
        search.script["rad"] = listOf(server)
        val viewModel = viewModel()
        viewModel.onQueryChange("rad")
        advanceUntilIdle()
        fun result() = (viewModel.uiState.value.results as SearchResults.Ready).result

        viewModel.onAlbumAction(result().albums.single(), MediaAction.Favorite, MediaActionHost())
        viewModel.onArtistAction(result().artists.single(), MediaAction.Favorite, MediaActionHost())
        advanceUntilIdle()
        assertThat(result().albums.single().isStarred).isTrue()
        assertThat(result().artists.single().isStarred).isTrue()

        starRating.error = RemoteException.NotSignedIn()
        viewModel.onAlbumAction(result().albums.single(), MediaAction.Unfavorite, MediaActionHost())
        advanceUntilIdle()
        assertThat(result().albums.single().isStarred).isTrue()
    }

    @Test
    fun tappingASongPlaysTheResultsFromItAndDownloadPinsIt() = runTest(mainDispatcherRule.testDispatcher) {
        search.script["rad"] = listOf(server)
        val viewModel = viewModel()
        viewModel.onQueryChange("rad")
        advanceUntilIdle()

        viewModel.onSongClick(0)
        viewModel.onSongAction(song, MediaAction.Download, MediaActionHost())
        advanceUntilIdle()

        assertThat(play.plays.single().target).isEqualTo(PlayTarget.Songs(listOf(song), 0))
        assertThat(downloads.pins.value.keys).containsExactly(PinKind.Song to "s1")
    }

    @Test
    fun playInASongsMenuDoesWhatATapOnItsRowDoes() = runTest(mainDispatcherRule.testDispatcher) {
        val second = TestData.song("s2")
        search.script["rad"] = listOf(server.copy(songs = persistentListOf(song, second)))
        val viewModel = viewModel()
        viewModel.onQueryChange("rad")
        advanceUntilIdle()

        viewModel.onSongClick(1)
        viewModel.onSongAction(second, MediaAction.Play, MediaActionHost())
        advanceUntilIdle()

        assertThat(play.plays.map { it.target })
            .containsExactly(PlayTarget.Songs(listOf(song, second), 1), PlayTarget.Songs(listOf(song, second), 1))
    }

    @Test
    fun offlineGenresAreThoseOfDownloadedMusic() = runTest(mainDispatcherRule.testDispatcher) {
        library.genresState.value = listOf(TestData.genre("Jazz"), TestData.genre("Rock"))
        library.downloadedGenresState.value = listOf(TestData.genre("Rock"))
        offline.isOffline.value = true
        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.genres.map { it.name }).containsExactly("Rock")
    }

    @Test
    fun anAlbumResultsMenuPlaysAndQueuesThatAlbum() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel()
        val album = TestData.album("al1")

        viewModel.onAlbumAction(album, MediaAction.Play, MediaActionHost())
        viewModel.onAlbumAction(album, MediaAction.AddToQueue, MediaActionHost())
        advanceUntilIdle()

        assertThat(play.plays.map { it.target to it.placement }).containsExactly(
            PlayTarget.Album("al1") to QueuePlacement.Replace,
            PlayTarget.Album("al1") to QueuePlacement.End,
        ).inOrder()
    }

    @Test
    fun anArtistResultsMenuShufflesThatArtist() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel()

        viewModel.onArtistAction(TestData.artist("a1"), MediaAction.Shuffle, MediaActionHost())
        advanceUntilIdle()

        val shuffle = play.plays.single()
        assertThat(shuffle.target).isEqualTo(PlayTarget.Artist("a1"))
        assertThat(shuffle.shuffle).isTrue()
    }

    @Test
    fun aPlaylistResultsMenuQueuesThatPlaylist() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel()

        viewModel.onPlaylistAction(TestData.playlist("p1"), MediaAction.AddToQueue, MediaActionHost())
        advanceUntilIdle()

        assertThat(play.plays.map { it.target to it.placement })
            .containsExactly(PlayTarget.Playlist("p1") to QueuePlacement.End)
    }

    @Test
    fun downloadedResultsAreKnownToTheirMenus() = runTest(mainDispatcherRule.testDispatcher) {
        downloads.overview.value = DownloadOverview(
            pins = persistentListOf(PinnedDownload(PinKind.Playlist, "p2", "p2", null, 1, 1, 0, 0, 1f, 1)),
        )
        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.pinned[PinKind.Playlist]).containsExactly("p2")
    }

    @Test
    fun aFailedFavoriteFromAnAlbumOrArtistMenuShowsAMessage() = runTest(mainDispatcherRule.testDispatcher) {
        starRating.error = RemoteException.NotSignedIn()
        val viewModel = viewModel()

        viewModel.onAlbumAction(TestData.album("al1"), MediaAction.Favorite, MediaActionHost())
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.message).isEqualTo(MediaActionFailure.FavoriteFailed)

        viewModel.onMessageDismiss()
        viewModel.onArtistAction(TestData.artist("a1"), MediaAction.Favorite, MediaActionHost())
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.message).isEqualTo(MediaActionFailure.FavoriteFailed)
    }

    @Test
    fun thePlayingSongIsMarkedAndFollowsThePlayer() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.currentSong).isNull()

        player.state.value = TestData.playerOn("s1", isPlaying = true)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.currentSong).isEqualTo(CurrentSong("s1", isPlaying = true))

        player.state.value = TestData.playerOn("s1", isPlaying = false)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.currentSong).isEqualTo(CurrentSong("s1", isPlaying = false))

        player.state.value = TestData.playerOn("s2", isPlaying = true)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.currentSong).isEqualTo(CurrentSong("s2", isPlaying = true))

        player.state.value = PlayerUiState()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.currentSong).isNull()
    }

    @Test
    fun aSongResultIsMarkedByItsIdWhileItIsTheCurrentSong() = runTest(mainDispatcherRule.testDispatcher) {
        search.script["rad"] = listOf(server.copy(songs = persistentListOf(song, TestData.song("s2"))))
        player.state.value = TestData.playerOn("s2", isPlaying = true)
        val viewModel = viewModel()
        viewModel.onQueryChange("rad")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.songs.map { state.isCurrent(it) }).containsExactly(false, true).inOrder()
    }

    /** Emits a script per query, one result per second: local first, then the server's. */
    private class ScriptedSearchRepository : SearchRepository {
        val script = mutableMapOf<String, List<SearchResult>>()
        val queries = mutableListOf<String>()
        val localQueries = mutableListOf<String>()

        override fun searchLocal(query: String): Flow<SearchResult> = flow {
            localQueries += query
            emit(script[query]?.firstOrNull() ?: SearchResult.Empty)
        }

        override fun search(query: String): Flow<SearchResult> = flow {
            queries += query
            script[query].orEmpty().forEachIndexed { index, result ->
                if (index > 0) delay(1_000)
                emit(result)
            }
        }
    }

    private companion object {
        const val DEBOUNCE = 300L
    }
}
