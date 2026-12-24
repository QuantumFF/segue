package com.quantumff.segue.feature.settings

import android.os.Build
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.download.DownloadRepository
import com.quantumff.segue.core.data.repository.AppUpdateRepository
import com.quantumff.segue.core.data.repository.ServerRepository
import com.quantumff.segue.core.data.repository.UserPreferencesRepository
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.AccentSource
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.AppRelease
import com.quantumff.segue.core.model.DownloadPreferences
import com.quantumff.segue.core.model.PinnedCertificate
import com.quantumff.segue.core.model.Server
import com.quantumff.segue.core.model.StorageLimit
import com.quantumff.segue.core.model.StreamingQuality
import com.quantumff.segue.core.model.UpdateInstall
import com.quantumff.segue.core.model.UserPreferences
import com.quantumff.segue.core.model.hasHeaderErrors
import com.quantumff.segue.core.model.withoutBlankHeaders
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val servers: ImmutableList<Server> = persistentListOf(),
    val activeServerId: String? = null,
    val preferences: UserPreferences = UserPreferences(),
    val downloads: DownloadPreferences = DownloadPreferences(),
    val updateCheck: UpdateCheck = UpdateCheck.Idle,
    val updateInstall: UpdateInstall = UpdateInstall.Idle,
    /** The accent sources the picker offers on this device. */
    val accentSources: ImmutableList<AccentSource> = AccentSource.entries.toImmutableList(),
) {
    /** The newer release, once one is known. */
    val newerRelease: AppRelease?
        get() = when (updateInstall) {
            UpdateInstall.Idle -> (updateCheck as? UpdateCheck.Available)?.release
            is UpdateInstall.Downloading -> updateInstall.release
            is UpdateInstall.Confirming -> updateInstall.release
            is UpdateInstall.Failed -> updateInstall.release
        }

    /** What removing [server] does to the active server: the first one left takes over, as in the accounts. */
    fun removalOf(server: Server): ServerRemoval {
        if (server.id != activeServerId) return ServerRemoval.KeepsActive
        val next = servers.firstOrNull { it.id != server.id } ?: return ServerRemoval.SignsOut
        return ServerRemoval.SwitchesTo(next)
    }
}

/** What the remove dialog says happens to the active server. */
sealed interface ServerRemoval {
    /** The removed server isn't the active one. */
    data object KeepsActive : ServerRemoval

    /** [server] becomes active in place of the removed one. */
    data class SwitchesTo(val server: Server) : ServerRemoval

    /** No server is left, so the user is signed out. */
    data object SignsOut : ServerRemoval
}

/** The "Check for updates" row, after a check from Settings. */
sealed interface UpdateCheck {
    data object Idle : UpdateCheck

    data object Checking : UpdateCheck

    data object UpToDate : UpdateCheck

    data class Available(val release: AppRelease) : UpdateCheck

    data object Failed : UpdateCheck
}

/** A server's Advanced editor, with the edits not yet saved. */
data class AdvancedEditor(
    val server: Server,
    val options: AdvancedOptions,
    /** The "Trust self-signed certificate" switch. On, the review opens by itself. Off, the pin is dropped. */
    val trustSelfSigned: Boolean,
    /** The options the account has now. */
    val saved: AdvancedOptions = options,
    /** The connection check before saving is running. */
    val checking: Boolean = false,
    val error: AdvancedError? = null,
    /** The HTTP status or the server's message behind [error]. */
    val errorDetail: String? = null,
    /** The certificate the last check refused, if that is why it failed. */
    val certificate: PinnedCertificate? = null,
    /** The review sheet for [certificate] is open. */
    val reviewingCertificate: Boolean = false,
    /** Counts failed checks, so a failure repeating the last [error] is still a new one to show. */
    val failedAttempts: Int = 0,
) {
    /**
     * Whether Save has anything to do. A header left empty isn't a change. The switch alone is one: with
     * it on, the check before saving offers the certificate for review.
     */
    val hasChanges: Boolean
        get() = options.withoutBlankHeaders() != saved.withoutBlankHeaders() ||
            trustSelfSigned != (saved.pinnedCertificate != null)
}

