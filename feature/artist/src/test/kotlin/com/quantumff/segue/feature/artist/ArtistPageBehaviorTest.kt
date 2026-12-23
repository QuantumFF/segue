package com.quantumff.segue.feature.artist

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.component.FloatingSelectionToolbarInset
import com.quantumff.segue.core.designsystem.component.LocalShellSnackbarLift
import com.quantumff.segue.core.designsystem.component.ShellSnackbarLift
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.MediaActionFailure
import com.quantumff.segue.core.model.QueuePlacement
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The artist page's own behaviors (DESIGN.md §4.4): Play and Shuffle wait while a play resolves, with
 * a spinner on the tapped one; About offers More only for a biography that does not fit; the ⋮ plays the
 * albums; and snackbars clear the selection toolbar.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h914dp-xhdpi")
class ArtistPageBehaviorTest {
    @get:Rule
    val compose = createComposeRule()

    private val albumPlays = mutableListOf<Pair<AlbumOrder, QueuePlacement>>()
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
    fun `while Play resolves, the Play button spins`() {
        show(PreviewArtistState.copy(preparing = PreparingPlayback.Play))

        compose.onNodeWithContentDescription("Play").assertIsNotEnabled()
        compose.onAllNodes(spinner, useUnmergedTree = true).assertCountEquals(1)
        compose.onNode(hasContentDescription("Play") and hasAnyDescendant(spinner), useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun `while Play next resolves, its pill spins and Play waits`() {
        show(PreviewArtistState.copy(preparing = PreparingPlayback.PlayNext))

        compose.onNodeWithContentDescription("Play").assertIsNotEnabled()
        compose.onAllNodes(spinner, useUnmergedTree = true).assertCountEquals(1)
        compose.onNode(hasContentDescription("Play next") and hasAnyDescendant(spinner), useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun `a long-press on a top song selects it`() {
        show(PreviewArtistState)

        selectCreep()

        compose.onNodeWithContentDescription("1 selected").assertExists()
        compose.onNodeWithContentDescription("Clear selection").performClick()
        compose.onNodeWithContentDescription("1 selected").assertDoesNotExist()
    }

    @Test
    fun `nothing spins or waits while nothing resolves`() {
        show(PreviewArtistState)

        compose.onNodeWithContentDescription("Play").assertIsEnabled()
        compose.onNodeWithContentDescription("Shuffle").assertIsEnabled()
        compose.onAllNodes(spinner, useUnmergedTree = true).assertCountEquals(0)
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
    fun `Play albums in the menu plays or queues the page's albums in order`() {
        show(PreviewArtistState)

        listOf("Play", "Play next", "Add to queue").forEach { label ->
            compose.onAllNodesWithContentDescription("More options").onLast().performClick()
            compose.onNodeWithText("Play albums").performClick()
            compose.onNodeWithText(label).performClick()
            compose.waitForIdle()
        }

        assertThat(albumPlays).containsExactly(
            AlbumOrder.InOrder to QueuePlacement.Replace,
            AlbumOrder.InOrder to QueuePlacement.Next,
            AlbumOrder.InOrder to QueuePlacement.End,
        ).inOrder()
    }

    @Test
    fun `an artist without albums has no Play albums`() {
        show(PreviewArtistState.copy(albums = persistentListOf(), appearsOn = persistentListOf()))

        compose.onAllNodesWithContentDescription("More options").onLast().performClick()

        compose.onNodeWithText("Shuffle").assertExists()
        compose.onNodeWithText("Play albums").assertDoesNotExist()
    }

    @Test
    fun `the Top songs and album headers open the full lists`() {
        val opened = mutableListOf<Any>()
        show(PreviewArtistState, onTopSongsClick = { opened += "songs of $it" }, onAlbumsClick = { opened += it })

        listOf("Top songs", "Albums", "Appears on").forEach { header ->
            compose.onAllNodes(hasScrollToKeyAction()).onFirst().performScrollToNode(hasText(header))
            compose.onNode(hasText(header) and hasClickAction()).performClick()
        }

        assertThat(opened)
            .containsExactly("songs of ar-1", ArtistAlbumGroup.Albums, ArtistAlbumGroup.AppearsOn)
            .inOrder()
    }

    @Test
    fun `songs from the library are headed Songs, five of them, and none leave no section`() {
        val opened = mutableListOf<String>()
        val songs = List(6) { PreviewArtistState.topSongs.first().copy(id = "l$it", title = "Library $it") }
        val state = mutableStateOf(
            PreviewArtistState.copy(topSongs = songs.toImmutableList(), areTopSongsFromLibrary = true),
        )
        show(state, onTopSongsClick = { opened += it })
        val list = compose.onAllNodes(hasScrollToKeyAction()).onFirst()

        list.performScrollToNode(hasText("Songs"))
        compose.onNode(hasText("Songs") and hasClickAction()).performClick()
        assertThat(opened).containsExactly("ar-1")
        compose.onNodeWithText("Top songs").assertDoesNotExist()
        list.performScrollToNode(hasText("Library 4"))
        list.performScrollToNode(hasText("Albums"))
        compose.onNodeWithText("Library 5").assertDoesNotExist()

        state.value = state.value.copy(topSongs = persistentListOf())
        compose.onNodeWithText("Songs").assertDoesNotExist()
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

    @Test
    fun `the page's snackbars keep their usual place`() {
        compose.mainClock.autoAdvance = false
        show(PreviewArtistState.copy(message = MediaActionFailure.FavoriteFailed))
        compose.mainClock.advanceTimeBy(SNACKBAR_SETTLE_MS)

        val snackbar = compose.onNodeWithText("Couldn't update favorite", substring = true)
            .getUnclippedBoundsInRoot()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        assertThat(root.bottom.value - snackbar.bottom.value).isLessThan(SNACKBAR_USUAL_GAP_MAX_DP)
    }

    private fun selectCreep() {
        compose.onNode(
            hasScrollToKeyAction() and hasAnyDescendant(hasText("Top songs")),
        ).performScrollToNode(hasText("Creep"))
        compose.onNodeWithText("Creep").performTouchInput { longClick() }
    }

    /** The page as the app shell shows it, which lifts its own snackbars by [shellLift]. */
    private fun show(
        state: ArtistUiState.Success,
        shellLift: ShellSnackbarLift = ShellSnackbarLift(),
        onTopSongsClick: (String) -> Unit = {},
        onAlbumsClick: (ArtistAlbumGroup) -> Unit = {},
    ) = show(mutableStateOf(state), shellLift, onTopSongsClick, onAlbumsClick)

    private fun show(
        state: State<ArtistUiState.Success>,
        shellLift: ShellSnackbarLift = ShellSnackbarLift(),
        onTopSongsClick: (String) -> Unit = {},
        onAlbumsClick: (ArtistAlbumGroup) -> Unit = {},
    ) {
        compose.setContent {
            SegueTheme(systemDark = true) {
                CompositionLocalProvider(LocalShellSnackbarLift provides shellLift) {
                    ArtistScreen(
                        state = state.value,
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
                        onTopSongsClick = onTopSongsClick,
                        onAlbumsClick = { _, group -> onAlbumsClick(group) },
                        onPlayAlbums = { order, placement -> albumPlays += order to placement },
                    )
                }
            }
        }
    }

    private companion object {
        const val SNACKBAR_SETTLE_MS = 1_000L

        /** The host's own gap and the snackbar's inner padding, but not the toolbar's inset. */
        const val SNACKBAR_USUAL_GAP_MAX_DP = 40f
    }
}
