package com.quantumff.segue.feature.home

import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Tapping Home again at its root (DESIGN.md §3). */
@Config(qualifiers = "w411dp-h891dp")
@RunWith(RobolectricTestRunner::class)
class HomeReselectTest {
    @get:Rule
    val compose = createComposeRule()

    private val reselections = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val homeList =
        hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private fun showScrolledDown() {
        compose.setContent {
            SegueTheme {
                HomeScreen(
                    uiState = PreviewHomeState,
                    onAccountClick = {},
                    onAlbumClick = {},
                    onPlaylistClick = {},
                    onGenreClick = {},
                    onSeeAllClick = {},
                    onPlayAlbum = {},
                    onAlbumAction = { _, _ -> },
                    onRefresh = {},
                    onRefreshExplore = {},
                    onRetrySync = {},
                    onMessageDismiss = {},
                    onOfflineModeSettingClick = {},
                    reselections = reselections,
                )
            }
        }
        compose.onNode(homeList).performScrollToNode(hasText("Genres"))
        assertThat(scrollPosition()).isGreaterThan(0f)
    }

    private fun scrollPosition(): Float = checkNotNull(
        compose.onNode(homeList).fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange),
    ).value()

    private fun reselectHome() {
        compose.runOnIdle { reselections.tryEmit(Unit) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
    }

    @Test
    fun `it scrolls to the top and focuses nothing`() {
        showScrolledDown()

        reselectHome()

        assertThat(scrollPosition()).isEqualTo(0f)
        compose.onNodeWithText("Home").assertIsDisplayed()
        compose.onAllNodes(isFocused()).assertCountEquals(0)
    }

    @Test
    fun `a screen reader goes to Home's title`() {
        val manager = RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
        showScrolledDown()

        reselectHome()

        compose.onNodeWithText("Home").assertIsFocused()
    }
}
