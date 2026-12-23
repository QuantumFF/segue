package com.quantumff.segue.core.playback.nowplaying

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NowPlayingPublisherTest {
    private val received = mutableListOf<NowPlayingSnapshot>()
    private val publisher = NowPlayingPublisher(setOf(NowPlayingListener { received += it }))

    private val nude = NowPlayingSnapshot(
        songId = "so-1",
        title = "Nude",
        artist = "Radiohead",
        coverArtId = "al-1",
        isPlaying = true,
    )

    @Test
    fun `listeners hear each change once`() {
        publisher.publish(nude)
        publisher.publish(nude)
        publisher.publish(nude.copy(isPlaying = false))

        assertThat(received).containsExactly(nude, nude.copy(isPlaying = false)).inOrder()
    }
}