/** Why the options were not saved. The wording follows the login screen (DESIGN.md §4.11). */
enum class AdvancedError {
    ServerNotFound,
    Unreachable,
    Tls,

    /** The certificate can be reviewed and trusted. */
    UntrustedCertificate,

    /** Not the certificate trusted before. It can be reviewed and trusted too. */
    CertificateChanged,
    NotSubsonic,
    ServerError,
    WrongCredentials,
    TokenAuthUnsupported,

    /** A custom header can't be sent. The editor shows which, so nothing was tried. */
    InvalidHeaders,

    /** The account's password can't be read any more. */
    SignedOut,
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val serverRepository: ServerRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val downloadRepository: DownloadRepository,
    private val updateRepository: AppUpdateRepository,
    private val snackbars: Snackbars,
) : ViewModel() {
    private val updateCheck = MutableStateFlow<UpdateCheck>(UpdateCheck.Idle)
    private val releasesToOpen = Channel<String>(Channel.CONFLATED)

    /** The installed version, e.g. "0.1.1". */
    val versionName: String = updateRepository.installedVersion

    /** Release page URLs to open in the browser: a check found a newer version that has no APK to install. */
    val openRelease: Flow<String> = releasesToOpen.receiveAsFlow()

    val uiState: StateFlow<SettingsUiState> = combine(
        serverRepository.servers,
        serverRepository.activeServer,
        preferencesRepository.preferences,
        downloadRepository.preferences,
        combine(updateCheck, updateRepository.installing, ::Pair),
    ) { servers, active, preferences, downloads, (updateCheck, updateInstall) ->
        SettingsUiState(
            servers = servers,
            activeServerId = active?.id,
            preferences = if (preferences.accentSource in ACCENT_SOURCES) {
                preferences
            } else {
                preferences.copy(accentSource = AccentSource.Fixed)
            },
            downloads = downloads,
            updateCheck = updateCheck,
            updateInstall = updateInstall,
            accentSources = ACCENT_SOURCES,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), SettingsUiState())

    /**
     * Makes [serverId] active and says "Switched to <name>". Tapping the server that already is does
     * nothing, so it starts no sync.
     */
    fun switchServer(serverId: String) = launch {
        if (serverRepository.activeServer.first()?.id == serverId) return@launch
        val server = serverRepository.servers.first().firstOrNull { it.id == serverId } ?: return@launch
        serverRepository.switchTo(serverId)
        snackbars.post(SnackbarText.of(R.string.feature_settings_switched_to, server.name))
    }

    fun removeServer(serverId: String) = launch { serverRepository.remove(serverId) }

    /** e.g. `updatePreferences { it.copy(themeMode = ThemeMode.Dark) }`. */
    fun updatePreferences(transform: (UserPreferences) -> UserPreferences) =
        launch { preferencesRepository.update(transform) }

    fun setDownloadQuality(quality: StreamingQuality) = launch { downloadRepository.setQuality(quality) }

    fun setDownloadWifiOnly(enabled: Boolean) = launch { downloadRepository.setWifiOnly(enabled) }

    fun setDownloadChargingOnly(enabled: Boolean) = launch { downloadRepository.setChargingOnly(enabled) }

    fun setOfflineMode(enabled: Boolean) = launch { downloadRepository.setForceOffline(enabled) }

    fun setStorageLimit(limit: StorageLimit) = launch { downloadRepository.setStorageLimit(limit) }

    // Unsaved edits live only here, so they survive rotation and header values are never written
    // to saved state.
    private val mutableEditor = MutableStateFlow<AdvancedEditor?>(null)

    /** The open Advanced editor, or null. */
    val editor: StateFlow<AdvancedEditor?> = mutableEditor.asStateFlow()

    /** The connection check [saveAdvanced] started. */
    private var check: Job? = null

    init {
        // Opened from the start notice: that server's editor. Once only.
        savedStateHandle.remove<String>(KEY_REVIEW_SERVER_ID)?.let(::openAdvanced)
    }

    /** Opens [serverId]'s Advanced editor, with the review ready when its certificate is known to have changed. */
    fun openAdvanced(serverId: String) = launch {
        val server = serverRepository.servers.first().firstOrNull { it.id == serverId } ?: return@launch
        val options = serverRepository.advancedOptions(serverId)
        if (options == null) {
            snackbars.post(SnackbarText.of(R.string.feature_settings_advanced_signed_out, server.name))
            return@launch
        }
        val changed = serverRepository.certificateChange.value?.takeIf { it.serverId == serverId }
        mutableEditor.value = AdvancedEditor(
            server = server,
            options = options,
            trustSelfSigned = options.pinnedCertificate != null,
            error = changed?.let { AdvancedError.CertificateChanged },
            certificate = changed?.certificate,
            reviewingCertificate = changed != null,
        )
    }

    /** Drops the edits, and stops a check that is still running. */
    fun closeAdvanced() {
        check?.cancel()
        mutableEditor.value = null
    }

    fun setAdvancedOptions(options: AdvancedOptions) = edit {
        it.copy(
            options = options,
            error = null,
            errorDetail = null,
            certificate = null,
            reviewingCertificate = false,
        )
    }

    fun setTrustSelfSigned(trust: Boolean) = edit {
        it.copy(
            trustSelfSigned = trust,
            reviewingCertificate = trust && it.certificate != null,
            // Off stops trusting what was pinned.
            options = if (trust) it.options else it.options.copy(pinnedCertificate = null),
        )
    }

    /** Opens the review sheet for the refused certificate. */
    fun reviewCertificate() = edit { it.copy(reviewingCertificate = it.certificate != null) }

    fun dismissCertificate() = edit { it.copy(reviewingCertificate = false) }

    /** Pins the reviewed certificate in place of any other, and saves. */
    fun trustCertificate() {
        val certificate = mutableEditor.value?.certificate ?: return
        // A pinned certificate keeps the switch on: turning it off is how to drop it.
        edit { it.copy(trustSelfSigned = true, options = it.options.copy(pinnedCertificate = certificate)) }
        saveAdvanced()
    }

    /** Checks the connection with the edited options and saves them if it works. */
    fun saveAdvanced() {
        val editing = mutableEditor.value?.takeUnless { it.checking } ?: return
        if (editing.options.hasHeaderErrors) {
            edit { it.failed(AdvancedError.InvalidHeaders) }
            return
        }
        val options = editing.options.withoutBlankHeaders()
        edit {
            it.copy(checking = true, error = null, errorDetail = null, certificate = null, reviewingCertificate = false)
        }
        check = viewModelScope.launch {
            try {
                serverRepository.updateAdvancedOptions(editing.server.id, options)
                mutableEditor.value = null
                snackbars.post(SnackbarText.of(R.string.feature_settings_advanced_saved, editing.server.name))
            } catch (e: RemoteException) {
                val certificate = (e as? RemoteException.UntrustedCertificate)?.certificate
                edit { it.failed(e.toAdvancedError(options), e.detail(), certificate) }
            }
        }
    }

    private fun edit(transform: (AdvancedEditor) -> AdvancedEditor) {
        mutableEditor.update { it?.let(transform) }
    }

    /**
     * The update row: installs the newer release once one is known, or brings Android's confirmation
     * back. Before that it asks GitHub for the latest release.
     */
    fun onUpdateClick() {
        val release = SettingsUiState(
            updateCheck = updateCheck.value,
            updateInstall = updateRepository.installing.value,
        ).newerRelease
        when {
            release == null -> checkForUpdates()
            release.apk == null -> releasesToOpen.trySend(release.url)
            else -> updateRepository.install(release)
        }
    }

    private fun checkForUpdates() {
        if (updateCheck.value == UpdateCheck.Checking) return
        updateCheck.value = UpdateCheck.Checking
        launch {
            updateCheck.value = try {
                val release = updateRepository.check()
                if (release == null) {
                    UpdateCheck.UpToDate
                } else {
                    if (release.apk == null) releasesToOpen.send(release.url)
                    UpdateCheck.Available(release)
                }
            } catch (_: RemoteException) {
                UpdateCheck.Failed
            }
        }
    }

    private fun AdvancedEditor.failed(
        error: AdvancedError,
        detail: String? = null,
        certificate: PinnedCertificate? = null,
    ) = copy(
        checking = false,
        error = error,
        errorDetail = detail,
        certificate = certificate,
        reviewingCertificate = certificate != null && trustSelfSigned,
        failedAttempts = failedAttempts + 1,
    )

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        /** Matches the `reviewServerId` property of the settings route. */
        const val KEY_REVIEW_SERVER_ID = "reviewServerId"

        private const val STOP_TIMEOUT_MILLIS = 5_000L

        /**
         * Material You needs Android 12 (API 31). Below that it is left out, and a stored Material You
         * is shown as Fixed, which is what the theme falls back to there.
         */
        private val ACCENT_SOURCES: ImmutableList<AccentSource> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                AccentSource.entries.toImmutableList()
            } else {
                (AccentSource.entries - AccentSource.MaterialYou).toImmutableList()
            }

        /** Streaming quality choices: the original file, or a transcode Navidrome can produce. */
        val STREAMING_QUALITIES: ImmutableList<StreamingQuality> = persistentListOf(
            StreamingQuality.Original,
            StreamingQuality(maxBitRateKbps = 320, format = "mp3"),
            StreamingQuality(maxBitRateKbps = 192, format = "mp3"),
            StreamingQuality(maxBitRateKbps = 128, format = "mp3"),
            StreamingQuality(maxBitRateKbps = 192, format = "opus"),
            StreamingQuality(maxBitRateKbps = 128, format = "opus"),
            StreamingQuality(maxBitRateKbps = 96, format = "opus"),
        )
    }
}

