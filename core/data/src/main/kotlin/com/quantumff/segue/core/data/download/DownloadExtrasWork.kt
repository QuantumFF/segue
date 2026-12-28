package com.quantumff.segue.core.data.download

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.quantumff.segue.core.data.repository.SubsonicLyricsRepository
import com.quantumff.segue.core.database.dao.DownloadDao
import com.quantumff.segue.core.datastore.DownloadPreferencesDataSource
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What is kept with downloads besides the songs: covers and lyrics. Fetches whatever is missing on
 * any server, which covers downloads made before they were kept and those that failed since.
 */
@Singleton
internal class DownloadExtras @Inject constructor(
    private val dao: DownloadDao,
    private val covers: DownloadedCovers,
    private val lyrics: SubsonicLyricsRepository,
) {
    private val turn = Mutex()

    /** Whether a pass is under way in this process. */
    val isRunning: Boolean get() = turn.isLocked

    suspend fun isAnyMissing(): Boolean =
        dao.serverIds().any { covers.missing(it).isNotEmpty() || lyrics.missing(it).isNotEmpty() }

    /**
     * Tries everything missing once, [CONCURRENCY] at a time, covers first. What it kept stays, so a
     * stopped pass is resumed by the next.
     */
    suspend fun keepMissing(): Outcome = turn.withLock {
        val servers = dao.serverIds()
        // Lyrics too when covers stop working: those that never load must not hold them up for good.
        val outcomes = listOf(
            keepAll(servers.flatMap { server -> covers.missing(server).map { Job(server, it, isCover = true) } }),
            keepAll(servers.flatMap { server -> lyrics.missing(server).map { Job(server, it, isCover = false) } }),
        )
        outcomes.max()
    }

    /**
     * Tries each of [jobs] once, but stops early when nothing works any more. The order differs each
     * time, so a few that never work can't keep stopping it short of the rest.
     */
    private suspend fun keepAll(jobs: List<Job>): Outcome {
        val shuffled = jobs.shuffled()
        val next = AtomicInteger(0)
        val failed = AtomicInteger(0)
        val failedInARow = AtomicInteger(0)
        coroutineScope {
            repeat(CONCURRENCY) {
                launch {
                    while (failedInARow.get() < MAX_FAILURES_IN_A_ROW) {
                        val job = shuffled.getOrNull(next.getAndIncrement()) ?: break
                        if (keep(job)) {
                            failedInARow.set(0)
                        } else {
                            failed.incrementAndGet()
                            failedInARow.incrementAndGet()
                        }
                    }
                }
            }
        }
        return when {
            failedInARow.get() >= MAX_FAILURES_IN_A_ROW -> Outcome.Out
            failed.get() > 0 -> Outcome.SomeFailed
            else -> Outcome.Complete
        }
    }

    private suspend fun keep(job: Job): Boolean = if (job.isCover) {
        covers.keep(job.serverId, job.id) == DownloadedCovers.Outcome.Settled
    } else {
        lyrics.keep(job.serverId, job.id)
    }

    /** One cover or one song's lyrics to fetch; [id] is the cover's or the song's. */
    private class Job(val serverId: String, val id: String, val isCover: Boolean)

    /** How a pass ended, from best to worst. */
    enum class Outcome { Complete, SomeFailed, Out }

    companion object {
        private const val CONCURRENCY = 2
        const val MAX_FAILURES_IN_A_ROW = 10
    }
}

/** Has [DownloadExtras] fetched once there is a network downloads may use. */
internal fun interface DownloadExtrasScheduler {
    /** Does nothing when nothing is missing. */
    suspend fun schedule(urgency: Urgency)

    suspend fun schedule() = schedule(Urgency.Normal)

    /** What to do about work that is already there. */
    enum class Urgency {
        /** Leave it to its backoff, unless the app is showing. */
        Normal,

        /** Try again now, whatever backoff is left. A running pass carries on. */
        Now,

        /** Start over, so changed constraints take effect. */
        Restart,
    }
}

/**
 * One unique worker. Wi-Fi only holds for it too; charging only does not, since covers and lyrics
 * are small. A request while it runs is appended, for what went missing after it looked.
 */
internal class WorkManagerDownloadExtrasScheduler @Inject constructor(
    private val workManager: WorkManager,
    private val extras: DownloadExtras,
    private val preferences: DownloadPreferencesDataSource,
) : DownloadExtrasScheduler {
    override suspend fun schedule(urgency: DownloadExtrasScheduler.Urgency) {
        if (!extras.isAnyMissing()) return
        val showing = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val policy = when {
            urgency == DownloadExtrasScheduler.Urgency.Restart -> ExistingWorkPolicy.REPLACE
            extras.isRunning -> ExistingWorkPolicy.APPEND_OR_REPLACE
            showing || urgency == DownloadExtrasScheduler.Urgency.Now -> ExistingWorkPolicy.REPLACE
            else -> ExistingWorkPolicy.KEEP
        }
        val network = if (preferences.preferences.first().wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val request = OneTimeWorkRequestBuilder<DownloadExtrasWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(WORK_NAME, policy, request)
    }

    companion object {
        const val WORK_NAME = "download-extras"
        private const val BACKOFF_SECONDS = 30L
    }
}

/**
 * Runs one pass of [DownloadExtras]. An outage is waited out however long it lasts; covers and
 * lyrics with trouble of their own are given up after [MAX_ATTEMPTS], until the next request.
 */
@HiltWorker
internal class DownloadExtrasWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val extras: DownloadExtras,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (extras.keepMissing()) {
        DownloadExtras.Outcome.Complete -> Result.success()

        DownloadExtras.Outcome.SomeFailed ->
            if (runAttemptCount + 1 <
                MAX_ATTEMPTS
            ) {
                Result.retry()
            } else {
                Result.success()
            }

        DownloadExtras.Outcome.Out -> Result.retry()
    }

    private companion object {
        const val MAX_ATTEMPTS = 4
    }
}
