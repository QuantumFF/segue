package com.quantumff.segue.core.designsystem.component

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
class SheetDragHandleTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the handle, a button in M3's sheet, has a name`() {
        compose.setContent {
            SegueTheme {
                ContextMenuSheet(
                    header = ContextMenuHeader(title = "Nude", subtitle = "Radiohead", coverArtId = null),
                    items = persistentListOf(),
                    onItemClick = {},
                    onDismissRequest = {},
                )
            }
        }

        compose.onNode(hasContentDescription("Drag handle").and(hasClickAction())).assertExists()
    }
}
