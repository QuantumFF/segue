package com.quantumff.segue.feature.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.LibraryTab
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Offline in the Library: the status chip, and the one that stands in for the Downloaded filters (DESIGN.md §4.2, §5.8). */
@Config(qualifiers = "w411dp-h891dp")
@RunWith(RobolectricTestRunner::class)
class LibraryOfflineTest {
    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf(LibraryUiState(albumCount = 1, artistCount = 1, songCount = 1))
    private val events = mutableListOf<LibraryEvent>()

    @Test
    fun `the offline chip shows under the tabs only while offline, on tabs without a Downloaded filter`() {
        state = state.copy(tab = LibraryTab.Downloads)
        show()
        compose.onNodeWithText("Offline", substring = true).assertDoesNotExist()

        state = state.copy(offlineStatus = OfflineStatus.ShowingDownloads)
        compose.onNodeWithText("Offline · downloads only").assertIsDisplayed().performClick()
        state = state.copy(tab = LibraryTab.Genres, offlineStatus = OfflineStatus.ShowingDownloadsInOfflineMode)
        compose.onNodeWithText("Offline mode · downloads only").assertIsDisplayed().performClick()

        assertThat(events).containsExactly(LibraryEvent.Refresh, LibraryEvent.OpenOfflineModeSetting).inOrder()
    }

    @Test
    fun `offline one chip, first in the row, stands in for Downloaded`() {
        state = state.copy(offlineStatus = OfflineStatus.ShowingDownloads)
        show()

        mapOf(
            LibraryTab.Albums to "Recently added",
            LibraryTab.Artists to "Name",
            LibraryTab.Songs to "Title",
        ).forEach { (tab, sort) ->
            state = state.copy(tab = tab)
            compose.onNodeWithText("Downloaded").assertDoesNotExist()
            val chip = compose.onNodeWithText("Offline · downloads only")
                .assertIsDisplayed()
                .assertIsSelected()
                .assert(stateDescription("On while offline"))
            assertThat(chip.getUnclippedBoundsInRoot().right)
                .isAtMost(compose.onNodeWithText(sort).getUnclippedBoundsInRoot().left)
            chip.performClick()
        }
        state = state.copy(offlineStatus = OfflineStatus.ShowingDownloadsInOfflineMode)
        compose.onNodeWithText("Offline mode · downloads only").performClick()

        assertThat(events).containsExactly(
            LibraryEvent.Refresh,
            LibraryEvent.Refresh,
            LibraryEvent.Refresh,
            LibraryEvent.OpenOfflineModeSetting,
        ).inOrder()
    }

    @Test
    fun `online the Downloaded chip has no locked state`() {
        state = state.copy(tab = LibraryTab.Artists)
        show()

        compose.onNodeWithText("Downloaded").assert(noStateDescription()).performClick()

        assertThat(events).containsExactly(LibraryEvent.CycleDownloaded(LibraryTab.Artists))
    }

    private fun stateDescription(value: String) = SemanticsMatcher.expectValue(
        SemanticsProperties.StateDescription,
        value,
    )

    private fun noStateDescription() = SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription)

    private fun show() {
        compose.setContent {
            SegueTheme {
                LibraryContent(
                    state = state,
                    albums = flowOf(PagingData.from(listOf(TestData.album("1")))).collectAsLazyPagingItems(),
                    artists = flowOf(PagingData.from(listOf(TestData.artist("1")))).collectAsLazyPagingItems(),
                    songs = flowOf(PagingData.empty<Song>()).collectAsLazyPagingItems(),
                    onEvent = { events += it },
                )
            }
        }
    }
}
