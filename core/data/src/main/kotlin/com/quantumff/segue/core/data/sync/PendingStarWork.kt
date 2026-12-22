package com.quantumff.segue.core.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.quantumff.segue.core.data.RemoteException
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** Sends the favorites waiting for a server once there is a network. */
internal fun interface PendingStarScheduler {
    fun requestFlush(serverId: String)
}

/**
 * One unique job per server, run only with a network. A new request replaces the last one, which
 * may be hours into its backoff; a favorite it was just sending is still recorded, and favoriting
 * twice is harmless. Nothing is periodic.
 */
internal class WorkManagerPendingStarScheduler @Inject constructor(private val workManager: WorkManager) :
    PendingStarScheduler {
    override fun requestFlush(serverId: String) {
        val request = OneTimeWorkRequestBuilder<PendingStarWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .setInputData(workDataOf(PendingStarWorker.KEY_SERVER_ID to serverId))
            .build()
        workManager.enqueueUniqueWork("star-flush-$serverId", ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val BACKOFF_SECONDS = 60L
    }
}

@HiltWorker
internal class PendingStarWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val pendingStars: PendingStars,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val serverId = inputData.getString(KEY_SERVER_ID) ?: return Result.failure()
        return try {
            pendingStars.flush(serverId)
            Result.success()
        } catch (_: RemoteException.Unreachable) {
            // The server may be down for days. Backoff grows to WorkManager's cap of five hours.
            Result.retry()
        } catch (_: RemoteException) {
            // Signed out: what is waiting goes out with the sync after signing in again.
            Result.failure()
        }
    }

    companion object {
        const val KEY_SERVER_ID = "server_id"
    }
}
