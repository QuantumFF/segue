package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Chips are 32 tall (DESIGN.md §5.6) and grow around text at 200%. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class ChipLargeTextTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a pill keeps its height at the default font size`() {
        show(fontScale = 1f)

        compose.onNodeWithTag(PILL).assertHeightIsEqualTo(SegueSizes.pill)
    }

    @Test
    fun `at 200 percent the text stays off the border`() {
        show(fontScale = 2f)

        val pill = compose.onNodeWithTag(PILL).getBoundsInRoot()
        val text = compose.onNodeWithText("Rock", useUnmergedTree = true).getBoundsInRoot()
        assertThat((text.top - pill.top).value).isAtLeast(MARGIN)
        assertThat((pill.bottom - text.bottom).value).isAtLeast(MARGIN)
    }

    private fun show(fontScale: Float) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            SegueTheme { Row { Box(Modifier.testTag(PILL)) { Pill("Rock") } } }
        }
    }

    private companion object {
        const val PILL = "pill"
        const val MARGIN = 3.9f
    }
}
