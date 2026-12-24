package com.quantumff.segue.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.window.core.layout.WindowSizeClass
import com.quantumff.segue.R
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.data.snackbar.SnackbarMessage
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.designsystem.component.ContinueFromDeviceBar
import com.quantumff.segue.core.designsystem.component.ContinueFromDeviceState
import com.quantumff.segue.core.designsystem.component.LocalShellContentPadding
import com.quantumff.segue.core.designsystem.component.LocalShellSnackbarLift
import com.quantumff.segue.core.designsystem.component.MiniPlayer
import com.quantumff.segue.core.designsystem.component.MiniPlayerPull
import com.quantumff.segue.core.designsystem.component.PlaybackErrorSnackbar
import com.quantumff.segue.core.designsystem.component.PlayerBar
import com.quantumff.segue.core.designsystem.component.PlayerBarActions
import com.quantumff.segue.core.designsystem.component.PlayerBarState
import com.quantumff.segue.core.designsystem.component.SegueSnackbarHost
import com.quantumff.segue.core.designsystem.component.ShellSnackbarLift
import com.quantumff.segue.core.designsystem.component.SongInfoSheet
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.util.openLink
import com.quantumff.segue.feature.album.navigation.navigateToAlbum
import com.quantumff.segue.feature.artist.navigation.navigateToArtist
import com.quantumff.segue.feature.library.navigation.navigateToGenre
import com.quantumff.segue.feature.login.navigation.LoginRoute
import com.quantumff.segue.feature.nowplaying.NowPlayingOverlay
import com.quantumff.segue.feature.nowplaying.NowPlayingPanel
import com.quantumff.segue.feature.nowplaying.NowPlayingPull
import com.quantumff.segue.feature.nowplaying.NowPlayingStart
import com.quantumff.segue.feature.nowplaying.rememberNowPlayingPull
import com.quantumff.segue.feature.nowplaying.sheet.CurrentSleepTimerSheet
import com.quantumff.segue.feature.nowplaying.sheet.CurrentSongMenu
import com.quantumff.segue.feature.playlist.AddToPlaylistSheet
import com.quantumff.segue.feature.playlist.AddToPlaylistViewModel
import com.quantumff.segue.feature.playlist.navigation.navigateToPlaylist
import com.quantumff.segue.feature.queue.QueueContent
import com.quantumff.segue.feature.queue.QueueMenuHost
import com.quantumff.segue.feature.settings.SettingsSection
import com.quantumff.segue.feature.settings.navigation.navigateToSettings
import com.quantumff.segue.navigation.HomeGraph
import com.quantumff.segue.navigation.SegueNavHost
import com.quantumff.segue.navigation.TopLevelDestination
import com.quantumff.segue.playback.PlayerViewModel
import com.quantumff.segue.playback.ShellPlayerActions
import com.quantumff.segue.playback.ShellPlayerState
import com.quantumff.segue.playback.ShellVolume
import com.quantumff.segue.playback.progressOf
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest

/**
 * App shell entry point: picks the layout for the window size (DESIGN.md §3), starts at login
 * when no server is configured, and hosts the add-to-playlist and song details sheets that any
 * screen can raise.
 */
