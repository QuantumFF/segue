package com.quantumff.segue.feature.artist

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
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
import org.robolectric.annotation.GraphicsMode

/** The full lists' screens: their buttons, group headings, selection and states. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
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

        compose.onNodeWithText("5 songs · most played first").assertExists()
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
    @Config(qualifiers = "w360dp-h800dp")
    fun `the count says the server's top songs come first, beside the buttons on a small phone`() {
        showSongs(topSongs)

        compose.onNodeWithText("5 songs · popular first").assertExists()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `with large text the count gives up the order, which screen readers still hear`() {
        showSongs(topSongs, fontScale = 2f)

        compose.onNodeWithText("5 songs").assertExists()
            .assert(hasContentDescription("5 songs · popular first"))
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

    private val topSongs = ArtistSongsUiState(
        artist = artist,
        songs = PreviewArtistState.topSongs,
        startsWithTopSongs = true,
        isLoading = false,
    )

    private fun showSongs(
        state: ArtistSongsUiState =
            ArtistSongsUiState(artist = artist, songs = PreviewArtistState.topSongs, isLoading = false),
        fontScale: Float = 1f,
    ) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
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
