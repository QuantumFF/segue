package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import com.google.common.truth.Truth.assertWithMessage
import com.quantumff.segue.core.designsystem.preview.PreviewData
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.util.formatDuration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Rows keep their designed height at the default font size and grow, rather than clip, at 200%. */
@Config(qualifiers = "w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class LargeTextRowsTest {
    @get:Rule
    val compose = createComposeRule()

    private val track = PreviewData.tracks.first { !it.isCurrent }.copy(title = TITLE, artist = SECOND, album = null)

    private fun show(fontScale: Float, row: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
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
    fun `a track row is 56 tall at the default font size`() {
        show(fontScale = 1f) { TrackRow(state = track, onClick = {}, onMoreClick = {}) }

        compose.onNodeWithTag(ROW).assertHeightIsEqualTo(SegueSizes.trackRow)
    }

    @Test
    fun `a dense track row is 48 tall at the default font size`() {
        show(fontScale = 1f) { TrackRow(state = track, onClick = {}, dense = true) }

        compose.onNodeWithTag(ROW).assertHeightIsEqualTo(SegueSizes.trackRowDense)
    }

    @Test
    fun `a track row grows with large text`() {
        show(fontScale = 2f) { TrackRow(state = track, onClick = {}, onMoreClick = {}) }

        assertBothLinesFit()
    }

    @Test
    fun `with large text a numbered row keeps its duration under the title`() {
        val numbered = track.copy(artist = "", isFavorite = true)
        show(fontScale = 2f) {
            TrackRow(numbered, onClick = {}, leading = TrackRowLeading.Number, onMoreClick = {})
        }

        val title = compose.onNodeWithText(TITLE, useUnmergedTree = true).getBoundsInRoot()
        val duration = compose.onNodeWithText(formatDuration(track.durationSeconds), useUnmergedTree = true)
            .getBoundsInRoot()
        assertWithMessage("the duration is under the title").that(duration.top.value).isAtLeast(title.bottom.value - 1f)
    }

    @Test
    fun `a media row is 64 tall at the default font size`() {
        show(fontScale = 1f) { MediaRow(title = TITLE, subtitle = SECOND, coverArtId = null, onClick = {}) }

        compose.onNodeWithTag(ROW).assertHeightIsEqualTo(SegueSizes.mediaRow)
    }

    @Test
    fun `a compact media row is as tall as a track row`() {
        show(fontScale = 1f) {
            MediaRow(title = TITLE, subtitle = SECOND, coverArtId = null, onClick = {}, compact = true)
        }

        compose.onNodeWithTag(ROW).assertHeightIsEqualTo(SegueSizes.trackRow)
    }

    @Test
    fun `a media row grows with large text`() {
        show(fontScale = 2f) { MediaRow(title = TITLE, subtitle = SECOND, coverArtId = null, onClick = {}) }

        assertBothLinesFit()
    }

    @Test
    fun `the mini player is 64 tall at the default font size`() {
        show(fontScale = 1f) { Player() }

        compose.onNodeWithTag(ROW).assertHeightIsEqualTo(SegueSizes.miniPlayer)
    }

    @Test
    fun `the mini player grows with large text`() {
        show(fontScale = 2f) { Player() }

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
