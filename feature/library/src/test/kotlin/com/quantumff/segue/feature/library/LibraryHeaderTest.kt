package com.quantumff.segue.feature.library

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.LibraryTab
import com.quantumff.segue.core.model.LibraryViewMode
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The Library's header makes room for the list as it scrolls (DESIGN.md §4.2). */
@Config(qualifiers = "w411dp-h891dp")
@RunWith(RobolectricTestRunner::class)
class LibraryHeaderTest {
    @get:Rule
    val compose = createComposeRule()

    private val reselections = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val albums = List(COUNT) { TestData.album(id = "%03d".format(it)) }
    private val albumPages = MutableStateFlow(PagingData.from(albums))
    private var state by mutableStateOf(LibraryUiState(albumCount = COUNT, artistCount = COUNT, songCount = COUNT))

    @Test
    fun `scrolling down leaves only the tabs, and scrolling up brings the header back at once`() {
        show()
        val listHeight = pagerHeight()

        scrollDown()
        assertHeaderHidden()
        assertThat(pagerHeight() - listHeight).isGreaterThan(100f)

        // Far from the top still.
        scrollUp()
        assertHeaderShown()
        compose.onNodeWithText(albums.first().name).assertIsNotDisplayed()
    }

    @Test
    fun `an album list scrolls it away too`() {
        state = state.copy(albumViewMode = LibraryViewMode.List)
        show()

        scrollDown()

        assertHeaderHidden()
    }

    @Test
    fun `the app's own tab bodies scroll it away too`() {
        state = state.copy(tab = LibraryTab.Playlists)
        show()

        scrollDown()

        assertThat(titleShows()).isFalse()
        compose.onNodeWithText("Songs").assertIsDisplayed()
    }

    @Test
    fun `a list too short to scroll keeps it`() {
        albumPages.value = PagingData.from(albums.take(2))
        state = state.copy(albumCount = 2)
        show()

        scrollDown()

        assertHeaderShown("2 albums")
    }

    @Test
    fun `it stays away from a list that only just fits without it, which would lose its last row`() {
        state = state.copy(albumViewMode = LibraryViewMode.List)
        show()
        val row = compose.onNodeWithText(albums[1].name).getUnclippedBoundsInRoot().top -
            compose.onNodeWithText(albums[0].name).getUnclippedBoundsInRoot().top
        val count = (pagerHeight() / row.value).toInt() + 1
        albumPages.value = PagingData.from(albums.take(count))
        state = state.copy(albumCount = count)
        compose.waitForIdle()
        val last = compose.onNodeWithText(albums[count - 1].name)

        scrollDown()
        compose.waitForIdle()

        assertThat(titleShows()).isFalse()
        last.assertIsDisplayed()

        scrollUp()
        assertHeaderShown("$count albums")
    }

    @Test
    fun `selecting keeps it as it is`() {
        show()
        state = state.copy(selection = LibrarySelection.Albums(persistentListOf(albums[0])))
        scrollDown()
        assertHeaderShown()

        state = state.copy(selection = null)
        scrollDown()
        state = state.copy(selection = LibrarySelection.Albums(persistentListOf(albums[0])))
        scrollUp()
        assertHeaderHidden()
    }

    @Test
    fun `another tab, and tapping Library again, bring it back`() {
        show()
        scrollDown()
        state = state.copy(tab = LibraryTab.Artists)
        compose.waitForIdle()
        assertHeaderShown("$COUNT artists")

        scrollDown()
        assertThat(titleShows()).isFalse()
        compose.runOnIdle { assertThat(reselections.tryEmit(Unit)).isTrue() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        assertHeaderShown("$COUNT artists")
    }

    @Test
    fun `a jump to the top, as by the fast scroller, brings it back`() {
        show()
        scrollDown()
        assertHeaderHidden()

        compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag(LIBRARY_PAGER_TAG)))
            .performScrollToIndex(0)

