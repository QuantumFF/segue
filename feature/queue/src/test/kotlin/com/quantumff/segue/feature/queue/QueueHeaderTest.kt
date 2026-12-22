package com.quantumff.segue.feature.queue

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The queue header's Upload and Download while a transfer runs (DESIGN.md §4.8, §5.8). */
@RunWith(RobolectricTestRunner::class)
class QueueHeaderTest {
    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf(QueueUiState(trackCount = 3, isLoading = false))

    private val spinning = hasAnyDescendant(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))

    @Test
    fun `uploading spins Upload only and disables both`() {
        state = state.copy(transfer = QueueTransfer.Upload)
        show()

        upload().assert(spinning).assertIsNotEnabled()
        download().assert(!spinning).assertIsNotEnabled()
    }

    @Test
    fun `downloading spins Download only and disables both`() {
        state = state.copy(transfer = QueueTransfer.Download)
        show()

        download().assert(spinning).assertIsNotEnabled()
        upload().assert(!spinning).assertIsNotEnabled()
    }

    @Test
    fun `with no transfer neither spins and both are enabled`() {
        show()

        upload().assert(!spinning).assertIsEnabled()
        download().assert(!spinning).assertIsEnabled()
    }

    @Test
    fun `it shows the current song's place, the queue's length and when it ends`() {
        state = state.copy(currentPlace = 2, totalMillis = 48 * 60_000L)
        val ends = LocalTime.of(21, 40).atDate(LocalDate.of(2026, 1, 5)).atZone(ZoneId.systemDefault())
        show(endsAtMillis = ends.toInstant().toEpochMilli())

        compose.onNodeWithText("2 of 3").assertExists()
        compose.onNodeWithText("48 min · ends", substring = true).assertExists()
        compose.onNodeWithText("40", substring = true).assertExists()
    }

    @Test
    fun `while the end isn't known it shows only the length`() {
        state = state.copy(currentPlace = 1, totalMillis = 72 * 60_000L)
        show(endsAtMillis = null)

        compose.onNodeWithText("1 h 12 min").assertExists()
        compose.onNodeWithText("ends", substring = true).assertDoesNotExist()
    }

    private fun upload() = compose.onNodeWithContentDescription("Upload queue")

    private fun download() = compose.onNodeWithContentDescription("Download queue")

    private fun show(endsAtMillis: Long? = null) = compose.setContent {
        SegueTheme {
            QueueHeader(
                state = state,
                actions = QueueHeaderActions(),
                endsAtMillis = endsAtMillis,
                showJumpToCurrent = false,
                onJumpToCurrent = {},
            )
        }
    }
}
