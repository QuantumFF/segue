package com.quantumff.segue.feature.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.LibraryTab
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SongFilter
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The filter row's Favorites and Downloaded chips, and its count line (DESIGN.md §4.2). */
@Config(qualifiers = "w411dp-h891dp")
@RunWith(RobolectricTestRunner::class)
class LibraryFilterRowTest {
    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf(LibraryUiState(albumCount = 1, artistCount = 1, songCount = 1))
    private val events = mutableListOf<LibraryEvent>()

    @Test
    fun `the artists chips act on the Artists tab`() {
        state = state.copy(tab = LibraryTab.Artists)
        show()

        compose.onNodeWithText("Favorites").performClick()
        compose.onNodeWithText("Downloaded").performClick()

        assertThat(events).containsExactly(
            LibraryEvent.CycleFavorites(LibraryTab.Artists),
            LibraryEvent.CycleDownloaded(LibraryTab.Artists),
        ).inOrder()
    }

    @Test
    fun `the songs count line shuffles all and plays the list, while there are songs`() {
        state = state.copy(tab = LibraryTab.Songs, songCount = 501, shuffleAllSongCount = 501)
        show()

        val count = compose.onNodeWithText("501 songs").getUnclippedBoundsInRoot()
        val shuffle = compose.onNodeWithContentDescription("Shuffle all")
        val play = compose.onNodeWithContentDescription("Play")
        assertThat(shuffle.getUnclippedBoundsInRoot().left).isAtLeast(count.right)
        assertThat(play.getUnclippedBoundsInRoot().left).isAtLeast(shuffle.getUnclippedBoundsInRoot().right)
        shuffle.performClick()
        play.performClick()

        // Shuffle all ignores the filters, so it stays when they match nothing.
        state = state.copy(songCount = 0, songFilter = SongFilter(starred = true))
        shuffle.assertIsEnabled()
        play.assertIsNotEnabled()
        state = state.copy(shuffleAllSongCount = 0)
        shuffle.assertDoesNotExist()
        play.assertDoesNotExist()

        assertThat(events).containsExactly(LibraryEvent.ShuffleAll, LibraryEvent.PlaySongs).inOrder()
    }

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
