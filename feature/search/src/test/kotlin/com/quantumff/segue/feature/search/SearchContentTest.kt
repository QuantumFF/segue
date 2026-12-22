package com.quantumff.segue.feature.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.SearchResult
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp")
class SearchContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val removed = mutableListOf<String>()
    private var cleared = 0
    private var submitted = 0
    private val openedAlbums = mutableListOf<String>()
    private val openedArtists = mutableListOf<String>()
    private val openedGenres = mutableListOf<String>()
    private val playedSongs = mutableListOf<Int>()
    private val openedPlaylists = mutableListOf<String>()
    private val albumActions = mutableListOf<Pair<String, MediaAction>>()
    private val artistActions = mutableListOf<Pair<String, MediaAction>>()

    private var arriving by mutableStateOf(false)
    private var onScreen by mutableStateOf(true)

    /** Robolectric has no keyboard; this shows or hides one in the window insets. */
    private var keyboardShown by mutableStateOf(false)

    private fun keyboardInsets(): WindowInsetsCompat {
        val height = if (keyboardShown) 300 else 0
        return WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
            .setVisible(WindowInsetsCompat.Type.ime(), keyboardShown)
            .build()
    }

    private fun field() = compose.onNode(hasSetTextAction())

    private fun setContent(
        query: String = "",
        uiState: SearchUiState = SearchUiState(recentSearches = persistentListOf("abba", "blur")),
        focusOnArrival: Boolean = false,
    ) {
        val callbacks = SearchCallbacks(
            onQueryChange = {},
            onSubmit = { submitted++ },
            onFilterChange = {},
            onRecentSearchClick = {},
            onRemoveRecentSearch = { removed += it },
            onClearRecentSearches = { cleared++ },
            onGenreClick = { openedGenres += it },
            onAlbumClick = { openedAlbums += it },
            onArtistClick = { openedArtists += it },
            onSongClick = { playedSongs += it },
            onSongAction = { _, _ -> },
            onSongSwipe = { _, _ -> },
            onMessageDismiss = {},
            onPlaylistClick = { openedPlaylists += it },
            onAlbumAction = { album, action -> albumActions += album.id to action },
            onArtistAction = { artist, action -> artistActions += artist.id to action },
        )
        arriving = focusOnArrival
        compose.setContent {
            SegueTheme {
                DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(keyboardInsets())) {
                    if (onScreen) {
                        SearchContent(
                            query = query,
                            uiState = uiState,
                            callbacks = callbacks,
                            focusOnArrival = arriving,
                            onArrivalHandle = { arriving = false },
                        )
                    }
                }
            }
        }
    }

    @Test
    fun theFieldIsLabelledWithItsHint() {
        setContent()

        compose.onNode(hasSetTextAction()).assertContentDescriptionEquals("Search")
    }

    @Test
    fun theFieldKeepsItsLabelOnceTyped() {
        setContent(query = "rad")

        compose.onNode(hasSetTextAction()).assertContentDescriptionEquals("Search")
    }

    @Test
    fun eachRecentSearchHasARemoveButtonWithA48dpTarget() {
        setContent()

        compose.onNodeWithContentDescription("Remove abba")
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .performClick()

        assertThat(removed).containsExactly("abba")
    }

    @Test
    fun clearAsksBeforeRemovingEveryRecentSearch() {
        setContent()

        compose.onNodeWithText("Clear").performClick()

        compose.onNodeWithText("Clear recent searches?").assertExists()
        assertThat(cleared).isEqualTo(0)

        compose.onNode(hasText("Clear") and hasAnyAncestor(isDialog())).performClick()

        assertThat(cleared).isEqualTo(1)
        compose.onNodeWithText("Clear recent searches?").assertDoesNotExist()
    }

    @Test
    fun allShowsMatchingPlaylistsAfterAlbumsAndATapOpensThePlaylist() {
        val result = SearchResult.Empty.copy(
            albums = persistentListOf(TestData.album("al1", name = "Rainbow Album")),
            playlists = persistentListOf(TestData.playlist("p1", name = "Rainy Mix")),
        )
        setContent(
            query = "rain",
            uiState = SearchUiState(results = SearchResults.Ready(result, serverPending = false, offline = false)),
        )

        val albumsTop = compose.onNodeWithText("Rainbow Album").getUnclippedBoundsInRoot().top
        val playlistsHeader = compose.onAllNodesWithText("Playlists")[1].getUnclippedBoundsInRoot().top
        assertThat(playlistsHeader).isGreaterThan(albumsTop)

        compose.onNodeWithText("Rainy Mix").performClick()

        assertThat(openedPlaylists).containsExactly("p1")
    }

    @Test
    fun allHasNoPlaylistsSectionWithoutMatchingPlaylists() {
        val result = SearchResult.Empty.copy(albums = persistentListOf(TestData.album("al1")))
        setContent(
            query = "rain",
            uiState = SearchUiState(results = SearchResults.Ready(result, serverPending = false, offline = false)),
        )

        // Only the filter chip says Playlists.
        compose.onAllNodesWithText("Playlists").assertCountEquals(1)
    }

    private fun setResults(filter: SearchFilter) = setContent(
        query = "rad",
        uiState = SearchUiState(
            filter = filter,
            results = SearchResults.Ready(
                SearchResult(
                    artists = persistentListOf(
                        TestData.artist("a1", name = "Radiohead", albumCount = 9),
                        TestData.artist("a2", name = "Radio Dept", albumCount = 1),
                    ),
                    albums = persistentListOf(TestData.album("al1", name = "Kid A")),
                    songs = persistentListOf(),
                    includesServerResults = true,
                ),
                serverPending = false,
                offline = false,
            ),
        ),
    )

    @Test
    fun artistRowsShowTheirAlbumCount() {
        setResults(SearchFilter.Artists)

        compose.onNodeWithText("9 albums").assertExists()
        compose.onNodeWithText("1 album").assertExists()
    }

    @Test
    fun anAlbumRowsMoreOptionsOpensTheAlbumMenu() {
        setResults(SearchFilter.Albums)

        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Play next").performClick()

        assertThat(albumActions).containsExactly("al1" to MediaAction.PlayNext)
    }

    @Test
    fun anArtistRowsMoreOptionsOpensTheArtistMenu() {
        setResults(SearchFilter.Artists)

        compose.onAllNodesWithContentDescription("More options")[0].performClick()
        compose.onNodeWithText("Shuffle").performClick()

        assertThat(artistActions).containsExactly("a1" to MediaAction.Shuffle)
    }

    @Test
    fun arrivingWithAnEmptyQueryFocusesTheField() {
        setContent(focusOnArrival = true)

        field().assertIsFocused()
    }

    @Test
    fun arrivingWithAQueryLeavesTheFieldUnfocused() {
        setContent(query = "rad", focusOnArrival = true)

        field().assertIsNotFocused()
        assertThat(arriving).isFalse()
    }

    @Test
    fun returningFromAResultLeavesTheFieldUnfocused() {
        setContent(focusOnArrival = true)

        onScreen = false
        compose.waitForIdle()
        onScreen = true

        field().assertIsNotFocused()
    }

    /** Results for "rad", one of each kind before a list long enough to scroll, with the field focused. */
    private fun setFocusedResults() {
        val result = SearchResult.Empty.copy(
            artists = persistentListOf(TestData.artist("a1", name = "Radiohead")),
            albums = persistentListOf(TestData.album("al1", name = "Radio Album")),
            playlists = persistentListOf(TestData.playlist("p1", name = "Rainy Mix")),
            songs = List(20) { TestData.song("s$it", title = "Song $it") }.toImmutableList(),
        )
        setContent(
            query = "rad",
            uiState = SearchUiState(results = SearchResults.Ready(result, serverPending = false, offline = false)),
        )
        field().performClick().assertIsFocused()
    }

    private fun resultsList() = compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Playlists")))

    @Test
    fun theKeyboardsSearchActionClosesTheKeyboardAndStillSubmits() {
        setFocusedResults()

        field().performImeAction()

        field().assertIsNotFocused()
        assertThat(submitted).isEqualTo(1)
    }

    @Test
    fun scrollingTheResultsClosesTheKeyboardAndATapOnTheFieldBringsItBack() {
        setFocusedResults()

        resultsList().performTouchInput { swipeUp() }
        field().assertIsNotFocused()

        field().performClick()
        field().assertIsFocused()
    }

    @Test
    fun scrollingTheResultsFromCodeKeepsTheKeyboard() {
        setFocusedResults()

        resultsList().performScrollToIndex(15)

        compose.onNodeWithText("Radio Album").assertDoesNotExist()
        field().assertIsFocused()
    }

    @Test
    fun openingAnAlbumClosesTheKeyboard() {
        setFocusedResults()

        compose.onNodeWithText("Radio Album").performClick()

        field().assertIsNotFocused()
        assertThat(openedAlbums).containsExactly("al1")
    }

    @Test
    fun openingAnArtistClosesTheKeyboard() {
        setFocusedResults()

        compose.onNodeWithText("Radiohead").performClick()

        field().assertIsNotFocused()
        assertThat(openedArtists).containsExactly("a1")
    }

    @Test
    fun openingAPlaylistClosesTheKeyboard() {
        setFocusedResults()

        compose.onNodeWithText("Rainy Mix").performClick()

        field().assertIsNotFocused()
        assertThat(openedPlaylists).containsExactly("p1")
    }

    @Test
    fun playingASongClosesTheKeyboard() {
        setFocusedResults()
        resultsList().performScrollToIndex(10)

        compose.onNodeWithText("Song 5").performClick()

        field().assertIsNotFocused()
        assertThat(playedSongs).containsExactly(5)
    }

    @Test
    fun openingAGenreClosesTheKeyboard() {
        setContent(uiState = SearchUiState(genres = PreviewSearch.genres), focusOnArrival = true)
        val genre = PreviewSearch.genres.first().name

        compose.onNodeWithText(genre).performClick()

        field().assertIsNotFocused()
        assertThat(openedGenres).containsExactly(genre)
    }

    @Test
    fun closingTheKeyboardAnotherWayUnfocusesTheField() {
        setFocusedResults()

        keyboardShown = true
        field().assertIsFocused()

        keyboardShown = false
        field().assertIsNotFocused()
    }
}
