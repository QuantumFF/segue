package com.quantumff.segue.feature.album

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.SongAvailability
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Multi-select on an album's tracks (DESIGN.md §5.10). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp-xhdpi")
class AlbumSelectionTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val selected = mutableListOf<Pair<List<String>, MediaAction>>()
    private val played = mutableListOf<Int>()
    private val artistAlbums = mutableListOf<String>()

    @Test
    fun `a long-press selects, and taps then pick instead of playing`() {
        show()

        longPress("15 Step")
        track("Nude").performClick()

        compose.onNodeWithContentDescription("2 selected").assertExists()
        assertThat(played).isEmpty()
        compose.onNodeWithContentDescription("Play selected next").performClick()
        assertThat(selected).containsExactly(listOf("15 Step", "Nude") to MediaAction.PlayNext)
        // The action ends selecting, so a tap plays again.
        compose.onNodeWithContentDescription("Play selected next").assertDoesNotExist()
        track("Nude").performClick()
        assertThat(played).containsExactly(2)
    }

    @Test
    fun `dragging on from the long-press picks the range`() {
        show()

        track("15 Step").performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(2) { moveBy(Offset(0f, height.toFloat())) }
            up()
        }

        compose.onNodeWithContentDescription("3 selected").assertExists()
        assertThat(played).isEmpty()
    }

    @Test
    fun `while selecting, the only Play and options are the selection's`() {
        show()
        compose.onNodeWithContentDescription("Back").assertExists()
        val options = compose.onAllNodesWithContentDescription("More options").fetchSemanticsNodes().size

        longPress("15 Step")

        assertThat(options).isGreaterThan(0)
        compose.onAllNodesWithContentDescription("More options").assertCountEquals(0)
        compose.onNodeWithContentDescription("Selection options").assertExists()
        compose.onNodeWithContentDescription("Back").assertExists()
    }

    @Test
    fun `Play in a track's menu plays the album from it, as a tap does`() {
        show()

        // Rows first, then the page's own ⋮.
        compose.onAllNodesWithContentDescription("More options")[1].performClick()
        compose.onNodeWithText("Play").performClick()

        assertThat(played).containsExactly(1)
    }

    @Test
    fun `More by opens all of the artist's albums`() {
        show()

        compose.onAllNodes(hasScrollToKeyAction()).onFirst().performScrollToNode(hasText("More by Radiohead"))
        // The header opens them, so the row, which has them all, ends without a tile that says it again.
        compose.onNodeWithText("See all").assertDoesNotExist()
        compose.onNode(hasText("More by Radiohead") and hasClickAction()).performClick()

        assertThat(artistAlbums).containsExactly("ar-1")
    }

    @Test
    fun `Back ends selecting`() {
        show()
        longPress("15 Step")

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.onNodeWithContentDescription("1 selected").assertDoesNotExist()
        track("Nude").performClick()
        assertThat(played).containsExactly(2)
    }

    @Test
    fun `an unavailable track can't be picked`() {
        show(PreviewAlbumState.copy(availability = SongAvailability(isOffline = true)))

        longPress("15 Step")

        compose.onNodeWithContentDescription("1 selected").assertDoesNotExist()
    }

    @Test
    fun `the long-press is announced as Select`() {
        show()

        val label = track("Nude").fetchSemanticsNode().config[SemanticsActions.OnLongClick].label
        assertThat(label).isEqualTo("Select")
    }

    private fun track(title: String) = compose.onNodeWithText(title)

    private fun longPress(title: String) = track(title).performTouchInput { longClick() }

    private fun show(state: AlbumUiState.Success = PreviewAlbumState) {
        compose.setContent {
            SegueTheme(systemDark = true) {
                AlbumScreen(
                    state = state,
                    onBackClick = {},
                    onAlbumClick = {},
                    onArtistClick = {},
                    onGenreClick = {},
                    onPlay = { index, _ -> played += index },
                    onHeroPlay = {},
                    onShuffleAlbums = {},
                    onToggleStar = {},
                    onRatingChange = {},
                    onRetry = {},
                    onMessageDismiss = {},
                    onArtistAlbumsClick = { artistAlbums += it },
                    onSelectionAction = { songs, action -> selected += songs.map { it.title } to action },
                )
            }
        }
        // The first list is the page; "More by" is one too.
        compose.onAllNodes(hasScrollToKeyAction()).onFirst().performScrollToNode(hasText("Nude"))
    }
}
