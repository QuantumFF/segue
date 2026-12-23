package com.quantumff.segue.core.designsystem.component

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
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
    fun `the song's tags show under their own heading, apart from its file`() {
        show(details(SongTags("Radiohead", track = 3, discNumber = 1, year = 2007, genre = "Alternative", bpm = 125)))

        compose.onNodeWithText("Tags").assert(isHeading())
        compose.onNodeWithText("File").performScrollTo().assert(isHeading())
        val rows = mapOf(
            "Album artist" to "Radiohead",
            "Track" to "3",
            "Disc" to "1",
            "Year" to "2007",
            "Genre" to "Alternative",
            "BPM" to "125",
            "Format" to "FLAC",
        )
        rows.forEach { (label, value) ->
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(value).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun `a tag the song doesn't have has no row`() {
        show(details(SongTags(genre = "Alternative")))

        compose.onNodeWithText("Alternative").assertIsDisplayed()
        compose.onNodeWithText("BPM").assertDoesNotExist()
        compose.onNodeWithText("Year").assertDoesNotExist()
    }

    @Test
    fun `a song without tags has no Tags heading`() {
        show(details(SongTags()))

        compose.onNodeWithText("Tags").assertDoesNotExist()
        compose.onNodeWithText("FLAC").assertIsDisplayed()
    }

    @Test
    fun `a song the library doesn't have says so`() {
        show(details = null)

        compose.onNodeWithText("No details for this song").assertIsDisplayed()
        compose.onNodeWithText("Tags").assertDoesNotExist()
        compose.onNodeWithText("File").assertDoesNotExist()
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

    private fun show(details: SongDetails?) {
        compose.setContent {
            SegueTheme { SongInfoContent(title = "Nude", coverArtId = null, details = details) }
        }
    }
}
