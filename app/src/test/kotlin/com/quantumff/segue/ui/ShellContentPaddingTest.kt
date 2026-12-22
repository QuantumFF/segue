package com.quantumff.segue.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.designsystem.component.LocalShellContentPadding
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.playback.ShellPlayerActions
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Lists end above the mini player and navigation bar, whose heights follow the font size (DESIGN.md §3). */
@Config(application = Application::class, qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class ShellContentPaddingTest {
    @get:Rule
    val compose = createComposeRule()

    private var padding = 0.dp

    private fun show(fontScale: Float) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            SegueTheme {
                val appState = rememberSegueAppState(shellLayout = ShellLayout.Compact)
                SegueApp(
                    appState = appState,
                    player = testPlayer,
                    positionMillis = remember { MutableStateFlow(0L) },
                    playerActions = ShellPlayerActions.None,
                    snackbars = remember { Snackbars() },
                ) { modifier ->
                    padding = LocalShellContentPadding.current.calculateBottomPadding()
                    Box(modifier)
                }
            }
        }
    }

    private fun top(text: String): Dp = compose.onNodeWithText(text, useUnmergedTree = true).getBoundsInRoot().top

    @Test
    fun `at the default font size it is the 64 mini player and the 64 bar`() {
        show(fontScale = 1f)

        assertThat(padding).isEqualTo(128.dp)
    }

    @Test
    fun `at 200 percent it follows the taller chrome, which shows title, artist and labels whole`() {
        show(fontScale = 2f)

        val bottom = compose.onRoot().getBoundsInRoot().bottom
        assertThat(padding.value).isGreaterThan(128f)
        assertThat((bottom - padding).value).isLessThan(top(TEST_TRACK).value)
        val artist = compose.onNodeWithText("Test Artist", useUnmergedTree = true).getBoundsInRoot()
        val tab = compose.onNode(hasText("Home") and hasClickAction()).getBoundsInRoot()
        assertThat(artist.bottom.value).isAtMost(tab.top.value)
        val label = compose.onNodeWithText("Home", useUnmergedTree = true).getBoundsInRoot()
        assertThat(label.bottom.value).isAtMost(bottom.value)
    }
}
