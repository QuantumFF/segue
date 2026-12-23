package com.quantumff.segue.feature.artist

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.DownloadStatus
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.PinAction
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The artist page offers Download in its second action row and its ⋮ menu (DESIGN.md §4.4), and both do
 * the same: pin the artist, or opens the download sheet once pinned.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp-xhdpi")
class ArtistDownloadMenuTest {
    @get:Rule
    val compose = createComposeRule()

    private var downloads = 0
    private var instantMixes = 0
    private val pinActions = mutableListOf<PinAction>()
    private val artistActions = mutableListOf<MediaAction>()

    @Test
    fun `the action row's Download pins the artist`() {
        show(download = null)

        compose.onNodeWithContentDescription("Download").performClick()

        assertThat(downloads).isEqualTo(1)
    }

    @Test
    fun `once pinned the action row's button opens the download sheet`() {
        show(download = DownloadStatus.Downloaded)

        compose.onNodeWithContentDescription("Downloaded").performClick()
        compose.onNodeWithText("Remove download").assertExists()
    }

    @Test
    fun `Download in the menu pins the artist`() {
        show(download = null)

        openMenu()
        compose.onNodeWithText("Download").performClick()

        assertThat(downloads).isEqualTo(1)
        assertThat(artistActions).isEmpty()
    }

    @Test
    fun `once pinned the menu opens the download sheet for the pin's status`() {
        show(download = DownloadStatus.Downloading(0.4f))

        openMenu()
        compose.onNodeWithText("Remove download").performClick()
        compose.onNodeWithText("Pause download").performClick()

        assertThat(pinActions).containsExactly(PinAction.Pause)
        assertThat(artistActions).isEmpty()
    }

    @Test
    fun `the menu repeats the hero's Instant mix`() {
        show(download = null)

        openMenu()
        compose.onNodeWithText("Instant mix").performClick()

        assertThat(instantMixes).isEqualTo(1)
    }

    @Test
    fun `the menu plays and shuffles albums only for an artist with some`() {
        var state by mutableStateOf(PreviewArtistState)
        show { state }
        openMenu()
        compose.onNodeWithText("Play albums").assertExists()
        compose.onNodeWithText("Shuffle albums").assertExists()

        val none = persistentListOf<Album>()
        state = state.copy(albums = none, epsAndSingles = none, compilations = none, appearsOn = none)
        compose.onNodeWithText("Play albums").assertDoesNotExist()
        compose.onNodeWithText("Shuffle albums").assertDoesNotExist()
        compose.onNodeWithText("Instant mix").assertExists()
    }

    /** The top bar's ⋮, which comes after the rows' own. */
    private fun openMenu() = compose.onAllNodesWithContentDescription("More options").onLast().performClick()

    private fun show(download: DownloadStatus?) = show { PreviewArtistState.copy(download = download) }

    private fun show(state: () -> ArtistUiState.Success) {
        compose.setContent {
            SegueTheme(systemDark = true) {
                ArtistScreen(
                    state = state(),
                    onBackClick = {},
                    onAlbumClick = {},
                    onArtistClick = {},
                    onPlay = {},
                    onHeroPlay = {},
                    onPlayTopSong = {},
                    onShuffleAlbums = {},
                    onInstantMix = { instantMixes++ },
                    onToggleStar = {},
                    onRetry = {},
                    onMessageDismiss = {},
                    onDownload = { downloads++ },
                    onPinAction = { pinActions += it },
                    onArtistAction = { artistActions += it },
                )
            }
        }
    }
}
