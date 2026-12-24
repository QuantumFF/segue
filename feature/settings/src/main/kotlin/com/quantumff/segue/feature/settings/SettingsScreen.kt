package com.quantumff.segue.feature.settings

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.designsystem.advanced.CertificateReviewSheet
import com.quantumff.segue.core.designsystem.component.PickerSheet
import com.quantumff.segue.core.designsystem.component.SegueIconButton
import com.quantumff.segue.core.designsystem.component.SegueSwitch
import com.quantumff.segue.core.designsystem.component.SegueTextButton
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.AccentPreset as AccentPresetColors
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.util.openLink
import com.quantumff.segue.core.model.AccentPreset
import com.quantumff.segue.core.model.AccentSource
import com.quantumff.segue.core.model.AppRelease
import com.quantumff.segue.core.model.DownloadPreferences
import com.quantumff.segue.core.model.ReplayGainMode
import com.quantumff.segue.core.model.ReplayGainTarget
import com.quantumff.segue.core.model.Server
import com.quantumff.segue.core.model.StorageLimit
import com.quantumff.segue.core.model.StreamingQuality
import com.quantumff.segue.core.model.ThemeMode
import com.quantumff.segue.core.model.UpdateFailure
import com.quantumff.segue.core.model.UpdateInstall
import com.quantumff.segue.core.model.UserPreferences
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/** Settings (DESIGN.md §4.10). Stateful wrapper. */
@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    onDownloadsClick: () -> Unit,
    onAddServerClick: () -> Unit,
    onLicensesClick: () -> Unit,
    modifier: Modifier = Modifier,
    section: SettingsSection? = null,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(viewModel, uriHandler) {
        viewModel.openRelease.collect { url -> uriHandler.openLink(url) }
    }
    val context = LocalContext.current
    val playOnBluetoothConnect = { on: Boolean ->
        viewModel.updatePreferences { it.copy(playOnBluetoothConnect = on) }
    }
    val bluetoothPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) playOnBluetoothConnect(true)
    }
    // Without the permission no connection is ever heard, so a revoked permission turns the switch off.
    val playsOnBluetoothConnect = uiState.preferences.playOnBluetoothConnect
    LifecycleResumeEffect(playsOnBluetoothConnect) {
        if (playsOnBluetoothConnect && !hasBluetoothConnectPermission(context)) playOnBluetoothConnect(false)
        onPauseOrDispose {}
    }
    val offerRemoteQueueInNotification = { on: Boolean ->
        viewModel.updatePreferences { it.copy(offerRemoteQueueInNotification = on) }
    }
    // Without the permission the notification never shows, so the switch reads off and turning it on
    // asks. The choice itself is kept: granting the permission later, here or in system settings,
    // brings it back.
    var canNotify by remember { mutableStateOf(hasNotificationPermission(context)) }
    LifecycleResumeEffect(context) {
        canNotify = hasNotificationPermission(context)
        onPauseOrDispose {}
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        canNotify = it
        if (it) offerRemoteQueueInNotification(true)
    }
    val actions = remember(
        viewModel,
        onDownloadsClick,
        onAddServerClick,
        onLicensesClick,
        bluetoothPermission,
        notificationPermission,
        uriHandler,
    ) {
        SettingsActions(
            onSwitchServer = viewModel::switchServer,
            onRemoveServer = viewModel::removeServer,
            onAddServer = onAddServerClick,
            onThemeMode = { mode -> viewModel.updatePreferences { it.copy(themeMode = mode) } },
            onAccentSource = { source -> viewModel.updatePreferences { it.copy(accentSource = source) } },
            onAccentPreset = { preset -> viewModel.updatePreferences { it.copy(accentPreset = preset) } },
            onReplayGainMode = { mode -> viewModel.updatePreferences { it.copy(replayGainMode = mode) } },
            onReplayGainTarget = { target -> viewModel.updatePreferences { it.copy(replayGainTarget = target) } },
            onReplayGainBoost = { on -> viewModel.updatePreferences { it.copy(replayGainBoost = on) } },
            onWifiQuality = { quality -> viewModel.updatePreferences { it.copy(wifiStreamingQuality = quality) } },
            onCellularQuality = { quality ->
                viewModel.updatePreferences { it.copy(cellularStreamingQuality = quality) }
            },
            onStreamCacheSize = { mb -> viewModel.updatePreferences { it.copy(streamCacheSizeMb = mb) } },
            onStopWhenPaused = { minutes -> viewModel.updatePreferences { it.copy(stopWhenPausedMinutes = minutes) } },
            onPlayOnBluetoothConnect = { on ->
                if (on && !hasBluetoothConnectPermission(context)) {
                    bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                } else {
                    playOnBluetoothConnect(on)
                }
            },
            onOfferRemoteQueueInNotification = { on ->
                if (on && !hasNotificationPermission(context)) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    offerRemoteQueueInNotification(on)
                }
            },
            onDownloads = onDownloadsClick,
            onQueueSync = { on -> viewModel.updatePreferences { it.copy(queueSyncEnabled = on) } },
            onAdoptRemoteQueue = { on -> viewModel.updatePreferences { it.copy(adoptRemoteQueueAutomatically = on) } },
            onLicenses = onLicensesClick,
            onDownloadQuality = viewModel::setDownloadQuality,
            onDownloadWifiOnly = viewModel::setDownloadWifiOnly,
            onDownloadChargingOnly = viewModel::setDownloadChargingOnly,
            onOfflineMode = viewModel::setOfflineMode,
            onStorageLimit = viewModel::setStorageLimit,
            onUpdate = viewModel::onUpdateClick,
            onWhatsNew = uriHandler::openLink,
            onAutoUpdateCheck = { on -> viewModel.updatePreferences { it.copy(checkForUpdates = on) } },
            onAdvanced = { viewModel.openAdvanced(it) },
        )
    }
    val editor by viewModel.editor.collectAsStateWithLifecycle()
    // Keeps the list's scroll position while the editor replaces it.
    val list = rememberSaveableStateHolder()
    val editing = editor
    if (editing == null) {
        list.SaveableStateProvider("settings") {
            SettingsContent(
                uiState = uiState,
                versionName = viewModel.versionName,
                actions = actions,
                onBackClick = onBackClick,
                modifier = modifier,
                canNotify = canNotify,
                section = section,
            )
        }
    } else {
        BackHandler(onBack = viewModel::closeAdvanced)
        AdvancedOptionsScreen(
            editor = editing,
            onBackClick = viewModel::closeAdvanced,
            onOptionsChange = viewModel::setAdvancedOptions,
            onTrustSelfSignedChange = viewModel::setTrustSelfSigned,
            onReviewCertificateClick = viewModel::reviewCertificate,
            onSaveClick = viewModel::saveAdvanced,
            modifier = modifier,
        )
        val certificate = editing.certificate
        if (certificate != null && editing.reviewingCertificate) {
            CertificateReviewSheet(
                certificate = certificate,
                changed = editing.error == AdvancedError.CertificateChanged,
                onTrustClick = viewModel::trustCertificate,
                onDismissRequest = viewModel::dismissCertificate,
            )
        }
    }
}

