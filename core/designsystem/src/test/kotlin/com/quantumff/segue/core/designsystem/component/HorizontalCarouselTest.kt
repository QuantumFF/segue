package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(qualifiers = "w400dp-h800dp-mdpi")
@RunWith(RobolectricTestRunner::class)
class HorizontalCarouselTest {
    @get:Rule
    val compose = createComposeRule()

    private val items = mutableStateOf((10..19).toImmutableList())

    @Test
    fun `items that arrive before the first show in a row nobody scrolled`() {
        show()

        items.value = (5..19).toImmutableList()

        compose.onNodeWithTag("5").assertIsDisplayed()
    }

    @Test
    fun `a scrolled row keeps its place`() {
        show()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(4)

        items.value = (5..19).toImmutableList()

        compose.onNodeWithTag("14").assertIsDisplayed()
        compose.onNodeWithTag("5").assertDoesNotExist()
    }

    private fun show() = compose.setContent {
        SegueTheme {
            HorizontalCarousel(items.value, key = { it }, itemWidth = 100.dp) { item ->
                Box(Modifier.size(100.dp).testTag("$item"))
            }
        }
    }
}
