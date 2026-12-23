package com.quantumff.segue.feature.settings

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.testing.data.TestData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A server's Advanced screen (DESIGN.md §4.10). */
@Config(qualifiers = "w360dp-h800dp")
@RunWith(RobolectricTestRunner::class)
class AdvancedOptionsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val saved = AdvancedEditor(TestData.server, AdvancedOptions(), trustSelfSigned = false)

    private val save get() = compose.onNodeWithText("Save")

    @Test
    fun `there is nothing to save until something changes`() {
        show(saved)

        save.assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun `a change can be saved`() {
        show(saved.copy(options = AdvancedOptions(legacyAuth = true)))

        save.assertIsEnabled()
    }

    @Test
    fun `its rows are as wide as the card, with their texts on one edge past the icons`() {
        show(saved)

        val rows = listOf("Trust self-signed certificate", "Use legacy authentication")
            .map {
                compose.onNode(hasText(it) and isToggleable()).assertHeightIsAtLeast(72.dp).getUnclippedBoundsInRoot()
            }
        // The screen's 16 margins, and nothing of the card left of or right of a row to miss a tap on.
        rows.forEach { assertEquals(16.dp to 344.dp, it.left to it.right) }
        val texts = listOf("Trust self-signed certificate", "Use legacy authentication", "Custom headers", "Add header")
            .map { compose.onNodeWithText(it, useUnmergedTree = true).getUnclippedBoundsInRoot().left }
        texts.forEach { assertEquals(72f, it.value, 0.5f) }
    }

    private fun show(editor: AdvancedEditor) = compose.setContent {
        SegueTheme {
            AdvancedOptionsScreen(
                editor = editor,
                onBackClick = {},
                onOptionsChange = {},
                onTrustSelfSignedChange = {},
                onReviewCertificateClick = {},
                onSaveClick = {},
            )
        }
    }
}
