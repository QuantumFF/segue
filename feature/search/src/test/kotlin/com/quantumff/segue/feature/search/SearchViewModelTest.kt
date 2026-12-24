package com.quantumff.segue.feature.search

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.repository.SearchRepository
import com.quantumff.segue.core.data.snackbar.SnackbarMessage
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.DownloadOverview
import com.quantumff.segue.core.model.DownloadedLibrary
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActionFailure
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.PinnedDownload
import com.quantumff.segue.core.model.PlayTarget
import com.quantumff.segue.core.model.SearchResult
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.play.FakePlayerStateSource
import com.quantumff.segue.core.testing.play.RecordingPlayIntents
import com.quantumff.segue.core.testing.play.mediaActionHandler
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakeStarRatingRepository
import com.quantumff.segue.core.testing.repository.FakeUserPreferencesRepository
import com.quantumff.segue.core.testing.repository.offlineLibraryView
import kotlinx.collections.immutable.persistentListOf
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
            offlineLibraryView(offline, downloads),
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
    fun clearRemovesEveryRecentSearch() = runTest(mainDispatcherRule.testDispatcher) {
        preferences.recentSearches.value = persistentListOf("abba", "blur")
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onClearRecentSearches()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.recentSearches).isEmpty()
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

    /** Emits a script per query, one result per second: local first, then the server's. */
    private class ScriptedSearchRepository : SearchRepository {
        val script = mutableMapOf<String, List<SearchResult>>()
        val queries = mutableListOf<String>()

        override fun searchLocal(query: String): Flow<SearchResult> = flow {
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
}
