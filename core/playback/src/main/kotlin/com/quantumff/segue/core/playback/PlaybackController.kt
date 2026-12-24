package com.quantumff.segue.core.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import com.quantumff.segue.core.data.play.PlayerStateSource
import com.quantumff.segue.core.data.play.PlayerTransport
import com.quantumff.segue.core.data.repository.ArtistRepository
import com.quantumff.segue.core.model.AlbumPlayRequest
import com.quantumff.segue.core.model.AutoAdoption
import com.quantumff.segue.core.model.PlayerUiState
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.RemotePlayQueue
import com.quantumff.segue.core.model.RepeatMode
import com.quantumff.segue.core.model.SleepTimer
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.playback.browse.await
import com.quantumff.segue.core.playback.media.toMediaItem
import com.quantumff.segue.core.playback.mix.InstantMix
import com.quantumff.segue.core.playback.mix.InstantMixStart
import com.quantumff.segue.core.playback.service.SegueSessionCommands
import com.quantumff.segue.core.playback.sync.QueueState
import com.quantumff.segue.core.playback.sync.QueueSyncEngine
import com.quantumff.segue.core.playback.sync.QueueSyncEngine.Companion.deviceName
import com.quantumff.segue.core.playback.sync.RemoteAdoption
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.ExecutionException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The one way features control playback. Wraps a Media3 [MediaController] to
 * [SeguePlaybackService], connected on first use. It is also the [PlayerStateSource] screens read
 * player state from, and the [PlayerTransport] pages pause and resume the queue with.
 *
 * Commands return at once and run on the main thread, where MediaController lives. Queue-editing
 * commands take queue positions ([com.quantumff.segue.core.model.QueueItem.timelineIndex]). The
 * queue order is the play order: Segue shuffles only when songs are queued, never a running queue.
 * Play intents ([queue], [playAlbums], [playInstantMix]) suspend until the service answers whether
 * it queued anything.
 */