/** Every event the settings screen raises. */
class SettingsActions(
    val onSwitchServer: (String) -> Unit,
    val onRemoveServer: (String) -> Unit,
    val onAddServer: () -> Unit,
    val onThemeMode: (ThemeMode) -> Unit,
    val onAccentSource: (AccentSource) -> Unit,
    val onAccentPreset: (AccentPreset) -> Unit,
    val onReplayGainMode: (ReplayGainMode) -> Unit,
    val onReplayGainTarget: (ReplayGainTarget) -> Unit,
    val onReplayGainBoost: (Boolean) -> Unit,
    val onWifiQuality: (StreamingQuality) -> Unit,
    val onCellularQuality: (StreamingQuality) -> Unit,
    val onStreamCacheSize: (Int) -> Unit,
    val onStopWhenPaused: (Int) -> Unit,
    val onDownloads: () -> Unit,
    val onQueueSync: (Boolean) -> Unit,
    val onAdoptRemoteQueue: (Boolean) -> Unit,
    val onLicenses: () -> Unit,
    val onDownloadQuality: (StreamingQuality) -> Unit = {},
    val onDownloadWifiOnly: (Boolean) -> Unit = {},
    val onDownloadChargingOnly: (Boolean) -> Unit = {},
    val onOfflineMode: (Boolean) -> Unit = {},
    val onStorageLimit: (StorageLimit) -> Unit = {},
    val onUpdate: () -> Unit = {},
    val onWhatsNew: (String) -> Unit = {},
    val onAutoUpdateCheck: (Boolean) -> Unit = {},
    val onPlayOnBluetoothConnect: (Boolean) -> Unit = {},
    val onOfferRemoteQueueInNotification: (Boolean) -> Unit = {},
    val onAdvanced: (String) -> Unit = {},
) {
    companion object {
        val None = SettingsActions(
            {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
        )
    }
}

/** A group of settings the screen can open at. */
enum class SettingsSection(
    /** The group's key among [SettingsContent]'s items. */
    internal val groupKey: String,
) {
    /** Downloads & storage, with the Offline mode switch: where the offline chip sends the user in Offline mode. */
    DownloadsAndStorage("storage"),

    /** About, with the update row: where the update snackbar sends the user to follow the download. */
    About("about"),
}

/**
 * The index of the item keyed [key] among the items [content] declares, or 0 when there is none.
 * Runs the builder against a scope that only records keys, so no item is composed.
 */
private fun indexOfKey(content: LazyListScope.() -> Unit, key: Any): Int =
    ItemKeys().apply(content).keys.indexOf(key).coerceAtLeast(0)

/** A [LazyListScope] that records the keys of the items declared in it, in order. */
private class ItemKeys : LazyListScope {
    val keys = mutableListOf<Any?>()

    override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) {
        keys += key
    }

    override fun items(
        count: Int,
        key: ((index: Int) -> Any)?,
        contentType: (index: Int) -> Any?,
        itemContent: @Composable LazyItemScope.(index: Int) -> Unit,
    ) {
        repeat(count) { keys += key?.invoke(it) }
    }

    override fun stickyHeader(key: Any?, contentType: Any?, content: @Composable LazyItemScope.(Int) -> Unit) {
        keys += key
    }
}

