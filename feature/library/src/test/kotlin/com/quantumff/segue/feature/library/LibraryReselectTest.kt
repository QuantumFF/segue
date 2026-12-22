package com.quantumff.segue.feature.library

import android.view.accessibility.AccessibilityManager
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.theme.SegueThemeConfig
import com.quantumff.segue.core.model.Genre
import com.quantumff.segue.core.model.LibraryTab
import com.quantumff.segue.core.model.LibraryViewMode
import com.quantumff.segue.core.model.SyncProgress
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Tapping Library again at its root (DESIGN.md §3). */
@Config(qualifiers = "w411dp-h891dp")
@RunWith(RobolectricTestRunner::class)
class LibraryReselectTest {
    @get:Rule
    val compose = createComposeRule()

    private val reselections = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val albums = List(COUNT) { TestData.album(id = "%03d".format(it)) }
    private val artists = List(COUNT) { TestData.artist(id = "%03d".format(it)) }
    private val songs = List(COUNT) { TestData.song(id = "%03d".format(it)) }
    private val genres = List(COUNT) { Genre("Genre %03d".format(it), 10, 1) }
    private var state by mutableStateOf(
        LibraryUiState(
            albumCount = COUNT,
            artistCount = COUNT,
            songCount = COUNT,
            genres = genres.toImmutableList(),
        ),
    )

    /** The tabs from the app's slots that were told to scroll to the top. */
    private val slotsReselected = mutableListOf<LibraryTab>()

    @Test
    fun `the album grid scrolls to the top`() = assertScrollsToTop(LibraryTab.Albums, albums.first().name)

    @Test
    fun `the album list scrolls to the top`() {
        state = state.copy(albumViewMode = LibraryViewMode.List)
        assertScrollsToTop(LibraryTab.Albums, albums.first().name)
    }

    @Test
    fun `the artist grid scrolls to the top`() = assertScrollsToTop(LibraryTab.Artists, artists.first().name)

    @Test
    fun `the artist list scrolls to the top`() {
        state = state.copy(artistViewMode = LibraryViewMode.List)
        assertScrollsToTop(LibraryTab.Artists, artists.first().name)
    }

    @Test
    fun `the song list scrolls to the top`() = assertScrollsToTop(LibraryTab.Songs, songs.first().title)

    @Test
    fun `the genre grid scrolls to the top`() = assertScrollsToTop(LibraryTab.Genres, genres.first().name)

