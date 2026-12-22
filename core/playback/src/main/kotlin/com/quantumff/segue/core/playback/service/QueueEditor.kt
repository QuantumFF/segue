package com.quantumff.segue.core.playback.service

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import com.quantumff.segue.core.model.DownloadedLibrary
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.playback.media.isStarred
import com.quantumff.segue.core.playback.media.withPlayableUri
import com.quantumff.segue.core.playback.media.withStarred
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Turns a play intent into a queue edit, in the playback service. Every play intent that reaches the
 * session goes through here, so these rules hold for every controller (the app, Android Auto, Bluetooth):
 *
 * - **Offline:** only downloaded songs are queued, since nothing else can play (DESIGN.md §1). The
 *   start moves to the requested song if it is downloaded, else to the next downloaded song after
 *   it, else to the first one.
 * - **Shuffle at enqueue** (docs/adr/0002): a shuffled intent is queued in a fresh
 *   order, from its first song. A running queue is never reshuffled.
 * - **Placement:** replace (and play), next (right after the current item) or end. Into an empty
 *   queue, next and end set the queue and prepare it, without playing.
 * - **Queue source:** a play intent that replaces the queue makes its source the queue's source
 *   ([SeguePlayer.queueSource]). Play next and Add to queue leave it alone.
 *
 * [queue] does all three. A media session applies set and add requests itself; [playable] gives it
 * what to apply. [place] is the bare placement, for album plays, which queue playable songs.
 * [putBack] undoes a removal and [restoreReplaced] an Instant mix or [stopAndClear]; neither is a
 * play intent, so they keep none of these rules. Call on the player's thread.
 */
