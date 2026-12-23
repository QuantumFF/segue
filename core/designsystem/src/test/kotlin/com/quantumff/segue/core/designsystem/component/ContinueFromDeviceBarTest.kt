package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** With large text the bar's message stays readable. */
@Config(qualifiers = "w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class ContinueFromDeviceBarTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `at 200 percent the buttons go under the message, all inside the bar`() {
        show()

        val bar = compose.onNodeWithTag(BAR).getBoundsInRoot()
        val message = compose.onNodeWithText("Continue from Feishin").getBoundsInRoot()
        val button = compose.onNodeWithText("Continue").getBoundsInRoot()
        assertThat(message.top.value).isAtLeast(bar.top.value)
        assertThat(button.top.value).isAtLeast(message.bottom.value)
        assertThat(button.bottom.value).isAtMost(bar.bottom.value)
    }

    private fun show() = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
            SegueTheme {
                Box(Modifier.testTag(BAR)) {
                    ContinueFromDeviceBar(
                        state = ContinueFromDeviceState(deviceName = "Feishin", detail = "Nude · Radiohead"),
                        onContinueClick = {},
                        onDismissClick = {},
                    )
                }
            }
        }
    }

    private companion object {
        const val BAR = "bar"
    }
}