/** Which picker sheet is open. */
private enum class SettingsPicker {
    Theme,
    AccentSource,
    ReplayGain,
    ReplayGainTarget,
    WifiQuality,
    CellularQuality,
    CacheSize,
    StopWhenPaused,
    DownloadQuality,
    StorageLimit,
}

/**
 * The stateless settings screen. [canNotify]: whether Segue may post notifications, which "Ask in
 * a notification" needs. [section]: the group to open at, or null for the top; once the user has
 * scrolled, the screen keeps their position.
 */
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    versionName: String,
    actions: SettingsActions,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    canNotify: Boolean = true,
    section: SettingsSection? = null,
) {
    var picker by rememberSaveable { mutableStateOf<SettingsPicker?>(null) }
    var removing by remember { mutableStateOf<Server?>(null) }
    val prefs = uiState.preferences

    val groups: LazyListScope.() -> Unit = {
        item(key = "servers", contentType = "group") {
            SettingsGroup(stringResource(R.string.feature_settings_servers)) {
                if (uiState.servers.isNotEmpty()) {
                    // The server rows are one choice: their own group, as the list's collection would hide one on it.
                    Column(Modifier.selectableGroup(), Arrangement.spacedBy(SegueSizes.hairline)) {
                        uiState.servers.forEach { server ->
                            key(server.id) {
                                ServerRow(
                                    server = server,
                                    active = server.id == uiState.activeServerId,
                                    onClick = { actions.onSwitchServer(server.id) },
                                    onAdvancedClick = { actions.onAdvanced(server.id) },
                                    onRemoveClick = { removing = server },
                                )
                            }
                        }
                    }
                }
                LinkRow(
                    title = stringResource(R.string.feature_settings_add_server),
                    icon = SegueIcons.Plus,
                    onClick = actions.onAddServer,
                )
            }
        }

        item(key = "appearance", contentType = "group") {
            SettingsGroup(stringResource(R.string.feature_settings_appearance)) {
                LinkRow(
                    title = stringResource(R.string.feature_settings_theme),
                    summary = themeLabel(prefs.themeMode),
                    icon = SegueIcons.ThemeMode,
                    onClick = { picker = SettingsPicker.Theme },
                )
                LinkRow(
                    title = stringResource(R.string.feature_settings_accent_source),
                    summary = accentSourceLabel(prefs.accentSource),
                    icon = SegueIcons.AccentSource,
                    onClick = { picker = SettingsPicker.AccentSource },
                )
                if (prefs.accentSource == AccentSource.Fixed) {
                    AccentSwatches(selected = prefs.accentPreset, onSelect = actions.onAccentPreset)
                }
            }
        }

        item(key = "playback", contentType = "group") {
            SettingsGroup(stringResource(R.string.feature_settings_playback)) {
                val hasReplayGain = prefs.replayGainMode != ReplayGainMode.Off
                LinkRow(
                    title = stringResource(R.string.feature_settings_replay_gain),
                    summary = replayGainLabel(prefs.replayGainMode),
                    icon = SegueIcons.ReplayGain,
                    onClick = { picker = SettingsPicker.ReplayGain },
                )
                LinkRow(
                    title = stringResource(R.string.feature_settings_replay_gain_target),
                    summary = replayGainTargetLabel(prefs.replayGainTarget),
                    icon = SegueIcons.Normalization,
                    enabled = hasReplayGain,
                    onClick = { picker = SettingsPicker.ReplayGainTarget },
                )
                SwitchRow(
                    title = stringResource(R.string.feature_settings_replay_gain_boost),
                    summary = stringResource(R.string.feature_settings_replay_gain_boost_summary),
                    icon = SegueIcons.Volume,
                    checked = prefs.replayGainBoost,
                    enabled = hasReplayGain,
                    onCheckedChange = actions.onReplayGainBoost,
                )
                LinkRow(
                    title = stringResource(R.string.feature_settings_stop_when_paused),
                    summary = minutesLabel(prefs.stopWhenPausedMinutes),
                    icon = SegueIcons.Timer,
                    onClick = { picker = SettingsPicker.StopWhenPaused },
                )
                SwitchRow(
                    title = stringResource(R.string.feature_settings_play_on_bluetooth_connect),
                    summary = stringResource(R.string.feature_settings_play_on_bluetooth_connect_summary),
                    icon = SegueIcons.Bluetooth,
                    checked = prefs.playOnBluetoothConnect,
                    onCheckedChange = actions.onPlayOnBluetoothConnect,
                )
            }
        }

        item(key = "streaming", contentType = "group") {
            SettingsGroup(stringResource(R.string.feature_settings_streaming)) {
                LinkRow(
                    title = stringResource(R.string.feature_settings_quality_wifi),
                    summary = qualityLabel(prefs.wifiStreamingQuality),
                    icon = SegueIcons.Wifi,
                    onClick = { picker = SettingsPicker.WifiQuality },
                )
                LinkRow(
                    title = stringResource(R.string.feature_settings_quality_cellular),
                    summary = qualityLabel(prefs.cellularStreamingQuality),
                    icon = SegueIcons.MobileData,
                    onClick = { picker = SettingsPicker.CellularQuality },
                )
            }
        }

        item(key = "storage", contentType = "group") {
            SettingsGroup(stringResource(R.string.feature_settings_storage)) {
                LinkRow(
                    title = stringResource(R.string.feature_settings_cache_size),
                    summary = sizeLabel(prefs.streamCacheSizeMb),
                    icon = SegueIcons.Cache,
                    onClick = { picker = SettingsPicker.CacheSize },
                )
                LinkRow(
                    title = stringResource(R.string.feature_settings_download_quality),
                    summary = qualityLabel(uiState.downloads.quality),
                    icon = SegueIcons.DownloadQuality,
                    onClick = { picker = SettingsPicker.DownloadQuality },
                )
                LinkRow(
                    title = stringResource(R.string.feature_settings_storage_limit),
                    summary = storageLimitLabel(uiState.downloads.storageLimit),
                    icon = SegueIcons.Storage,
                    onClick = { picker = SettingsPicker.StorageLimit },
                )
                SwitchRow(
                    title = stringResource(R.string.feature_settings_download_wifi_only),
                    summary = stringResource(R.string.feature_settings_download_wifi_only_summary),
                    icon = SegueIcons.Wifi,
                    checked = uiState.downloads.wifiOnly,
                    onCheckedChange = actions.onDownloadWifiOnly,
                )
                SwitchRow(
                    title = stringResource(R.string.feature_settings_download_charging_only),
                    summary = stringResource(R.string.feature_settings_download_charging_only_summary),
                    icon = SegueIcons.Charging,
                    checked = uiState.downloads.chargingOnly,
                    onCheckedChange = actions.onDownloadChargingOnly,
                )
                SwitchRow(
                    title = stringResource(R.string.feature_settings_offline_mode),
                    summary = stringResource(R.string.feature_settings_offline_mode_summary),
                    icon = SegueIcons.Offline,
                    checked = uiState.downloads.forceOffline,
                    onCheckedChange = actions.onOfflineMode,
                )
                LinkRow(
                    title = stringResource(R.string.feature_settings_downloads),
                    icon = SegueIcons.Download,
                    onClick = actions.onDownloads,
                )
            }
        }

        item(key = "queueSync", contentType = "group") {
            SettingsGroup(
                title = stringResource(R.string.feature_settings_queue_sync),
                note = stringResource(R.string.feature_settings_queue_sync_note),
            ) {
                SwitchRow(
                    title = stringResource(R.string.feature_settings_queue_sync_enabled),
                    summary = stringResource(R.string.feature_settings_queue_sync_enabled_summary),
                    icon = SegueIcons.QueueSync,
                    checked = prefs.queueSyncEnabled,
                    onCheckedChange = actions.onQueueSync,
                )
                SwitchRow(
                    title = stringResource(R.string.feature_settings_adopt_queue),
                    summary = stringResource(R.string.feature_settings_adopt_queue_summary),
                    icon = SegueIcons.OtherDevice,
                    checked = prefs.adoptRemoteQueueAutomatically,
                    enabled = prefs.queueSyncEnabled,
                    onCheckedChange = actions.onAdoptRemoteQueue,
                )
                SwitchRow(
                    title = stringResource(R.string.feature_settings_offer_queue_notification),
                    summary = stringResource(R.string.feature_settings_offer_queue_notification_summary),
                    icon = SegueIcons.Notification,
                    checked = prefs.offerRemoteQueueInNotification && canNotify,
                    // Continue automatically plays the newer queue instead of asking.
                    enabled = prefs.queueSyncEnabled && !prefs.adoptRemoteQueueAutomatically,
                    onCheckedChange = actions.onOfferRemoteQueueInNotification,
                )
            }
        }

        item(key = "about", contentType = "group") {
            SettingsGroup(stringResource(R.string.feature_settings_about)) {
                SettingsRow(
                    title = stringResource(R.string.feature_settings_version),
                    summary = versionName,
                    icon = SegueIcons.Info,
                )
                val newer = uiState.newerRelease
                SettingsRow(
                    title = if (newer == null) {
                        stringResource(R.string.feature_settings_check_for_updates)
                    } else {
                        stringResource(R.string.feature_settings_update_to, newer.version)
                    },
                    summary = updateLabel(uiState.updateCheck, newer, uiState.updateInstall),
                    icon = SegueIcons.Update,
                    modifier = Modifier.clickable(
                        enabled = uiState.updateCheck != UpdateCheck.Checking &&
                            uiState.updateInstall !is UpdateInstall.Downloading,
                        onClick = actions.onUpdate,
                    ),
                )
                if (newer != null) {
                    LinkRow(
                        title = stringResource(R.string.feature_settings_whats_new),
                        summary = stringResource(R.string.feature_settings_whats_new_summary),
                        icon = SegueIcons.WhatsNew,
                        onClick = { actions.onWhatsNew(newer.url) },
                    )
                }
                SwitchRow(
                    title = stringResource(R.string.feature_settings_auto_update_check),
                    summary = stringResource(R.string.feature_settings_auto_update_check_summary),
                    icon = SegueIcons.History,
                    checked = prefs.checkForUpdates,
                    onCheckedChange = actions.onAutoUpdateCheck,
                )
                LinkRow(
                    title = stringResource(R.string.feature_settings_licenses),
                    summary = stringResource(R.string.feature_settings_licenses_summary),
                    icon = SegueIcons.Licenses,
                    onClick = actions.onLicenses,
                )
            }
        }
    }
    // Found by its key, so groups added above it never break it, and past the title, which heads the
    // list. Items are keyed, so the group stays at the top as servers and other rows above it load.
    val initialIndex = remember { section?.let { indexOfKey(groups, it.groupKey) + 1 } ?: 0 }
    SettingsList(
        title = stringResource(R.string.feature_settings_title),
        onBackClick = onBackClick,
        modifier = modifier,
        state = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex),
        content = groups,
    )

    SettingsPickerSheet(
        picker = picker,
        prefs = prefs,
        downloads = uiState.downloads,
        accentSources = uiState.accentSources,
        actions = actions,
        onDismissRequest = { picker = null },
    )

    removing?.let { server ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.feature_settings_remove_server_title, server.name)) },
            text = {
                val message = stringResource(R.string.feature_settings_remove_server_message)
                val outcome = when (val removal = uiState.removalOf(server)) {
                    ServerRemoval.KeepsActive -> null

                    is ServerRemoval.SwitchesTo ->
                        stringResource(R.string.feature_settings_remove_server_switches_to, removal.server.name)

                    ServerRemoval.SignsOut -> stringResource(R.string.feature_settings_remove_server_signs_out)
                }
                Text(listOfNotNull(message, outcome).joinToString("\n\n"))
            },
            confirmButton = {
                SegueTextButton(
                    onClick = {
                        actions.onRemoveServer(server.id)
                        removing = null
                    },
                ) {
                    Text(
                        stringResource(R.string.feature_settings_remove_server_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                SegueTextButton(onClick = {
                    removing = null
                }) { Text(stringResource(R.string.feature_settings_cancel)) }
            },
            shape = SegueShapes.xl,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = SegueSizes.noElevation,
        )
    }
}

