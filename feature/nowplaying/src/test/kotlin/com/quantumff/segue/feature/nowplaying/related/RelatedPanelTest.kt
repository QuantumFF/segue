package com.quantumff.segue.feature.nowplaying.related

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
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

/** The pills that act on the Related panel's list (DESIGN.md §4.7). */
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

    private val pills get() = listOf("Play", "Play next", "Add to queue").map {
        compose.onNodeWithContentDescription(it)
    }

    @Test
    fun `the pills act on the list`() {
        show()

        pills[1].performClick()
        pills[2].performClick()

        assertThat(queued).containsExactly(listOf(song) to QueuePlacement.Next, listOf(song) to QueuePlacement.End)
    }

    private fun show() = compose.setContent {
        SegueTheme(systemDark = true) {
            RelatedPanel(
                state = RelatedUiState.Loaded(persistentListOf(song)),
                actions = RelatedActions(
                    onPlay = {},
                    onQueue = { songs, placement -> queued += songs to placement },
                    onSongAction = { _, _ -> },
                    onRetry = {},
                ),
                modifier = Modifier.width(395.dp),
            )
        }
    }
}
