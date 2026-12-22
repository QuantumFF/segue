package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.preview.PreviewData
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Cards still to load take as much room as loaded ones, so a grid keeps its place as they load. */
@Config(qualifiers = "w500dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class CardPlaceholderTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `placeholders are as tall as the cards`() {
        compose.setContent {
            SegueTheme {
                Row {
                    AlbumCard(PreviewData.album, onClick = {}, modifier = Modifier.width(100.dp).testTag("album"))
                    AlbumCardPlaceholder(Modifier.width(100.dp).testTag("album placeholder"))
                    ArtistCard(PreviewData.artist, onClick = {}, modifier = Modifier.width(100.dp).testTag("artist"))
                    ArtistCardPlaceholder(Modifier.width(100.dp).testTag("artist placeholder"))
                }
            }
        }

        assertThat(heightOf("album placeholder")).isEqualTo(heightOf("album"))
        assertThat(heightOf("artist placeholder")).isEqualTo(heightOf("artist"))
    }

    private fun heightOf(tag: String) =
        compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot().height
}
