package com.quantumff.segue.core.designsystem.component

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.SongDetails
import com.quantumff.segue.core.model.SongTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A song menu's Info: its tags, then its file, each under a heading. */
@RunWith(RobolectricTestRunner::class)
class SongInfoSheetTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a tag the song doesn't have has no row`() {
        show(details(SongTags(genre = "Alternative")))

        compose.onNodeWithText("Alternative").assertIsDisplayed()
        compose.onNodeWithText("BPM").assertDoesNotExist()
        compose.onNodeWithText("Year").assertDoesNotExist()
    }

    private fun details(tags: SongTags) = SongDetails(
        tags = tags,
        format = "FLAC",
        bitRateKbps = null,
        samplingRateHz = null,
        bitDepth = null,
        channelCount = null,
        sizeBytes = null,
        replayGain = null,
        path = null,
    )

    private fun show(details: SongDetails) {
        compose.setContent {
            SegueTheme { SongInfoContent(title = "Nude", coverArtId = null, details = details) }
        }
    }
}
