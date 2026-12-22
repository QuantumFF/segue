package com.quantumff.segue.core.playback

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.quantumff.segue.core.playback.media.toMediaItem
import com.quantumff.segue.core.playback.service.PlaybackServiceBridge
import com.quantumff.segue.core.playback.service.QueueEditor
import com.quantumff.segue.core.playback.service.SeguePlayer
import com.quantumff.segue.core.playback.service.SegueSessionCommands
import com.quantumff.segue.core.playback.service.StopAndClear
import com.quantumff.segue.core.playback.sleep.SleepTimerController
import com.quantumff.segue.core.playback.sync.QueueState
import com.quantumff.segue.core.playback.sync.QueueSyncEngine
import com.quantumff.segue.core.playback.sync.QueueSyncListener
import com.quantumff.segue.core.playback.sync.RemoteQueueNotifier
import com.quantumff.segue.core.playback.testing.FakePlayQueueRemoteRepository
import com.quantumff.segue.core.playback.testing.FakeQueueSnapshotRepository
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.repository.FakeArtistRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakeUserPreferencesRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The app leaving the foreground, with the real [PlaybackController] connected to a playback service. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PlaybackInitializerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(Dispatchers.Main)
    private val remote = FakePlayQueueRemoteRepository(clientName = "Segue-own")
    private val queueSync =
        QueueSyncEngine(remote, FakeQueueSnapshotRepository(), FakeUserPreferencesRepository(), scope)
    private val service = Robolectric.buildService(ClearingService::class.java).create()
    private val controller = PlaybackController(context, queueSync, FakeArtistRepository(), Dispatchers.Main)

    @After
    fun tearDown() {
        scope.cancel()
        service.destroy()
    }

    @Test
    fun `leaving the foreground ends the Undo window and uploads the empty queue`() {
        service.get().start(queueSync, scope)
        shadowOf(context as Application).setComponentNameAndServiceForBindService(
            ComponentName(context, SeguePlaybackService::class.java),
            service.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE)),
        )
        PlaybackInitializer(
            queueSync,
            PlaybackServiceBridge(),
            controller,
            RemoteQueueNotifier(context, queueSync, scope),
            FakeOfflineModeRepository(),
            streamCache = { error("No stream cache") },
            scope,
            Dispatchers.Main,
            Dispatchers.Main,
        ).start()
        val process = ProcessLifecycleOwner.get().lifecycle as LifecycleRegistry
        process.handleLifecycleEvent(Lifecycle.Event.ON_START)
        val clearing = scope.async { controller.stopAndClearQueue() }
        settle()
        val canUndo = mutableListOf<Boolean>()
        checkNotNull(clearing.getCompleted()).canUndo.onEach(canUndo::add).launchIn(scope)
        settle()
        assertThat(canUndo.last()).isTrue()
        assertThat(remote.saves).isEmpty()

        process.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        settle()

        assertThat(remote.saves).containsExactly(QueueState(emptyList(), currentIndex = -1, positionMillis = 0))
        assertThat(canUndo.last()).isFalse()
    }

    /** Longer than queue sync's quiet period. */
    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(5, TimeUnit.SECONDS)
}

/** Answers "Stop and clear queue" and its Undo's end as [SeguePlaybackService] does, which needs Hilt. */
class ClearingService : MediaSessionService() {
    private lateinit var exo: ExoPlayer
    private lateinit var session: MediaSession

    /** Queues a song and listens for the app's commands. */
    fun start(queueSync: QueueSyncEngine, scope: CoroutineScope) {
        exo = ExoPlayer.Builder(this).build()
        val player = SeguePlayer(exo)
        val editor = QueueEditor(player, offline = { null })
        val stopAndClear = StopAndClear(player, editor, queueSync, SleepTimerController(exo, scope) {})
        player.setMediaItems(listOf(TestData.song("a").toMediaItem()))
        exo.addListener(QueueSyncListener(player, queueSync))
        session = MediaSession.Builder(this, player).setCallback(Commands(stopAndClear)).build()
        editor.replacedQueuesGone
            .onEach { session.sessionExtras = SegueSessionCommands.replacedQueuesGoneArgs(it) }
            .launchIn(scope)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        session.release()
        exo.release()
        super.onDestroy()
    }

    private class Commands(private val stopAndClear: StopAndClear) : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo) =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        .apply { SegueSessionCommands.all.forEach(::add) }
                        .build(),
                )
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            val answer = when (customCommand.customAction) {
                SegueSessionCommands.STOP_AND_CLEAR -> SegueSessionCommands.replacedQueueArgs(stopAndClear.clear())

                SegueSessionCommands.KEEP_CLEARED -> {
                    stopAndClear.keepCleared(SegueSessionCommands.replacedQueue(args))
                    Bundle.EMPTY
                }

                else -> error("Unexpected ${customCommand.customAction}")
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, answer))
        }
    }
}
