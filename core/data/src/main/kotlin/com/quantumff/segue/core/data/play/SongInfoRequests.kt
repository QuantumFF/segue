package com.quantumff.segue.core.data.play

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The song whose details a menu's Info asked for, on any screen (DESIGN.md §5.7). The shell shows them
 * in the app's one details sheet, over that screen or over Now Playing, so screens own no sheet.
 */
@Singleton
class SongInfoRequests @Inject constructor() {
    private val requested = MutableStateFlow<String?>(null)

    /** The ID of the song to show, or null when the sheet is closed. */
    val songId: StateFlow<String?> = requested.asStateFlow()

    fun open(songId: String) {
        requested.value = songId
    }

    /** For the shell: the sheet was dismissed. */
    fun close() {
        requested.value = null
    }
}
