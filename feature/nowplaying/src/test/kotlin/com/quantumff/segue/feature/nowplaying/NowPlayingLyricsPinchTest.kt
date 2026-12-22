package com.quantumff.segue.feature.nowplaying

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.LyricsSize
import com.quantumff.segue.feature.nowplaying.lyrics.LyricsContent
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Pinching the lyrics wins over the gestures around them: dragging the panel closed and swiping panels. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-port-xhdpi")
class NowPlayingLyricsPinchTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the lyrics show at the stored size`() {
        show(LyricsSize.Small)

        assertThat(lyric().textSize()).isEqualTo(20.sp)
    }

    @Test
    fun `a pinch that moves down the screen resizes the lyrics and leaves the panel open`() {
        show()

        lyric().performTouchInput {
            pinch(
                start0 = center - NEAR,
                end0 = center - FAR + DOWN,
                start1 = center + NEAR,
                end1 = center + FAR + DOWN,
            )
        }
        compose.waitForIdle()

        lyric().assertIsDisplayed()
        assertThat(lyric().textSize()).isEqualTo(35.sp)
    }

    @Test
    fun `one finger still drags the panel closed`() {
        show()

        lyric().performTouchInput { swipeDown(startY = centerY, endY = centerY + DOWN.y) }
        compose.waitForIdle()

        lyric().assertDoesNotExist()
    }

    private fun lyric() = compose.onNodeWithText(LYRIC)

    private fun SemanticsNodeInteraction.textSize(): TextUnit {
        val layouts = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.single().layoutInput.style.fontSize
    }

    private fun show(size: LyricsSize = LyricsSize.Default) {
        compose.setContent {
            SegueTheme(systemDark = true) {
                NowPlayingScreen(
                    state = PreviewState,
                    positionMillis = { 112_000L },
                    lyrics = LyricsUiState.Loaded(LyricsContent.Unsynced(persistentListOf(LYRIC))),
                    activeLyricLine = { -1 },
                    related = RelatedUiState.Loading,
                    actions = NowPlayingActions.None,
                    queueContent = {},
                    start = NowPlayingStart(panel = NowPlayingPanel.Lyrics),
                    posture = Posture.Flat,
                    lyricsSize = size,
                )
            }
        }
    }

    private companion object {
        const val LYRIC = "Don't get any big ideas"
        val NEAR = Offset(40f, 0f)
        val FAR = Offset(200f, 0f)
        val DOWN = Offset(0f, 700f)
    }
}