@Composable
private fun SettingsPickerSheet(
    picker: SettingsPicker?,
    prefs: UserPreferences,
    downloads: DownloadPreferences,
    accentSources: ImmutableList<AccentSource>,
    actions: SettingsActions,
    onDismissRequest: () -> Unit,
) {
    when (picker) {
        null -> Unit

        SettingsPicker.Theme -> PickerSheet(
            title = stringResource(R.string.feature_settings_theme),
            options = ThemeMode.entries.toImmutableList(),
            selected = prefs.themeMode,
            label = { themeLabel(it) },
            onSelect = actions.onThemeMode,
            onDismissRequest = onDismissRequest,
        )

        SettingsPicker.AccentSource -> PickerSheet(
            title = stringResource(R.string.feature_settings_accent_source),
            options = accentSources,
            selected = prefs.accentSource,
            label = { accentSourceLabel(it) },
            onSelect = actions.onAccentSource,
            onDismissRequest = onDismissRequest,
        )

        SettingsPicker.ReplayGain -> PickerSheet(
            title = stringResource(R.string.feature_settings_replay_gain),
            options = ReplayGainMode.entries.toImmutableList(),
            selected = prefs.replayGainMode,
            label = { replayGainLabel(it) },
            onSelect = actions.onReplayGainMode,
            onDismissRequest = onDismissRequest,
        )

        SettingsPicker.ReplayGainTarget -> PickerSheet(
            title = stringResource(R.string.feature_settings_replay_gain_target),
            options = ReplayGainTarget.entries.toImmutableList(),
            selected = prefs.replayGainTarget,
            label = { replayGainTargetLabel(it) },
            onSelect = actions.onReplayGainTarget,
            onDismissRequest = onDismissRequest,
        )

        SettingsPicker.WifiQuality -> PickerSheet(
            title = stringResource(R.string.feature_settings_quality_wifi),
            options = SettingsViewModel.STREAMING_QUALITIES,
            selected = prefs.wifiStreamingQuality,
            label = { qualityLabel(it) },
            onSelect = actions.onWifiQuality,
            onDismissRequest = onDismissRequest,
        )

        SettingsPicker.CellularQuality -> PickerSheet(
            title = stringResource(R.string.feature_settings_quality_cellular),
            options = SettingsViewModel.STREAMING_QUALITIES,
            selected = prefs.cellularStreamingQuality,
            label = { qualityLabel(it) },
            onSelect = actions.onCellularQuality,
            onDismissRequest = onDismissRequest,
        )

        SettingsPicker.DownloadQuality -> PickerSheet(
            title = stringResource(R.string.feature_settings_download_quality),
            options = SettingsViewModel.STREAMING_QUALITIES,
            selected = downloads.quality,
            label = { qualityLabel(it) },
            onSelect = actions.onDownloadQuality,
            onDismissRequest = onDismissRequest,
        )

        SettingsPicker.StorageLimit -> PickerSheet(
            title = stringResource(R.string.feature_settings_storage_limit),
            options = StorageLimit.entries.toImmutableList(),
            selected = downloads.storageLimit,
            label = { storageLimitLabel(it) },
            onSelect = actions.onStorageLimit,
            onDismissRequest = onDismissRequest,
        )

        SettingsPicker.CacheSize -> PickerSheet(
            title = stringResource(R.string.feature_settings_cache_size),
            options = UserPreferences.STREAM_CACHE_SIZES_MB.toImmutableList(),
            selected = prefs.streamCacheSizeMb,
            label = { sizeLabel(it) },
            onSelect = actions.onStreamCacheSize,
            onDismissRequest = onDismissRequest,
        )

        SettingsPicker.StopWhenPaused -> PickerSheet(
            title = stringResource(R.string.feature_settings_stop_when_paused),
            options = UserPreferences.STOP_WHEN_PAUSED_MINUTES.toImmutableList(),
            selected = prefs.stopWhenPausedMinutes,
            label = { minutesLabel(it) },
            onSelect = actions.onStopWhenPaused,
            onDismissRequest = onDismissRequest,
        )
    }
}