@Composable
fun SegueApp(
    hasServer: Boolean,
    snackbars: Snackbars,
    modifier: Modifier = Modifier,
    openNowPlayingRequest: Int = 0,
    windowAdaptiveInfo: WindowAdaptiveInfo = currentWindowAdaptiveInfo(),
    playerViewModel: PlayerViewModel = hiltViewModel(),
    sidebarViewModel: SidebarViewModel = hiltViewModel(),
    appUpdateViewModel: AppUpdateViewModel = hiltViewModel(),
    certificateChangeViewModel: CertificateChangeViewModel = hiltViewModel(),
    addToPlaylistViewModel: AddToPlaylistViewModel = hiltViewModel(),
    songInfoViewModel: SongInfoViewModel = hiltViewModel(),
) {
    val appState = rememberSegueAppState(shellLayout = windowAdaptiveInfo.windowSizeClass.toShellLayout())
    // Only the expanded sidebar lists playlists: other layouts do not observe them.
    val sidebarPlaylists = if (appState.shellLayout == ShellLayout.Expanded) {
        sidebarViewModel.playlists.collectAsStateWithLifecycle().value
    } else {
        persistentListOf()
    }
    val onSidebarPlaylistClick = remember(appState) { { id: String -> appState.navigate { navigateToPlaylist(id) } } }
    val player by playerViewModel.player.collectAsStateWithLifecycle()
    val playerActions = remember(playerViewModel) { playerViewModel.shellActions() }
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val update by appUpdateViewModel.availableUpdate.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val destination = appState.currentDestination
    // Waits for the user to be past login, where it would cover the Connect button.
    val canOfferUpdate = destination != null && !destination.hasRoute(LoginRoute::class)
    LaunchedEffect(update, canOfferUpdate) {
        val release = update?.takeIf { canOfferUpdate } ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = resources.getString(R.string.update_available, release.version),
            actionLabel = resources.getString(
                if (release.apk == null) R.string.update_view else R.string.update_install,
            ),
            duration = SnackbarDuration.Long,
        )
        appUpdateViewModel.onOffered()
        if (result != SnackbarResult.ActionPerformed) return@LaunchedEffect
        if (release.apk == null) {
            uriHandler.openLink(release.url)
        } else {
            appUpdateViewModel.install(release)
            // Where the download's progress shows.
            appState.closeNowPlaying()
            appState.navigate { navigateToSettings(SettingsSection.About) }
        }
    }
    UpdateConfirmations(appUpdateViewModel.confirmations)
    val certificateChange by certificateChangeViewModel.unannounced.collectAsStateWithLifecycle()
    CertificateChangeNotice(
        change = certificateChange,
        hostState = snackbarHostState,
        onReview = { serverId ->
            appState.closeNowPlaying()
            appState.navigate { navigateToSettings(reviewServerId = serverId) }
        },
        onAnnounce = certificateChangeViewModel::onAnnounced,
    )
    var addToPlaylist by remember { mutableStateOf<List<String>?>(null) }
    // View on "Added 3 songs to Road trip": collapse Now Playing first, as its other links do. Outside
    // the NavHost, the sheet's ViewModel is this same activity-scoped one.
    LaunchedEffect(addToPlaylistViewModel, appState) {
        addToPlaylistViewModel.playlistsToOpen.collect { id ->
            appState.closeNowPlaying()
            appState.navigate { navigateToPlaylist(id) }
        }
    }
    // Fixed for the NavHost's lifetime; later sign-outs navigate to login instead.
    val startDestination: Any = remember { if (hasServer) HomeGraph else LoginRoute() }
    LaunchedEffect(hasServer, destination) {
        if (!hasServer && destination != null && !destination.hasRoute(LoginRoute::class)) appState.navigateToLogin()
    }
    // A widget tap: open Now Playing once per request.
    LaunchedEffect(openNowPlayingRequest) {
        if (openNowPlayingRequest > 0 && hasServer) appState.openNowPlaying()
    }

    // Collapse first, so back from the album or artist returns to where the user was.
    val onAlbumClick: (String) -> Unit = remember(appState) {
        { id ->
            appState.closeNowPlaying()
            appState.navigate { navigateToAlbum(id) }
        }
    }
    val onArtistClick: (String) -> Unit = remember(appState) {
        { id ->
            appState.closeNowPlaying()
            appState.navigate { navigateToArtist(id) }
        }
    }
    var currentSongMenu by remember { mutableStateOf(false) }
    var sleepTimerSheet by remember { mutableStateOf(false) }

    SegueApp(
        appState = appState,
        player = player,
        positionMillis = playerViewModel.positionMillis,
        playerActions = playerActions,
        snackbars = snackbars,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        sidebarPlaylists = sidebarPlaylists,
        onSidebarPlaylistClick = onSidebarPlaylistClick,
        volume = playerViewModel.volume,
        onSongMenu = { currentSongMenu = true },
        onSleepTimer = { sleepTimerSheet = true },
        nowPlaying = { pull ->
            NowPlayingOverlay(
                visible = appState.isNowPlayingOpen,
                start = appState.nowPlayingStart,
                opening = appState.nowPlayingOpening,
                pull = pull,
                onCollapse = appState::closeNowPlaying,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onPlaylistClick = { id ->
                    appState.closeNowPlaying()
                    appState.navigate { navigateToPlaylist(id) }
                },
                onGenreClick = { genre ->
                    appState.closeNowPlaying()
                    appState.navigate { navigateToGenre(genre) }
                },
                onAddToPlaylist = { addToPlaylist = it },
                queueContent = {
                    QueueContent(
                        menuHost = remember {
                            QueueMenuHost(
                                onAddToPlaylist = { addToPlaylist = it },
                                onAlbumClick = onAlbumClick,
                                onArtistClick = onArtistClick,
                                onInfo = songInfoViewModel::open,
                            )
                        },
                        // Under the last row, where the panel fades.
                        contentPadding = PaddingValues(bottom = SegueSpacing.xl),
                    )
                },
            )
        },
    ) { navModifier ->
        SegueNavHost(
            appState = appState,
            startDestination = startDestination,
            onAddToPlaylist = { addToPlaylist = it },
            modifier = navModifier,
        )
    }
    if (currentSongMenu) {
        CurrentSongMenu(
            host = remember(onAlbumClick, onArtistClick) {
                MediaActionHost(onAlbumClick, onArtistClick, onAddToPlaylist = { addToPlaylist = it })
            },
            onNoSong = {
                currentSongMenu = false
                appState.openNowPlaying(NowPlayingStart(openMenu = true))
            },
            onDismissRequest = { currentSongMenu = false },
        )
    }
    if (sleepTimerSheet) CurrentSleepTimerSheet(onDismissRequest = { sleepTimerSheet = false })
    addToPlaylist?.let { songIds ->
        AddToPlaylistSheet(
            songIds = remember(songIds) { songIds.toImmutableList() },
            onDismissRequest = { addToPlaylist = null },
        )
    }
    val songInfo by songInfoViewModel.info.collectAsStateWithLifecycle()
    songInfo?.let { info ->
        SongInfoSheet(
            title = info.title,
            coverArtId = info.coverArtId,
            details = info.details,
            onDismissRequest = songInfoViewModel::close,
        )
    }
}

