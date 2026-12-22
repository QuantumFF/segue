package com.quantumff.segue.core.designsystem.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The search field follows the caller's query, which can lag behind fast typing. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class SearchTopBarTest {
    @get:Rule
    val compose = createComposeRule()

    private var query by mutableStateOf("rad")
    private val edits = mutableListOf<String>()

    private fun field() = compose.onNode(hasSetTextAction())

    private fun setContent() {
        compose.setContent { SegueTheme { SearchTopBar(query = query, onQueryChange = { edits += it }) } }
    }

    private fun assertField(text: String, cursor: Int) {
        field().assertTextEquals(text)
        field().assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(cursor)))
    }

    @Test
    fun `typing in the middle keeps the text and cursor while the query catches up`() {
        setContent()
        field().performTextInputSelection(TextRange(1))
        field().performTextInput("o")
        field().performTextInput("l")
        assertThat(edits).containsExactly("road", "rolad").inOrder()
        assertField("rolad", cursor = 3)

        query = "road"
        assertField("rolad", cursor = 3)

        query = "rolad"
        assertField("rolad", cursor = 3)
    }

    @Test
    fun `a query set by the caller replaces the text with the cursor after it`() {
        setContent()
        field().performTextInput("io")

        query = "abba"
        assertField("abba", cursor = 4)

        query = ""
        assertField("", cursor = 0)
        assertThat(edits).containsExactly("radio")
    }
}
