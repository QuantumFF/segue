package com.quantumff.segue.feature.library

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.AlbumFilter
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.LibraryTab
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SyncProgress
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(qualifiers = "w411dp-h891dp")
@RunWith(RobolectricTestRunner::class)
class LibraryTabStateTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<LibraryEvent>()

    @Test
    fun `a failed sync with no data shows an error whose Retry requests a sync`() {
        show(emptyLibrary.copy(syncProgress = SyncProgress.Failed("Connection refused")))

        compose.onNodeWithText("Couldn't load your library").assertIsDisplayed()
        compose.onNodeWithText("Your library is empty").assertDoesNotExist()
        compose.onNodeWithText("Retry").performClick()

        assertThat(events).containsExactly(LibraryEvent.Refresh)
    }

    @Test
    fun `filters that match no album still offer to clear them`() {
        show(emptyLibrary.copy(albumFilter = AlbumFilter(starred = true), syncProgress = SyncProgress.Failed(null)))

        compose.onNodeWithText("No albums match").assertIsDisplayed()
        compose.onNodeWithText("Clear filters").performClick()

        assertThat(events).containsExactly(LibraryEvent.ClearFilters(LibraryTab.Albums))
    }

    private fun show(state: LibraryUiState) {
        compose.setContent {
            SegueTheme {
                LibraryContent(
                    state = state,
                    albums = flowOf(PagingData.empty<Album>()).collectAsLazyPagingItems(),
                    artists = flowOf(PagingData.empty<Artist>()).collectAsLazyPagingItems(),
                    songs = flowOf(PagingData.empty<Song>()).collectAsLazyPagingItems(),
                    onEvent = { events += it },
                )
            }
        }
    }

    private companion object {
        val emptyLibrary = LibraryUiState(
            albumCount = 0,
            artistCount = 0,
            songCount = 0,
            syncProgress = SyncProgress.Succeeded,
        )
    }
}
