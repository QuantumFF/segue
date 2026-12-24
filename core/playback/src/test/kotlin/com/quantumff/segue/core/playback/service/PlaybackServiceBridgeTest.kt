package com.quantumff.segue.core.playback.service

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.playback.media.toMediaItem
import com.quantumff.segue.core.testing.data.TestData
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackServiceBridgeTest {
    private val exo = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build()

    @After
    fun tearDown() = exo.release()

    @Test
    fun `a song the user started counts as playing before it has loaded, so auto adopt leaves it alone`() {
        val bridge = PlaybackServiceBridge().apply { attach(SeguePlayer(exo)) }
        exo.setMediaItem(TestData.song("a").toMediaItem())
        assertThat(bridge.isPlaying()).isFalse()

        exo.play()

        assertThat(exo.isPlaying).isFalse()
        assertThat(bridge.isPlaying()).isTrue()
    }
}
