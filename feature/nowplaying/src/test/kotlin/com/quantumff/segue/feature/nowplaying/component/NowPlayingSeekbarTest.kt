package com.quantumff.segue.feature.nowplaying.component

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.testing.compose.hasClickLabel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NowPlayingSeekbarTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the seekbar announces the elapsed time of the total`() {
        show()

        compose.onNodeWithContentDescription("Seek")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1:52 of 4:15"))
    }

    @Test
    fun `a press on the line at its end seeks rather than switching the time`() {
        var seeked: Long? = null
        show(onSeek = { seeked = it })

        // The toggle's target hangs below the times, so the line's whole slot is the line's.
        compose.onNodeWithTag(SEEKBAR).performTouchInput { click(Offset(300.dp.toPx(), 30.dp.toPx())) }

        assertThat(seeked).isNotNull()
        compose.onNode(hasClickLabel("Show remaining time")).assertExists()
    }

    @Test
    fun `a drag reports the time under the finger, then that it ended`() {
        val dragged = mutableListOf<Long?>()
        show(onDrag = { dragged += it })

        compose.onNodeWithContentDescription("Seek").performTouchInput {
            down(centerLeft)
            moveTo(center)
        }
        assertThat(dragged.last()!!.toDouble()).isWithin(5_000.0).of(127_500.0)

        compose.onNodeWithContentDescription("Seek").performTouchInput { up() }
        assertThat(dragged.last()).isNull()
    }

    private fun show(onSeek: (Long) -> Unit = {}, onDrag: (Long?) -> Unit = {}) {
        compose.setContent {
            SegueTheme(systemDark = true) {
                NowPlayingSeekbar(
                    positionMillis = { 112_000L },
                    durationMillis = 255_000L,
                    quality = "FLAC",
                    onSeek = onSeek,
                    onDrag = onDrag,
                    modifier = Modifier.width(320.dp).testTag(SEEKBAR),
                )
            }
        }
    }

    private companion object {
        const val SEEKBAR = "seekbar"
    }
}
