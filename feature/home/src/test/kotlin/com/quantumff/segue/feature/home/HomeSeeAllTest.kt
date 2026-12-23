package com.quantumff.segue.feature.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "See all" on Home's Playlists and Genres sections (DESIGN.md §4.1). */
@Config(qualifiers = "w411dp-h891dp")
@RunWith(RobolectricTestRunner::class)
class HomeSeeAllTest {
    @get:Rule
    val compose = createComposeRule()

    private val taps = mutableListOf<String>()

    private var state by mutableStateOf(
        PreviewHomeState.copy(playlists = persistentListOf(TestData.playlist("p1"), TestData.playlist("p2"))),
    )

    private fun show() {
        compose.setContent {
            SegueTheme {
                HomeScreen(
                    uiState = state,
                    onAccountClick = {},
                    onAlbumClick = {},
                    onPlaylistClick = {},
                    onGenreClick = { taps += "genre $it" },
                    onSeeAllClick = { taps += "albums $it" },
                    onPlayAlbum = {},
                    onAlbumAction = { _, _ -> },
                    onRefresh = {},
                    onRefreshExplore = {},
                    onRetrySync = {},
                    onMessageDismiss = {},
                    onOfflineModeSettingClick = {},
                    onPlaylistsSeeAllClick = { taps += "playlists" },
                    onGenresSeeAllClick = { taps += "genres" },
                )
            }
        }
    }

    /** The header of the section called [title], which is one button, scrolled into view. */
    private fun headerOf(title: String): SemanticsNodeInteraction {
        scrollTo(title)
        return compose.onNode(hasText(title) and hasClickAction())
    }

    private fun scrollTo(text: String) {
        val homeList =
            hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        compose.onNode(homeList).performScrollToNode(hasText(text))
    }

    @Test
    fun `the Playlists section's header opens the playlists`() {
        show()

        headerOf("Playlists").performClick()

        assertThat(taps).containsExactly("playlists")
    }

    @Test
    fun `the Genres section's header opens the genres`() {
        show()

        headerOf("Genres").performClick()

        assertThat(taps).containsExactly("genres")
    }

    @Test
    fun `a genre tile opens its genre`() {
        show()
        scrollTo("Genres")

        compose.onNodeWithText("Rock").performClick()

        assertThat(taps).containsExactly("genre Rock")
    }

    @Test
    @Config(qualifiers = "w914dp-h411dp")
    fun `a short window starts with whole cards, and the feature card follows them`() {
        show()

        val header = compose.onNodeWithText("Recently played").getUnclippedBoundsInRoot()
        val featured = compose.onAllNodesWithText("FEATURED", useUnmergedTree = true).onFirst()
            .getUnclippedBoundsInRoot()
        assertThat(featured.top).isGreaterThan(header.bottom)
    }

    @Test
    fun `a section that shows all it has gets no See all tile`() {
        show()

        compose.onNodeWithText("See all").assertDoesNotExist()
    }

    @Test
    fun `the Favorites section leaves out the heart, which every card would have`() {
        val starred = PreviewAlbums.first().copy(starredAt = 1L)
        state = HomeUiState(favorites = persistentListOf(starred), isLoading = false)
        show()
        compose.onNodeWithText(starred.name).assertIsDisplayed()
        compose.onNodeWithContentDescription("Favorite").assertDoesNotExist()

        state = HomeUiState(recentlyPlayed = persistentListOf(starred), isLoading = false)
        compose.onNodeWithContentDescription("Favorite").assertExists()
    }
}
