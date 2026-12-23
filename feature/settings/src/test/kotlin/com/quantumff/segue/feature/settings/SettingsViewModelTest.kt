package com.quantumff.segue.feature.settings

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.repository.CertificateChange
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.AppRelease
import com.quantumff.segue.core.model.CustomHeader
import com.quantumff.segue.core.model.DownloadPreferences
import com.quantumff.segue.core.model.PinnedCertificate
import com.quantumff.segue.core.model.ReplayGainTarget
import com.quantumff.segue.core.model.StorageLimit
import com.quantumff.segue.core.model.StreamingQuality
import com.quantumff.segue.core.model.ThemeMode
import com.quantumff.segue.core.model.UserPreferences
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.repository.FakeAppUpdateRepository
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeServerRepository
import com.quantumff.segue.core.testing.repository.FakeUserPreferencesRepository
import java.io.IOException
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class SettingsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val servers = FakeServerRepository()
    private val preferences = FakeUserPreferencesRepository()

    // Lazy: viewModelScope must be created after MainDispatcherRule has installed the test dispatcher.
    private val downloads = FakeDownloadRepository()
    private val updates = FakeAppUpdateRepository()
    private val snackbars = Snackbars()
    private val viewModel by lazy {
        SettingsViewModel(SavedStateHandle(), servers, preferences, downloads, updates, snackbars)
    }

    private val home = TestData.server.copy(id = "home", name = "Home")

    private val pin = PinnedCertificate("key", "CN=music", "CN=music", 0, "cert")
    private val renewed = PinnedCertificate("key2", "CN=music", "CN=music", 0, "cert2")
    private val tokenHeader = AdvancedOptions(customHeaders = persistentListOf(CustomHeader("X-Token", "t0ken")))

    private fun certificateRefused(certificate: PinnedCertificate, changed: Boolean) =
        RemoteException.UntrustedCertificate(certificate, changed, IOException())

    private fun openHome(options: AdvancedOptions = AdvancedOptions()) {
        servers.serversState.value = listOf(TestData.server, home)
        servers.activeId.value = TestData.server.id
        servers.optionsById["home"] = options
        viewModel.openAdvanced("home")
    }

    private val editor get() = checkNotNull(viewModel.editor.value)

    @Test
    fun theEditorLoadsTheServersOptions() = runTest {
        openHome(tokenHeader.copy(pinnedCertificate = pin))

        assertThat(editor.server).isEqualTo(home)
        assertThat(editor.options).isEqualTo(tokenHeader.copy(pinnedCertificate = pin))
        // A server with a trusted certificate has opted in to reviewing a new one.
        assertThat(editor.trustSelfSigned).isTrue()
        assertThat(editor.error).isNull()
    }

    @Test
    fun onlyARealChangeCanBeSaved() = runTest {
        openHome(tokenHeader)
        assertThat(editor.hasChanges).isFalse()

        // A header not filled in yet is dropped on Save.
        viewModel.setAdvancedOptions(
            tokenHeader.copy(customHeaders = (tokenHeader.customHeaders + CustomHeader("", "")).toImmutableList()),
        )
        assertThat(editor.hasChanges).isFalse()

        viewModel.setAdvancedOptions(tokenHeader.copy(legacyAuth = true))
        assertThat(editor.hasChanges).isTrue()
        viewModel.setAdvancedOptions(tokenHeader)
        assertThat(editor.hasChanges).isFalse()

        // Saving with the switch on offers an untrusted certificate for review.
        viewModel.setTrustSelfSigned(true)
        assertThat(editor.hasChanges).isTrue()
    }

    @Test
    fun aSignedOutServerOpensNoEditorAndSaysWhy() = runTest {
        servers.signedOut += "home"

        openHome()

        assertThat(viewModel.editor.value).isNull()
        assertThat(snackbars.current.value?.text)
            .isEqualTo(SnackbarText.of(R.string.feature_settings_advanced_signed_out, "Home"))
    }

    @Test
    fun savingStoresTheOptionsClosesTheEditorAndSaysSo() = runTest {
        openHome()
        val typed = persistentListOf(CustomHeader(" X-Token ", "t0ken"), CustomHeader("", ""))
        viewModel.setAdvancedOptions(AdvancedOptions(customHeaders = typed))

        viewModel.saveAdvanced()

        assertThat(servers.optionUpdates).containsExactly("home" to tokenHeader)
        assertThat(viewModel.editor.value).isNull()
        assertThat(servers.switches).isEmpty()
        assertThat(snackbars.current.value?.text)
            .isEqualTo(SnackbarText.of(R.string.feature_settings_advanced_saved, "Home"))
    }

    @Test
    fun aFailedCheckKeepsTheEditsAndShowsTheError() = runTest {
        openHome()
        servers.updateError = { RemoteException.Unreachable(IOException(), httpCode = 403) }
        viewModel.setAdvancedOptions(tokenHeader)

        viewModel.saveAdvanced()

        assertThat(editor.options).isEqualTo(tokenHeader)
        assertThat(editor.checking).isFalse()
        assertThat(editor.error).isEqualTo(AdvancedError.ServerError)
        assertThat(editor.errorDetail).isEqualTo("HTTP 403")
        assertThat(editor.hasChanges).isTrue()
        assertThat(servers.optionsById["home"]).isEqualTo(AdvancedOptions())

        viewModel.setAdvancedOptions(tokenHeader.copy(legacyAuth = true))
        assertThat(editor.error).isNull()
    }

    @Test
    fun aHeaderThatCannotBeSentBlocksSaving() = runTest {
        openHome()
        viewModel.setAdvancedOptions(AdvancedOptions(customHeaders = persistentListOf(CustomHeader("Host", "x"))))

        viewModel.saveAdvanced()

        assertThat(editor.error).isEqualTo(AdvancedError.InvalidHeaders)
        assertThat(servers.optionUpdates).isEmpty()
    }

    @Test
    fun aRunningCheckShowsAndClosingTheEditorSavesNothing() = runTest {
        openHome()
        val gate = CompletableDeferred<Unit>()
        servers.updateGate = gate
        viewModel.setAdvancedOptions(tokenHeader)
        viewModel.saveAdvanced()
        assertThat(editor.checking).isTrue()

        viewModel.closeAdvanced()
        gate.complete(Unit)

        assertThat(viewModel.editor.value).isNull()
        assertThat(servers.optionsById["home"]).isEqualTo(AdvancedOptions())
    }

    @Test
    fun certificateChangedLeadsToReviewAndAcceptingReplacesThePinAndSaves() = runTest {
        openHome(AdvancedOptions(pinnedCertificate = pin))
        servers.updateError = {
            certificateRefused(renewed, changed = true).takeIf { _ -> it.pinnedCertificate != renewed }
        }

        viewModel.saveAdvanced()

        assertThat(editor.error).isEqualTo(AdvancedError.CertificateChanged)
        assertThat(editor.certificate).isEqualTo(renewed)
        assertThat(editor.reviewingCertificate).isTrue()

        viewModel.trustCertificate()

        assertThat(servers.optionsById["home"]).isEqualTo(AdvancedOptions(pinnedCertificate = renewed))
        assertThat(viewModel.editor.value).isNull()
    }

    @Test
    fun turningTrustSelfSignedOffAndSavingDropsThePin() = runTest {
        openHome(AdvancedOptions(pinnedCertificate = pin))

        viewModel.setTrustSelfSigned(false)
        viewModel.saveAdvanced()

        assertThat(servers.optionsById["home"]).isEqualTo(AdvancedOptions())
    }

    @Test
    fun anUnpinnedServersCertificateWaitsForReviewToBeAskedFor() = runTest {
        openHome()
        servers.updateError = { certificateRefused(pin, changed = false) }

        viewModel.saveAdvanced()

        assertThat(editor.error).isEqualTo(AdvancedError.UntrustedCertificate)
        assertThat(editor.reviewingCertificate).isFalse()
        viewModel.reviewCertificate()
        assertThat(editor.reviewingCertificate).isTrue()
        viewModel.dismissCertificate()
        assertThat(editor.reviewingCertificate).isFalse()
    }

    @Test
    fun openedFromTheStartNoticeTheReviewIsReady() = runTest {
        servers.certificateChange.value = CertificateChange("home", "Home", renewed)
        servers.serversState.value = listOf(home)
        servers.optionsById["home"] = AdvancedOptions(pinnedCertificate = pin)
        val fromNotice = SavedStateHandle(mapOf(SettingsViewModel.KEY_REVIEW_SERVER_ID to "home"))

        val viewModel = SettingsViewModel(fromNotice, servers, preferences, downloads, updates, snackbars)

        val editor = checkNotNull(viewModel.editor.value)
        assertThat(editor.error).isEqualTo(AdvancedError.CertificateChanged)
        assertThat(editor.certificate).isEqualTo(renewed)
        assertThat(editor.reviewingCertificate).isTrue()
        assertThat(fromNotice.keys()).isEmpty()
    }

    @Test
    fun stateShowsServersAndTheActiveOne() = runTest {
        servers.serversState.value = listOf(TestData.server, home)
        servers.activeId.value = "home"

        viewModel.uiState.test {
            val state = expectMostRecentItem()
            assertThat(state.servers.map { it.id }).containsExactly(TestData.server.id, "home").inOrder()
            assertThat(state.activeServerId).isEqualTo("home")
        }
    }

    @Test
    fun preferenceUpdatesReachTheRepositoryAndShowInState() = runTest {
        viewModel.updatePreferences { it.copy(themeMode = ThemeMode.Black) }
        viewModel.updatePreferences { it.copy(replayGainTarget = ReplayGainTarget.Ebu) }

        val expected = UserPreferences(themeMode = ThemeMode.Black, replayGainTarget = ReplayGainTarget.Ebu)
        assertThat(preferences.preferences.value).isEqualTo(expected)
        viewModel.uiState.test {
            assertThat(expectMostRecentItem().preferences).isEqualTo(expected)
        }
    }

    @Test
    fun switchAndRemoveServer() = runTest {
        servers.serversState.value = listOf(TestData.server, home)
        servers.activeId.value = TestData.server.id

        viewModel.switchServer("home")
        assertThat(servers.activeId.value).isEqualTo("home")
        val switched = SnackbarText.of(R.string.feature_settings_switched_to, "Home")
        assertThat(snackbars.current.value?.text).isEqualTo(switched)

        viewModel.removeServer("home")
        assertThat(servers.serversState.value.map { it.id }).containsExactly(TestData.server.id)
        assertThat(servers.activeId.value).isEqualTo(TestData.server.id)
    }

    @Test
    fun tappingTheActiveServerNeitherSwitchesNorSyncs() = runTest {
        servers.serversState.value = listOf(TestData.server, home)
        servers.activeId.value = "home"

        viewModel.switchServer("home")

        assertThat(servers.switches).isEmpty()
        assertThat(snackbars.current.value).isNull()
    }

    @Test
    fun removingTheActiveServerNamesTheOneThatTakesOverOrSignsOut() = runTest {
        servers.serversState.value = listOf(TestData.server, home)
        servers.activeId.value = "home"

        viewModel.uiState.test {
            val state = expectMostRecentItem()
            assertThat(state.removalOf(home)).isEqualTo(ServerRemoval.SwitchesTo(TestData.server))
            assertThat(state.removalOf(TestData.server)).isEqualTo(ServerRemoval.KeepsActive)

            servers.remove(TestData.server.id)
            assertThat(expectMostRecentItem().removalOf(home)).isEqualTo(ServerRemoval.SignsOut)
        }
    }

    @Test
    fun downloadSettersReachTheRepositoryAndShowInState() = runTest {
        val mp3 = StreamingQuality(maxBitRateKbps = 192, format = "mp3")
        viewModel.setDownloadQuality(mp3)
        viewModel.setDownloadWifiOnly(false)
        viewModel.setDownloadChargingOnly(true)
        viewModel.setOfflineMode(true)
        viewModel.setStorageLimit(StorageLimit.Gb10)

        viewModel.uiState.test {
            assertThat(expectMostRecentItem().downloads).isEqualTo(
                DownloadPreferences(
                    quality = mp3,
                    wifiOnly = false,
                    chargingOnly = true,
                    forceOffline = true,
                    storageLimit = StorageLimit.Gb10,
                ),
            )
        }
    }

    @Test
    fun checkForUpdatesOpensANewerReleaseAndShowsItsVersion() = runTest {
        updates.latest = AppRelease("0.2.0", "https://github.com/QuantumFF/segue/releases/tag/v0.2.0")

        viewModel.openRelease.test {
            viewModel.checkForUpdates()
            assertThat(awaitItem()).isEqualTo("https://github.com/QuantumFF/segue/releases/tag/v0.2.0")
        }
        viewModel.uiState.test {
            assertThat(expectMostRecentItem().updateCheck).isEqualTo(UpdateCheck.Available("0.2.0"))
        }
    }

    @Test
    fun checkForUpdatesShowsUpToDateOrFailedWithoutOpeningAnything() = runTest {
        viewModel.uiState.test {
            viewModel.checkForUpdates()
            assertThat(expectMostRecentItem().updateCheck).isEqualTo(UpdateCheck.UpToDate)

            updates.error = RemoteException.Unreachable(IOException("offline"))
            viewModel.checkForUpdates()
            assertThat(expectMostRecentItem().updateCheck).isEqualTo(UpdateCheck.Failed)
        }
        viewModel.openRelease.test { expectNoEvents() }
    }
}
