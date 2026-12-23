package com.quantumff.segue.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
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
    private var shown by mutableStateOf(album)
    private val texts = listOf("FEATURED", album.name, album.artist!!, "2007 · 10 songs")

    /** The same on a narrow phone, where the facts take a line each instead of breaking inside one. */
    private val narrowTexts = texts.dropLast(1) + "2007\n10 songs"

    @Test
    fun textNeverRunsUnderThePlayButton() {
        setCarousel(fontScale = 1f)
        val button = compose.onNodeWithContentDescription("Play ${album.name}").getUnclippedBoundsInRoot()
        narrowTexts.forEach { text ->
            val bounds = textBounds(text)
            val overlaps = bounds.left < button.right && button.left < bounds.right &&
                bounds.top < button.bottom && button.top < bounds.bottom
            assertFalse("\"$text\" at $bounds runs under the play button at $button", overlaps)
        }
    }

    @Test
    fun aLineAboveThePlayButtonTakesTheFullWidth() {
        shown = album.copy(name = "Kid A", artist = "An Artist With a Long Name")
        setCarousel(fontScale = 1f)
        val button = playButton()

        val artist = textBounds("An Artist With a Long Name")
        assertTrue("$artist stops before the button at $button", artist.right > button.left)
        assertTrue("$artist reaches down to the button at $button", artist.bottom <= button.top)
        assertTrue(textBounds("2007\n10 songs").right <= button.left)
    }

    @Test
    fun aTitleDropsASizeWhereThatKeepsTheArtistClearOfThePlayButton() {
        shown = album.copy(name = "What I Tell Myself", artist = "Forget the Whale")
        setCarousel(fontScale = 1f)

        val lines = mutableListOf<TextLayoutResult>()
        listOf("What I Tell Myself", "Forget the Whale").forEach { text ->
            compose.onNodeWithText(text, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(lines) }
        }
        lines.forEach { line ->
            assertEquals(1, line.lineCount)
            assertFalse(
                "${line.layoutInput.text} is cut: ${line.size}, ${line.multiParagraph.width}",
                line.isLineEllipsized(0),
            )
        }
        assertTrue(textBounds("Forget the Whale").bottom <= playButton().top)
    }

    @Test
    @Config(qualifiers = "w915dp-h411dp")
    fun inAShortWindowTheCardIsAStripWithTextClearOfThePlayButton() {
        setCarousel(fontScale = 1f)
        val card = compose.onNode(hasClickAction() and hasText(album.name)).getUnclippedBoundsInRoot()
        assertTrue("card is ${card.height} tall", card.height < 120.dp)
        val button = compose.onNodeWithContentDescription("Play ${album.name}").getUnclippedBoundsInRoot()
        texts.forEach { text ->
            val bounds = textBounds(text)
            assertTrue("\"$text\" at $bounds runs under the play button at $button", bounds.right <= button.left)
        }
    }

    @Test
    fun cardGrowsToFitItsTextAtFontScaleTwo() {
        setCarousel(fontScale = 2f)
        val card = compose.onNode(hasClickAction() and hasText(album.name)).getUnclippedBoundsInRoot()
        assertTrue("card is ${card.height} tall", card.height > 200.dp)
        narrowTexts.forEach { text ->
            val bounds = textBounds(text)
            assertTrue(
                "\"$text\" spans ${bounds.top}..${bounds.bottom}, outside the card ${card.top}..${card.bottom}",
                bounds.top >= card.top && bounds.bottom <= card.bottom,
            )
        }
    }

    @Test
    fun theOverlineStaysPutHoweverManyLinesTheTitleTakes() {
        compose.setContent {
            Scaled(1f) { FeaturedCarousel(persistentListOf(shown), onAlbumClick = {}, onPlayClick = {}) }
        }
        val overTwoLines = textBounds("FEATURED")
        val tall = compose.onNode(hasClickAction() and hasText(shown.name)).getUnclippedBoundsInRoot()

        shown = album.copy(name = "Short")
        compose.waitForIdle()

        assertEquals(overTwoLines.top, textBounds("FEATURED").top)
        assertEquals(
            tall.height,
            compose.onNode(hasClickAction() and hasText("Short")).getUnclippedBoundsInRoot().height,
        )
    }

    @Test
    fun aPhoneShowsOneCardAndATabletTwoLargerOnes() {
        assertEquals(FeaturedCards(FeaturedStyle.Phone, 1), featuredCards(411.dp, margin = 16.dp, short = false))
        assertEquals(FeaturedCards(FeaturedStyle.Roomy, 1), featuredCards(620.dp, margin = 24.dp, short = false))
        assertEquals(FeaturedCards(FeaturedStyle.Roomy, 2), featuredCards(1040.dp, margin = 24.dp, short = false))
        assertEquals(FeaturedCards(FeaturedStyle.Strip, 2), featuredCards(780.dp, margin = 24.dp, short = true))
    }

    private fun playButton(): DpRect =
        compose.onNodeWithContentDescription("Play ${shown.name}").getUnclippedBoundsInRoot()

    private fun textBounds(text: String): DpRect =
        compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun setCarousel(fontScale: Float) {
        compose.setContent {
            Scaled(fontScale) { FeaturedCarousel(persistentListOf(shown), onAlbumClick = {}, onPlayClick = {}) }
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
