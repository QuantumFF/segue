package com.quantumff.segue.core.data.download

import android.content.Context
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import com.google.common.util.concurrent.ListenableFuture
import com.quantumff.segue.core.model.DownloadPreferences
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Requests for downloads against real unique work: waiting, backing off, running and finishing. */
@RunWith(RobolectricTestRunner::class)
class DownloadSchedulerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val workers = mutableListOf<HeldWorker>()
    private val run = DownloadRun()
    private lateinit var workManager: WorkManager
    private lateinit var scheduler: WorkManagerDownloadScheduler

    @Before
    fun setUp() {
        val factory = object : WorkerFactory() {
            override fun createWorker(context: Context, className: String, params: WorkerParameters) =
                HeldWorker(context, params).also { workers += it }
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).setTaskExecutor(SynchronousExecutor())
                .setWorkerFactory(factory).build(),
        )
        workManager = WorkManager.getInstance(context)
        scheduler = WorkManagerDownloadScheduler(workManager, run)
    }

    @After
    fun tearDown() = process.handleLifecycleEvent(Lifecycle.Event.ON_STOP)

    /** Runs until the test [finish]es it. */
    private class HeldWorker(context: Context, params: WorkerParameters) : ListenableWorker(context, params) {
        private lateinit var completer: CallbackToFutureAdapter.Completer<Result>

        override fun startWork(): ListenableFuture<Result> = CallbackToFutureAdapter.getFuture { completer = it }

        fun finish(result: Result) {
            completer.set(result)
        }
    }

    private val process get() = ProcessLifecycleOwner.get().lifecycle as LifecycleRegistry

    private fun request() = scheduler.schedule(DownloadPreferences(), restart = false)

    private fun infos(): List<WorkInfo> =
        workManager.getWorkInfosForUniqueWork(WorkManagerDownloadScheduler.WORK_NAME).get()

    private fun start(info: WorkInfo) =
        checkNotNull(WorkManagerTestInitHelper.getTestDriver(context)).setAllConstraintsMet(info.id)

    private fun backOff() {
        request()
        start(infos().single())
        workers.single().finish(Result.retry())
        assertThat(infos().single().runAttemptCount).isEqualTo(1)
    }

    @Test
    fun `the user's request while the worker is backing off starts over at once`() {
        backOff()
        process.handleLifecycleEvent(Lifecycle.Event.ON_START)

        request()

        val waiting = infos().single()
        assertThat(waiting.state).isEqualTo(WorkInfo.State.ENQUEUED)
        assertThat(waiting.runAttemptCount).isEqualTo(0)
    }

    @Test
    fun `a request made in the background leaves the backoff to grow`() {
        backOff()

        request()

        assertThat(infos().map { it.state })
            .containsExactly(WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED)
        assertThat(infos().maxOf { it.runAttemptCount }).isEqualTo(1)
    }

    @Test
    fun `retrying now ends the backoff, in the background too`() {
        backOff()

        scheduler.retryNow(DownloadPreferences())

        assertThat(infos().single().runAttemptCount).isEqualTo(0)
    }

    @Test
    fun `a request while the worker runs follows it instead of cancelling it`() = runBlocking<Unit> {
        process.handleLifecycleEvent(Lifecycle.Event.ON_START)
        request()
        val running = infos().single()
        start(running)

        run.takeTurn {
            request()

            assertThat(infos().single { it.id == running.id }.state).isEqualTo(WorkInfo.State.RUNNING)
            // So the worker must finish, whatever trouble it had, and the request's work follows.
            assertThat(run.endForBackoff()).isFalse()
        }
        workers.single().finish(Result.success())

        assertThat(infos().single { it.id != running.id }.state).isEqualTo(WorkInfo.State.ENQUEUED)
    }

    @Test
    fun `a request just after the worker chose to back off replaces it`() = runBlocking<Unit> {
        process.handleLifecycleEvent(Lifecycle.Event.ON_START)
        request()
        val running = infos().single()
        start(running)

        run.takeTurn {
            assertThat(run.endForBackoff()).isTrue()
            request()
        }

        assertThat(infos().single().id).isNotEqualTo(running.id)
        assertThat(infos().single().state).isEqualTo(WorkInfo.State.ENQUEUED)
    }
}
