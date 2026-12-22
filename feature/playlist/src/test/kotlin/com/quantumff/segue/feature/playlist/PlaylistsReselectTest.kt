package com.quantumff.segue.feature.playlist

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
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Tapping Playlists again at its root (DESIGN.md §3), and Library again on its Playlists tab. */
@Config(qualifiers = "w411dp-h891dp")
@RunWith(RobolectricTestRunner::class)
class PlaylistsReselectTest {
    @get:Rule
    val compose = createComposeRule()

    private val reselections = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val playlists = List(COUNT) { TestData.playlist(id = "%03d".format(it)) }
    private var state by mutableStateOf(PlaylistsUiState(playlists = playlists.toImmutableList(), isLoading = false))

    @Test
    fun `it scrolls the list to the top and focuses nothing`() {
        showScrolledDown()

        reselect()

        compose.onNodeWithText(playlists.first().name).assertIsDisplayed()
        compose.onAllNodes(isFocused()).assertCountEquals(0)
    }

    @Test
    fun `a screen reader goes to the first item`() {
        turnOnScreenReader()
        showScrolledDown()

        reselect()

        compose.onNodeWithText(playlists.first().name).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun `with reduce motion it goes to the top at once`() {
        showScrolledDown(reduceMotion = true)
        compose.mainClock.autoAdvance = false

        reselections.tryEmit(Unit)
        repeat(2) { compose.mainClock.advanceTimeByFrame() }

        compose.onNodeWithText(playlists.first().name).assertIsDisplayed()
    }

    @Test
    fun `without a list it does nothing, then or once the list loads`() {
        turnOnScreenReader()
        val loaded = state
        listOf(
            PlaylistsUiState(isLoading = true),
            PlaylistsUiState(isLoading = false),
            PlaylistsUiState(isLoading = false, fetchFailed = true),
        ).forEach { withoutList ->
            state = withoutList
            if (withoutList.isLoading) show()
            reselect()
        }
        state = loaded
        compose.waitForIdle()

        compose.onNodeWithText(playlists.first().name).assertIsDisplayed()
        compose.onAllNodes(isFocused()).assertCountEquals(0)
    }

    private fun showScrolledDown(reduceMotion: Boolean = false) {
        show(reduceMotion)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(SCROLLED_TO)
        compose.onNodeWithText(playlists.first().name).assertDoesNotExist()
    }

    private fun show(reduceMotion: Boolean = false) {
        compose.setContent {
            SegueTheme(config = SegueThemeConfig(reduceMotion = reduceMotion)) {
                PlaylistsScreenContent(
                    uiState = state,
                    onAccountClick = {},
                    onOfflineModeSettingClick = {},
                    onPlaylistClick = {},
                    onRefresh = {},
                    onRetry = {},
                    onCreate = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onMenuAction = { _, _ -> },
                    onMessageDismiss = {},
                    reselections = reselections,
                )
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
    }
}
