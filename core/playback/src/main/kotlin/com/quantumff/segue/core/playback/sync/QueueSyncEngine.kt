package com.quantumff.segue.core.playback.sync

import com.quantumff.segue.core.common.ApplicationScope
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.repository.PlayQueueRemoteRepository
import com.quantumff.segue.core.data.repository.QueueSnapshotRepository
import com.quantumff.segue.core.data.repository.UserPreferencesRepository
import com.quantumff.segue.core.model.QueueSnapshot
import com.quantumff.segue.core.model.RemotePlayQueue
import com.quantumff.segue.core.model.RemoteQueueOffer
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A remote queue to adopt, and [undo], the local queue an automatic adoption replaces, for the
 * "Continued from <device> · Undo" snackbar. Null for "Continue from <device>", and when there was
 * no local queue.
 */
data class RemoteAdoption(val queue: RemotePlayQueue, val undo: QueueSnapshot?)

/**
 * Keeps the play queue in sync with the server and with the local Room snapshot. See
 * docs/adr/0004.
 *
 * - **Upload** is event-driven: the player reports [QueueEvent]s (track change, queue edit, pause,
 *   seek), which are debounced for [DEBOUNCE_MILLIS] and then saved in queue order.
 *   Going to the background, or the service stopping, [flush]es at once. Nothing is uploaded
 *   while playback simply runs.
 * - **Snapshot**: the same events save the queue to Room, so a cold start can
 *   restore it exactly, offline. An empty queue is saved and uploaded only through
 *   [onQueueCleared], because an empty player is also what the service looks like before it
 *   restores the snapshot.
 * - **Undo of a clear**: "Stop and clear queue" ([holdClear]) uploads nothing until its Undo window
 *   ends: with the empty queue ([settleClear]), with the queue that replaced it, or with nothing
 *   new when it was undone ([markClearUndone]). The snapshot does not wait.
 * - **Download** happens in [checkRemote] (app start and foreground). A queue saved by another
 *   client that is newer than the last server change this device accounted for becomes
 *   [remoteOffer] for the banner, or, with auto adopt on, goes to [adoptions] with the local
 *   queue it replaces, which [takeAdoptionUndo] hands back once for Undo. Play pressed outside
 *   the app asks too ([syncForResume]): with auto adopt on it plays the newer queue instead,
 *   otherwise it offers it in a notification ([notificationOffer]).
 *   Only server timestamps are compared (see [RemoteQueuePolicy]), so a skewed device clock does
 *   not matter.
 * - **Missed check**: when the server could not be reached for a check or an upload, another client's
 *   queue may be there unseen. The check is made up for before the next upload, or by [retryMissedCheck] when the
 *   network changes, and a newer queue it finds is offered and not uploaded over until the user
 *   answers.
 * - **Adoption**: an accepted offer ([acceptOffer]) or an automatic adoption is staged for the
 *   player, which takes it with [takeAdoption] ([SavedQueueLoader]). Whatever the player loads
 *   from a saved queue it reports through [markRestored] or [markAdopted]. Until then the remote queue
 *   is not accounted for and nothing is uploaded; if the player could not take it ([adoptionFailed]),
 *   that counts as a missed check, so the queue is offered again.
 * - **By hand**, from the queue screen: [uploadNow] and [fetchNow] skip the debounce, the checks
 *   and the queue sync setting, because the user asked for exactly that. A fetched queue is
 *   staged for the player like an accepted offer ([stageDownload]).
 */