        compose.waitForIdle()
        assertHeaderShown()
    }

    @Test
    fun `a list that reached its top while selecting has it back once selecting ends`() {
        show()
        scrollDown()
        state = state.copy(selection = LibrarySelection.Albums(persistentListOf(albums[0])))
        compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag(LIBRARY_PAGER_TAG)))
            .performScrollToIndex(0)
        compose.waitForIdle()
        assertHeaderHidden()

        state = state.copy(selection = null)
        compose.waitForIdle()
        assertHeaderShown()
    }

    @Test
    fun `with a screen reader it always shows`() {
        val manager = RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setTouchExplorationEnabled(true)
        show()

        scrollDown()

        assertHeaderShown()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `a low window has the buttons at the end of the tab row, in place of the title`() {
        show()

        compose.onNodeWithText("Library").assertDoesNotExist()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Library")).assertExists()
        val tabs = compose.onNodeWithText("Albums").getUnclippedBoundsInRoot()
        val settings = compose.onNodeWithContentDescription("Settings").getUnclippedBoundsInRoot()
        assertThat(tabs.top.value).isWithin(1f).of(0f)
        assertThat(settings.top).isLessThan(tabs.bottom)

        // They stay in place while the tabs scroll before them.
        compose.onNodeWithText("Downloads").performScrollTo().assertIsDisplayed()
        assertThat(compose.onNodeWithText("Downloads").getUnclippedBoundsInRoot().right)
            .isAtMost(
                compose.onNodeWithContentDescription("Switch between grid and list").getUnclippedBoundsInRoot().left,
            )

        // The rows under the tabs still make room for the list.
        scrollDown()
        compose.onNodeWithText("$COUNT albums").assertIsNotDisplayed()
        compose.onNodeWithContentDescription("Settings").assertIsDisplayed()
        scrollUp()
        compose.onNodeWithText("$COUNT albums").assertIsDisplayed()
    }

    private fun scrollDown() = compose.onNodeWithTag(LIBRARY_PAGER_TAG).performTouchInput { swipeUp() }

    private fun scrollUp() = compose.onNodeWithTag(LIBRARY_PAGER_TAG).performTouchInput {
        swipeDown(startY = centerY / 2, endY = centerY)
    }

    private fun pagerHeight(): Float =
        compose.onNode(hasTestTag(LIBRARY_PAGER_TAG)).getUnclippedBoundsInRoot().let { (it.bottom - it.top).value }

    private fun titleShows(): Boolean = compose.onNode(hasText("Library") and isHeading()).isDisplayed()

    private fun assertHeaderShown(count: String = "$COUNT albums") {
        compose.onNode(hasText("Library") and isHeading()).assertIsDisplayed()
        compose.onNodeWithText("Songs").assertIsDisplayed()
        compose.onNodeWithText(count).assertIsDisplayed()
    }

    private fun assertHeaderHidden() {
        assertThat(titleShows()).isFalse()
        compose.onNodeWithText("$COUNT albums").assertIsNotDisplayed()
        compose.onNodeWithText("Songs").assertIsDisplayed()
    }

    private fun show() {
        val artists = flowOf(PagingData.from(List(COUNT) { TestData.artist(id = "%03d".format(it)) }))
        val songs = flowOf(PagingData.empty<Song>())
        compose.setContent {
            SegueTheme {
                LibraryContent(
                    state = state,
                    albums = albumPages.collectAsLazyPagingItems(),
                    artists = artists.collectAsLazyPagingItems(),
                    songs = songs.collectAsLazyPagingItems(),
                    onEvent = {},
                    playlistsTab = { _, _, _ ->
                        LazyColumn(Modifier.fillMaxSize()) { items(List(COUNT) { it }) { Text("Playlist $it") } }
                    },
                    reselections = reselections,
                )
            }
        }
        compose.waitForIdle()
    }

    private companion object {
        const val COUNT = 100
    }
}
