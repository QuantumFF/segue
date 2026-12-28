package com.quantumff.segue.feature.queue

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.component.TrackRowState
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A queue track's ⋮ menu (DESIGN.md §4.8). */
@RunWith(RobolectricTestRunner::class)
// Tall enough for the whole menu: Remove from queue is its last row.
@Config(qualifiers = "w411dp-h891dp-port-xhdpi")
class QueueMenuTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `rows with nowhere to go are left out`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val track = QueueListItem.Track(
            key = "s#1",
            position = 4,
            row = TrackRowState("s#1", "Reckoner", "Radiohead", "In Rainbows", 290),
            song = QueueSong("s", albumId = null, artistId = null, isStarred = false),
            canPlayNext = false,
        )
        val labels = queueMenuItems(track) { context.getString(it) }.map { it.label }

        assertThat(labels).containsExactly("Play", "Add to playlist", "Favorite", "Info", "Remove from queue").inOrder()
    }

    @Test
    fun `screen readers move a row up or down, but not past the current song into the collapsed history`() {
        var state by mutableStateOf(PreviewQueue)
        val moves = mutableListOf<QueueMove>()
        compose.setContent { SegueTheme { QueueContent(state, QueueActions(onMove = { moves += it })) } }
        fun rows() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
            .fetchSemanticsNodes()
            .map { it.config[SemanticsActions.CustomActions] }
            .filter { actions -> actions.any { it.label == "Play next" } }
        fun moveLabels() = rows().map { actions -> actions.map { it.label }.filter { it.startsWith("Move") } }

        assertThat(moveLabels()).containsExactly(emptyList<String>(), listOf("Move down"), listOf("Move up")).inOrder()
        val (_, next, last) = rows()
        compose.runOnIdle {
            next.last().action()
            last.last().action()
        }
        assertThat(moves).containsExactly(QueueMove(from = 4, to = 5), QueueMove(from = 5, to = 4)).inOrder()

        val history = QueueListItem.History(count = 3, expanded = true)
        state = state.copy(items = (listOf(history) + state.items.drop(1)).toImmutableList())
        compose.waitForIdle()
        assertThat(moveLabels())
            .containsExactly(listOf("Move down"), listOf("Move up", "Move down"), listOf("Move up")).inOrder()
    }

    @Test
    fun `the menu acts on its row where the queue has it now`() {
        var state by mutableStateOf(PreviewQueue)
        val chosen = mutableListOf<QueueListItem.Track>()
        compose.setContent {
            SegueTheme {
                QueueContent(state = state, actions = QueueActions(onMenuAction = { track, _ -> chosen += track }))
            }
        }
        compose.onAllNodesWithContentDescription("More options")[2].performClick()

        // s2 leaves the queue while the menu is open: s3 moves up one place.
        state = PreviewQueue.withoutTrack("s2#1")
        compose.onNodeWithText("Remove from queue").performClick()

        assertThat(chosen.map { it.song.id to it.position }).containsExactly("s3" to 4)
    }

    @Test
    fun `a song that can't play offline can't be tapped, but its menu works, without Play`() {
        val clicked = mutableListOf<String>()
        val chosen = mutableListOf<QueueMenuAction>()
        val items = PreviewQueue.items.map { row ->
            if (row is QueueListItem.Track &&
                row.key == "s3#1"
            ) {
                row.copy(row = row.row.copy(isAvailable = false))
            } else {
                row
            }
        }
        compose.setContent {
            SegueTheme {
                QueueContent(
                    state = PreviewQueue.copy(items = items.toImmutableList()),
                    actions = QueueActions(
                        onTrackClick = { clicked += it.song.id },
                        onMenuAction = { _, action -> chosen += action },
                    ),
                )
            }
        }

        compose.onNodeWithText("Everything in Its Right Place").performClick()
        assertThat(clicked).isEmpty()

        compose.onAllNodesWithContentDescription("More options")[2].performClick()
        compose.onNodeWithText("Play next").assertExists()
        compose.onNodeWithText("Play").assertDoesNotExist()
        compose.onNodeWithText("Remove from queue").performClick()
        assertThat(chosen).containsExactly(QueueMenuAction.Remove)
    }

    @Test
    fun `the menu closes when its row leaves the queue`() {
        var state by mutableStateOf(PreviewQueue)
        compose.setContent {
            SegueTheme { QueueContent(state = state, actions = QueueActions()) }
        }
        compose.onAllNodesWithContentDescription("More options")[2].performClick()
        compose.onNodeWithText("Remove from queue").assertExists()

        state = PreviewQueue.withoutTrack("s3#1")

        compose.onNodeWithText("Remove from queue").assertDoesNotExist()
    }

    /** [this] with the track [key] removed, and the tracks after it one place earlier. */
    private fun QueueUiState.withoutTrack(key: String): QueueUiState {
        val removed = items.filterIsInstance<QueueListItem.Track>().single { it.key == key }
        return copy(
            items = items.filterNot { it.key == key }
                .map { row -> row.movedUpAfter(removed.position) }
                .toImmutableList(),
            trackCount = trackCount - 1,
        )
    }

    private fun QueueListItem.movedUpAfter(position: Int): QueueListItem =
        if (this is QueueListItem.Track && this.position > position) copy(position = this.position - 1) else this
}
