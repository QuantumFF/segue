package com.quantumff.segue.feature.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.AlbumSortOrder
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.GridSize
import com.quantumff.segue.core.model.InitialCount
import com.quantumff.segue.core.model.LibraryViewMode
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SyncProgress
import com.quantumff.segue.core.model.sectionIndex
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Albums tab's fast scroller, among the tab's other gestures (DESIGN.md §4.2). */
@Config(qualifiers = "w411dp-h891dp-mdpi")
@RunWith(RobolectricTestRunner::class)
class LibraryFastScrollTest {
    @get:Rule
    val compose = createComposeRule()

    private val albums = List(ALBUM_COUNT) { TestData.album(id = "%03d".format(it)) }
    private val pages = MutableStateFlow(PagingData.from(albums))
    private var state by mutableStateOf(
        LibraryUiState(
            albumSort = AlbumSortOrder.Name,
            albumCount = ALBUM_COUNT,
            albumSections = sectionIndex(listOf(InitialCount("a", 200), InitialCount("b", 100))),
            syncProgress = SyncProgress.Succeeded,
        ),
    )
    private val events = mutableListOf<LibraryEvent>()

    /** A test torn down before the thumb is gone stalls the next one's paging. */
    @After
    fun letTheThumbFade() {
        compose.mainClock.advanceTimeBy(FADED_MILLIS)
        compose.waitForIdle()
    }

    @Test
    fun `dragging the thumb goes through the grid and shows the initial`() {
        show()
        showThumb()

        tabList().performTouchInput {
            grabThumb()
            dragTo(1f)
        }
        compose.waitForIdle()

        compose.onNodeWithText("B", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(albums.last().name).assertIsDisplayed()
        tabList().performTouchInput { up() }
    }

    @Test
    fun `dragging the thumb goes through the list and a pinched grid`() {
        state = state.copy(albumGridSize = GridSize(2))
        show()
        showThumb()
        tabList().performTouchInput {
            grabThumb()
            dragTo(0.5f)
            up()
        }
        compose.waitForIdle()
        compose.onNodeWithText(albums[150].name).assertIsDisplayed()

        state = state.copy(albumViewMode = LibraryViewMode.List)
        showThumb()
        tabList().performTouchInput {
            grabThumb()
            dragTo(0.5f)
            up()
        }
        compose.waitForIdle()
        compose.onNodeWithText(albums[150].name).assertIsDisplayed()
    }

    @Test
    fun `a thumb drag that drifts sideways stays on the tab`() {
        show()
        showThumb()

        tabList().performTouchInput {
            grabThumb()
            moveBy(Offset(-3f, 40f))
            repeat(10) { moveBy(Offset(-35f, 10f)) }
            up()
        }
        compose.waitForIdle()

        assertThat(events).isEmpty()
        compose.onNodeWithText(albums[0].name).assertDoesNotExist()
    }

    @Test
    fun `a sideways move on the thumb neither changes tabs nor scrolls`() {
        show()
        showThumb()

        tabList().performTouchInput {
            grabThumb()
            repeat(10) { moveBy(Offset(-35f, 0f)) }
            up()
        }
        compose.waitForIdle()

        assertThat(events).isEmpty()
        compose.onNodeWithText(albums[0].name).assertIsDisplayed()
    }

    @Test
    fun `holding the thumb and then dragging it leaves the picks alone`() {
        state = state.copy(selection = LibrarySelection.Albums(persistentListOf(albums[2])))
        show()
        showThumb()

        tabList().performTouchInput {
            // Low on the thumb's area, over the second album's card.
            grabThumb()
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            dragTo(0.5f)
            up()
        }
        compose.waitForIdle()

        assertThat(events).isEmpty()
        compose.onNodeWithText(albums[150].name).assertIsDisplayed()
    }

    @Test
    fun `a tap on the thumb opens the album under it`() {
        show()
        showThumb()

        tabList().performTouchInput {
            grabThumb()
            up()
        }
        compose.waitForIdle()

        assertThat(events).containsExactly(LibraryEvent.OpenAlbum(albums[1].id))
    }

    @Test
    fun `albums landing after a thumb drag leave the list where it was dragged to`() {
        show()
        // Pins the tab to the top until the user scrolls.
        state = state.copy(albumFilter = state.albumFilter.copy(starred = true))
        compose.waitForIdle()
        showThumb()

        tabList().performTouchInput {
            grabThumb()
            dragTo(0.5f)
            up()
        }
        compose.waitForIdle()
        pages.value = PagingData.from(albums + TestData.album(id = "new"))
        compose.waitForIdle()

        compose.onNodeWithText(albums[150].name).assertIsDisplayed()
    }

    private fun tabList() = compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag(LIBRARY_PAGER_TAG)))

    /** Scrolls down and back up, which leaves the thumb showing at the top of its track. */
    private fun showThumb() {
        compose.waitForIdle()
        tabList().performTouchInput {
            down(center)
            moveBy(Offset(0f, -60f))
            moveBy(Offset(0f, 30f))
            moveBy(Offset(0f, 30f))
            up()
        }
        compose.waitForIdle()
        events.clear()
    }

    /** Puts a finger on the thumb, at the top of the list. */
    private fun TouchInjectionScope.grabThumb() = down(Offset(right - 20f, 30f))

    /** Moves the finger [fraction] of the thumb's way down the track; past the end for 1. */
    private fun TouchInjectionScope.dragTo(fraction: Float) {
        // The list's bottom padding: the floating buttons' 72.
        val travel = height - 72f - 48f
        moveTo(Offset(right - 20f, 30f + travel * fraction / 2))
        moveTo(Offset(right - 20f, 30f + travel * fraction + if (fraction == 1f) 40f else 0f))
    }

    private fun show() {
        compose.setContent {
            SegueTheme {
                LibraryContent(
                    state = state,
                    albums = pages.collectAsLazyPagingItems(),
                    artists = flowOf(PagingData.empty<Artist>()).collectAsLazyPagingItems(),
                    songs = flowOf(PagingData.empty<Song>()).collectAsLazyPagingItems(),
                    onEvent = { events += it },
                )
            }
        }
    }

    private companion object {
        const val ALBUM_COUNT = 300
        const val FADED_MILLIS = 2_000L
    }
}