/**
 * The shell: navigation chrome, the player surface, and the nav host. Content draws edge to
 * edge and scrolls under the bottom chrome; screens read [LocalShellContentPadding].
 * [nowPlaying] draws over all of it, which stays composed underneath but is not drawn while covered.
 *
 * [snackbars] show in [snackbarHostState]'s host, the app's one: above the mini player, or over
 * Now Playing while it is open, so screen readers announce them either way.
 *
 * @param positionMillis collected only by a visible player surface (collecting it runs the position
 *   ticker) and read in the draw phase.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SegueApp(
    appState: SegueAppState,
    player: ShellPlayerState,
    positionMillis: StateFlow<Long>,
    playerActions: ShellPlayerActions,
    snackbars: Snackbars,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    sidebarPlaylists: ImmutableList<SidebarPlaylist> = persistentListOf(),
    onSidebarPlaylistClick: (String) -> Unit = {},
    nowPlaying: @Composable (NowPlayingPull) -> Unit = {},
    onSongMenu: () -> Unit = {},
    onSleepTimer: () -> Unit = {},
    volume: ShellVolume = ShellVolume.Fixed,
    navHost: @Composable (Modifier) -> Unit,
) {
    val destination = appState.currentDestination
    val fullScreen = appState.isFullScreen(destination)
    // Full-screen routes hide all chrome. The IME hides the phone bar and the mini players only;
    // the rail, sidebar and player bar stay. An empty queue hides the player (DESIGN.md §3).
    val imeVisible = WindowInsets.isImeVisible
    val hasTrack = player.current != null
    val chrome = ShellChrome(
        navigation = !fullScreen,
        bottomBar = !fullScreen && !imeVisible,
        miniPlayer = !fullScreen && !imeVisible && hasTrack,
        playerBar = !fullScreen && hasTrack,
        // On every screen but the full-screen ones; the Queue screen has its own banner.
        continueBar = !fullScreen && !imeVisible && player.remoteOffer != null,
    )
    val onTabClick = appState::navigateToTab

    // Back at the root of another tab returns to Home, then leaves the app.
    BackHandler(enabled = appState.currentTab != TopLevelDestination.Home && appState.isAtTabRoot(destination)) {
        appState.navigateToTab(TopLevelDestination.Home)
    }
    SystemBarAppearance(lightStatusIcons = SegueTheme.isDark || appState.isNowPlayingOpen)

    ShowSnackbars(snackbars, snackbarHostState)
    // DESIGN.md §4.7: a song that failed to play, with Skip, and Retry for a network error, over
    // Now Playing too.
    PlaybackErrorSnackbar(
        error = player.playbackError,
        hostState = snackbarHostState,
        onSkip = playerActions.onSkipPastError,
        onRetry = playerActions.onRetryPlayback,
    )
    val nowPlayingOpen = appState.isNowPlayingOpen
    val snackbarLift = remember { ShellSnackbarLift() }
    // Closed, the host sits in the content area, above the mini player (LocalShellContentPadding)
    // and whatever the screen floats at its bottom (LocalShellSnackbarLift).
    val shellContent: @Composable (Modifier) -> Unit = remember(navHost, snackbarHostState, nowPlayingOpen) {
        { contentModifier ->
            Box(contentModifier) {
                CompositionLocalProvider(LocalShellSnackbarLift provides snackbarLift) {
                    navHost(Modifier.fillMaxSize())
                }
                if (!nowPlayingOpen) {
                    SegueSnackbarHost(
                        snackbarHostState,
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = snackbarLift.bottom),
                    )
                }
            }
        }
    }

    val onOpenNowPlaying: (NowPlayingStart) -> Unit = remember(appState) { { appState.openNowPlaying(it) } }
    val pull = rememberNowPlayingPull(
        open = nowPlayingOpen,
        onStart = { appState.prepareNowPlaying() },
        onOpen = appState::finishOpeningNowPlaying,
    )
    val latestOnSongMenu by rememberUpdatedState(onSongMenu)
    val latestOnSleepTimer by rememberUpdatedState(onSleepTimer)
    val shellPlayer = remember(player, positionMillis, playerActions, onOpenNowPlaying, volume, pull) {
        ShellPlayer(
            state = player,
            positionMillis = positionMillis,
            actions = playerActions,
            onOpenNowPlaying = onOpenNowPlaying,
            volume = volume,
            pull = pull,
            onSongMenu = { latestOnSongMenu() },
            onSleepTimer = { latestOnSleepTimer() },
        )
    }

    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Text and icons without an explicit color follow the theme, as under a Surface.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            // Under open Now Playing the shell is only a backdrop: screen readers skip it.
            Box(
                Modifier
                    .placedUnless { pull.coversShell }
                    .then(if (appState.isNowPlayingOpen) Modifier.clearAndSetSemantics {} else Modifier),
            ) {
                when (appState.shellLayout) {
                    ShellLayout.Compact -> CompactShell(appState, chrome, shellPlayer, onTabClick, shellContent)

                    ShellLayout.Medium -> MediumShell(appState, chrome, shellPlayer, onTabClick, shellContent)

                    ShellLayout.Expanded -> ExpandedShell(
                        appState,
                        chrome,
                        shellPlayer,
                        onTabClick,
                        shellContent,
                        sidebarPlaylists,
                        onSidebarPlaylistClick,
                    )
                }
            }
        }
        nowPlaying(pull)
        // Open, it draws over Now Playing, Now Playing's one host (DESIGN.md §5.7).
        if (nowPlayingOpen) {
            SegueSnackbarHost(
                snackbarHostState,
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            )
        }
    }
}

/**
 * Keeps the content composed and measured, but unplaced while [hidden]: what changes in it then, such
 * as the playing row's equalizer and the mini player's progress, draws no frame (battery). [hidden] is
 * read during placement, so the content is back in the frame that needs it.
 */
