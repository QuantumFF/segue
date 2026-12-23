package com.quantumff.segue.feature.artist

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Selecting in the full list of an artist's songs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h914dp-xhdpi")
class ArtistListScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val artist = PreviewArtistState.artist

    @Test
    fun `a drag that selects scrolls only near the list's own edges, below the top bar`() {
        val songs = List(60) { TestData.song("s$it", title = "Song $it") }.toImmutableList()
        showSongs(ArtistSongsUiState(artist = artist, songs = songs, isLoading = false))
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(20)
        // At an edge the list scrolls for as long as the finger stays, so the screen is never idle.
        compose.mainClock.autoAdvance = false

        list.performTouchInput {
            down(Offset(centerX, 100.dp.toPx()))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveBy(Offset(0f, -4.dp.toPx()))
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription("1 selected").assertExists()
        compose.onNodeWithText("Song 19").assertIsNotDisplayed()

        list.performTouchInput { moveTo(Offset(centerX, 4.dp.toPx())) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Song 19").assertIsDisplayed()
        list.performTouchInput { up() }
    }

    private fun showSongs(state: ArtistSongsUiState) = compose.setContent {
        SegueTheme(systemDark = true) {
            ArtistSongsScreen(
                state = state,
                onBackClick = {},
                onPlayFrom = {},
                onPlay = { _, _ -> },
                onSongAction = { _, _ -> },
                onSongSwipe = { _, _ -> },
                onSelectionAction = { _, _ -> },
                onRefresh = {},
                onOfflineModeSettingClick = {},
                onMessageDismiss = {},
            )
        }
    }
}
