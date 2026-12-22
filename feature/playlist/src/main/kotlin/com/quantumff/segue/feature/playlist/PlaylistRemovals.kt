package com.quantumff.segue.feature.playlist

import com.quantumff.segue.core.common.ApplicationScope
import com.quantumff.segue.core.data.remoteOutcome
import com.quantumff.segue.core.data.repository.PlaylistRepository
import com.quantumff.segue.core.data.snackbar.SnackbarAction
import com.quantumff.segue.core.data.snackbar.SnackbarSlot
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.Song
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Songs removed from playlists by "Remove from playlist" (DESIGN.md §4.5), in a song's ⋮ or for a
 * whole multi-selection. A removal hides its rows at once and posts "Removed <title>", or "Removed 3
 * songs", with one Undo to the app's [Snackbars]. The server
 * write waits until that snackbar is dismissed or times out; Undo cancels it, so nothing reaches
 * the server. The write runs in the app's scope, so it still goes out after the playlist screen
 * has closed. As with the queue (DESIGN.md §4.8), a newer removal takes the earlier one's
 * snackbar down, which writes it.
 *
 * Subsonic removes songs by position, and positions shift as songs are removed. So a removal is
 * held as which copies of which songs they are ([SongCopy]), and only turned into positions
 * against the saved order when its write runs. Writes, and the other changes passed to
 * [afterRemovals], run one at a time in the order they were started.
 */
@Singleton
class PlaylistRemovals @Inject constructor(
    private val repository: PlaylistRepository,
    private val snackbars: Snackbars,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val removals = MutableStateFlow<List<Removal>>(emptyList())
    private val writes = Mutex()
    private val ids = AtomicLong()

    /** The removal whose Undo is showing. */
    private val undo = SnackbarSlot<Removal>(snackbars)

    /** [playlistId]'s saved order, without the songs removed from it that are not written yet. */
    fun entries(playlistId: String): Flow<ImmutableList<PlaylistEntry>> =
        combine(repository.playlistSongs(playlistId), removals) { songs, all ->
            val removals = all.filter { it.playlistId == playlistId }
            songs.toEntries().filterNot { entry -> removals.any { it.hides(entry, songs) } }.toImmutableList()
        }

    /** Removes [entries], one or more, from [playlistId]'s saved order in one write, once their Undo is gone. */
    fun remove(playlistId: String, entries: List<PlaylistEntry>) {
        val removal = Removal(ids.incrementAndGet(), playlistId, entries.map { SongCopy(it.song.id, it.copy) })
        removals.update { it + removal }
        undo.post(
            entries.singleOrNull()?.let { SnackbarText.of(R.string.feature_playlist_removed, it.song.title) }
                ?: SnackbarText.plural(R.plurals.feature_playlist_removed_songs, entries.size, entries.size),
            SnackbarAction.undo(onDismiss = { write(removal.id) }) { drop(removal) },
            about = removal,
        )
    }

    /** Starts writing [playlistId]'s pending removal now, taking its Undo away; as when editing starts. */
    fun flush(playlistId: String) = undo.takeDown { it.playlistId == playlistId }

    /**
     * Runs [block], another change to [playlistId] such as saving an edit or deleting it, once its
     * removals are written, so they still find their songs.
     */
    suspend fun <T> afterRemovals(playlistId: String, block: suspend () -> T): T {
        flush(playlistId)
        return writes.withLock { block() }
    }

    /**
     * Writes removal [id], turning it into positions in the saved order as it is now. Undispatched,
     * so it queues for [writes] before the caller's next change does.
     */
    private fun write(id: Long) = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        writes.withLock {
            val removal = removals.value.firstOrNull { it.id == id } ?: return@withLock
            val songs = repository.playlistSongs(removal.playlistId).first()
            val songIds = songs.map { it.id }
            val positions = removal.songs.map { it.positionIn(songIds) }.filter { it >= 0 }
            if (positions.isEmpty()) {
                drop(removal)
                return@withLock
            }
            if (remoteOutcome { repository.removeSongs(removal.playlistId, positions) }.isFailure) {
                drop(removal)
                snackbars.post(SnackbarText.of(R.string.feature_playlist_error_generic))
                return@withLock
            }
            written(removal, songsBefore = songIds)
        }
        delay(SETTLE_MS)
        removals.value.firstOrNull { it.id == id }?.let(::drop)
    }

    private fun drop(removal: Removal) = removals.update { all -> all.filterNot { it.id == removal.id } }

    /**
     * [removal] reached the server, and the saved order no longer has it, or soon will not: its
     * songs' later copies move up. It keeps hiding its rows until the saved order catches up, for at
     * most [SETTLE_MS].
     */
    private fun written(removal: Removal, songsBefore: List<String>) = removals.update { all ->
        all.map {
            when {
                it.id == removal.id -> it.copy(songsBefore = songsBefore)

                it.playlistId == removal.playlistId -> it.copy(
                    songs = it.songs.map { s ->
                        s.afterRemovalOf(removal.songs)
                    },
                )

                else -> it
            }
        }
    }

    /**
     * Rows removed together: [songs] in [playlistId]. [songsBefore] is set once they are written: the
     * saved order's song ids before.
     */
    private data class Removal(
        val id: Long,
        val playlistId: String,
        val songs: List<SongCopy>,
        val songsBefore: List<String>? = null,
    ) {
        /** Whether this hides [entry] of [saved]; once written, only until [saved] no longer lists it. */
        fun hides(entry: PlaylistEntry, saved: List<Song>): Boolean = songs.any { it.isOf(entry) } &&
            (
                songsBefore == null ||
                    saved.count { it.id == entry.song.id } == songsBefore.count { it == entry.song.id }
                )
    }

    private companion object {
        /** How long a written removal waits for the saved order to drop its song. */
        const val SETTLE_MS = 1_000L
    }
}
