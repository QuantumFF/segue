package com.quantumff.segue.core.designsystem.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.testing.compose.hasClickLabel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The offline chip's copy, what a tap does and how TalkBack announces it, per status (DESIGN.md §5.8). */
@RunWith(RobolectricTestRunner::class)
class OfflineStatusChipTest {
    @get:Rule
    val compose = createComposeRule()

    private var status by mutableStateOf(OfflineStatus.Online)
    private val taps = mutableListOf<String>()

    private fun show() {
        compose.setContent {
            SegueTheme {
                OfflineStatusChip(
                    status = status,
                    onRetry = { taps += "retry" },
                    onOpenOfflineModeSetting = { taps += "settings" },
                )
            }
        }
    }

    @Test
    fun `an unreachable server shows the cached library and a tap retries`() {
        status = OfflineStatus.ShowingCachedLibrary
        show()

        compose.onNodeWithText("Offline · showing cached library").performClick()

        assertThat(taps).containsExactly("retry")
    }

    @Test
    fun `as a filter it is on while offline, and a tap still retries or opens settings`() {
        compose.setContent {
            SegueTheme {
                OfflineFilterChip(
                    status = status,
                    onRetry = { taps += "retry" },
                    onOpenOfflineModeSetting = { taps += "settings" },
                )
            }
        }
        compose.onNodeWithText("Offline", substring = true).assertDoesNotExist()

        listOf(
            OfflineStatus.ShowingDownloads to ("Offline · downloads only" to "Retry"),
            OfflineStatus.ShowingDownloadsInOfflineMode to ("Offline mode · downloads only" to "Open settings"),
        ).forEach { (shown, copy) ->
            status = shown
            val chip = compose.onNodeWithText(copy.first)
            chip.assertIsSelected()
            chip.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "On while offline"))
            chip.assertIsButtonLabelled(copy.second)
            chip.performClick()
        }

        assertThat(taps).containsExactly("retry", "settings").inOrder()
    }

    private fun SemanticsNodeInteraction.assertIsButtonLabelled(clickLabel: String) {
        assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        assert(
            hasClickLabel(clickLabel),
        )
        assertHeightIsAtLeast(SegueSizes.touchTarget)
    }
}
