package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The hero's first action row stays on one line where the art leaves it only its own width. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w841dp-h701dp-420dpi")
class HeroActionRowTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the actions keep to one line beside a foldable's art`() {
        compose.setContent {
            SegueTheme {
                HeroHeader(
                    state = HeroHeaderState("Playlist", "Cedar Explore", null, "59 songs", null, circularArt = false),
                    modifier = Modifier.width(601.dp),
                ) {
                    SegueIconButton(SegueIcons.Shuffle, "Shuffle", onClick = {})
                    HeroPills(onPlay = {}, onPlayNext = {}, onAddToQueue = {}, isPlaying = false)
                    SegueIconButton(SegueIcons.Download, "Download", onClick = {})
                }
            }
        }

        fun top(label: String) = compose.onNodeWithContentDescription(label).getUnclippedBoundsInRoot().top
        assertThat(top("Download")).isEqualTo(top("Shuffle"))
    }
}