internal fun Modifier.placedUnless(hidden: () -> Boolean): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { if (!hidden()) placeable.place(0, 0) }
}

/**
 * Shows each of [snackbars] in turn in [hostState], and reports back once it is gone. A message its
 * poster takes back stops being current, which takes it down.
 */
@Composable
private fun ShowSnackbars(snackbars: Snackbars, hostState: SnackbarHostState) {
    val resources = LocalResources.current
    LaunchedEffect(snackbars, hostState) {
        snackbars.current.collectLatest { message ->
            if (message == null) return@collectLatest
            // Cancelled with the shell, before it is gone: the message stays current for the next host.
            val result = hostState.showSnackbar(
                message = message.text.resolve(resources),
                actionLabel = message.action?.label?.resolve(resources),
                duration = when (message.duration) {
                    SnackbarMessage.Duration.Short -> SnackbarDuration.Short
                    SnackbarMessage.Duration.Long -> SnackbarDuration.Long
                },
            )
            if (result == SnackbarResult.ActionPerformed) snackbars.onAction(message) else snackbars.onDismiss(message)
        }
    }
}

/** Which parts of the shell chrome are visible right now. */
@Immutable
private data class ShellChrome(
    /** Rail or sidebar. */
    val navigation: Boolean,
    /** The phone navigation bar. */
    val bottomBar: Boolean,
    /** Phone and medium. */
    val miniPlayer: Boolean,
    /** Expanded. */
    val playerBar: Boolean,
    /** "Continue from <device>": docks above the mini player or player bar, or alone with an empty queue. */
    val continueBar: Boolean,
)

