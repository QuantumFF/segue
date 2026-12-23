package com.quantumff.segue.core.designsystem.component

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.QueuePlacement
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Play and Shuffle albums on the count line (DESIGN.md §5.9), and the ways to queue instead. */
@RunWith(RobolectricTestRunner::class)
class AlbumPlayActionsTest {
    @get:Rule
    val compose = createComposeRule()

    private val played = mutableListOf<Pair<AlbumOrder, QueuePlacement>>()

    @Before
    fun setUp() = compose.setContent {
        SegueTheme { AlbumPlayActions(onPlay = { order, placement -> played += order to placement }) }
    }

    @Test
    fun `every button is at least 48dp`() {
        listOf(SHUFFLE, PLAY, MORE).forEach { button ->
            compose.onNodeWithContentDescription(button)
                .assertWidthIsAtLeast(SegueSizes.touchTarget)
                .assertHeightIsAtLeast(SegueSizes.touchTarget)
        }
    }

    @Test
    fun `a tap replaces the queue`() {
        compose.onNodeWithContentDescription(PLAY).performClick()
        compose.onNodeWithContentDescription(SHUFFLE).performClick()

        assertThat(played).containsExactly(
            AlbumOrder.InOrder to QueuePlacement.Replace,
            AlbumOrder.Shuffled to QueuePlacement.Replace,
        ).inOrder()
    }

    @Test
    fun `the overflow button queues the albums in either order, without a long press`() {
        listOf("Play next", "Add to queue", "Shuffle next", "Shuffle to queue").forEach { row ->
            compose.onNodeWithContentDescription(MORE).performClick()
            compose.onNodeWithText(row).performClick()
        }

        assertThat(played).containsExactly(
            AlbumOrder.InOrder to QueuePlacement.Next,
            AlbumOrder.InOrder to QueuePlacement.End,
            AlbumOrder.Shuffled to QueuePlacement.Next,
            AlbumOrder.Shuffled to QueuePlacement.End,
        ).inOrder()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `with room, Play next and Add to queue have their own buttons`() {
        compose.onNodeWithContentDescription("Play next").performClick()
        compose.onNodeWithContentDescription("Add to queue").performClick()
        compose.onNodeWithContentDescription(MORE).performClick()
        compose.onNodeWithText("Play next").assertDoesNotExist()
        compose.onNodeWithText("Shuffle next").performClick()

        assertThat(played).containsExactly(
            AlbumOrder.InOrder to QueuePlacement.Next,
            AlbumOrder.InOrder to QueuePlacement.End,
            AlbumOrder.Shuffled to QueuePlacement.Next,
        ).inOrder()
    }

    @Test
    fun `a long press opens that button's own half of the menu`() {
        compose.onNodeWithContentDescription(SHUFFLE).performTouchInput { longClick() }
        compose.onNodeWithText("Play next").assertDoesNotExist()
        compose.onNodeWithText("Shuffle next").performClick()

        assertThat(played).containsExactly(AlbumOrder.Shuffled to QueuePlacement.Next)
    }

    @Test
    fun `screen readers hear what the long press does`() {
        val longClick = compose.onNodeWithContentDescription(PLAY).fetchSemanticsNode()
            .config[SemanticsActions.OnLongClick]

        assertThat(longClick.label).isEqualTo("Play albums: queue options")
    }

    private companion object {
        const val SHUFFLE = "Shuffle albums"
        const val PLAY = "Play albums"
        const val MORE = "Queue options for these albums"
    }
}