@Singleton
class PlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val queueSync: QueueSyncEngine,
    private val artists: ArtistRepository,
    @Dispatcher(SegueDispatchers.Main) private val mainDispatcher: CoroutineDispatcher,
) : PlayerStateSource,
    PlayerTransport,
    QueueControls,
    FavoriteControls {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val sessionExtras = MutableStateFlow(Bundle.EMPTY)
    private var controllerFuture: ListenableFuture<MediaController>? = null

    /** The connected controller, or null while disconnected (for example after the service stopped). */
    private val connected = MutableStateFlow<MediaController?>(null)
    private val projection = PlayerUiStateProjection()

    private var lastRemoval: SegueSessionCommands.Removed? = null

    /** The number of the queue the last Instant mix replaced (QueueEditor.replacedQueue), 0 if none. */
    private val replacedQueue = MutableStateFlow(0)

    /**
     * Whether [undoInstantMix] still has a queue to bring back: false once the queue changes after
     * the Instant mix, or the service goes.
     */
    val canUndoInstantMix: Flow<Boolean> = combine(replacedQueue, sessionExtras) { replaced, extras ->
        replaced > SegueSessionCommands.replacedQueuesGone(extras)
    }

    /** The queue [stopAndClearQueue] last cleared, until [endClearUndo]. Its Undo may have ended before. */
    private var lastCleared: ClearedQueue? = null

    private val autoAdoptionEvents = Channel<AutoAdoption>(Channel.BUFFERED)

    /** Each automatic adoption of another device's queue, for the "Continued from" snackbar. */
    val autoAdoptions: Flow<AutoAdoption> = autoAdoptionEvents.receiveAsFlow()

    private val continueFailureEvents = Channel<Unit>(Channel.BUFFERED)

    /** Each "Continue from <device>" ([adoptRemoteQueue]) that adopted nothing, for a snackbar. */
    val continueFailures: Flow<Unit> = continueFailureEvents.receiveAsFlow()

    /**
     * Player state as of the last player event: [PlayerUiState.positionMillis] does not tick.
     * Observing it connects to the service. While disconnected it is empty; the next command
     * reconnects.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    override val state: StateFlow<PlayerUiState> = flow {
        try {
            controller()
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            Log.w(TAG, "Could not connect to the playback service", e)
        }
        emitAll(
            connected.flatMapLatest { controller ->
                if (controller == null) {
                    flowOf(PlayerUiState())
                } else {
                    controller.events()
                        .combine(sessionExtras) { _, extras -> projection.project(controller, extras) }
                }
            },
        )
    }
        .combine(queueSync.remoteOffer) { player, offer -> player.copy(remoteQueue = offer) }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), PlayerUiState())

    /**
     * [state] plus a position that updates as each second of the song begins, while someone observes
     * and music plays (the battery rule: the ticker runs only for a visible position, and only as
     * often as the time it shows changes).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    override val tickingState: StateFlow<PlayerUiState> = state
        .flatMapLatest { snapshot ->
            val controller = connected.value
            if (snapshot.isPlaying && controller != null) ticking(controller, snapshot) else flowOf(snapshot)
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), PlayerUiState())

    // --- Queue -------------------------------------------------------------------------------------

    /**
     * Queues [songs] at [placement]. Replacing the queue plays them: in order from [startIndex], or
     * with [shuffle] in a fresh shuffled order from its first song. The service queues them
     * ([com.quantumff.segue.core.playback.service.QueueEditor]): shuffled only now, never as a
     * running queue, and offline only the downloaded songs. Replacing the queue makes [source] the
     * queue source. Returns how many songs were queued: 0 if there is nothing to play.
     */
    suspend fun queue(
        songs: List<Song>,
        placement: QueuePlacement,
        startIndex: Int,
        shuffle: Boolean,
        source: QueueSource = QueueSource.Unknown,
    ): Int {
        val items = songs.map { it.toMediaItem() }
        val request = SegueSessionCommands.QueueSongs(items, placement, startIndex, shuffle, source)
        return sendQueueing(SegueSessionCommands.QUEUE_SONGS, SegueSessionCommands.queueSongsArgs(request))
    }

    /** Moves the item at queue position [from] to position [to]. */
    override fun move(from: Int, to: Int) = command { controller -> controller.moveMediaItem(from, to) }

    /** Removes the item at [timelineIndex]. [undoRemove] puts the last removed item back. */
    override fun remove(timelineIndex: Int) = command { controller ->
        if (timelineIndex !in 0 until controller.mediaItemCount) return@command
        lastRemoval = SegueSessionCommands.Removed(controller.getMediaItemAt(timelineIndex), timelineIndex)
        controller.removeMediaItem(timelineIndex)
    }

    /**
     * Puts the last removed item back where it was. It was the user's own queue, so unlike a play
     * intent (an add, which the service narrows offline) it comes back even if not downloaded. If the
     * service does not put it back, Undo stays possible, unless something else was removed meanwhile.
     */
    override fun undoRemove() = command { controller ->
        val removal = lastRemoval ?: return@command
        // Taken now, so a second tap before the answer does not put it back twice.
        lastRemoval = null
        val putBack = try {
            controller.sendCustomCommand(
                SegueSessionCommands.command(SegueSessionCommands.UNDO_REMOVE),
                SegueSessionCommands.undoRemoveArgs(removal),
            ).await().resultCode == SessionResult.RESULT_SUCCESS
        } catch (e: ExecutionException) {
            Log.w(TAG, "Could not put the removed item back", e)
            false
        }
        if (!putBack && lastRemoval == null) lastRemoval = removal
    }

    override fun playItem(timelineIndex: Int) = command { it.playItem(timelineIndex) }

    /** Now Playing's "Clear queue", after its confirm dialog. For one with Undo, see [stopAndClearQueue]. */
    fun clearQueue() = command { it.clearMediaItems() }

    /**
     * "Stop and clear queue": stops playback and clears the queue, which the service keeps until the
     * returned [ClearedQueue] is settled, the app leaves the foreground ([endClearUndo]) or anything
     * else changes the queue. Queue sync uploads nothing until then, so the caller must offer Undo and
     * settle it either way. Null if the queue was already empty or the service could not be asked.
     */
    suspend fun stopAndClearQueue(): ClearedQueue? = withContext(mainDispatcher) {
        val answer = sendForResult(SegueSessionCommands.STOP_AND_CLEAR, Bundle.EMPTY)
        val number = answer?.let(SegueSessionCommands::replacedQueue) ?: 0
        val service = connected.value
        if (number == 0 || service == null) return@withContext null
        // Only the service that kept the queue has it: once it goes, so has the queue.
        fun settle(action: String) {
            scope.launch {
                if (connected.value !== service) return@launch
                val args = SegueSessionCommands.replacedQueueArgs(number)
                service.sendCustomCommand(SegueSessionCommands.command(action), args)
            }
        }
        ClearedQueue(
            canUndo = combine(connected, sessionExtras) { current, extras ->
                current === service && number > SegueSessionCommands.replacedQueuesGone(extras)
            },
            undo = { settle(SegueSessionCommands.UNDO_STOP_AND_CLEAR) },
            keepCleared = { settle(SegueSessionCommands.KEEP_CLEARED) },
        ).also { lastCleared = it }
    }

    /**
     * The app left the foreground, where Android may kill it without warning: the queue
     * [stopAndClearQueue] last cleared stays cleared, if its Undo is still open. Never connects to
     * the service. Call on the main thread.
     */
    internal fun endClearUndo() {
        lastCleared?.keepCleared?.invoke()
        lastCleared = null
    }

    // --- Transport ---------------------------------------------------------------------------------

    override fun play() = command { controller ->
        if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
        controller.play()
    }

    override fun pause() = command { it.pause() }

    /** Pauses while the player plays or buffers towards playing ([playsWhenReady]); otherwise plays. */
    fun togglePlayPause() = command { controller ->
        if (controller.playsWhenReady) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
            controller.play()
        }
    }

    fun seekTo(positionMillis: Long) = command { it.seekInCurrentItem(positionMillis) }

    fun skipToNext() = command { it.seekToNext() }

    fun skipToPrevious() = command { it.seekToPrevious() }

    /**
     * Goes to the start of the item at [timelineIndex], for the swipes that page to a neighbor. Like
     * [skipToNext], it stays paused if it was. [playItem] always plays.
     */
    fun skipTo(timelineIndex: Int) = command { it.seekTo(timelineIndex, 0) }

    /**
     * Connects to the playback service without playing, starting it if it is not running. A
     * service that starts restores the saved queue on this device, paused at its last position.
     */
    fun connect() = command { }

    /**
     * The saved queue on this device, paused at its last position, if nothing is queued: connects
     * like [connect], and also restores it in a service that was already running.
     */
    fun resumeSavedQueue() = command { controller ->
        controller.sendCustomCommand(
            SegueSessionCommands.command(SegueSessionCommands.RESTORE_SAVED_QUEUE),
            Bundle.EMPTY,
        )
    }

    /**
     * A playback error's Skip ([PlayerUiState.playbackError]): plays the next item. After the last
     * item it clears the error and leaves the player stopped
     * ([com.quantumff.segue.core.playback.service.PlaybackErrorReporter.skip]).
     */
    fun skipPastError() = command { controller ->
        controller.sendCustomCommand(SegueSessionCommands.command(SegueSessionCommands.SKIP_PAST_ERROR), Bundle.EMPTY)
    }

    /** A playback error's Retry: prepares the failed song again and plays it. Success clears the error. */
    fun retry() = command { controller ->
        controller.prepare()
        controller.play()
    }

    fun setRepeatMode(mode: RepeatMode) = command { it.repeatMode = mode.playerRepeatMode }

    /** Starts, replaces, or (with null) cancels the sleep timer. */
    fun setSleepTimer(timer: SleepTimer?) = command { controller ->
        controller.sendCustomCommand(
            SegueSessionCommands.command(SegueSessionCommands.SET_SLEEP_TIMER),
            SegueSessionCommands.sleepArgs(timer),
        )
    }

    override fun toggleFavorite(songId: String?) = command { controller ->
        controller.sendCustomCommand(
            SegueSessionCommands.command(SegueSessionCommands.TOGGLE_FAVORITE),
            SegueSessionCommands.favoriteArgs(songId),
        )
    }

    override fun favorite(songId: String) = command { controller ->
        controller.sendCustomCommand(
            SegueSessionCommands.command(SegueSessionCommands.FAVORITE),
            SegueSessionCommands.favoriteArgs(songId),
        )
    }

    // --- Remote queue --------------------------------------------------------------------------------

    /**
     * "Continue from <device>": the service takes over the offered queue, paused at its saved
     * position ([com.quantumff.segue.core.playback.sync.SavedQueueLoader.adopt]). If it cannot,
     * [continueFailures] says so.
     */
    override fun adoptRemoteQueue() {
        val adoption = queueSync.acceptOffer() ?: return
        scope.launch { if (!adopt(adoption)) continueFailureEvents.send(Unit) }
    }

    override fun dismissRemoteQueue() = queueSync.dismissOffer()

    /**
     * The "Continue from <device>" notification's Continue: the service takes over the offered
     * queue at its saved position and plays it. False if it did not.
     */
    suspend fun continueRemoteQueue(): Boolean {
        val adoption = queueSync.acceptOffer() ?: return false
        return adopt(adoption, play = true)
    }

    /** Has the service adopt a queue the auto-continue setting took over, then reports it for the snackbar. */
    internal suspend fun adoptAutomatically(adoption: RemoteAdoption) {
        if (!adopt(adoption)) return
        autoAdoptionEvents.send(AutoAdoption(adoption.queue.deviceName, canUndo = adoption.undo != null))
    }

    /**
     * Has the service adopt [adoption], which queue sync staged. False if it did not: offline none
     * of its songs is downloaded, or the service could not be asked, and then it is unstaged.
     */
    private suspend fun adopt(adoption: RemoteAdoption, play: Boolean = false): Boolean {
        var adopted = false
        try {
            adopted = send(SegueSessionCommands.ADOPT_QUEUE, SegueSessionCommands.adoptArgs(play))
        } finally {
            // Also when the caller went away meanwhile: a staged adoption holds back every upload.
            if (!adopted) queueSync.abandonAdoption(adoption)
        }
        return adopted
    }

    /** The snackbar's Undo: puts back the local queue the last automatic adoption replaced. */
    fun undoAutoAdoption() = command { controller ->
        controller.sendCustomCommand(SegueSessionCommands.command(SegueSessionCommands.UNDO_ADOPTION), Bundle.EMPTY)
    }

    /**
     * "Save queue to server": saves the queue to the server now. False if the queue is empty or the player
     * could not be reached. Throws RemoteException.
     */
    override suspend fun uploadQueue(): Boolean = withContext(mainDispatcher) {
        val queueState = try {
            val controller = controller()
            QueueState(
                songIds = List(controller.mediaItemCount) { controller.getMediaItemAt(it).mediaId },
                currentIndex = controller.currentMediaItemIndex,
                positionMillis = controller.currentPosition,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            Log.w(TAG, "Could not read the queue to upload", e)
            null
        }
        if (queueState == null || queueState.songIds.isEmpty()) return@withContext false
        queueSync.uploadNow(queueState)
        true
    }

    /**
     * "Load queue from server": the queue saved on the server, for [adoptDownloadedQueue]; null if none.
     * Throws RemoteException.
     */
    override suspend fun fetchRemoteQueue(): RemotePlayQueue? = queueSync.fetchNow()

    /**
     * Has the service replace the local queue with [queue] from [fetchRemoteQueue], paused
     * ([com.quantumff.segue.core.playback.sync.SavedQueueLoader.adopt]). False if it did not.
     */
    override suspend fun adoptDownloadedQueue(queue: RemotePlayQueue): Boolean = adopt(queueSync.stageDownload(queue))

    // --- Generated queues ----------------------------------------------------------------------------

    /**
     * "Play albums" / "Shuffle albums" / "Shuffle all" ([request]): every album of the source whole
     * in disc and track order, the albums in the source's order or shuffled, or every song shuffled,
     * replacing the queue or placed in it. The service reads the songs and queues them all at once
     * ([com.quantumff.segue.core.playback.album.AlbumPlays]). Reads Room only; offline only
     * downloaded songs are queued. Replacing the queue makes [source] the queue source. Returns how
     * many songs were queued: 0 if there is nothing to play.
     */
    suspend fun playAlbums(request: AlbumPlayRequest, source: QueueSource): Int =
        sendQueueing(SegueSessionCommands.PLAY_ALBUMS, SegueSessionCommands.playAlbumsArgs(request, source))

    /**
     * Instant mix: [seed] if given, then songs similar to [artistId] (`getSimilarSongs2`), topped
     * up with the artist's top songs, replacing the queue with [source] as its source. The service
     * keeps a replaced queue that was not empty until the next queue change, for [undoInstantMix].
     * Throws RemoteException. Answers how many songs were queued (0 if nothing came back) and
     * whether a queue was replaced.
     */
    suspend fun playInstantMix(seed: Song?, artistId: String, source: QueueSource): InstantMixStart {
        val similar = artists.similarSongs(artistId, InstantMix.DEFAULT_SIZE)
        val top = if (similar.size < InstantMix.DEFAULT_SIZE) artists.topSongs(artistId) else emptyList()
        val mix = InstantMix.build(seed, similar, top)
        if (mix.size <= (if (seed == null) 0 else 1)) return InstantMixStart(queued = 0, replacedQueue = false)
        val request = SegueSessionCommands.QueueSongs(
            mix.map { it.toMediaItem() },
            QueuePlacement.Replace,
            startIndex = 0,
            shuffle = false,
            source = source,
            keepReplaced = true,
        )
        val result = sendForResult(SegueSessionCommands.QUEUE_SONGS, SegueSessionCommands.queueSongsArgs(request))
        val replaced = result?.getInt(SegueSessionCommands.ARG_REPLACED_QUEUE) ?: 0
        if (replaced > 0) replacedQueue.value = replaced
        val queued = result?.getInt(SegueSessionCommands.ARG_QUEUED) ?: 0
        return InstantMixStart(queued, replacedQueue = replaced > 0)
    }

    /**
     * The snackbar's Undo: puts back the queue the last Instant mix replaced, at the same song and
     * position, paused. Nothing if the queue changed since.
     */
    fun undoInstantMix() = command { controller ->
        controller.sendCustomCommand(
            SegueSessionCommands.command(SegueSessionCommands.UNDO_INSTANT_MIX),
            SegueSessionCommands.replacedQueueArgs(replacedQueue.value),
        )
    }

    // --- Connection ----------------------------------------------------------------------------------

    /** Sends an adopting command ([action]) and answers whether the service queued anything. */
    private suspend fun send(action: String, args: Bundle): Boolean =
        sendForResult(action, args)?.getBoolean(SegueSessionCommands.ARG_STARTED) ?: false

    /** Sends a queueing command ([action]) and answers how many songs the service queued. */
    private suspend fun sendQueueing(action: String, args: Bundle): Int =
        sendForResult(action, args)?.getInt(SegueSessionCommands.ARG_QUEUED) ?: 0

    /** Sends [action] and answers the service's extras, or null if it failed or could not be asked. */
    private suspend fun sendForResult(action: String, args: Bundle): Bundle? = withContext(mainDispatcher) {
        try {
            val result = controller().sendCustomCommand(SegueSessionCommands.command(action), args).await()
            result.extras.takeIf { result.resultCode == SessionResult.RESULT_SUCCESS }
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            Log.w(TAG, "Session command failed ($action)", e)
            null
        }
    }

    private fun command(block: suspend (MediaController) -> Unit) {
        scope.launch {
            try {
                block(controller())
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                Log.w(TAG, "Playback command failed", e)
            }
        }
    }

    private suspend fun controller(): MediaController = withContext(mainDispatcher) {
        val future = controllerFuture ?: buildController().also { controllerFuture = it }
        try {
            future.await().also {
                sessionExtras.value = it.sessionExtras
                connected.value = it
            }
        } catch (e: ExecutionException) {
            controllerFuture = null
            throw e
        }
    }

    private fun buildController(): ListenableFuture<MediaController> {
        val token = SessionToken(context, ComponentName(context, SeguePlaybackService::class.java))
        return MediaController.Builder(context, token)
            .setListener(
                object : MediaController.Listener {
                    override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                        sessionExtras.value = extras
                    }

                    override fun onDisconnected(controller: MediaController) {
                        controllerFuture = null
                        replacedQueue.value = 0
                        if (connected.value === controller) connected.value = null
                    }
                },
            )
            .buildAsync()
    }

    // --- State ---------------------------------------------------------------------------------------

    private fun MediaController.events(): Flow<Unit> = callbackFlow {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                trySend(Unit)
            }
        }
        addListener(listener)
        trySend(Unit)
        awaitClose { removeListener(listener) }
    }.conflate()

    private fun ticking(controller: MediaController, snapshot: PlayerUiState): Flow<PlayerUiState> = flow {
        while (true) {
            val position = controller.currentPosition
            emit(snapshot.copy(positionMillis = position))
            delay(PositionTicks.millisToNext(position, snapshot.speed, moving = controller.isPlaying))
        }
    }

    private companion object {
        const val TAG = "PlaybackController"
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface PlayerStateModule {
    @Binds
    fun playerStateSource(impl: PlaybackController): PlayerStateSource

    @Binds
    fun playerTransport(impl: PlaybackController): PlayerTransport

    @Binds
    fun queueControls(impl: PlaybackController): QueueControls

    @Binds
    fun favoriteControls(impl: PlaybackController): FavoriteControls
}
