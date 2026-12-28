package com.quantumff.segue.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The feature card's text stays clear of its play button and is never clipped (DESIGN.md §4.1). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class FeaturedCarouselTest {
    @get:Rule
    val compose = createComposeRule()

    private val album = PreviewAlbums.first().copy(
        name = "The Long and Winding Title of an Album That Never Ends",
        artist = "An Artist With a Rather Long Name Indeed",
    )

    /** On a narrow phone the facts take a line each instead of breaking inside one. */
    private val texts = listOf("FEATURED", album.name, album.artist!!, "2007\n10 songs")

    @Test
    fun textNeverRunsUnderThePlayButton() {
        setCarousel(fontScale = 1f)
        val button = compose.onNodeWithContentDescription("Play ${album.name}").getUnclippedBoundsInRoot()
        texts.forEach { text ->
            val bounds = textBounds(text)
            val overlaps = bounds.left < button.right && button.left < bounds.right &&
                bounds.top < button.bottom && button.top < bounds.bottom
            assertFalse("\"$text\" at $bounds runs under the play button at $button", overlaps)
        }
    }

    @Test
    fun cardGrowsToFitItsTextAtFontScaleTwo() {
        setCarousel(fontScale = 2f)
        val card = compose.onNode(hasClickAction() and hasText(album.name)).getUnclippedBoundsInRoot()
        assertTrue("card is ${card.height} tall", card.height > 200.dp)
        texts.forEach { text ->
            val bounds = textBounds(text)
            assertTrue(
                "\"$text\" spans ${bounds.top}..${bounds.bottom}, outside the card ${card.top}..${card.bottom}",
                bounds.top >= card.top && bounds.bottom <= card.bottom,
            )
        }
    }

    /** Going Offline leaves only downloads, and coming back brings the rest. */
    @Test
    fun cardsMayComeAndGoWhileShown() {
        val all = (1..8).map { album.copy(id = "al$it", name = "Album $it") }
        var albums by mutableStateOf(all.take(2).toImmutableList())
        compose.setContent { Scaled(1f) { FeaturedCarousel(albums, onAlbumClick = {}, onPlayClick = {}) } }

        albums = all.toImmutableList()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(7)
        compose.onNodeWithText("Album 8").assertExists()

        albums = all.drop(5).take(1).toImmutableList()
        compose.onNodeWithText("Album 6").assertExists()

        albums = all.toImmutableList()
        compose.onNodeWithText("Album 6").assertExists()
    }

    private fun textBounds(text: String): DpRect =
        compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun setCarousel(fontScale: Float) {
        compose.setContent {
            Scaled(fontScale) { FeaturedCarousel(persistentListOf(album), onAlbumClick = {}, onPlayClick = {}) }
        }
    }
}

@Composable
private fun Scaled(fontScale: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        SegueTheme(systemDark = true) { content() }
    }
}
