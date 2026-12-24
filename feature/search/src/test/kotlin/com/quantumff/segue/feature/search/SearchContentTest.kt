package com.quantumff.segue.feature.search

import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextRange
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.SearchResult
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp")
class SearchContentTest {
    @get:Rule
    val compose = createComposeRule()

    private var cleared = 0
    private var submitted = 0
    private val openedAlbums = mutableListOf<String>()

    private var query by mutableStateOf("")
    private var uiState by mutableStateOf(SearchUiState())
    private val reselections = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private var arriving by mutableStateOf(false)

    /** Robolectric has no keyboard; this shows or hides one in the window insets. */
    private var keyboardShown by mutableStateOf(false)

    private fun keyboardInsets(): WindowInsetsCompat {
        val height = if (keyboardShown) 300 else 0
        return WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
            .setVisible(WindowInsetsCompat.Type.ime(), keyboardShown)
            .build()
    }

    /** Counts the requests to show the keyboard, and hides or shows it in the insets. */
    private var keyboardRequests = 0
    private val keyboard = object : SoftwareKeyboardController {
        override fun show() {
            keyboardRequests++
            keyboardShown = true
        }

        override fun hide() {
            keyboardShown = false
        }
    }

    @Composable
    private fun WithKeyboard(content: @Composable () -> Unit) {
        DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(keyboardInsets())) {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard, content = content)
        }
    }

    private fun field() = compose.onNode(hasSetTextAction())

    private fun setContent(
        query: String = "",
        uiState: SearchUiState = SearchUiState(recentSearches = persistentListOf("abba", "blur")),
        focusOnArrival: Boolean = false,
    ) {
        this.query = query
        this.uiState = uiState
        val callbacks = SearchCallbacks(
            onQueryChange = { this.query = it },
            onSubmit = { submitted++ },
            onFilterChange = {},
            onRecentSearchClick = { this.query = it },
            onRemoveRecentSearch = {},
            onClearRecentSearches = { cleared++ },
            onGenreClick = {},
            onAlbumClick = { openedAlbums += it },
            onArtistClick = {},
            onSongClick = {},
            onSongAction = { _, _ -> },
            onSongSwipe = { _, _ -> },
            onMessageDismiss = {},
            onPlaylistClick = {},
            onPlaylistAction = { _, _ -> },
            onAlbumAction = { _, _ -> },
            onArtistAction = { _, _ -> },
        )
        arriving = focusOnArrival
        compose.setContent {
            SegueTheme {
                WithKeyboard {
                    SearchContent(
                        query = this.query,
                        uiState = this.uiState,
                        callbacks = callbacks,
                        focusOnArrival = arriving,
                        onArrivalHandle = { arriving = false },
                        reselections = reselections,
                    )
                }
            }
        }
    }

    @Test
    fun theFieldKeepsItsLabelOnceTyped() {
        setContent(query = "rad")

        compose.onNode(hasSetTextAction()).assertContentDescriptionEquals("Search")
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

    /** Results for "rad", one of each kind before a list long enough to scroll. */
    private val longResults = SearchUiState(
        results = SearchResults.Ready(
            SearchResult.Empty.copy(
                artists = persistentListOf(TestData.artist("a1", name = "Radiohead")),
                albums = persistentListOf(TestData.album("al1", name = "Radio Album")),
                playlists = persistentListOf(TestData.playlist("p1", name = "Rainy Mix")),
                songs = List(20) { TestData.song("s$it", title = "Song $it") }.toImmutableList(),
            ),
            serverPending = false,
            offline = false,
        ),
    )

    private fun setLongResults() = setContent(query = "rad", uiState = longResults)

    private fun setFocusedResults() {
        setLongResults()
        field().performClick().assertIsFocused()
    }

    private fun reselect() {
        compose.runOnIdle { assertThat(reselections.tryEmit(Unit)).isTrue() }
        compose.waitForIdle()
    }

    private fun assertSelection(selection: TextRange) {
        field().assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, selection))
    }

    private fun assertQueryIs(text: String) {
        field().assertTextEquals(text)
        compose.runOnIdle { assertThat(query).isEqualTo(text) }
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
    fun openingAnAlbumClosesTheKeyboard() {
        setFocusedResults()

        compose.onNodeWithText("Radio Album").performClick()

        field().assertIsNotFocused()
        assertThat(openedAlbums).containsExactly("al1")
    }

    @Test
    fun closingTheKeyboardAnotherWayUnfocusesTheField() {
        setFocusedResults()

        keyboardShown = true
        field().assertIsFocused()

        keyboardShown = false
        field().assertIsNotFocused()
    }

    @Test
    fun tappingSearchAgainSelectsTheQuerySoTypingReplacesIt() {
        setLongResults()

        reselect()

        field().assertIsFocused()
        assertQueryIs("rad")
        assertSelection(TextRange(0, 3))

        field().performTextInput("blur")

        assertQueryIs("blur")
        assertSelection(TextRange(4))
    }

    @Test
    fun tappingSearchAgainReopensTheKeyboardWhenTheFieldIsAlreadyFocused() {
        setFocusedResults()
        val before = keyboardRequests

        reselect()
        reselect()

        assertThat(keyboardRequests - before).isAtLeast(2)
        field().assertIsFocused()
        assertSelection(TextRange(0, 3))
    }

    @Test
    fun tappingSearchAgainScrollsTheResultsToTheTopAndKeepsTheKeyboard() {
        setLongResults()
        resultsList().performScrollToIndex(15)
        compose.onNodeWithText("Radio Album").assertDoesNotExist()

        reselect()

        compose.onNodeWithText("Radiohead").assertIsDisplayed()
        field().assertIsFocused()
        assertThat(keyboardShown).isTrue()
    }

    @Test
    fun tappingSearchAgainMovesAScreenReaderBackToAFieldThatStillHasFocus() {
        turnOnScreenReader()
        setFocusedResults()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false

        reselections.tryEmit(Unit)
        val focused = List(40) {
            compose.mainClock.advanceTimeByFrame()
            field().fetchSemanticsNode().config.getOrElse(SemanticsProperties.Focused) { false }
        }

        // Compose reports focus to screen readers every 100ms, and only when it changed.
        assertThat(focused.count { !it } * 16).isAtLeast(100)
        assertThat(focused.last()).isTrue()
        assertThat(keyboardShown).isTrue()
    }

    private fun turnOnScreenReader() {
        val manager = RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
    }

    @Test
    fun aPickedRecentSearchPutsTheCursorAfterIt() {
        setContent(focusOnArrival = true)

        compose.onNodeWithText("abba").performClick()

        assertQueryIs("abba")
        assertSelection(TextRange(4))
    }
}
