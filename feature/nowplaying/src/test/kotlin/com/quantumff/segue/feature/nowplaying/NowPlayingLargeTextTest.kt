package com.quantumff.segue.feature.nowplaying

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.feature.nowplaying.component.NOW_PLAYING_ART_TAG
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** At 150% text and up the artist and the album get a line each, for which the art gives up height (DESIGN.md §4.7). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-port-xhdpi")
class NowPlayingLargeTextTest {
    @get:Rule
    val compose = createComposeRule()

    /** From the art down to the last button nothing overlaps or leaves the window. */
    @Test
    fun aSmallPhoneShrinksTheArtForIt() {
        setNowPlaying(fontScale = 2f)

        val art = compose.onNodeWithTag(NOW_PLAYING_ART_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("the art is ${art.height}", art.height >= 90.dp)
        val parts = listOf(
            compose.onNodeWithText("Nude"),
            compose.onNodeWithText("Radiohead"),
            compose.onNodeWithText("In Rainbows"),
            compose.onNodeWithContentDescription("Pause"),
        ).map { it.assertIsDisplayed().getUnclippedBoundsInRoot() }
        (listOf(art) + parts).zipWithNext { above, below ->
            assertTrue("$above runs into $below", above.bottom <= below.top + 1.dp)
        }
        assertTrue(parts.last().bottom <= compose.onNode(isRoot()).getUnclippedBoundsInRoot().bottom)
    }

    private fun setNowPlaying(fontScale: Float) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SegueTheme(systemDark = true) {
                    NowPlayingScreen(
                        state = PreviewState,
                        positionMillis = { 112_000L },
                        lyrics = LyricsUiState.Loading,
                        activeLyricLine = { -1 },
                        related = RelatedUiState.Loading,
                        actions = NowPlayingActions.None,
                        queueContent = {},
                        posture = Posture.Flat,
                    )
                }
            }
        }
    }
}
