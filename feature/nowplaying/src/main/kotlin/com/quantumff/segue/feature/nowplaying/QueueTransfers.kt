package com.quantumff.segue.feature.nowplaying

import androidx.compose.runtime.Immutable
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.RemotePlayQueue
import com.quantumff.segue.core.playback.QueueControls
import com.quantumff.segue.core.playback.sync.QueueSyncEngine.Companion.deviceName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** "Load queue from server" over a queue with songs: replace it with [songCount] songs saved by [deviceName]? */
@Immutable
data class QueueLoadOffer(val songCount: Int, val deviceName: String)

/**
 * The ⋮ menu's "Save queue to server" and "Load queue from server" (DESIGN.md §4.8): the server's saved
 * queue, by hand, whatever the queue sync setting. They run one after another, and each says how it went.
 *
 * @param hasQueue whether there is a queue here to replace, which asks first.
 */
internal class QueueTransfers(
    private val controls: QueueControls,
    private val snackbars: Snackbars,
    private val scope: CoroutineScope,
    private val hasQueue: () -> Boolean,
) {
    private val fetched = MutableStateFlow<RemotePlayQueue?>(null)
    private val oneAtATime = Mutex()
    private var loading: Job? = null

    /** Set while a fetched queue waits for [confirmLoad] or [cancelLoad]. */
    val offer: Flow<QueueLoadOffer?> = fetched.map { it?.let { QueueLoadOffer(it.songs.size, it.deviceName) } }

    fun save() {
        run {
            try {
                if (controls.uploadQueue()) SAVED else SAVE_FAILED
            } catch (_: RemoteException) {
                SAVE_FAILED
            }
        }
    }

    /**
     * Fetches the server's saved queue. It replaces an empty queue at once; a queue with songs asks first.
     * Does nothing while a fetch is on its way, whose answer a second one would only ask for again.
     */
    fun load() {
        if (loading?.isActive == true) return
        loading = run { fetch() }
    }

    private suspend fun fetch(): SnackbarText? {
        val queue = try {
            controls.fetchRemoteQueue()
        } catch (_: RemoteException) {
            return LOAD_FAILED
        }
        return when {
            queue == null -> NONE_SAVED

            hasQueue() -> {
                fetched.value = queue
                null
            }

            else -> adopt(queue)
        }
    }

    fun confirmLoad() {
        val queue = fetched.value ?: return
        fetched.value = null
        run { adopt(queue) }
    }

    fun cancelLoad() {
        fetched.value = null
    }

    private suspend fun adopt(queue: RemotePlayQueue): SnackbarText = if (controls.adoptDownloadedQueue(queue)) {
        SnackbarText.plural(R.plurals.feature_nowplaying_queue_loaded, queue.songs.size, queue.songs.size)
    } else {
        LOAD_FAILED
    }

    /** Runs [transfer] once those before it are done, then shows its message, if any. */
    private fun run(transfer: suspend () -> SnackbarText?): Job =
        scope.launch { oneAtATime.withLock { transfer() }?.let { snackbars.post(it) } }

    private companion object {
        val SAVED = SnackbarText.of(R.string.feature_nowplaying_queue_saved_to_server)
        val SAVE_FAILED = SnackbarText.of(R.string.feature_nowplaying_queue_save_to_server_failed)
        val NONE_SAVED = SnackbarText.of(R.string.feature_nowplaying_queue_none_on_server)
        val LOAD_FAILED = SnackbarText.of(R.string.feature_nowplaying_queue_load_failed)
    }
}
