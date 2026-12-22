package com.quantumff.segue.core.playback.service

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.quantumff.segue.core.data.repository.StarRatingRepository
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.MediaKind
import com.quantumff.segue.core.playback.R
import com.quantumff.segue.core.playback.media.isStarred
import com.quantumff.segue.core.playback.media.withStarred
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The session's favorite (heart) button: stars or unstars the current song, or another queued song
 * (a queue row's ⋮ menu). [favorite] only ever stars, for a double-tap on the Now Playing art. The
 * heart changes at once, on every queue item of that song, without interrupting playback. If the
 * server call fails, [StarRatingRepository] rolls Room back, and once the song's last toggle has an answer the hearts
 * show what the server last accepted, and a snackbar says so if that is not what was asked for.
 *
 * Call [toggle] and [favorite] on the player's thread.
 */
class FavoriteToggle(
    private val player: Player,
    /** Holds a replaced or cleared queue while Undo can bring it back; its hearts change too. */
    private val editor: QueueEditor,
    private val starRatings: StarRatingRepository,
    /** Says when a change could not be saved, whichever control made it. */
    private val snackbars: Snackbars,
    /** Runs the server call; it outlives the service, so a toggle just before the service stops still lands. */
    private val callScope: CoroutineScope,
    /** The player's thread, for putting the hearts back; cancelled with the player. */
    private val playerScope: CoroutineScope,
    /** A heart changed: refresh the session's buttons. */
    private val onChanged: () -> Unit,
) {
    /**
     * A song's changes still waiting for the server: the latest one, what it asked for and its
     * [call], and the state the server last accepted.
     */
    private class Changes(var accepted: Boolean) {
        var latest = 0
        var starred = false
        var call: Job? = null
    }

    /** Per song with a server call on its way. Player's thread only, like [count]. */
    private val waiting = HashMap<String, Changes>()
    private var count = 0

    /** Toggles the queued song [songId], or the current song when null. Does nothing if it is not queued. */
    fun toggle(songId: String? = null) {
        val item = (if (songId == null) player.currentMediaItem else queuedItem(songId)) ?: return
        change(item, starred = !item.isStarred)
    }

    /**
     * Stars the queued song [songId]. A favorite stays one, so this never undoes the heart button or
     * an earlier call. Goes to [StarRatingRepository] even when the heart is filled, as the song may
     * have been unfavorited on another screen since; for one that is still a favorite that does
     * nothing. Does nothing if it is not queued, or a star is already on its way.
     */
    fun favorite(songId: String) {
        val item = queuedItem(songId) ?: return
        if (waiting[songId]?.starred != true) change(item, starred = true)
    }

    private fun change(item: MediaItem, starred: Boolean) {
        val id = item.mediaId
        val change = ++count
        // Not the item's own heart, which may be out of date: a star only fails for a song that was
        // not a favorite.
        val changes = waiting.getOrPut(id) { Changes(accepted = !starred) }
        changes.latest = change
        changes.starred = starred
        show(id, starred)
        onChanged()
        // One call at a time per song, so the server ends with the last change.
        val previous = changes.call
        changes.call = callScope.launch {
            previous?.join()
            val succeeded = try {
                starRatings.setStarred(MediaKind.Song, id, starred)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // Signed out or the server refused.
                false
            }
            playerScope.launch { answered(id, change, starred, succeeded) }
        }
    }

    private fun queuedItem(songId: String) =
        (0 until player.mediaItemCount).asSequence().map(player::getMediaItemAt).firstOrNull { it.mediaId == songId }

    /**
     * The server answered [change] of [songId]. Once the song's latest change is answered its hearts
     * show what the server last accepted: a failed call does not just flip the heart back, since a
     * quick star and unstar that both fail would then end starred.
     */
    private fun answered(songId: String, change: Int, starred: Boolean, succeeded: Boolean) {
        val changes = waiting[songId] ?: return
        if (succeeded) changes.accepted = starred
        if (change != changes.latest) return // A later change is on its way; its answer settles the hearts.
        waiting.remove(songId)
        if (show(songId, changes.accepted)) onChanged()
        if (changes.accepted != starred) snackbars.post(SnackbarText.of(R.string.playback_favorite_failed))
    }

    /**
     * Shows [songId] as [starred] on every queue item of it, and in the queue kept for Undo. True if
     * any item in the player changed.
     */
    private fun show(songId: String, starred: Boolean): Boolean {
        editor.updateReplaced(songId) { it.withStarred(starred) }
        var changed = false
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            if (item.mediaId != songId || item.isStarred == starred) continue
            // Updates metadata in place; playback is not interrupted.
            player.replaceMediaItem(index, item.withStarred(starred))
            changed = true
        }
        return changed
    }
}