/** "No limit" or "10 GB". */
@Composable
private fun storageLimitLabel(limit: StorageLimit): String = limit.gigabytes
    ?.let { stringResource(R.string.feature_settings_storage_limit_gb, it) }
    ?: stringResource(R.string.feature_settings_storage_limit_none)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServerRow(
    server: Server,
    active: Boolean,
    onClick: () -> Unit,
    onAdvancedClick: () -> Unit,
    onRemoveClick: () -> Unit,
) {
    // https goes without saying; http:// stays, as it is worth noticing.
    val address = server.baseUrl.removePrefix("https://")
    SettingsRow(
        title = server.name,
        // A server named after its host would say the same thing twice.
        summary = if (address == server.name) {
            server.username
        } else {
            stringResource(R.string.feature_settings_server_summary, server.username, address)
        },
        status = if (active) stringResource(R.string.feature_settings_server_active) else null,
        icon = SegueIcons.Server,
        active = active,
        endPadding = SegueSpacing.xs,
        // One choice among the servers, with long-press still removing; selectable() can't carry a long-press.
        modifier = Modifier
            .combinedClickable(
                role = Role.RadioButton,
                onLongClickLabel = stringResource(R.string.feature_settings_remove_server),
                onLongClick = onRemoveClick,
                onClick = onClick,
            )
            .semantics { selected = active },
        trailing = {
            Row {
                SegueIconButton(
                    icon = SegueIcons.Settings,
                    contentDescription = stringResource(R.string.feature_settings_advanced_options, server.name),
                    onClick = onAdvancedClick,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SegueIconButton(
                    icon = SegueIcons.Remove,
                    contentDescription = stringResource(R.string.feature_settings_remove_server),
                    onClick = onRemoveClick,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

/** The accent presets under their title, in one row of the card. */
@Composable
private fun AccentSwatches(selected: AccentPreset, onSelect: (AccentPreset) -> Unit) {
    val dark = SegueTheme.isDark
    Column(Modifier.settingsRowSurface().fillMaxWidth()) {
        SettingsRow(
            title = stringResource(R.string.feature_settings_accent_color),
            icon = SegueIcons.AccentColor,
        )
        FlowRow(
            // Half the space around a swatch in its target, so the circles line up with the icons.
            modifier = Modifier
                .padding(start = SegueSpacing.sm, end = SegueSpacing.sm, bottom = SegueSpacing.sm)
                .selectableGroup(),
        ) {
            AccentPreset.entries.forEach { preset ->
                AccentSwatch(preset = preset, selected = preset == selected, dark = dark, onClick = {
                    onSelect(preset)
                })
            }
        }
    }
}

@Composable
private fun AccentSwatch(preset: AccentPreset, selected: Boolean, dark: Boolean, onClick: () -> Unit) {
    val colors = AccentPresetColors.valueOf(preset.name)
    val color = if (dark) colors.dark else colors.light
    val name = accentPresetLabel(preset)
    Box(
        modifier = Modifier
            .size(SegueSizes.touchTarget)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(SWATCH)
                .background(color, SegueShapes.full)
                .then(
                    if (selected) {
                        Modifier.border(SWATCH_RING, MaterialTheme.colorScheme.onSurface, SegueShapes.full)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = SegueIcons.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(SegueSizes.iconSmall),
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    summary: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    SettingsRow(
        title = title,
        summary = summary,
        icon = icon,
        enabled = enabled,
        modifier = Modifier.toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = onCheckedChange,
        ),
        trailing = { SegueSwitch(checked = checked, onCheckedChange = null, enabled = enabled) },
    )
}

@Composable
private fun themeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.System -> R.string.feature_settings_theme_system
        ThemeMode.Light -> R.string.feature_settings_theme_light
        ThemeMode.Dark -> R.string.feature_settings_theme_dark
        ThemeMode.Black -> R.string.feature_settings_theme_black
    },
)

@Composable
private fun accentSourceLabel(source: AccentSource): String = stringResource(
    when (source) {
        AccentSource.Fixed -> R.string.feature_settings_accent_fixed
        AccentSource.MaterialYou -> R.string.feature_settings_accent_material_you
        AccentSource.AlbumArt -> R.string.feature_settings_accent_album_art
    },
)

@Composable
private fun accentPresetLabel(preset: AccentPreset): String = stringResource(
    when (preset) {
        AccentPreset.Blue -> R.string.feature_settings_accent_blue
        AccentPreset.Teal -> R.string.feature_settings_accent_teal
        AccentPreset.Violet -> R.string.feature_settings_accent_violet
        AccentPreset.Pink -> R.string.feature_settings_accent_pink
        AccentPreset.Orange -> R.string.feature_settings_accent_orange
        AccentPreset.Green -> R.string.feature_settings_accent_green
    },
)

@Composable
private fun replayGainLabel(mode: ReplayGainMode): String = stringResource(
    when (mode) {
        ReplayGainMode.Off -> R.string.feature_settings_replay_gain_off
        ReplayGainMode.Track -> R.string.feature_settings_replay_gain_track
        ReplayGainMode.Album -> R.string.feature_settings_replay_gain_album
    },
)

@Composable
private fun replayGainTargetLabel(target: ReplayGainTarget): String = stringResource(
    when (target) {
        ReplayGainTarget.ReplayGain2 -> R.string.feature_settings_replay_gain_target_rg2
        ReplayGainTarget.Ebu -> R.string.feature_settings_replay_gain_target_ebu
    },
)

@Composable
private fun qualityLabel(quality: StreamingQuality): String {
    val format = quality.format
    return when {
        quality.maxBitRateKbps == 0 && format == null -> stringResource(R.string.feature_settings_quality_original)

        format == null -> stringResource(R.string.feature_settings_quality_bitrate, quality.maxBitRateKbps)

        else -> stringResource(
            R.string.feature_settings_quality_format,
            format.uppercase(),
            quality.maxBitRateKbps,
        )
    }
}

@Composable
private fun sizeLabel(megabytes: Int): String = if (megabytes >= MB_PER_GB && megabytes % MB_PER_GB == 0) {
    stringResource(R.string.feature_settings_size_gb, megabytes / MB_PER_GB)
} else {
    stringResource(R.string.feature_settings_size_mb, megabytes)
}

@Composable
private fun updateLabel(check: UpdateCheck, newer: AppRelease?, install: UpdateInstall): String = when (install) {
    UpdateInstall.Idle -> when {
        newer == null -> updateCheckLabel(check)
        newer.apk == null -> stringResource(R.string.feature_settings_update_on_github)
        else -> stringResource(R.string.feature_settings_update_available)
    }

    is UpdateInstall.Downloading -> stringResource(R.string.feature_settings_update_downloading, install.percent)

    UpdateInstall.Confirming -> stringResource(R.string.feature_settings_update_confirm)

    is UpdateInstall.Failed -> when (install.reason) {
        UpdateFailure.Download -> stringResource(R.string.feature_settings_update_download_failed)
        UpdateFailure.Install -> stringResource(R.string.feature_settings_update_install_failed)
    }
}

@Composable
private fun updateCheckLabel(check: UpdateCheck): String = when (check) {
    UpdateCheck.Idle -> stringResource(R.string.feature_settings_check_for_updates_summary)
    UpdateCheck.Checking -> stringResource(R.string.feature_settings_update_checking)
    UpdateCheck.UpToDate -> stringResource(R.string.feature_settings_update_up_to_date)
    UpdateCheck.Failed -> stringResource(R.string.feature_settings_update_failed)
}

@Composable
private fun minutesLabel(minutes: Int): String =
    pluralStringResource(R.plurals.feature_settings_minutes, minutes, minutes)

private const val MB_PER_GB = 1024
private val SWATCH = 32.dp
private val SWATCH_RING = 2.dp

@PreviewSegueThemes
@Composable
private fun SettingsScreenPreview() {
    SeguePreview {
        SettingsContent(
            uiState = SettingsUiState(
                servers = persistentListOf(
                    Server("1", "demo.navidrome.org", "https://demo.navidrome.org", "demo"),
                    Server("2", "Home", "https://music.example.com", "me"),
                ),
                activeServerId = "1",
            ),
            versionName = "1.0.0",
            actions = SettingsActions.None,
            onBackClick = {},
        )
    }
}
