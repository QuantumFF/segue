package com.quantumff.segue.core.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.quantumff.segue.core.data.R
import com.quantumff.segue.core.data.repository.SubsonicLyricsRepository
import com.quantumff.segue.core.data.util.Clock
import com.quantumff.segue.core.database.dao.DownloadDao
import com.quantumff.segue.core.database.model.DownloadEntity
import com.quantumff.segue.core.datastore.DownloadPreferencesDataSource
import com.quantumff.segue.core.model.DownloadPreferences
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.StreamingQuality
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Bytes of running downloads by `serverId/songId`. In memory only: Room keeps the states. [progress]
 * emits at most every [REPORT_MILLIS], so a fast download does not redraw the screen for every chunk.
 */
@Singleton
internal class DownloadProgressTracker @Inject constructor() {
    private val state = MutableStateFlow<Map<String, LiveProgress>>(emptyMap())
    val progress: Flow<Map<String, LiveProgress>> = state.transform {
        emit(it)
        delay(REPORT_MILLIS)
    }

    fun update(row: DownloadEntity, bytes: Long, total: Long?) =
        state.update { it + (key(row.serverId, row.songId) to LiveProgress(bytes, total)) }

    fun remove(row: DownloadEntity) = state.update { it - key(row.serverId, row.songId) }

    companion object {
        private const val REPORT_MILLIS = 500L

        fun key(serverId: String, songId: String) = "$serverId/$songId"
    }
}

/** Starts the download worker. */
internal fun interface DownloadScheduler {
    /**
     * Makes sure queued songs get downloaded. While the app is showing, the user is asking for
     * them, so this does not wait for a backoff to pass. [restart] replaces a running worker, so
     * changed constraints take effect at once.
     */
    fun schedule(preferences: DownloadPreferences, restart: Boolean)

    /** Tries again now, whatever backoff is left: what failed before may work by now. */
    fun retryNow(preferences: DownloadPreferences) = schedule(preferences, restart = false)
}

/**
 * Whether the worker is downloading at this moment, and whether somebody asked for downloads
 * meanwhile. In memory, since the worker runs in this process: unlike WorkManager's records it is
 * never behind, so a request cannot fall between the worker's last song and its result.
 */
@Singleton
internal class DownloadRun @Inject constructor() {
    private val turn = Mutex()

    /** Both guarded by this object's monitor. */
    private var running = false
    private var asked = false

    /**
     * Runs one worker's [block], after a worker it replaced has let go of its songs: two of them
     * writing the same partial file would ruin it.
     */
    suspend fun <T> takeTurn(block: suspend () -> T): T = turn.withLock {
        synchronized(this) {
            running = true
            asked = false
        }
        try {
            block()
        } finally {
            synchronized(this) { running = false }
        }
    }

    /** Counts the runs that ended with songs waiting for space. */
    val stopsForSpace: StateFlow<Int> get() = spaceStops
    private val spaceStops = MutableStateFlow(0)

    fun stoppedForSpace() = spaceStops.update { it + 1 }

    /** Notes a request. True when the running worker will see to it, or leave it to one appended to it. */
    @Synchronized
    fun ask(): Boolean {
        if (running) asked = true
        return running
    }

    /**
     * Ends the run for a backoff. False when somebody asked for downloads during it: the worker must
     * then finish instead, so the work appended for that request starts at once.
     */
    @Synchronized
    fun endForBackoff(): Boolean {
        if (!asked) running = false
        return !asked
    }
}

/**
 * One unique worker drains the queue. Wi-Fi only maps to an unmetered network, charging only to
 * `requiresCharging`. A request while it runs is appended: the running worker picks up new rows
 * anyway, and the appended one ends at once if nothing is left. A request while it waits, be it for
 * a backoff of up to five hours, replaces it. Only a request nobody is waiting for (the process
 * started in the background, say by that very work) leaves the backoff alone, so it can grow.
 */
