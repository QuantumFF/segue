package com.quantumff.segue.feature.artist

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.QueuePlacement
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The full lists' screens: their buttons, group headings, selection and states. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp-xhdpi")
class ArtistListScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val plays = mutableListOf<Pair<QueuePlacement, Boolean>>()
    private val played = mutableListOf<Int>()
    private val artist = PreviewArtistState.artist

    @Test
    fun `the songs' buttons play, shuffle and queue the list`() {
        showSongs()

        compose.onNodeWithText("5 songs").assertExists()
        listOf("Play", "Shuffle", "Play next", "Add to queue").forEach {
            compose.onNodeWithContentDescription(it).performClick()
        }

        assertThat(plays).containsExactly(
            QueuePlacement.Replace to false,
            QueuePlacement.Replace to true,
            QueuePlacement.Next to false,
            QueuePlacement.End to false,
        ).inOrder()
    }

    @Test
    fun `a tap plays from the song, and a long-press selects it`() {
        showSongs()

        compose.onNodeWithText("Karma Police").performClick()
        compose.onNodeWithText("Karma Police").performTouchInput { longClick() }

        assertThat(played).containsExactly(1)
        compose.onNodeWithContentDescription("1 selected").assertExists()
    }

    @Test
    fun `Play in a song's menu plays from it, as a tap does`() {
        showSongs()

        compose.onAllNodesWithContentDescription("More options")[2].performClick()
        compose.onAllNodesWithText("Play").onLast().performClick()

        assertThat(played).containsExactly(2)
    }

    @Test
    fun `offline with no songs says only downloaded ones show`() {
        showSongs(
            ArtistSongsUiState(artist = artist, isLoading = false, offlineStatus = OfflineStatus.ShowingDownloads),
        )

        compose.onNodeWithText("Only downloaded songs show offline.", substring = true).assertExists()
        compose.onNodeWithContentDescription("Play").assertDoesNotExist()
    }

    @Test
    fun `albums have group headings only when there is more than one group`() {
        val sections = PreviewArtistState.albumSections
        showAlbums(ArtistAlbumsUiState(artist = artist, sections = sections, isLoading = false))

        compose.onNodeWithText("3 albums").assertExists()
        compose.onNodeWithText("Appears on").assertExists()
        compose.onNodeWithText("Help!").assertExists()
    }

    @Test
    fun `one group needs no heading`() {
        val sections = persistentListOf(PreviewArtistState.albumSections.last())
        showAlbums(ArtistAlbumsUiState(artist = artist, sections = sections, isLoading = false))

        compose.onNodeWithText("Help!").assertExists()
        compose.onNodeWithText("Appears on").assertDoesNotExist()
    }

    private fun showSongs(
        state: ArtistSongsUiState =
            ArtistSongsUiState(artist = artist, songs = PreviewArtistState.topSongs, isLoading = false),
    ) = compose.setContent {
        SegueTheme(systemDark = true) {
            ArtistSongsScreen(
                state = state,
                onBackClick = {},
                onPlayFrom = { played += it },
                onPlay = { placement, shuffle -> plays += placement to shuffle },
                onSongAction = { _, _ -> },
                onSongSwipe = { _, _ -> },
                onSelectionAction = { _, _ -> },
                onRefresh = {},
                onOfflineModeSettingClick = {},
                onMessageDismiss = {},
            )
        }
    }

    private fun showAlbums(state: ArtistAlbumsUiState) = compose.setContent {
        SegueTheme(systemDark = true) {
            ArtistAlbumsScreen(
                state = state,
                onBackClick = {},
                onAlbumClick = {},
                onAlbumAction = { _, _ -> },
                onPlayAlbums = { _, _ -> },
                onRefresh = {},
                onOfflineModeSettingClick = {},
                onMessageDismiss = {},
            )
        }
    }
}