@Singleton
class QueueSyncEngine @Inject constructor(
    private val remote: PlayQueueRemoteRepository,
    private val snapshots: QueueSnapshotRepository,
    private val preferences: UserPreferencesRepository,
    @ApplicationScope private val scope: CoroutineScope,
) : QueueSyncSink {
    private val uploader = DebouncedQueueWriter(scope, DEBOUNCE_MILLIS, ::upload)
    private val snapshotWriter = DebouncedQueueWriter(scope, DEBOUNCE_MILLIS, ::saveSnapshot)

    /**
     * The queue in [offer]. [declinedByPlay]: starting local playback answers it, as it was found with
     * nothing playing. [holdsUploads]: it was found by making up for a missed check, so nothing is
     * uploaded over it until it is answered.
     */
    private class Offered(val queue: RemotePlayQueue, val declinedByPlay: Boolean, val holdsUploads: Boolean)

    private val offered = AtomicReference<Offered?>(null)
    private val offer = MutableStateFlow<RemoteQueueOffer?>(null)
    private val offerToNotify = MutableStateFlow<RemoteQueueOffer?>(null)
    private val adoptionRequests = Channel<RemoteAdoption>(Channel.BUFFERED)

    /** The remote queue to put in the player next: the accepted offer or the latest automatic adoption. */
    private val pendingAdoption = AtomicReference<RemoteAdoption?>(null)

    /** The latest staged adoption until the player has its queue, or failed to take it. */
    private val adopting = AtomicReference<RemoteAdoption?>(null)

    /** The local queue an automatic adoption replaced, until undone or played over. */
    private val adoptionUndo = AtomicReference<QueueSnapshot?>(null)

    /** Seen server changes not yet confirmed in Room, so a check right after a dismiss sees it. */
    @Volatile
    private var seenInMemory: Long? = null

    /** One check at a time; an upload waits for the check in flight. */
    private val checks = Mutex()

    /** The last check or upload got no answer from the server, or the queue a check found could not be adopted. */
    @Volatile
    private var checkMissed = false

    /** A newer queue from another device, for the "Continue from <device>" banner. */
    val remoteOffer: StateFlow<RemoteQueueOffer?> = offer.asStateFlow()

    /**
     * [remoteOffer] while it was found by play pressed outside the app ([syncForResume]) or by an
     * upload making up for a missed check, for the "Continue from <device>" notification. Null once
     * the offer is gone, or the app checked again.
     */
    val notificationOffer: StateFlow<RemoteQueueOffer?> = offerToNotify.asStateFlow()

    /**
     * Remote queues adopted without asking, when the user enabled that. Each is staged for the
     * player ([takeAdoption]) before it is sent here.
     */
    val adoptions: Flow<RemoteAdoption> = adoptionRequests.receiveAsFlow()

    /** Where the Undo window of a "Stop and clear queue" is: [Clearing] until the queue is empty. */
    private enum class ClearWindow { Closed, Clearing, Open }

    /** On the player's thread. */
    private var clearWindow = ClearWindow.Closed

    override fun onQueueEvent(@Suppress("UNUSED_PARAMETER") event: QueueEvent, state: QueueState) {
        if (state.songIds.isEmpty()) return
        // Songs again after the clear: this queue ended the window, and is what gets uploaded.
        if (clearWindow == ClearWindow.Open) closeClearWindow()
        snapshotWriter.submit(state)
        uploader.submit(state)
    }

    /**
     * The user emptied a queue that had songs: clear the snapshot at once, so nothing on this device
     * (the empty widget's tap) still finds the old queue, and the server's saved queue after the
     * quiet period, or once the Undo window of [holdClear] ends.
     */
    override fun onQueueCleared() {
        if (clearWindow == ClearWindow.Clearing) clearWindow = ClearWindow.Open
        snapshotWriter.flush(CLEARED)
        uploader.submit(CLEARED)
    }

    /**
     * "Stop and clear queue" is about to stop playback and clear the queue: uploads nothing, not
     * even through [flush] or [onNetworkRestored], until the Undo window ends with [settleClear],
     * [markClearUndone] or another queue. Call on the player's thread, as for those.
     */
    internal fun holdClear() {
        clearWindow = ClearWindow.Clearing
        uploader.hold()
    }

    /** The Undo window ended with the queue still cleared: uploads that now. Nothing if none is open. */
    internal fun settleClear() {
        if (clearWindow == ClearWindow.Closed) return
        closeClearWindow()
        uploader.flush(CLEARED)
    }

    /**
     * The clear was undone, and the player holds [state] again: the snapshot saves it now, and the
     * server has it already, unless a change from before the clear never got there.
     */
    internal fun markClearUndone(state: QueueState) {
        closeClearWindow()
        snapshotWriter.flush(state)
        if (!uploader.owesFromBeforeHold) uploader.markWritten(state)
    }

    private fun closeClearWindow() {
        clearWindow = ClearWindow.Closed
        uploader.release()
    }

    /**
     * Saves and uploads now instead of after the quiet period: the app left the foreground, or the
     * service is going away. [state] is the current queue, or null to flush the latest event's.
     */
    fun flush(state: QueueState?) {
        if (state != null && state.songIds.isEmpty()) return
        snapshotWriter.flush(state)
        uploader.flush(state)
    }

    /**
     * Local playback started: the banner goes (DESIGN.md §4.8), and the offered queue counts as
     * declined. This device's next upload replaces it on the server anyway. The notification's
     * offer stays, and so does one found late while playing: the local queue was already playing
     * then, so playing on declines nothing.
     */
    override fun onLocalPlaybackStarted() {
        offered.get()?.takeIf { it.declinedByPlay }?.let { clearOffer(it.queue) }
        // Playing on means keeping the adopted queue: Undo no longer applies.
        adoptionUndo.set(null)
    }

    /**
     * The network came back (or offline mode was turned off): upload the queue now if a save
     * failed while offline. [state] is the current queue, or null for the latest event's.
     */
    fun onNetworkRestored(state: QueueState?) {
        if (state != null && state.songIds.isEmpty()) return
        uploader.flush(state)
    }

    /**
     * Fetches the server's queue and decides whether to offer or adopt it. Without an answer from the
     * server it only remembers that the check was missed.
     */
    suspend fun checkRemote(isPlayingLocally: Boolean) = checks.withLock { check(isPlayingLocally) }

    /**
     * The network changed while the app is showing, such as a VPN that leads to the server coming up:
     * [checkRemote] if the last check was missed. [isPlayingLocally] is asked in the caller's context,
     * once a check in flight is done: that one can take until it times out.
     */
    suspend fun retryMissedCheck(isPlayingLocally: () -> Boolean) = checks.withLock {
        if (checkMissed) check(isPlayingLocally())
    }

    private suspend fun check(isPlayingLocally: Boolean) {
        val prefs = preferences.preferences.first()
        if (!prefs.queueSyncEnabled) return
        val (queue, decision, late) =
            fetchDecision(prefs.adoptRemoteQueueAutomatically, isPlayingLocally) ?: return
        when (decision) {
            // The app shows it as the banner, so the notification goes.
            RemoteQueueDecision.Offer -> showOffer(
                checkNotNull(queue),
                inNotification = false,
                // Found again after a pause, it is still the offer that playing on did not decline.
                declinedByPlay = !(late && (isPlayingLocally || offered.get()?.declinedByPlay == false)),
                holdsUploads = late,
            )

            RemoteQueueDecision.Adopt -> {
                // The snapshot is the local queue: it is flushed when the app leaves the foreground.
                val previous = snapshots.snapshot.first()?.takeIf { it.songIds.isNotEmpty() }
                adoptionRequests.send(stageAutomaticAdoption(checkNotNull(queue), undo = previous))
            }

            is RemoteQueueDecision.Ignore -> {
                val unanswered = offered.get()?.queue?.takeIf { offerToNotify.value != null }
                if (unanswered != null && decision.reason == RemoteQueueDecision.IgnoreReason.OwnSave) {
                    // Playing on since the notification saved this device's queue over it, but the
                    // user has not answered yet: the banner asks instead.
                    markSeen(RemoteQueuePolicy.seenKey(checkNotNull(queue)))
                    showOffer(unanswered, inNotification = false, declinedByPlay = true, holdsUploads = false)
                } else {
                    ignore(queue, decision)
                }
            }
        }
    }

    /**
     * Play was pressed outside the app (notification, widget, Bluetooth), where the banner cannot
     * show. Call before playing.
     * - With auto adopt on, a newer queue from another client is staged for the player
     *   ([takeAdoption]) to play instead of the local one; true if one was. It plays at once, so
     *   there is nothing to undo. Waits at most [RESUME_CHECK_TIMEOUT_MILLIS] for the server.
     * - Otherwise false at once, so the local queue plays without waiting. If [canNotify] and the
     *   notification offer is on, the server is asked meanwhile, and a newer queue becomes
     *   [remoteOffer] and [notificationOffer].
     */
    suspend fun syncForResume(canNotify: Boolean): Boolean {
        val prefs = preferences.preferences.first()
        if (!prefs.queueSyncEnabled) return false
        if (!prefs.adoptRemoteQueueAutomatically) {
            // An offer already in the notification stays until acted on: no need to ask again.
            val ask = canNotify && prefs.offerRemoteQueueInNotification && offerToNotify.value == null
            if (ask) scope.launch { offerInNotification() }
            return false
        }
        val (queue, decision) = withTimeoutOrNull(RESUME_CHECK_TIMEOUT_MILLIS) {
            checks.withLock { fetchDecision(autoAdopt = true, isPlayingLocally = false) }
        } ?: return false
        when (decision) {
            RemoteQueueDecision.Adopt -> {
                stageAutomaticAdoption(checkNotNull(queue), undo = null)
                return true
            }

            is RemoteQueueDecision.Ignore -> ignore(queue, decision)

            RemoteQueueDecision.Offer -> Unit // Auto adopt takes any queue that is not playing here.
        }
        return false
    }

    /** Play was pressed outside the app while offline, without asking the server: that counts as a missed check. */
    internal fun putOffCheck() {
        checkMissed = true
    }

    /** The local queue is playing by now, so a newer queue can only be offered. */
    private suspend fun offerInNotification() = checks.withLock {
        val (queue, decision, late) = fetchDecision(autoAdopt = false, isPlayingLocally = true) ?: return@withLock
        when (decision) {
            RemoteQueueDecision.Offer ->
                showOffer(checkNotNull(queue), inNotification = true, declinedByPlay = false, holdsUploads = late)

            is RemoteQueueDecision.Ignore -> ignore(queue, decision)

            RemoteQueueDecision.Adopt -> Unit // Not without auto adopt.
        }
    }

    /**
     * Whether an upload may replace the server's queue. After a missed check this asks the server
     * first, and offers another client's newer queue instead. That never adopts: the local queue
     * has been in use since. False while such an offer is unanswered, while a queue is being
     * adopted, and while the server still cannot be reached.
     */
    private suspend fun mayUpload(offerInNotification: Boolean): Boolean = checks.withLock {
        if (checkMissed) {
            val (queue, decision) = fetchDecision(autoAdopt = false, isPlayingLocally = true) ?: return@withLock false
            when (decision) {
                RemoteQueueDecision.Offer -> showOffer(
                    checkNotNull(queue),
                    inNotification = offerInNotification,
                    declinedByPlay = false,
                    holdsUploads = true,
                )

                is RemoteQueueDecision.Ignore -> markAccountedFor(queue, decision)

                RemoteQueueDecision.Adopt -> Unit // Not without auto adopt.
            }
        }
        offered.get()?.holdsUploads != true && adopting.get() == null
    }

    /** The server's queue and what to do with it. [late]: found after a missed check, or still held since one. */
    private data class RemoteCheck(val queue: RemotePlayQueue?, val decision: RemoteQueueDecision, val late: Boolean)

    /**
     * Null when the server cannot be reached; the check then counts as missed, as when cancelled. Null
     * too while a queue is being adopted, which answers the check. Call in [checks].
     */
    private suspend fun fetchDecision(autoAdopt: Boolean, isPlayingLocally: Boolean): RemoteCheck? {
        if (adopting.get() != null) return null
        val late = checkMissed || offered.get()?.holdsUploads == true
        checkMissed = true
        val (queue, ownName, seen) = try {
            Triple(remote.fetch(), remote.deviceClientName(), maxOrNull(snapshots.seenRemoteChange(), seenInMemory))
        } catch (_: RemoteException) {
            return null
        }
        val decision = RemoteQueuePolicy.decide(
            remote = queue,
            local = snapshots.snapshot.first(),
            ownClientName = ownName,
            autoAdopt = autoAdopt,
            isPlayingLocally = isPlayingLocally,
            seen = seen,
        )
        checkMissed = false
        return RemoteCheck(queue, decision, late)
    }

    /** Stages [adopted] for the player ([takeAdoption]), with [undo] for the snackbar's Undo. */
    private fun stageAutomaticAdoption(adopted: RemotePlayQueue, undo: QueueSnapshot?): RemoteAdoption {
        adoptionUndo.set(undo)
        return stage(RemoteAdoption(adopted, undo))
    }

    /** Hands [adoption] to the player, instead of an offer. Staged first, so that no upload slips in between. */
    private fun stage(adoption: RemoteAdoption): RemoteAdoption {
        adopting.set(adoption)
        pendingAdoption.set(adoption)
        withdrawOffer()
        return adoption
    }

    private suspend fun ignore(queue: RemotePlayQueue?, decision: RemoteQueueDecision.Ignore) {
        markAccountedFor(queue, decision)
        withdrawOffer()
    }

    /** Our own save, or the queue we already have: the server state is accounted for. */
    private suspend fun markAccountedFor(queue: RemotePlayQueue?, decision: RemoteQueueDecision.Ignore) {
        val accountedFor = decision.reason == RemoteQueueDecision.IgnoreReason.OwnSave ||
            decision.reason == RemoteQueueDecision.IgnoreReason.SameQueue
        if (accountedFor) markSeen(RemoteQueuePolicy.seenKey(checkNotNull(queue)))
    }

    private fun showOffer(
        queue: RemotePlayQueue,
        inNotification: Boolean,
        declinedByPlay: Boolean,
        holdsUploads: Boolean,
    ) {
        val current = queue.songs.getOrNull(queue.currentIndex)
        val shown = RemoteQueueOffer(
            deviceName = queue.deviceName,
            trackCount = queue.songs.size,
            currentTitle = current?.title,
            positionMillis = queue.positionMillis,
            changedAt = queue.changedAt,
            currentArtist = current?.artist,
        )
        offered.set(Offered(queue, declinedByPlay, holdsUploads))
        offer.value = shown
        offerToNotify.value = shown.takeIf { inNotification }
    }

    private fun withdrawOffer() {
        offered.set(null)
        offer.value = null
        offerToNotify.value = null
    }

    /**
     * "Continue from <device>": stages the offered queue, the one the banner shows now, for the
     * player ([takeAdoption]), and returns it. Null if there is none.
     */
    fun acceptOffer(): RemoteAdoption? {
        val queue = offered.get()?.queue ?: return null
        return stage(RemoteAdoption(queue, undo = null))
    }

    /** The remote queue staged for the player to adopt, once; null if none. */
    internal fun takeAdoption(): RemoteAdoption? = pendingAdoption.getAndSet(null)

    /**
     * [adoption] never reached the player (asking the service failed): it is no longer staged, and
     * [adoptionFailed]. Once the player took it ([takeAdoption]) this does nothing; the player
     * reports how it went itself.
     */
    internal fun abandonAdoption(adoption: RemoteAdoption) {
        if (pendingAdoption.compareAndSet(adoption, null)) adoptionFailed(adoption)
    }

    /**
     * The player did not get [adoption]'s queue. Nothing was replaced, so an automatic one has nothing
     * to undo, and the queue is still only on the server: the next check offers it again.
     */
    internal fun adoptionFailed(adoption: RemoteAdoption) {
        if (adoption.undo != null) adoptionUndo.compareAndSet(adoption.undo, null)
        checkMissed = true
        adopting.compareAndSet(adoption, null)
    }

    /** The local queue the last automatic adoption replaced, to restore it; null if none. Only once. */
    internal fun takeAdoptionUndo(): QueueSnapshot? = adoptionUndo.getAndSet(null)

    /** Keeps the local queue. The dismissed save is remembered, so it stays dismissed after a restart too. */
    fun dismissOffer() {
        offered.get()?.let { clearOffer(it.queue) }
    }

    /**
     * "Save queue to server": saves [state] to the server now, after an upload in flight, whatever the
     * queue sync setting. The server then holds this device's queue, so an offered queue counts
     * as declined. Call from the player's thread. Throws RemoteException.
     */
    suspend fun uploadNow(state: QueueState) {
        uploader.writeNow(state) { remote.save(it.songIds, it.currentIndex, it.positionMillis) }
        offered.get()?.let { clearOffer(it.queue) }
    }

    /**
     * "Load queue from server": the queue saved on the server, whoever saved it and whatever the queue
     * sync setting; null when nothing is saved. Throws RemoteException.
     */
    suspend fun fetchNow(): RemotePlayQueue? = remote.fetch()?.takeIf { it.songs.isNotEmpty() }

    /** Stages [queue] from [fetchNow] for the player ([takeAdoption]), with nothing to undo. */
    internal fun stageDownload(queue: RemotePlayQueue): RemoteAdoption = stage(RemoteAdoption(queue, undo = null))

    /** The player was restored from the local snapshot: that state is already saved everywhere. */
    internal fun markRestored(state: QueueState) {
        snapshotWriter.markWritten(state)
        uploader.markWritten(state)
    }

    /**
     * The player holds [adoption]'s queue as [state]: do not upload it straight back, and do not offer
     * it again. The snapshot still saves it.
     */
    internal fun markAdopted(adoption: RemoteAdoption, state: QueueState) {
        uploader.markWritten(state)
        clearOffer(handled = adoption.queue)
        adopting.compareAndSet(adoption, null)
    }

    private fun clearOffer(handled: RemotePlayQueue) {
        withdrawOffer()
        val key = RemoteQueuePolicy.seenKey(handled)
        seenInMemory = maxOrNull(seenInMemory, key)
        scope.launch { markSeen(key) }
    }

    private suspend fun markSeen(changedAt: Long) {
        seenInMemory = maxOrNull(seenInMemory, changedAt)
        try {
            snapshots.markRemoteChangeSeen(changedAt)
        } catch (_: RemoteException) {
            // Signed out: there is no server to file it under.
        }
    }

    private suspend fun upload(state: QueueState): Boolean {
        val prefs = preferences.preferences.first()
        if (!prefs.queueSyncEnabled || !mayUpload(prefs.offerRemoteQueueInNotification)) return false
        return try {
            remote.save(state.songIds, state.currentIndex, state.positionMillis)
            true
        } catch (_: RemoteException.Unreachable) {
            // By the time the server is back, another client may have saved a queue there.
            checkMissed = true
            false
        } catch (_: RemoteException) {
            false
        }
    }

    private suspend fun saveSnapshot(state: QueueState): Boolean = try {
        snapshots.save(state.songIds, state.currentIndex, state.positionMillis, state.source)
        true
    } catch (_: RemoteException) {
        false // Signed out: there is no server to file the snapshot under.
    }

    private fun maxOrNull(a: Long?, b: Long?): Long? = listOfNotNull(a, b).maxOrNull()

    companion object {
        const val DEBOUNCE_MILLIS = 2_000L

        private val CLEARED = QueueState(emptyList(), currentIndex = -1, positionMillis = 0)

        /** How long play pressed outside the app waits for the server's queue before playing on. */
        const val RESUME_CHECK_TIMEOUT_MILLIS = 2_000L
        private const val UNKNOWN_DEVICE = "another device"

        /** The client that saved the queue, for "Continue from <device>". */
        val RemotePlayQueue.deviceName: String get() = changedBy ?: UNKNOWN_DEVICE
    }
}