    /** It scrolls, and a screen reader goes to [first], the tab's first item. */
    private fun assertScrollsToTop(tab: LibraryTab, first: String) {
        turnOnScreenReader()
        state = state.copy(tab = tab)
        show()
        compose.onNode(tabList).performScrollToIndex(SCROLLED_TO)
        assertThat(compose.onNodeWithText(first).isDisplayed()).isFalse()

        reselectLibrary()

        compose.onNodeWithText(first).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun `without a screen reader nothing is focused`() {
        show()
        compose.onNode(tabList).performScrollToIndex(SCROLLED_TO)

        reselectLibrary()

        compose.onNodeWithText(albums.first().name).assertIsDisplayed()
        compose.onAllNodes(isFocused()).assertCountEquals(0)
    }

    @Test
    fun `with reduce motion it goes to the top at once`() {
        show(reduceMotion = true)
        compose.onNode(tabList).performScrollToIndex(SCROLLED_TO)
        compose.mainClock.autoAdvance = false

        reselections.tryEmit(Unit)
        repeat(2) { compose.mainClock.advanceTimeByFrame() }

        compose.onNodeWithText(albums.first().name).assertIsDisplayed()
    }

    @Test
    fun `the hidden tabs keep their places`() {
        show()
        compose.onNode(tabList).performScrollToIndex(SCROLLED_TO)
        state = state.copy(tab = LibraryTab.Artists)
        compose.waitForIdle()

        reselectLibrary()
        state = state.copy(tab = LibraryTab.Albums)
        compose.waitForIdle()

        compose.onNodeWithText(albums[SCROLLED_TO].name).assertIsDisplayed()
    }

    @Test
    fun `it expands the Play and Shuffle buttons, as at the top`() {
        show()
        compose.onNodeWithText("Shuffle").assertIsDisplayed()
        repeat(3) { compose.onNode(tabList).performTouchInput { swipeUp() } }
        compose.onNodeWithText("Shuffle").assertDoesNotExist()

        reselectLibrary()

        compose.onNodeWithText("Shuffle").assertIsDisplayed()
    }

    @Test
    fun `a loading, empty or failed tab ignores it, and its items keep their place once they load`() {
        show()
        compose.onNode(tabList).performScrollToIndex(SCROLLED_TO)

        listOf(SyncProgress.Pending, SyncProgress.Succeeded, SyncProgress.Failed(null)).forEach {
            state = state.copy(albumCount = 0, syncProgress = it)
            reselectLibrary()
        }
        state = state.copy(albumCount = COUNT)
        compose.waitForIdle()

        compose.onNodeWithText(albums[SCROLLED_TO].name).assertIsDisplayed()
    }

    @Test
    fun `the Playlists and Downloads tabs hear it only while they show`() {
        show()
        reselectLibrary()
        assertThat(slotsReselected).isEmpty()

        listOf(LibraryTab.Playlists, LibraryTab.Downloads).forEach { tab ->
            slotsReselected.clear()
            state = state.copy(tab = tab)
            compose.waitForIdle()
            reselectLibrary()
            assertThat(slotsReselected).containsExactly(tab)
        }
    }

    @Test
    fun `a neighbour peeking in mid-swipe doesn't hear it`() {
        state = state.copy(tab = LibraryTab.Genres)
        show()
        compose.onNodeWithTag(LIBRARY_PAGER_TAG).performTouchInput {
            down(center)
            // Past the touch slop, but short of turning the page.
            moveBy(Offset(width * PEEK, 0f))
        }
        compose.onNodeWithText("Playlists body").assertExists()

        reselectLibrary()

        assertThat(slotsReselected).isEmpty()
        compose.onNodeWithTag(LIBRARY_PAGER_TAG).performTouchInput { up() }
        compose.waitForIdle()
    }

    private fun reselectLibrary() {
        compose.runOnIdle { assertThat(reselections.tryEmit(Unit)).isTrue() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun turnOnScreenReader() {
        val manager = RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
    }

    private fun show(reduceMotion: Boolean = false) {
        val albumPages = flowOf(PagingData.from(albums))
        val artistPages = flowOf(PagingData.from(artists))
        val songPages = flowOf(PagingData.from(songs))
        compose.setContent {
            SegueTheme(config = SegueThemeConfig(reduceMotion = reduceMotion)) {
                LibraryContent(
                    state = state,
                    albums = albumPages.collectAsLazyPagingItems(),
                    artists = artistPages.collectAsLazyPagingItems(),
                    songs = songPages.collectAsLazyPagingItems(),
                    onEvent = {},
                    downloadsTab = { tabReselections ->
                        LaunchedEffect(tabReselections) {
                            tabReselections.collect { slotsReselected += LibraryTab.Downloads }
                        }
                    },
                    playlistsTab = { _, _, tabReselections ->
                        Text("Playlists body")
                        LaunchedEffect(tabReselections) {
                            tabReselections.collect { slotsReselected += LibraryTab.Playlists }
                        }
                    },
                    reselections = reselections,
                )
            }
        }
    }

    /** The selected tab's list or grid, not the pager that holds the tabs. */
    private val tabList = hasScrollToIndexAction() and hasAnyAncestor(hasTestTag(LIBRARY_PAGER_TAG))

    private companion object {
        const val COUNT = 100
        const val SCROLLED_TO = 60
        const val PEEK = 0.12f
    }
}
