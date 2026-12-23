package com.quantumff.segue.feature.nowplaying.related

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.feature.nowplaying.RelatedUiState
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Related panel's heading and the pills that act on its list (DESIGN.md §4.7). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w840dp-h900dp-port-xhdpi")
class RelatedPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val song = Song(
        id = "r",
        title = "Teardrop",
        albumId = "al",
        album = "Mezzanine",
        artist = "Massive Attack",
        artistId = "ar",
    )
    private val queued = mutableListOf<Pair<List<Song>, QueuePlacement>>()

    private val heading get() = compose.onNode(hasText("Similar songs") and isHeading())
    private val pills get() = listOf("Play", "Play next", "Add to queue").map {
        compose.onNodeWithContentDescription(it)
    }

    @Test
    fun `the pills end the heading's line`() {
        show(width = 395.dp)

        val title = heading.assertIsDisplayed().getUnclippedBoundsInRoot()
        val row = pills.map { it.assertIsDisplayed().getUnclippedBoundsInRoot() }
        assertThat(row.first().left).isGreaterThan(title.right)
        row.forEach { assertThat(title.top).isIn(Range.closed(it.top, it.bottom)) }
        assertThat(row.last().right).isEqualTo(379.dp)
    }

    @Test
    fun `at 200 percent text they go under it, over the list`() {
        show(width = 344.dp, fontScale = 2f)

        val title = heading.assertIsDisplayed().getUnclippedBoundsInRoot()
        val row = pills.map { it.assertIsDisplayed().getUnclippedBoundsInRoot() }
        row.forEach { assertThat(it.top).isAtLeast(title.bottom) }
        assertThat(row.first().left).isEqualTo(title.left)
        assertThat(compose.onNodeWithText("Teardrop").getUnclippedBoundsInRoot().top).isAtLeast(row.first().bottom)
    }

    @Test
    fun `they act on the list`() {
        show(width = 395.dp)

        pills[1].performClick()
        pills[2].performClick()

        assertThat(queued).containsExactly(listOf(song) to QueuePlacement.Next, listOf(song) to QueuePlacement.End)
    }

    private fun show(width: Dp, fontScale: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            SegueTheme(systemDark = true) {
                RelatedPanel(
                    state = RelatedUiState.Loaded(persistentListOf(song)),
                    actions = RelatedActions(
                        onPlay = {},
                        onQueue = { songs, placement -> queued += songs to placement },
                        onSongAction = { _, _ -> },
                        onRetry = {},
                    ),
                    modifier = Modifier.width(width),
                )
            }
        }
    }
}
