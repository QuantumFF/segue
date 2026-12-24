package com.quantumff.segue.core.data.repository

import android.content.Intent
import com.quantumff.segue.core.common.ApplicationScope
import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.update.ApkInstaller
import com.quantumff.segue.core.data.update.InstallOutcome
import com.quantumff.segue.core.data.util.Clock
import com.quantumff.segue.core.datastore.UserPreferencesDataSource
import com.quantumff.segue.core.model.AppRelease
import com.quantumff.segue.core.model.ReleaseApk
import com.quantumff.segue.core.model.UpdateFailure
import com.quantumff.segue.core.model.UpdateInstall
import com.quantumff.segue.core.network.GitHubReleaseClient
import com.quantumff.segue.core.network.NetworkRelease
import java.io.IOException
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Whether a newer Segue is out, from the GitHub releases, and installing it. */
interface AppUpdateRepository {
    /** The installed app's version name, e.g. "0.1.1". */
    val installedVersion: String

    /** The newer release the last check found, automatic or not. Null when it found none, or before any. */
    val newerRelease: StateFlow<AppRelease?>

    /** The latest release if it is newer than the installed version, else null. Throws RemoteException. */
    suspend fun check(): AppRelease?

    /**
     * [check], run on app start: only while the checkForUpdates setting is on, and at most once a
     * day. A failed check is retried on the next start. Null when it did not run, failed, or found
     * nothing newer.
     */
    suspend fun checkAutomatically(): AppRelease?

    /** The update started with [install]. */
    val installing: StateFlow<UpdateInstall>

    /**
     * Android's confirmation screens to start, each once. Collect only while the app is in front:
     * Android doesn't let an app in the background start one, so it waits here until then.
     */
    val confirmations: Flow<Intent>

    /**
     * Downloads [release]'s APK and hands it to Android, which asks the user to confirm ([confirmations]).
     * Called again while Android is asking, it brings the confirmation back. Does nothing while a
     * download runs, or for a release without an APK.
     */
    fun install(release: AppRelease)
}

/** The installed app's version name, e.g. "0.1.1". */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class InstalledVersionName

@Singleton
internal class GitHubAppUpdateRepository @Inject constructor(
    private val releases: GitHubReleaseClient,
    private val preferences: UserPreferencesDataSource,
    private val clock: Clock,
    @InstalledVersionName override val installedVersion: String,
    private val installer: ApkInstaller,
    @ApplicationScope private val scope: CoroutineScope,
    @Dispatcher(SegueDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : AppUpdateRepository {
    private val mutableNewerRelease = MutableStateFlow<AppRelease?>(null)
    override val newerRelease: StateFlow<AppRelease?> = mutableNewerRelease.asStateFlow()

    private val mutableInstalling = MutableStateFlow<UpdateInstall>(UpdateInstall.Idle)
    override val installing: StateFlow<UpdateInstall> = mutableInstalling.asStateFlow()

    private val confirmationsToStart = Channel<Intent>(Channel.CONFLATED)
    override val confirmations: Flow<Intent> = confirmationsToStart.receiveAsFlow()

    /** The confirmation of the update in [UpdateInstall.Confirming]. */
    @Volatile
    private var confirmation: Intent? = null

    override suspend fun check(): AppRelease? {
        val latest = withContext(ioDispatcher) {
            try {
                releases.latest()
            } catch (e: IOException) {
                throw RemoteException.Unreachable(e)
            }
        }
        val version = latest.tagName.removePrefix("v")
        // A local build is signed with another key, so Android would refuse the APK after the download.
        val apk = if (installedVersion.endsWith(LOCAL_BUILD_SUFFIX)) null else latest.apk()
        return AppRelease(version, latest.htmlUrl, apk)
            .takeIf { isNewerVersion(version, installedVersion) }
            .also { mutableNewerRelease.value = it }
    }

    override suspend fun checkAutomatically(): AppRelease? {
        if (!preferences.preferences.first().checkForUpdates) return null
        val now = clock.nowMillis()
        val last = preferences.lastUpdateCheckMillis()
        // A clock set back since the last check counts as due.
        if (last != null && now - last in 0 until CHECK_INTERVAL_MILLIS) return null
        return try {
            check().also { preferences.setLastUpdateCheckMillis(now) }
        } catch (_: RemoteException) {
            null
        }
    }

    override fun install(release: AppRelease) {
        val apk = release.apk ?: return
        while (true) {
            val current = mutableInstalling.value
            if (current is UpdateInstall.Downloading) return
            if (current == UpdateInstall.Confirming) {
                confirmation?.let(confirmationsToStart::trySend)
                return
            }
            if (mutableInstalling.compareAndSet(current, UpdateInstall.Downloading(percent = 0))) break
        }
        scope.launch {
            mutableInstalling.value = try {
                val outcome = installer.install(
                    sizeBytes = apk.sizeBytes,
                    write = { out -> download(apk, out) },
                    onConfirm = { intent ->
                        confirmation = intent
                        mutableInstalling.value = UpdateInstall.Confirming
                        confirmationsToStart.trySend(intent)
                    },
                )
                when (outcome) {
                    InstallOutcome.Installed, InstallOutcome.Cancelled -> UpdateInstall.Idle
                    InstallOutcome.Refused -> UpdateInstall.Failed(UpdateFailure.Install)
                }
            } catch (_: IOException) {
                UpdateInstall.Failed(UpdateFailure.Download)
            }
            confirmation = null
        }
    }

    private fun download(apk: ReleaseApk, out: OutputStream) {
        val sha256 = MessageDigest.getInstance("SHA-256")
        releases.download(apk.url, DigestOutputStream(out, sha256)) { bytes ->
            val percent = (bytes * PERCENT / apk.sizeBytes.coerceAtLeast(1)).toInt().coerceAtMost(PERCENT)
            mutableInstalling.value = UpdateInstall.Downloading(percent)
        }
        val actual = sha256.digest().joinToString("") { "%02x".format(it) }
        if (apk.sha256 != null && actual != apk.sha256) throw IOException("The APK's SHA-256 is $actual")
    }

    private fun NetworkRelease.apk(): ReleaseApk? {
        val asset = assets.firstOrNull { it.name.endsWith(".apk") } ?: return null
        val sha256 = asset.digest?.takeIf { it.startsWith(SHA256_PREFIX) }?.removePrefix(SHA256_PREFIX)
        return ReleaseApk(asset.downloadUrl, asset.size, sha256?.lowercase())
    }

    private companion object {
        const val PERCENT = 100
        const val LOCAL_BUILD_SUFFIX = "-dev"
        const val SHA256_PREFIX = "sha256:"
        const val CHECK_INTERVAL_MILLIS = 24 * 60 * 60 * 1_000L
    }
}

/**
 * True if [candidate] is a later version than [installed]. Both are dotted numbers like "0.1.10";
 * missing parts count as 0, and a part counts by its leading digits ("2-beta" is 2).
 */
internal fun isNewerVersion(candidate: String, installed: String): Boolean {
    val a = versionParts(candidate)
    val b = versionParts(installed)
    for (i in 0 until maxOf(a.size, b.size)) {
        val diff = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
        if (diff != 0) return diff > 0
    }
    return false
}

private fun versionParts(version: String): List<Int> =
    version.split('.').map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