internal class WorkManagerDownloadScheduler @Inject constructor(
    private val workManager: WorkManager,
    private val run: DownloadRun,
) : DownloadScheduler {
    override fun schedule(preferences: DownloadPreferences, restart: Boolean) {
        val showing = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        enqueue(preferences, replace = restart || (showing && !run.ask()))
    }

    override fun retryNow(preferences: DownloadPreferences) = enqueue(preferences, replace = !run.ask())

    private fun enqueue(preferences: DownloadPreferences, replace: Boolean) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraintsFor(preferences))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE
        workManager.enqueueUniqueWork(WORK_NAME, policy, request)
    }

    companion object {
        const val WORK_NAME = "song-downloads"
        private const val BACKOFF_SECONDS = 30L

        fun constraintsFor(preferences: DownloadPreferences): Constraints = Constraints.Builder()
            .setRequiredNetworkType(if (preferences.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresCharging(preferences.chargingOnly)
            .build()
    }
}

/**
 * Downloads queued songs, [CONCURRENCY] at a time, in a foreground service with a progress
 * notification (with Pause all and Cancel). Each song resumes from its partial file. When the server
 * or the network is out, songs go back in the queue and the worker is retried later (with backoff,
 * once the constraints hold again), however often it takes. A song with trouble of its own is put
 * aside until the next attempt while the others carry on, and fails after [MAX_ATTEMPTS]. A run
 * tries each song once, so it always ends. Once the storage limit is full, or the device nearly so
 * ([DownloadFiles.isDeviceFull]), no new song starts: the rest stay queued until space is freed or the
 * limit is raised, which schedules the worker again, as opening the app does ([DownloadWaker]). A song that completes gets its lyrics kept too; covers have work of their own ([DownloadExtras]),
 * asked for again as a run ends.
 */
@HiltWorker
internal class DownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val dao: DownloadDao,
    private val downloader: SongDownloader,
    private val files: DownloadFiles,
    private val progress: DownloadProgressTracker,
    private val preferences: DownloadPreferencesDataSource,
    private val clock: Clock,
    private val lyrics: SubsonicLyricsRepository,
    private val run: DownloadRun,
    private val extras: DownloadExtrasScheduler,
) : CoroutineWorker(context, params) {
    private val notifications = DownloadNotifications(context)
    private val finished = AtomicInteger(0)

    /** The server or the network is out: start no more songs. */
    private val out = AtomicBoolean(false)

    /** Songs that failed since one last completed. Many in a row are not the songs' fault. */
    private val failuresInARow = AtomicInteger(0)

    /** Songs being downloaded. One paused and resumed meanwhile must not be started a second time. */
    private val underWay = ConcurrentHashMap.newKeySet<Pair<String, String>>()

    /** Songs with trouble of their own, not tried again in this run. */
    private val putAside = ConcurrentHashMap.newKeySet<Pair<String, String>>()

    /** Those of [putAside] whose connection broke, which is no fault of theirs if the server turns out to be out. */
    private val brokenOff = ConcurrentHashMap.newKeySet<Pair<String, String>>()
    private val claiming = Mutex()

    override suspend fun doWork(): Result = run.takeTurn { drain() }

    private suspend fun drain(): Result {
        dao.requeueInterrupted()
        if (dao.queuedCount() == 0) return Result.success()
        if (storageFull()) {
            run.stoppedForSpace()
            return Result.success()
        }
        try {
            setForeground(foregroundInfo())
        } catch (e: IllegalStateException) {
            // Started from the background where a foreground service is not allowed: run as plain work.
            Log.w(TAG, "Downloading without a foreground service", e)
        }
        val quality = preferences.preferences.first().quality
        var stopped = true
        try {
            coroutineScope {
                repeat(CONCURRENCY) {
                    launch {
                        while (!out.get() && !storageFull()) {
                            val row = claim() ?: break
                            downloadOne(row, quality)
                            underWay -= row.key
                            notifications.update(foregroundNotification())
                        }
                    }
                }
            }
            stopped = false
        } finally {
            withContext(NonCancellable) {
                // Stopped by WorkManager counts too: most likely the network went away.
                if (stopped || out.get()) {
                    brokenOff.forEach { (server, song) -> dao.forgiveAttempt(server, song) }
                }
                extras.schedule()
            }
        }
        if (dao.queuedCount() > 0 && storageFull()) run.stoppedForSpace()
        val unfinished = out.get() || (putAside.isNotEmpty() && dao.queuedCount() > 0 && !storageFull())
        return if (unfinished && run.endForBackoff()) Result.retry() else Result.success()
    }

    private suspend fun claim(): DownloadEntity? = claiming.withLock {
        dao.claimNext(clock.nowMillis(), except = underWay + putAside)?.also { underWay += it.key }
    }

    private val DownloadEntity.key get() = serverId to songId

    /** Device-wide, so a second server's downloads count too. Songs already running finish. */
    private suspend fun storageFull(): Boolean =
        preferences.preferences.first().storageLimit.isReachedBy(dao.totalBytes()) || files.isDeviceFull()

    private suspend fun downloadOne(row: DownloadEntity, quality: StreamingQuality) {
        // Lyrics are kept with downloads; best effort, so they never fail the song.
        if (transfer(row, quality)) lyrics.keep(row.serverId, row.songId)
    }

    /** Downloads one song. True once it is complete on the device. */
    private suspend fun transfer(row: DownloadEntity, quality: StreamingQuality): Boolean {
        var bytes = row.bytesDownloaded
        var total = row.totalBytes
        try {
            val outcome = downloader.download(
                row = row,
                quality = quality,
                onProgress = { written, size ->
                    bytes = written
                    total = size
                    progress.update(row, written, size)
                },
                stillWanted = { dao.isDownloading(row.serverId, row.songId) },
            )
            if (outcome !is DownloadOutcome.Retry) finished.incrementAndGet()
            return when (outcome) {
                is DownloadOutcome.Completed -> {
                    failuresInARow.set(0)
                    val saved = dao.complete(
                        row.serverId,
                        row.songId,
                        outcome.file.path,
                        outcome.bytes,
                        clock.nowMillis(),
                    )
                    // Unpinned (or paused) during the last bytes: the row no longer wants this file.
                    if (!saved && dao.get(row.serverId, row.songId) == null) files.delete(outcome.file.path)
                    saved
                }

                DownloadOutcome.Stopped -> {
                    if (dao.get(row.serverId, row.songId) == null) files.deleteSong(row.serverId, row.songId)
                    false
                }

                is DownloadOutcome.Retry -> {
                    retryLater(row, outcome)
                    false
                }

                is DownloadOutcome.Failed -> {
                    dao.finishAttempt(
                        row.serverId,
                        row.songId,
                        DownloadState.Failed,
                        0,
                        null,
                        outcome.reason,
                        clock.nowMillis(),
                    )
                    files.deleteSong(row.serverId, row.songId)
                    false
                }
            }
        } catch (e: CancellationException) {
            // Stopped by WorkManager (constraints lost, cancelled): back to the queue, keeping the bytes.
            withContext(NonCancellable) {
                dao.finishAttempt(row.serverId, row.songId, DownloadState.Queued, bytes, total, null, clock.nowMillis())
            }
            throw e
        } finally {
            progress.remove(row)
        }
    }

    /** Back to the queue, or failed for good once the song itself has caused [MAX_ATTEMPTS] failures. */
    private suspend fun retryLater(row: DownloadEntity, outcome: DownloadOutcome.Retry) {
        val ownTrouble = outcome.trouble != DownloadOutcome.Trouble.Everything
        if (ownTrouble) {
            putAside += row.key
            if (outcome.trouble == DownloadOutcome.Trouble.BrokenOff) brokenOff += row.key
            dao.countAttempt(row.serverId, row.songId)
        }
        if (!ownTrouble || failuresInARow.incrementAndGet() >= MAX_FAILURES_IN_A_ROW) out.set(true)
        val giveUp = ownTrouble && row.attempts + 1 >= MAX_ATTEMPTS
        dao.finishAttempt(
            row.serverId,
            row.songId,
            if (giveUp) DownloadState.Failed else DownloadState.Queued,
            outcome.bytes,
            outcome.total,
            outcome.reason,
            clock.nowMillis(),
        )
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo()

    private suspend fun foregroundInfo(): ForegroundInfo = ForegroundInfo(
        DownloadNotifications.NOTIFICATION_ID,
        foregroundNotification(),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
    )

    private suspend fun foregroundNotification(): Notification {
        val done = finished.get()
        val left = dao.queuedCount() + dao.downloadingCount()
        return notifications.progress(done = done, total = done + left)
    }

    private companion object {
        const val TAG = "DownloadWorker"
        const val CONCURRENCY = 3
        const val MAX_ATTEMPTS = 10
        const val MAX_FAILURES_IN_A_ROW = 10
    }
}

/** The "Downloading songs" notification, on its own low-importance channel. */
internal class DownloadNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.core_data_downloads_channel),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    fun progress(done: Int, total: Int): Notification = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(context.getString(R.string.core_data_downloading_title))
        .setContentText(context.getString(R.string.core_data_downloading_progress, done, total))
        .setProgress(total, done, total == 0)
        .addAction(
            android.R.drawable.ic_media_pause,
            context.getString(R.string.core_data_download_pause_all),
            DownloadActionReceiver.pauseAll(context),
        )
        .addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            context.getString(R.string.core_data_download_cancel),
            DownloadActionReceiver.cancelAll(context),
        )
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .build()

    fun update(notification: Notification) {
        if (manager.areNotificationsEnabled()) manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "downloads"
        const val NOTIFICATION_ID = 0x5e9e
    }
}