private const val HTTP_NOT_FOUND = 404

private fun RemoteException.toAdvancedError(options: AdvancedOptions): AdvancedError = when (this) {
    is RemoteException.AuthFailed -> when {
        !tokenAuthUnsupported -> AdvancedError.WrongCredentials

        // Legacy authentication is already on, so there is no switch to point at.
        options.legacyAuth -> AdvancedError.ServerError

        else -> AdvancedError.TokenAuthUnsupported
    }

    is RemoteException.UntrustedCertificate ->
        if (pinnedCertificateChanged) AdvancedError.CertificateChanged else AdvancedError.UntrustedCertificate

    is RemoteException.Unreachable -> when {
        isTlsFailure -> AdvancedError.Tls
        isUnknownHost -> AdvancedError.ServerNotFound
        httpCode == HTTP_NOT_FOUND -> AdvancedError.NotSubsonic
        httpCode != null -> AdvancedError.ServerError
        else -> AdvancedError.Unreachable
    }

    // A 200 answer that is not a Subsonic response, such as a web page at the address.
    is RemoteException.ServerError -> if (serverMessage ==
        null
    ) {
        AdvancedError.NotSubsonic
    } else {
        AdvancedError.ServerError
    }

    is RemoteException.NotFound -> AdvancedError.NotSubsonic

    is RemoteException.NotSignedIn -> AdvancedError.SignedOut
}

private fun RemoteException.detail(): String? = when (this) {
    is RemoteException.Unreachable -> httpCode?.let { "HTTP $it" }
    is RemoteException.ServerError -> serverMessage
    else -> null
}
