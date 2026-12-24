package com.quantumff.segue.core.data.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.IntentCompat
import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext

/** How installing an APK ended. */
internal enum class InstallOutcome {
    /** Rarely seen: Android ends the app to replace it. */
    Installed,

    /** The user said no. */
    Cancelled,

    /** Android won't install the APK over this app. */
    Refused,
}

/** Replaces this app with another APK of it. */
internal interface ApkInstaller {
    /**
     * Has [write] write the APK, about [sizeBytes] long, then asks Android to install it. [onConfirm]
     * gets the screen where the user confirms. Returns once the user has answered. An IOException from
     * [write], or for want of space, drops the APK and is rethrown.
     */
    suspend fun install(sizeBytes: Long, write: (OutputStream) -> Unit, onConfirm: (Intent) -> Unit): InstallOutcome
}

/**
 * Installs through a [PackageInstaller] session. The APK is written straight into it, so no copy is
 * left in the app's storage. Android only accepts an APK signed with the installed app's key.
 */
@Singleton
internal class SessionApkInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(SegueDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : ApkInstaller {
    /** What Android reports about each committed session, by session ID. */
    private val statuses = ConcurrentHashMap<Int, Channel<Intent>>()

    override suspend fun install(
        sizeBytes: Long,
        write: (OutputStream) -> Unit,
        onConfirm: (Intent) -> Unit,
    ): InstallOutcome {
        val reports = Channel<Intent>(Channel.UNLIMITED)
        val sessionId = try {
            withContext(ioDispatcher) { commit(sizeBytes, write, reports) }
        } catch (e: SecurityException) {
            // E.g. the device's owner doesn't let this user install apps.
            Log.w(TAG, "Update not allowed", e)
            return InstallOutcome.Refused
        }
        try {
            for (report in reports) {
                when (val status = report.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION ->
                        IntentCompat.getParcelableExtra(report, Intent.EXTRA_INTENT, Intent::class.java)
                            ?.let(onConfirm)

                    PackageInstaller.STATUS_SUCCESS -> return InstallOutcome.Installed

                    PackageInstaller.STATUS_FAILURE_ABORTED -> return InstallOutcome.Cancelled

                    else -> {
                        val message = report.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                        Log.w(TAG, "Update refused with status $status: $message")
                        return InstallOutcome.Refused
                    }
                }
            }
            return InstallOutcome.Refused
        } finally {
            statuses.remove(sessionId)
        }
    }

    /** Returns the ID of the session, committed. */
    private fun commit(sizeBytes: Long, write: (OutputStream) -> Unit, reports: Channel<Intent>): Int {
        val installer = context.packageManager.packageInstaller
        // Left over from an update that the app was closed during.
        installer.mySessions.forEach { installer.abandonSession(it.sessionId) }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(sizeBytes)
            setInstallReason(PackageManager.INSTALL_REASON_USER)
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("segue.apk", 0, sizeBytes).use { out ->
                    write(out)
                    session.fsync(out)
                }
                statuses[sessionId] = reports
                session.commit(InstallStatusReceiver.pendingIntent(context, sessionId).intentSender)
            }
        } catch (e: Exception) {
            statuses.remove(sessionId)
            runCatching { installer.abandonSession(sessionId) }
            throw e
        }
        return sessionId
    }

    fun onStatus(report: Intent) {
        statuses[report.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)]?.trySend(report)
    }

    private companion object {
        const val TAG = "ApkInstaller"
    }
}

/** Gets what Android reports about [SessionApkInstaller]'s sessions. */
@AndroidEntryPoint
internal class InstallStatusReceiver : BroadcastReceiver() {
    @Inject
    lateinit var installer: SessionApkInstaller

    override fun onReceive(context: Context, intent: Intent) = installer.onStatus(intent)

    companion object {
        /** Mutable, as Android adds the status to it. It names this receiver, so nothing else gets it. */
        fun pendingIntent(context: Context, sessionId: Int): PendingIntent {
            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            return PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(context, InstallStatusReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or mutable,
            )
        }
    }
}
