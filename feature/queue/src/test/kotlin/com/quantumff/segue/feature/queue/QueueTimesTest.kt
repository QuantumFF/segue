package com.quantumff.segue.feature.queue

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.PlayerUiState
import com.quantumff.segue.core.model.QueueItem
import com.quantumff.segue.core.model.RepeatMode
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test

/** The queue header's end time and the current row's progress (DESIGN.md §4.8). */
class QueueTimesTest {
    private fun item(position: Int) = QueueItem(
        songId = "s$position",
        timelineIndex = position,
        title = "S",
        artist = "Artist",
        album = "Album",
        albumId = null,
        coverArtId = null,
        durationMillis = 200_000,
        isStarred = false,
        artistId = null,
    )

    private val playing = PlayerUiState(
        queue = persistentListOf(item(0), item(1), item(2)),
        currentQueueIndex = 1,
        isPlaying = true,
        positionMillis = 50_000,
        durationMillis = 200_000,
    )

    @Test
    fun `the queue ends after the rest of this song and the songs after it`() {
        assertThat(playing.queueEndsAt(1_000_000)).isEqualTo(1_000_000 + 150_000 + 200_000)
    }

    @Test
    fun `a faster speed ends it sooner`() {
        assertThat(playing.copy(speed = 2f).queueEndsAt(0)).isEqualTo(175_000)
    }

    @Test
    fun `paused, it ends as if resumed now`() {
        assertThat(playing.copy(isPlaying = false).queueEndsAt(1_000_000)).isEqualTo(1_000_000 + 350_000)
    }

    @Test
    fun `it has no end while repeating or empty`() {
        assertThat(playing.copy(repeatMode = RepeatMode.All).queueEndsAt(0)).isNull()
        assertThat(PlayerUiState(isPlaying = true).queueEndsAt(0)).isNull()
    }

    @Test
    fun `progress is the share played, and 0 without a duration`() {
        assertThat(playing.currentProgress()).isEqualTo(0.25f)
        assertThat(playing.copy(durationMillis = 0).currentProgress()).isEqualTo(0f)
    }

    @Test
    fun `an end a moment off the shown one is the same end`() {
        assertThat(isSameEnd(100_000, 100_400)).isTrue()
        assertThat(isSameEnd(100_000, 160_000)).isFalse()
        assertThat(isSameEnd(null, 100_000)).isFalse()
        assertThat(isSameEnd(null, null)).isTrue()
    }
}
