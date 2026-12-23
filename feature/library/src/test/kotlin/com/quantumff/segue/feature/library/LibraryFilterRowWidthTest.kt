package com.quantumff.segue.feature.library

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.Genre
import com.quantumff.segue.core.model.LibraryTab
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The filter row fits any width (DESIGN.md §4.2): its chips scroll, and the item count never shares their space. */
@RunWith(RobolectricTestRunner::class)
class LibraryFilterRowWidthTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    // Narrower than a small phone, because so is the test font.
    @Config(qualifiers = "w240dp-h800dp")
    fun `on a small phone every albums chip scrolls into view above the count`() {
        show()
        assertThat(chipScrollRange()).isGreaterThan(0f)

        listOf("Recently added", "Favorites", "Downloaded", "Year", "Genre").forEach { chip ->
            compose.onNodeWithText(chip).performScrollTo().assertIsDisplayed()
            assertThat(compose.onNodeWithText(chip).bottom()).isAtMost(count().top())
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `a tab without chips shows only its count, on the margin`() {
        show(LibraryUiState(tab = LibraryTab.Genres, albumCount = 3, genres = persistentListOf(Genre("Rock", 60, 6))))

        assertThat(compose.onNodeWithText("1 genre").left()).isEqualTo(16.dp)
        // And no more height than the text needs: the tabs' line is right above.
        val tabs = compose.onNodeWithText("Genres").bottom()
        val middle = (count("1 genre").top() + count("1 genre").bottom()) / 2
        assertThat((middle - tabs).value).isWithin(1f).of(20f)
    }

    @Test
    @Config(qualifiers = "w840dp-h900dp")
    fun `on a wide screen the albums chips fit without scrolling`() {
        show()

        assertThat(chipScrollRange()).isEqualTo(0f)
        compose.onNodeWithText("Genre").assertIsDisplayed()
        assertThat(compose.onNodeWithText("Genre").right()).isAtMost(count().left())
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `Play and Shuffle end the count line, on one line with the count`() {
        show()

        val play = compose.onNodeWithContentDescription("Play albums")
        assertThat(play.left()).isAtLeast(count().right())
        assertThat(play.top()).isLessThan(count().bottom())
        assertThat(play.bottom()).isGreaterThan(count().top())
        assertThat(compose.onNodeWithContentDescription(MORE).right()).isAtMost(360.dp)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `the count line queues the albums in one tap on a small phone`() {
        show()

        listOf("Play next", "Add to queue").forEach { button ->
            compose.onNodeWithContentDescription(button).assertIsDisplayed()
            assertThat(compose.onNodeWithContentDescription(button).left()).isAtLeast(count().right())
        }
    }

    @Test
    // Wider than the 411 of a phone, because so is the test font.
    @Config(qualifiers = "w440dp-h891dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the tabs spread from margin to margin when they fit`() {
        show()

        assertThat(label("Albums").left().value).isWithin(1f).of(16f)
        assertThat(label("Downloads").right().value).isWithin(1f).of(424f)
    }

    @Test
    fun `Play and Shuffle are only for a list with albums, and not while selecting`() {
        val state = mutableStateOf(LibraryUiState(albumCount = 1234))
        show { state.value }
        compose.onNodeWithContentDescription("Play albums").assertIsDisplayed()

        val picked = LibrarySelection.Albums(persistentListOf(TestData.album("1")))
        state.value = state.value.copy(selection = picked)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Play albums").assertDoesNotExist()

        state.value = LibraryUiState(albumCount = 0)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Play albums").assertDoesNotExist()
    }

    private fun label(tab: String) = compose.onNodeWithText(tab, useUnmergedTree = true)

    private fun count(text: String = "1,234 albums") = compose.onNodeWithText(text)

    /** How far the chips scroll, in pixels: 0 when they all fit. */
    private fun chipScrollRange(): Float = compose
        .onNode(hasAnyDescendant(hasText("Favorites")) and SemanticsMatcher.keyIsDefined(HorizontalScrollAxisRange))
        .fetchSemanticsNode()
        .config[HorizontalScrollAxisRange]
        .maxValue()

    private fun SemanticsNodeInteraction.right(): Dp = getUnclippedBoundsInRoot().right

    private fun SemanticsNodeInteraction.left(): Dp = getUnclippedBoundsInRoot().left

    private fun SemanticsNodeInteraction.top(): Dp = getUnclippedBoundsInRoot().top

    private fun SemanticsNodeInteraction.bottom(): Dp = getUnclippedBoundsInRoot().bottom

    private fun show(state: LibraryUiState = LibraryUiState(albumCount = 1234)) = show { state }

    private fun show(state: () -> LibraryUiState) {
        compose.setContent {
            SegueTheme {
                LibraryContent(
                    state = state(),
                    albums = flowOf(PagingData.from(listOf(TestData.album("1")))).collectAsLazyPagingItems(),
                    artists = flowOf(PagingData.empty<Artist>()).collectAsLazyPagingItems(),
                    songs = flowOf(PagingData.empty<Song>()).collectAsLazyPagingItems(),
                    onEvent = {},
                )
            }
        }
    }

    private companion object {
        const val MORE = "Queue options for these albums"
    }
}
