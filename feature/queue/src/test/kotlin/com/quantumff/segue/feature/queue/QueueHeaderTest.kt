package com.quantumff.segue.feature.queue

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The queue header's place, length and end (DESIGN.md §4.8). */
@RunWith(RobolectricTestRunner::class)
class QueueHeaderTest {
    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf(QueueUiState(trackCount = 3, isLoading = false))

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

    private fun show(endsAtMillis: Long? = null) = compose.setContent {
        SegueTheme {
            QueueHeader(
                state = state,
                endsAtMillis = endsAtMillis,
                showJumpToCurrent = false,
                onJumpToCurrent = {},
            )
        }
    }
}
