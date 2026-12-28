package com.quantumff.segue.core.playback.service

import androidx.media3.common.Player
import com.quantumff.segue.core.data.repository.UserPreferencesRepository
import com.quantumff.segue.core.playback.playerRepeatMode
import com.quantumff.segue.core.playback.repeatModeOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Keeps the player's repeat mode through the end of the service or the app: [restore] sets the saved
 * one, and from then on each change is saved in [saveScope], which outlives the service. Call on the
 * player's thread.
 */
internal class SavedRepeatMode(
    private val player: Player,
    private val preferences: UserPreferencesRepository,
    private val saveScope: CoroutineScope,
) : Player.Listener {
    /** The player's latest mode: saves started one after the other may run in any order. */
    @Volatile
    private var latest = Player.REPEAT_MODE_OFF

    suspend fun restore() {
        player.repeatMode = preferences.preferences.first().repeatMode.playerRepeatMode
        player.addListener(this)
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        latest = repeatMode
        saveScope.launch { preferences.update { it.copy(repeatMode = repeatModeOf(latest)) } }
    }
}
