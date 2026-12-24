package com.quantumff.segue.feature.library

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.LibraryTab
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SyncProgress
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
    private var state by mutableStateOf(LibraryUiState(albumCount = COUNT, artistCount = COUNT))

    /** The tabs from the app's slots that were told to scroll to the top. */
    private val slotsReselected = mutableListOf<LibraryTab>()

    @Test
    fun `without a screen reader nothing is focused`() {
        show()
        compose.onNode(tabList).performScrollToIndex(SCROLLED_TO)

        reselectLibrary()

        compose.onNodeWithText(albums.first().name).assertIsDisplayed()
        compose.onAllNodes(isFocused()).assertCountEquals(0)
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

    private fun reselectLibrary() {
        compose.runOnIdle { assertThat(reselections.tryEmit(Unit)).isTrue() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun show() {
        val albumPages = flowOf(PagingData.from(albums))
        val artistPages = flowOf(PagingData.from(artists))
        val songPages = flowOf(PagingData.empty<Song>())
        compose.setContent {
            SegueTheme {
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
    }
}
