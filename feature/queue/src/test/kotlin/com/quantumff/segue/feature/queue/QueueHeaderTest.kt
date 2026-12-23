package com.quantumff.segue.feature.queue

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.height
import com.google.common.truth.Truth.assertThat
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

        compose.onNodeWithText("2 of 3 · 48 min").assertExists()
        compose.onNodeWithText("Ends", substring = true).assertExists()
        compose.onNodeWithText("40", substring = true).assertExists()
    }

    @Test
    fun `while the end isn't known it shows only the length`() {
        state = state.copy(currentPlace = 1, totalMillis = 72 * 60_000L)
        show(endsAtMillis = null)

        compose.onNodeWithText("1 of 3 · 1 h 12 min").assertExists()
        compose.onNodeWithText("Ends", substring = true).assertDoesNotExist()
    }

    @Test
    fun `at any text size the header is as tall without the end, so the rows stay put`() {
        state = state.copy(currentPlace = 1, totalMillis = 72 * 60_000L)
        show(endsAtMillis = 0, fontScale = 2f)
        val withEnd = compose.onNodeWithTag(HEADER).getUnclippedBoundsInRoot().height

        endsAt = null

        compose.onNodeWithText("Ends", substring = true).assertDoesNotExist()
        assertThat(compose.onNodeWithTag(HEADER).getUnclippedBoundsInRoot().height).isEqualTo(withEnd)
    }

    private var endsAt by mutableStateOf<Long?>(null)

    private fun show(endsAtMillis: Long? = null, fontScale: Float = 1f) {
        endsAt = endsAtMillis
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SegueTheme {
                    QueueHeader(
                        state = state,
                        endsAtMillis = endsAt,
                        showJumpToCurrent = false,
                        onJumpToCurrent = {},
                        modifier = Modifier.testTag(HEADER),
                    )
                }
            }
        }
    }

    private companion object {
        const val HEADER = "header"
    }
}
