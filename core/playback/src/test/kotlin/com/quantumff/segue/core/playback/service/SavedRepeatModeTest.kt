package com.quantumff.segue.core.playback.service

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.RepeatMode
import com.quantumff.segue.core.testing.repository.FakeUserPreferencesRepository
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
class SavedRepeatModeTest {
    private val preferences = FakeUserPreferencesRepository()

    private suspend fun TestScope.startedPlayer(): Player {
        val player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build()
        SavedRepeatMode(player, preferences, this).restore()
        return player
    }

    @Test
    fun `the repeat mode survives the end of the service`() = runTest {
        val first = startedPlayer()
        assertThat(first.repeatMode).isEqualTo(Player.REPEAT_MODE_OFF)
        first.repeatMode = Player.REPEAT_MODE_ALL
        ShadowLooper.idleMainLooper()
        runCurrent()
        assertThat(preferences.preferences.value.repeatMode).isEqualTo(RepeatMode.All)
        first.release()

        val second = startedPlayer()

        assertThat(second.repeatMode).isEqualTo(Player.REPEAT_MODE_ALL)
        second.release()
    }
}