/**
 * How tall the docked chrome is at full size: DESIGN.md §3's heights, or more with large text. The
 * chrome reports its height as it is laid out, and the content's bottom padding follows.
 */
@Stable
private class ShellChromeHeights {
    var miniPlayer by mutableStateOf(SegueSizes.miniPlayer)
    var continueBar by mutableStateOf(SegueSizes.miniPlayer)
}

/** Reports the height this is laid out at, unclipped by [ChromeVisibility]'s animation around it. */
@Composable
private fun Modifier.reportHeight(onHeight: (Dp) -> Unit): Modifier {
    val density = LocalDensity.current
    return onSizeChanged { onHeight(with(density) { it.height.toDp() }) }
}

/** Everything the player surfaces need, bundled so each shell layout takes one parameter. */
@Immutable
private class ShellPlayer(
    val state: ShellPlayerState,
    val positionMillis: StateFlow<Long>,
    val actions: ShellPlayerActions,
    val onOpenNowPlaying: (NowPlayingStart) -> Unit,
    /** Collected only by the player bar: phones have no volume slider. */
    val volume: ShellVolume,
    /** What a swipe up on the mini player pulls open. */
    val pull: MiniPlayerPull,
    /** Opens the current song's context sheet. */
    val onSongMenu: () -> Unit,
    /** Opens the sleep timer sheet, from the player bar. */
    val onSleepTimer: () -> Unit,
)

@Composable
private fun CompactShell(
    appState: SegueAppState,
    chrome: ShellChrome,
    player: ShellPlayer,
    onTabClick: (TopLevelDestination) -> Unit,
    navHost: @Composable (Modifier) -> Unit,
) {
    val systemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val heights = remember { ShellChromeHeights() }
    Box(Modifier.fillMaxSize()) {
        ShellContent(
            navHost,
            bottomChrome = if (chrome.bottomBar) {
                heights.docked(chrome) + navigationBarHeight() + systemBottom
            } else {
                SegueSpacing.none
            },
        )
        Column(Modifier.align(Alignment.BottomCenter)) {
            DockedPlayer(chrome, player, heights)
            ChromeVisibility(chrome.bottomBar) {
                SegueNavigationBar(currentTab = appState.currentTab, onTabClick = onTabClick)
            }
        }
    }
}

