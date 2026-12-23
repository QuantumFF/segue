package com.quantumff.segue.feature.artist

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.component.FloatingSelectionToolbarInset
import com.quantumff.segue.core.designsystem.component.LocalShellSnackbarLift
import com.quantumff.segue.core.designsystem.component.ShellSnackbarLift
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The artist page's own behaviors (DESIGN.md §4.4): Play and Shuffle wait while a play resolves, with
 * a spinner on the tapped one; About offers More only for a biography that does not fit;
 * and snackbars clear the selection toolbar.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h914dp-xhdpi")
class ArtistPageBehaviorTest {
    @get:Rule
    val compose = createComposeRule()

    private val spinner = hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)

    @Test
    fun `while Shuffle resolves, Play and Shuffle are disabled and only Shuffle spins`() {
        show(PreviewArtistState.copy(preparing = PreparingPlayback.Shuffle))

        listOf("Play", "Play next", "Add to queue").forEach {
            compose.onNodeWithContentDescription(it).assertIsNotEnabled()
        }
        compose.onNodeWithContentDescription("Shuffle").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Instant mix").assertIsNotEnabled()
        compose.onAllNodes(spinner, useUnmergedTree = true).assertCountEquals(1)
        compose.onNode(hasContentDescription("Shuffle") and hasAnyDescendant(spinner), useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun `a biography that fits three lines has no More`() {
        compose.setContent { SegueTheme { About(biography = "A short biography.") } }

        compose.onNodeWithText("A short biography.").assertIsDisplayed()
        compose.onNodeWithText("More").assertDoesNotExist()
    }

    @Test
    fun `a longer biography has More, which expands it and turns into Less`() {
        compose.setContent { SegueTheme { About(biography = "A long biography. ".repeat(80)) } }

        compose.onNodeWithText("More").performClick()

        compose.onNodeWithText("Less").performClick()
        compose.onNodeWithText("More").assertExists()
    }

    @Test
    fun `the app's snackbars rise above the selection toolbar while selecting`() {
        val shellLift = ShellSnackbarLift()
        show(PreviewArtistState, shellLift)
        assertThat(shellLift.bottom).isEqualTo(0.dp)

        selectCreep()

        // Queue, download and playback feedback shows in the shell's host, outside the page.
        compose.runOnIdle { assertThat(shellLift.bottom).isEqualTo(FloatingSelectionToolbarInset) }
    }

    @Test
    fun `a top song names its album, and its artist only when it is another one or to a screen reader`() {
        val own = PreviewArtistState.topSongs.first()
        val guest = own.copy(id = "guest", title = "Guest spot", artist = "Massive Attack")
        show(PreviewArtistState.copy(topSongs = persistentListOf(own, guest)))

        compose.onAllNodes(hasScrollToKeyAction()).onFirst().performScrollToNode(hasText("Guest spot"))
        compose.onNodeWithText("Creep").assert(hasText("OK Computer")).assert(hasContentDescription("Radiohead"))
        compose.onNodeWithText("Guest spot").assert(hasText("Massive Attack · OK Computer"))
    }

    private fun selectCreep() {
        compose.onNode(
            hasScrollToKeyAction() and hasAnyDescendant(hasText("Top songs")),
        ).performScrollToNode(hasText("Creep"))
        compose.onNodeWithText("Creep").performTouchInput { longClick() }
    }

    /** The page as the app shell shows it, which lifts its own snackbars by [shellLift]. */
    private fun show(state: ArtistUiState.Success, shellLift: ShellSnackbarLift = ShellSnackbarLift()) {
        compose.setContent {
            SegueTheme(systemDark = true) {
                CompositionLocalProvider(LocalShellSnackbarLift provides shellLift) {
                    ArtistScreen(
                        state = state,
                        onBackClick = {},
                        onAlbumClick = {},
                        onArtistClick = {},
                        onPlay = {},
                        onHeroPlay = {},
                        onPlayTopSong = {},
                        onShuffleAlbums = {},
                        onInstantMix = {},
                        onToggleStar = {},
                        onRetry = {},
                        onMessageDismiss = {},
                    )
                }
            }
        }
    }
}
