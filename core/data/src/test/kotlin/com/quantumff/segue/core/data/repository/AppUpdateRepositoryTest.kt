package com.quantumff.segue.core.data.repository

import android.content.Intent
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.testing.FakeClock
import com.quantumff.segue.core.data.update.ApkInstaller
import com.quantumff.segue.core.data.update.InstallOutcome
import com.quantumff.segue.core.datastore.UserPreferencesDataSource
import com.quantumff.segue.core.model.AppRelease
import com.quantumff.segue.core.model.ReleaseApk
import com.quantumff.segue.core.model.UpdateFailure
import com.quantumff.segue.core.model.UpdateInstall
import com.quantumff.segue.core.network.GitHubReleaseClient
import com.quantumff.segue.core.network.di.NetworkModule
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppUpdateRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val clock = FakeClock()
    private val installer = FakeApkInstaller()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private class Env(val repository: GitHubAppUpdateRepository, val preferences: UserPreferencesDataSource)

    private fun TestScope.env(installed: String = "0.1.1"): Env {
        val preferences = UserPreferencesDataSource(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "prefs.preferences_pb") },
        )
        val releases = GitHubReleaseClient(OkHttpClient(), NetworkModule.json(), server.url("/latest").toString())
        val repository = GitHubAppUpdateRepository(
            releases,
            preferences,
            clock,
            installed,
            installer,
            backgroundScope,
            StandardTestDispatcher(testScheduler),
        )
        return Env(repository, preferences)
    }

    private fun release(tag: String) = MockResponse.Builder()
        .body("""{"tag_name":"$tag","html_url":"https://github.com/QuantumFF/segue/releases/tag/$tag","draft":false}""")
        .build()

    @Test
    fun `HTTP errors and bodies that are not a release are unreachable`() = runTest {
        server.enqueue(MockResponse.Builder().code(403).build())
        server.enqueue(MockResponse.Builder().body("<html>").build())
        val repository = env().repository

        assertThat(
            runCatching {
                repository.check()
            }.exceptionOrNull(),
        ).isInstanceOf(RemoteException.Unreachable::class.java)
        assertThat(
            runCatching {
                repository.check()
            }.exceptionOrNull(),
        ).isInstanceOf(RemoteException.Unreachable::class.java)
    }

    @Test
    fun `the automatic check runs at most once a day`() = runTest {
        server.enqueue(release("v0.2.0"))
        server.enqueue(release("v0.2.0"))
        val repository = env().repository

        assertThat(repository.checkAutomatically()?.version).isEqualTo("0.2.0")
        clock.now += 23 * HOUR
        assertThat(repository.checkAutomatically()).isNull()
        assertThat(server.requestCount).isEqualTo(1)

        clock.now += HOUR
        assertThat(repository.checkAutomatically()?.version).isEqualTo("0.2.0")
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `a failed automatic check is retried on the next start`() = runTest {
        server.enqueue(MockResponse.Builder().code(500).build())
        server.enqueue(release("v0.2.0"))
        val repository = env().repository

        assertThat(repository.checkAutomatically()).isNull()
        assertThat(repository.checkAutomatically()?.version).isEqualTo("0.2.0")
    }

    @Test
    fun `the automatic check does nothing while it is turned off`() = runTest {
        val env = env()
        env.preferences.update { it.copy(checkForUpdates = false) }

        assertThat(env.repository.checkAutomatically()).isNull()
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `versions compare part by part as numbers`() {
        assertThat(isNewerVersion("0.1.10", "0.1.9")).isTrue()
        assertThat(isNewerVersion("1.0", "0.9.9")).isTrue()
        assertThat(isNewerVersion("0.2", "0.1.5")).isTrue()
        assertThat(isNewerVersion("0.1.1", "0.1.1")).isFalse()
        assertThat(isNewerVersion("0.1", "0.1.0")).isFalse()
        assertThat(isNewerVersion("0.1.0", "0.1.1")).isFalse()
        assertThat(isNewerVersion("0.2.0-beta", "0.1.1")).isTrue()
    }

    @Test
    fun `a release brings its APK, and none when it has no APK attached`() = runTest {
        server.enqueue(releaseWithAssets())
        server.enqueue(release("v0.2.0"))
        val repository = env().repository

        assertThat(repository.check()?.apk).isEqualTo(ReleaseApk("https://example.com/apk", 7, "bb"))
        assertThat(repository.check()?.apk).isNull()
    }

    @Test
    fun `installing hands the APK to Android, which asks until the user answers`() = runTest {
        server.enqueue(MockResponse.Builder().body(APK).build())
        val repository = env().repository
        val release = releaseWithApk()

        repository.install(release)
        assertThat(repository.installing.value).isEqualTo(UpdateInstall.Downloading(0))
        runCurrent()

        assertThat(installer.installed.toString()).isEqualTo(APK)
        assertThat(repository.installing.value).isEqualTo(UpdateInstall.Confirming)
        assertThat(repository.confirmations.first()).isSameInstanceAs(installer.confirmation)

        // Asks again without a second download.
        repository.install(release)
        assertThat(repository.confirmations.first()).isSameInstanceAs(installer.confirmation)
        assertThat(server.requestCount).isEqualTo(1)

        installer.answer.complete(InstallOutcome.Cancelled)
        runCurrent()
        assertThat(repository.installing.value).isEqualTo(UpdateInstall.Idle)
    }

    @Test
    fun `an APK that is not the released one is never installed, and can be tried again`() = runTest {
        server.enqueue(MockResponse.Builder().body("something else").build())
        server.enqueue(MockResponse.Builder().code(404).build())
        server.enqueue(MockResponse.Builder().body(APK).build())
        val repository = env().repository
        val release = releaseWithApk()

        repeat(2) {
            repository.install(release)
            runCurrent()
            assertThat(repository.installing.value).isEqualTo(UpdateInstall.Failed(UpdateFailure.Download))
        }

        repository.install(release)
        runCurrent()
        assertThat(repository.installing.value).isEqualTo(UpdateInstall.Confirming)
    }

    @Test
    fun `an APK Android refuses is a failed install`() = runTest {
        server.enqueue(MockResponse.Builder().body(APK).build())
        installer.answer.complete(InstallOutcome.Refused)
        val repository = env().repository
        val release = releaseWithApk()

        repository.install(release)
        runCurrent()

        assertThat(repository.installing.value).isEqualTo(UpdateInstall.Failed(UpdateFailure.Install))
    }

    @Test
    fun `a local build is not offered an APK, as Android would refuse it`() = runTest {
        server.enqueue(releaseWithAssets())

        val release = env(installed = "0.0.0-dev").repository.check()

        assertThat(release?.version).isEqualTo("0.2.0")
        assertThat(release?.apk).isNull()
    }

    @Test
    fun `what the automatic check found is still known after the user declines it`() = runTest {
        server.enqueue(releaseWithAssets())
        installer.answer.complete(InstallOutcome.Cancelled)
        val repository = env().repository
        repository.checkAutomatically()

        server.enqueue(MockResponse.Builder().body(APK).build())
        repository.install(releaseWithApk())
        runCurrent()

        assertThat(repository.installing.value).isEqualTo(UpdateInstall.Idle)
        assertThat(repository.newerRelease.value?.version).isEqualTo("0.2.0")
    }

    private fun releaseWithAssets() = MockResponse.Builder().body(
        """{"tag_name":"v0.2.0","html_url":"https://example.com","assets":[
        {"name":"segue-v0.2.0.aab","browser_download_url":"https://example.com/aab","size":9,"digest":"sha256:aa"},
        {"name":"segue-v0.2.0.apk","browser_download_url":"https://example.com/apk","size":7,"digest":"sha256:BB"}
        ]}""",
    ).build()

    private fun releaseWithApk() = AppRelease(
        version = "0.2.0",
        url = "https://example.com",
        apk = ReleaseApk(server.url("/apk").toString(), APK.length.toLong(), APK.encodeUtf8().sha256().hex()),
    )

    /** Asks for [confirmation] once the APK is written, then ends with [answer]. */
    private class FakeApkInstaller : ApkInstaller {
        val confirmation = Intent()
        val answer = CompletableDeferred<InstallOutcome>()
        var installed = ByteArrayOutputStream()

        override suspend fun install(
            sizeBytes: Long,
            write: (OutputStream) -> Unit,
            onConfirm: (Intent) -> Unit,
        ): InstallOutcome {
            installed = ByteArrayOutputStream().also(write)
            onConfirm(confirmation)
            return answer.await()
        }
    }

    private companion object {
        const val APK = "the APK"
        const val HOUR = 60 * 60 * 1_000L
    }
}