@Composable
private fun MediumShell(
    appState: SegueAppState,
    chrome: ShellChrome,
    player: ShellPlayer,
    onTabClick: (TopLevelDestination) -> Unit,
    navHost: @Composable (Modifier) -> Unit,
) {
    val systemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val heights = remember { ShellChromeHeights() }
    Row(Modifier.fillMaxSize()) {
        if (chrome.navigation) SegueNavigationRail(currentTab = appState.currentTab, onTabClick = onTabClick)
        Box(Modifier.weight(1f)) {
            val docked = chrome.miniPlayer || chrome.continueBar
            ShellContent(
                navHost,
                // With nothing docked, lists still end above the system navigation.
                bottomChrome = if (docked || chrome.navigation) {
                    heights.docked(chrome) + systemBottom
                } else {
                    SegueSpacing.none
                },
            )
            DockedPlayer(
                chrome,
                player,
                heights,
                Modifier
                    .align(Alignment.BottomCenter)
                    .then(
                        if (docked) {
                            Modifier
                                .navigationBarsBackground(MaterialTheme.colorScheme.surfaceContainer)
                                .navigationBarsPadding()
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun ExpandedShell(
    appState: SegueAppState,
    chrome: ShellChrome,
    player: ShellPlayer,
    onTabClick: (TopLevelDestination) -> Unit,
    navHost: @Composable (Modifier) -> Unit,
    playlists: ImmutableList<SidebarPlaylist>,
    onPlaylistClick: (String) -> Unit,
) {
    val docked = chrome.playerBar || chrome.continueBar
    val systemNavigation = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
    Column(Modifier.fillMaxSize()) {
        // A docked bar already covers the system navigation: the sidebar and content end at the bar.
        Row(Modifier.weight(1f).then(if (docked) Modifier.consumeWindowInsets(systemNavigation) else Modifier)) {
            if (chrome.navigation) {
                SegueSidebar(
                    currentTab = appState.currentTab,
                    onTabClick = onTabClick,
                    playlists = playlists,
                    onPlaylistClick = onPlaylistClick,
                )
            }
            Box(Modifier.weight(1f)) {
                ShellContent(
                    navHost,
                    bottomChrome = if (chrome.navigation && !docked) {
                        systemNavigation.asPaddingValues().calculateBottomPadding()
                    } else {
                        SegueSpacing.none
                    },
                )
            }
        }
        if (chrome.continueBar) {
            ShellContinueBar(
                player = player,
                modifier = if (chrome.playerBar) Modifier else Modifier.navigationBarsPadding(),
            )
        }
        // The player bar is permanent chrome on expanded width: only full-screen routes and an empty
        // queue hide it.
        if (chrome.playerBar) {
            ShellPlayerBar(
                player = player,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .navigationBarsPadding(),
            )
        }
    }
}

/** The "Continue from <device>" bar over the mini player, on compact and medium width. */
@Composable
private fun DockedPlayer(
    chrome: ShellChrome,
    player: ShellPlayer,
    heights: ShellChromeHeights,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        ChromeVisibility(chrome.continueBar) {
            ShellContinueBar(player, Modifier.reportHeight { heights.continueBar = it })
        }
        ChromeVisibility(chrome.miniPlayer, fadeOnly = LocalReduceMotion.current) {
            ShellMiniPlayer(player, heights.miniPlayer, Modifier.reportHeight { heights.miniPlayer = it })
        }
    }
}

/** [height]: how tall the mini player was, for the space it leaves behind. */
@Composable
private fun ShellMiniPlayer(player: ShellPlayer, height: Dp, modifier: Modifier = Modifier) {
    val state = player.state
    // The queue was just cleared: only the mini player's space is left to close (ChromeVisibility).
    // The next queue gets a new mini player, at rest wherever a swipe left this one.
    val track = state.current ?: return Spacer(Modifier.height(height))
    val actions = player.actions
    val position = player.positionMillis.collectAsStateWithLifecycle()
    MiniPlayer(
        state = track,
        trackKey = state.currentTimelineIndex,
        progress = { progressOf(position.value, state.durationMillis) },
        onClick = { player.onOpenNowPlaying(NowPlayingStart.Default) },
        onPlayPauseClick = actions.onPlayPause,
        onNextClick = actions.onNext,
        previous = state.previous?.track,
        next = state.next?.track,
        onSwipeToPrevious = { state.previous?.let { actions.onSkipTo(it.timelineIndex) } },
        onSwipeToNext = { state.next?.let { actions.onSkipTo(it.timelineIndex) } },
        onStopAndClear = actions.onStopAndClear,
        pull = player.pull,
        onLongClick = player.onSongMenu,
        modifier = modifier,
    )
}

/** The compact "Continue from <device>" bar (DESIGN.md §4.8). */
@Composable
private fun ShellContinueBar(player: ShellPlayer, modifier: Modifier = Modifier) {
    val offer = player.state.remoteOffer ?: return
    ContinueFromDeviceBar(
        state = ContinueFromDeviceState(
            deviceName = offer.deviceName,
            detail = listOfNotNull(offer.currentTitle, offer.currentArtist).joinToString(" · "),
        ),
        onContinueClick = player.actions.onContinueRemote,
        onDismissClick = player.actions.onDismissRemote,
        modifier = modifier,
    )
}

@Composable
private fun ShellPlayerBar(player: ShellPlayer, modifier: Modifier = Modifier) {
    val state = player.state
    val track = state.current ?: return
    val volume by player.volume.level.collectAsStateWithLifecycle()
    val barState = PlayerBarState(
        track = track,
        durationMillis = state.durationMillis,
        repeatMode = state.repeatMode,
        volume = volume.fraction,
        volumeSteps = volume.steps,
        sleepTimerOn = state.sleepTimerOn,
    )
    val actions = player.actions
    val position = player.positionMillis.collectAsStateWithLifecycle()
    val barActions = remember(actions, player.onOpenNowPlaying, player.volume, player.onSleepTimer) {
        val open = player.onOpenNowPlaying
        PlayerBarActions(
            onClick = { open(NowPlayingStart.Default) },
            onPlayPauseClick = actions.onPlayPause,
            onPreviousClick = actions.onPrevious,
            onNextClick = actions.onNext,
            onRepeatClick = actions.onCycleRepeat,
            onLyricsClick = { open(NowPlayingStart(panel = NowPlayingPanel.Lyrics)) },
            // The queue is a Now Playing panel, the one its two-pane layout opens on.
            onQueueClick = { open(NowPlayingStart.Default) },
            onMoreClick = { open(NowPlayingStart(openMenu = true)) },
            onVolumeChange = player.volume.onChange,
            onSeek = actions.onSeek,
            onSleepTimerClick = player.onSleepTimer,
        )
    }
    PlayerBar(
        state = barState,
        positionMillis = { position.value },
        actions = barActions,
        modifier = modifier,
    )
}

@Composable
private fun ShellContent(navHost: @Composable (Modifier) -> Unit, bottomChrome: Dp) {
    CompositionLocalProvider(LocalShellContentPadding provides PaddingValues(bottom = bottomChrome)) {
        navHost(Modifier.fillMaxSize())
    }
}

/**
 * Mini player (and nav bar) slide and fade with `medium` when the IME or a full-screen route hides
 * them. With [fadeOnly] they stay in place: the mini player's, with reduce motion.
 */
@Composable
private fun ChromeVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    fadeOnly: Boolean = false,
    content: @Composable () -> Unit,
) {
    val fadeIn = fadeIn(SegueMotion.medium())
    val fadeOut = fadeOut(SegueMotion.medium())
    AnimatedVisibility(
        visible = visible,
        enter = if (fadeOnly) fadeIn else expandVertically(SegueMotion.medium()) + fadeIn,
        exit = if (fadeOnly) fadeOut else shrinkVertically(SegueMotion.medium()) + fadeOut,
        modifier = modifier.fillMaxWidth(),
    ) { content() }
}

/**
 * Fills only the system navigation bars' insets, over the content: a mini player swiped down slides
 * under them, as under the phone's bar, and the screen shows where it was.
 */
@Composable
private fun Modifier.navigationBarsBackground(color: Color): Modifier {
    val insets = WindowInsets.navigationBars
    return drawWithContent {
        drawContent()
        clipRect(
            left = insets.getLeft(this, layoutDirection).toFloat(),
            right = size.width - insets.getRight(this, layoutDirection),
            bottom = size.height - insets.getBottom(this),
            clipOp = ClipOp.Difference,
        ) { drawRect(color) }
    }
}

/** The height of what [DockedPlayer] shows in [chrome]. */
private fun ShellChromeHeights.docked(chrome: ShellChrome): Dp =
    (if (chrome.miniPlayer) miniPlayer else SegueSpacing.none) +
        (if (chrome.continueBar) continueBar else SegueSpacing.none)

/** Light status-bar icons over dark themes and over art (Now Playing), DESIGN.md §3. */
@Composable
private fun SystemBarAppearance(lightStatusIcons: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    val darkTheme = SegueTheme.isDark
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !lightStatusIcons
            isAppearanceLightNavigationBars = !darkTheme
        }
    }
}

/**
 * By width (DESIGN.md §3), except that a window under 480 tall, such as a phone in landscape, never
 * gets the sidebar and the player bar: with the rail and the mini player more of its height is content.
 */
internal fun WindowSizeClass.toShellLayout(): ShellLayout = when {
    isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) &&
        isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND) -> ShellLayout.Expanded

    isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) -> ShellLayout.Medium

    else -> ShellLayout.Compact
}
