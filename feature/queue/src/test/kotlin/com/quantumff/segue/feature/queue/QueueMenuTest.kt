package com.quantumff.segue.feature.queue

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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

    private fun track(
        albumId: String? = "al",
        artistId: String? = "ar",
        isStarred: Boolean = false,
        canPlayNext: Boolean = true,
        isCurrent: Boolean = false,
    ) = QueueListItem.Track(
        key = "s#1",
        position = 4,
        row = TrackRowState("s#1", "Reckoner", "Radiohead", "In Rainbows", 290, isCurrent = isCurrent),
        song = QueueSong("s", albumId, artistId, isStarred),
        canPlayNext = canPlayNext,
    )

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun menu(track: QueueListItem.Track) = queueMenuItems(track) { context.getString(it) }

    @Test
    fun `the menu lists the queue's actions in order, with Remove from queue last in the error color`() {
        val items = menu(track())

        assertThat(items.map { it.label }).containsExactly(
            "Play",
            "Play next",
            "Add to playlist",
            "Favorite",
            "Go to album",
            "Go to artist",
            "Info",
            "Remove from queue",
        ).inOrder()
        assertThat(items.filter { it.destructive }.map { it.label }).containsExactly("Remove from queue")
        assertThat(items.filter { it.quick }.map { it.label })
            .containsExactly("Play", "Play next", "Add to playlist").inOrder()
    }

    @Test
    fun `the current song's menu has no Play and no buttons, only rows`() {
        val items = menu(track(isCurrent = true, canPlayNext = false))

        assertThat(items.first().label).isEqualTo("Add to playlist")
        assertThat(items.filter { it.quick }).isEmpty()
    }

    @Test
    fun `a starred song offers Unfavorite`() {
        val favorite = menu(track(isStarred = true)).single { it.id == QueueMenuAction.Favorite.name }

        assertThat(favorite.label).isEqualTo("Remove from favorites")
    }

    @Test
    fun `rows with nowhere to go are left out`() {
        val labels = menu(track(albumId = null, artistId = null, canPlayNext = false)).map { it.label }

        assertThat(labels).containsExactly("Play", "Add to playlist", "Favorite", "Info", "Remove from queue").inOrder()
    }

    @Test
    fun `every row has a more button that opens its menu`() {
        val chosen = mutableListOf<Pair<String, QueueMenuAction>>()
        compose.setContent {
            SegueTheme {
                QueueContent(
                    state = PreviewQueue,
                    actions = QueueActions(onMenuAction = { track, action -> chosen += track.song.id to action }),
                )
            }
        }
        val more = compose.onAllNodesWithContentDescription("More options")
        more.assertCountEquals(PreviewQueue.items.count { it is QueueListItem.Track })

        more[2].performClick()
        compose.onNodeWithText("Remove from queue").performClick()

        assertThat(chosen).containsExactly("s3" to QueueMenuAction.Remove)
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
    fun `a narrow queue puts the durations under the titles`() {
        compose.setContent {
            SegueTheme {
                Column {
                    Box(Modifier.width(411.dp).height(300.dp)) { QueueContent(PreviewQueue, QueueActions()) }
                    Box(Modifier.width(300.dp).height(300.dp)) { QueueContent(PreviewQueue, QueueActions()) }
                }
            }
        }

        compose.onAllNodesWithText("4:15").assertCountEquals(1)
        compose.onAllNodesWithText("4:15 · Radiohead").assertCountEquals(1)
    }

    @Test
    fun `large text puts the durations under the titles at any width`() {
        compose.setContent {
            SegueTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.5f)) {
                    QueueContent(PreviewQueue, QueueActions())
                }
            }
        }

        compose.onAllNodesWithText("4:15").assertCountEquals(0)
        compose.onAllNodesWithText("4:15 · Radiohead").assertCountEquals(1)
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

    @Test
    fun `a row reads handle, title and artist, duration, more`() {
        compose.setContent {
            SegueTheme { QueueTrackRow(state = track().row, isDragging = false, onClick = {}, onMoreClick = {}) }
        }

        val edges = listOf(
            compose.onNodeWithContentDescription("Reorder"),
            compose.onNodeWithText("Radiohead", useUnmergedTree = true),
            compose.onNodeWithText("4:50", useUnmergedTree = true),
            compose.onNodeWithContentDescription("More options"),
        ).map { it.getUnclippedBoundsInRoot().left.value }
        assertThat(edges).isInStrictOrder()
    }

    @Test
    fun `a dragged row hides its more button`() {
        compose.setContent {
            SegueTheme {
                QueueTrackRow(state = track().row, isDragging = true, onClick = {}, onMoreClick = {})
            }
        }

        compose.onAllNodesWithContentDescription("More options").assertCountEquals(0)
    }
}
