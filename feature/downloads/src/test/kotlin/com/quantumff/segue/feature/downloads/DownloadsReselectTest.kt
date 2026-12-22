package com.quantumff.segue.feature.downloads

import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.theme.SegueThemeConfig
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.PinnedDownload
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Tapping Library again at its root (DESIGN.md §3), on its Downloads tab. */
@Config(qualifiers = "w411dp-h891dp")
@RunWith(RobolectricTestRunner::class)
class DownloadsReselectTest {
    @get:Rule
    val compose = createComposeRule()

    private val reselections = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val pins = List(COUNT) {
        PinnedDownload(PinKind.Album, "$it", "Album $it", null, 12, 12, 0, 0, 1f, 120_000_000)
    }
    private var state by mutableStateOf(DownloadsUiState(isLoading = false, downloaded = pins.toImmutableList()))

    @Test
    fun `it scrolls the list to the top and focuses nothing`() {
        showScrolledDown()

        reselect()

        compose.onNodeWithText(STORAGE, substring = true).assertIsDisplayed()
        compose.onAllNodes(isFocused()).assertCountEquals(0)
    }

    @Test
    fun `a screen reader goes to the first item`() {
        turnOnScreenReader()
        showScrolledDown()

        reselect()

        compose.onNodeWithText(STORAGE, substring = true).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun `with reduce motion it goes to the top at once`() {
        showScrolledDown(reduceMotion = true)
        compose.mainClock.autoAdvance = false

        reselections.tryEmit(Unit)
        repeat(2) { compose.mainClock.advanceTimeByFrame() }

        compose.onNodeWithText(STORAGE, substring = true).assertIsDisplayed()
    }

    @Test
    fun `while loading or without downloads it does nothing`() {
        turnOnScreenReader()
        state = DownloadsUiState(isLoading = true)
        show()

        reselect()
        state = DownloadsUiState(isLoading = false)
        reselect()

        compose.onNodeWithText(STORAGE, substring = true).assertIsDisplayed()
        compose.onAllNodes(isFocused()).assertCountEquals(0)
    }

    private fun showScrolledDown(reduceMotion: Boolean = false) {
        show(reduceMotion)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(SCROLLED_TO)
        compose.onNodeWithText(STORAGE, substring = true).assertDoesNotExist()
    }

    private fun show(reduceMotion: Boolean = false) {
        compose.setContent {
            SegueTheme(config = SegueThemeConfig(reduceMotion = reduceMotion)) {
                DownloadsContent(state = state, actions = DownloadsActions.None, reselections = reselections)
            }
        }
    }

    private fun reselect() {
        compose.runOnIdle { assertThat(reselections.tryEmit(Unit)).isTrue() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun turnOnScreenReader() {
        val manager = RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
    }

    private companion object {
        const val COUNT = 100
        const val SCROLLED_TO = 60

        /** In the storage line, the first item. */
        const val STORAGE = " used · "
    }
}