class QueueEditor(
    private val player: SeguePlayer,
    /** What is downloaded, while offline; null online. */
    private val offline: suspend () -> DownloadedLibrary?,
    private val random: Random = Random.Default,
) {
    /**
     * How many queues Instant mixes replaced, or [stopAndClear] cleared, and kept, numbering them
     * from 1: [replaced], when there is one, is the last.
     */
    private var replacedCount = 0

    /** The queue an Instant mix replaced or [stopAndClear] cleared, until the next queue change. */
    private var replaced: Replaced? = null
        set(value) {
            field = value
            gone.value = if (value != null) replacedCount - 1 else replacedCount
        }
    private val gone = MutableStateFlow(0)

    /** While [showStarred] changes items, which the player reports as a playlist change. */
    private var changingHearts = false

    private class Replaced(
        var items: List<MediaItem>,
        val index: Int,
        val positionMs: Long,
        @Player.RepeatMode val repeatMode: Int,
        val source: QueueSource,
    )

    init {
        player.addListener(
            object : Player.Listener {
                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && !changingHearts) replaced = null
                }
            },
        )
    }

    /** The number of the replaced or cleared queue that [restoreReplaced] can bring back, or 0. */
    val replacedQueue: Int get() = if (replaced != null) replacedCount else 0

    /**
     * The kept queues numbered up to this one can no longer be brought back: the queue changed
     * since, they were brought back, or they were dropped. So an Undo for queue n has nothing left
     * to do once this reaches n.
     */
    val replacedQueuesGone: StateFlow<Int> = gone.asStateFlow()

    /**
     * Queues [items] at [placement], from [startIndex] (ignored with [shuffle]); replacing the queue
     * makes [source] its source. With [keepReplaced] (an Instant mix), a replaced queue that was not
     * empty is kept for [restoreReplaced] until the next queue change. Returns how many were queued:
     * offline only the downloaded ones, and 0 if none of them can play, when the queue is left alone.
     */
    suspend fun queue(
        items: List<MediaItem>,
        placement: QueuePlacement,
        startIndex: Int = 0,
        shuffle: Boolean = false,
        source: QueueSource = QueueSource.Unknown,
        keepReplaced: Boolean = false,
    ): Int {
        val playable = playable(items, startIndex, shuffle = shuffle)
        if (playable == null || playable.mediaItems.isEmpty()) return 0
        val kept = if (keepReplaced && placement == QueuePlacement.Replace) currentQueue() else null
        place(playable.mediaItems, placement, playable.startIndex, source)
        keep(kept)
        return playable.mediaItems.size
    }

    /**
     * Stops playback and clears the queue, which is kept for [restoreReplaced] until the next queue
     * change. Returns its number ([replacedQueue]), or 0 if the queue was already empty.
     */
    fun stopAndClear(): Int {
        val kept = currentQueue() ?: return 0
        // Stopping leaves playWhenReady alone, and songs added to the empty queue next must not play.
        player.pause()
        player.stop()
        player.clearMediaItems()
        keep(kept)
        return replacedQueue
    }

    /** Keeps [queue]. Call after the change that replaced it, which drops the queue kept before. */
    private fun keep(queue: Replaced?) {
        if (queue != null) replacedCount++
        replaced = queue
    }

    /**
     * Shows [songId] as [starred] on every queue item of it, here and in the kept queue. A heart is no
     * queue change, so [restoreReplaced] still brings the kept queue back. True if an item in the
     * player changed.
     */
    fun showStarred(songId: String, starred: Boolean): Boolean {
        replaced?.let { kept ->
            kept.items = kept.items.map { if (it.mediaId == songId) it.withStarred(starred) else it }
        }
        var changed = false
        changingHearts = true
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            if (item.mediaId != songId || item.isStarred == starred) continue
            // Updates metadata in place; playback is not interrupted.
            player.replaceMediaItem(index, item.withStarred(starred))
            changed = true
        }
        changingHearts = false
        return changed
    }

    /** The kept queue stays gone: [restoreReplaced] no longer brings it back. */
    fun dropReplaced() {
        replaced = null
    }

    /**
     * Undo of an Instant mix or [stopAndClear]: brings back the queue it replaced or cleared, which
     * is numbered [number] ([replacedQueue]), at the same song and position, with its repeat mode and
     * source, paused. Not a play intent: it was the user's own queue, so it is not narrowed offline.
     * False if that queue is no longer kept ([replacedQueuesGone]).
     */
    fun restoreReplaced(number: Int): Boolean {
        val queue = replaced?.takeIf { number == replacedQueue } ?: return false
        replaced = null
        player.pause()
        player.setQueueSource(queue.source)
        player.setMediaItems(queue.items, queue.index, queue.positionMs)
        player.repeatMode = queue.repeatMode
        return true
    }

    private fun currentQueue(): Replaced? {
        if (player.mediaItemCount == 0) return null
        return Replaced(
            items = List(player.mediaItemCount) { player.getMediaItemAt(it) },
            index = player.currentMediaItemIndex,
            positionMs = player.currentPosition,
            repeatMode = player.repeatMode,
            source = player.queueSource.value,
        )
    }

    /**
     * [items] as they may be queued now: narrowed offline, shuffled with [shuffle], each with its
     * playable URI. [startIndex] and [startPositionMs] carry through (including Media3's "unset"
     * values) unless the start song was left out, in which case the new start begins at 0. Null if
     * none of [items] can play. No items is Media3's own request: a set of nothing clears the queue
     * and an add of nothing changes nothing, so they pass through.
     */
    suspend fun playable(
        items: List<MediaItem>,
        startIndex: Int = 0,
        startPositionMs: Long = 0,
        shuffle: Boolean = false,
    ): MediaItemsWithStartPosition? {
        if (items.isEmpty()) return MediaItemsWithStartPosition(emptyList(), startIndex, startPositionMs)
        val downloaded = offline()?.songIds
        val kept = items.withIndex().filter { downloaded == null || it.value.mediaId in downloaded }
        if (kept.isEmpty()) return null
        val songs = kept.map { it.value.withPlayableUri() }
        if (shuffle) return MediaItemsWithStartPosition(songs.shuffled(random), 0, 0)
        if (startIndex == C.INDEX_UNSET) return MediaItemsWithStartPosition(songs, C.INDEX_UNSET, startPositionMs)
        // A start past the end is the last song online; offline its songs may be gone, so the first.
        val start = kept.indexOfFirst { it.index >= startIndex }.takeIf { it >= 0 }
            ?: if (downloaded == null) kept.lastIndex else 0
        val position = if (kept[start].index == startIndex) startPositionMs else 0
        return MediaItemsWithStartPosition(songs, start, position)
    }

    /**
     * Puts back [item], which the user just removed, at queue position [index] (the end if the queue
     * is shorter now). Not a play intent: it was the user's own queue, so it is not narrowed offline.
     */
    fun putBack(item: MediaItem, index: Int) =
        player.addMediaItem(index.coerceAtMost(player.mediaItemCount), item.withPlayableUri())

    /**
     * Puts [items], which must be playable, into the queue at [placement]; a replaced queue starts
     * at [startIndex], plays, and takes [source] as its source. Returns the queue position of the
     * first item.
     */
    fun place(
        items: List<MediaItem>,
        placement: QueuePlacement,
        startIndex: Int = 0,
        source: QueueSource = QueueSource.Unknown,
    ): Int = when {
        placement == QueuePlacement.Replace -> {
            // Before the new queue, so its timeline change already reports the new source.
            player.setQueueSource(source)
            player.setMediaItems(items, startIndex, 0)
            player.prepare()
            player.play()
            0
        }

        player.mediaItemCount == 0 -> {
            player.setMediaItems(items)
            player.prepare()
            0
        }

        placement == QueuePlacement.Next -> {
            val first = player.currentMediaItemIndex + 1
            player.addMediaItems(first, items)
            first
        }

        else -> {
            val first = player.mediaItemCount
            player.addMediaItems(items)
            first
        }
    }
}
