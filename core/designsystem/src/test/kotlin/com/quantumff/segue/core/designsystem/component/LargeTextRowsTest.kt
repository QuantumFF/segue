package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import com.google.common.truth.Truth.assertWithMessage
import com.quantumff.segue.core.designsystem.preview.PreviewData
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Rows grow, rather than clip, at 200% font size. */
@Config(qualifiers = "w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class LargeTextRowsTest {
    @get:Rule
    val compose = createComposeRule()

    private val track = PreviewData.tracks.first { !it.isCurrent }.copy(title = TITLE, artist = SECOND, album = null)

    private fun show(row: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
            SegueTheme { Box(Modifier.testTag(ROW)) { row() } }
        }
    }

    /** Both lines inside the row, one under the other. */
    private fun assertBothLinesFit() {
        val row = compose.onNodeWithTag(ROW).getBoundsInRoot()
        val first = compose.onNodeWithText(TITLE, useUnmergedTree = true).getBoundsInRoot()
        val second = compose.onNodeWithText(SECOND, substring = true, useUnmergedTree = true).getBoundsInRoot()
        assertWithMessage("the title starts inside the row").that(first.top.value).isAtLeast(row.top.value)
        assertWithMessage("the second line is under it").that(second.top.value).isAtLeast(first.bottom.value - 1f)
        assertWithMessage("the second line ends inside the row").that(second.bottom.value).isAtMost(row.bottom.value)
    }

    @Test
    fun `a track row grows with large text`() {
        show { TrackRow(state = track, onClick = {}, onMoreClick = {}) }

        assertBothLinesFit()
    }

    @Test
    fun `a media row grows with large text`() {
        show { MediaRow(title = TITLE, subtitle = SECOND, coverArtId = null, onClick = {}) }

        assertBothLinesFit()
    }

    @Test
    fun `the mini player grows with large text`() {
        show { Player() }

        assertBothLinesFit()
    }

    @Composable
    private fun Player() = MiniPlayer(
        state = MiniPlayerState(title = TITLE, artist = SECOND, coverArtId = null, isPlaying = false),
        progress = { 0f },
        onClick = {},
        onPlayPauseClick = {},
        onNextClick = {},
    )

    private companion object {
        const val ROW = "row"
        const val TITLE = "Nude"
        const val SECOND = "Radiohead"
    }
}
