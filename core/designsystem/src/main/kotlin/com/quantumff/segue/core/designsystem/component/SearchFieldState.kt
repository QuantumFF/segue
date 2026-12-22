package com.quantumff.segue.core.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * The focus, cursor and selection of a [SearchTopBar]'s field. The query itself belongs to the
 * caller: the field follows it, and only holds an edit until the caller's query has caught up.
 */
@Stable
class SearchFieldState internal constructor(
    private var query: String,
    private val keyboard: SoftwareKeyboardController?,
    internal val screenReaderFocus: ScreenReaderFocus,
) {
    internal val focusRequester = FocusRequester()

    internal var value by mutableStateOf(query.withCursorAtEnd())
        private set

    /** Edits the caller's query hasn't shown yet, oldest first. */
    private val pendingEdits = mutableListOf<String>()

    /** Focuses the field, which opens the keyboard. */
    fun requestFocus() {
        focusRequester.requestFocus()
    }

    /**
     * Focuses the field with the whole query selected and opens the keyboard, even if the field was
     * already focused. A screen reader moves to the field.
     */
    suspend fun requestFocusSelectingQuery() {
        value = TextFieldValue(value.text, TextRange(0, value.text.length))
        focusRequester.requestFocus()
        // Focusing a field that already has focus doesn't bring back a closed keyboard.
        keyboard?.show()
        screenReaderFocus.reportAgain()
    }

    /** The user's edit, or a move of the cursor. Returns whether the text changed. */
    internal fun edit(newValue: TextFieldValue): Boolean {
        val changed = newValue.text != value.text
        value = newValue
        if (changed) {
            if (newValue.text == query) pendingEdits.clear() else pendingEdits += newValue.text
        }
        return changed
    }

    /**
     * Takes over the caller's [newQuery], with the cursor after it. A query that only catches up with
     * the user's typing changes nothing, so it never moves the cursor or undoes a newer edit.
     */
    internal fun follow(newQuery: String) {
        if (newQuery == query) return
        query = newQuery
        val caughtUpWith = pendingEdits.lastIndexOf(newQuery)
        if (caughtUpWith >= 0) {
            pendingEdits.subList(0, caughtUpWith + 1).clear()
            return
        }
        pendingEdits.clear()
        if (newQuery != value.text) value = newQuery.withCursorAtEnd()
    }
}

@Composable
fun rememberSearchFieldState(query: String): SearchFieldState {
    val keyboard = LocalSoftwareKeyboardController.current
    val screenReaderFocus = rememberScreenReaderFocus()
    return remember(keyboard, screenReaderFocus) { SearchFieldState(query, keyboard, screenReaderFocus) }
}

private fun String.withCursorAtEnd() = TextFieldValue(this, TextRange(length))
