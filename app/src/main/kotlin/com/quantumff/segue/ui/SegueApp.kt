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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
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
import com.quantumff.segue.core.data.snackbar.SnackbarMessage
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.designsystem.component.ContinueFromDeviceBar
import com.quantumff.segue.core.designsystem.component.ContinueFromDeviceState
import com.quantumff.segue.core.designsystem.component.LocalShellContentPadding
import com.quantumff.segue.core.designsystem.component.LocalShellSnackbarLift
import com.quantumff.segue.core.designsystem.component.MiniPlayer
import com.quantumff.segue.core.designsystem.component.PlaybackErrorSnackbar
import com.quantumff.segue.core.designsystem.component.PlayerBar
import com.quantumff.segue.core.designsystem.component.PlayerBarActions
import com.quantumff.segue.core.designsystem.component.PlayerBarState
import com.quantumff.segue.core.designsystem.component.SegueSnackbarHost
import com.quantumff.segue.core.designsystem.component.ShellSnackbarLift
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
import com.quantumff.segue.feature.nowplaying.NowPlayingStart
import com.quantumff.segue.feature.playlist.AddToPlaylistSheet
import com.quantumff.segue.feature.playlist.AddToPlaylistViewModel
import com.quantumff.segue.feature.playlist.navigation.navigateToPlaylist
import com.quantumff.segue.feature.queue.QueueContent
import com.quantumff.segue.feature.queue.QueueMenuHost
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
 * when no server is configured, and hosts the add-to-playlist sheet that any screen can raise.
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
    LaunchedEffect(update) {
        val release = update ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = resources.getString(R.string.update_available, release.version),
            actionLabel = resources.getString(R.string.update_view),
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) uriHandler.openLink(release.url)
        appUpdateViewModel.onOffered()
    }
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
    val destination = appState.currentDestination
    LaunchedEffect(hasServer, destination) {
        if (!hasServer && destination != null && !destination.hasRoute(LoginRoute::class)) appState.navigateToLogin()
    }
    // A widget tap: open Now Playing once per request.
    LaunchedEffect(openNowPlayingRequest) {
        if (openNowPlayingRequest > 0 && hasServer) appState.openNowPlaying()
    }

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
        nowPlaying = {
            // Collapse first, so back from the album or artist returns to where the user was.
            val onAlbumClick: (String) -> Unit = { id ->
                appState.closeNowPlaying()
                appState.navigate { navigateToAlbum(id) }
            }
            val onArtistClick: (String) -> Unit = { id ->
                appState.closeNowPlaying()
                appState.navigate { navigateToArtist(id) }
            }
            NowPlayingOverlay(
                visible = appState.isNowPlayingOpen,
                start = appState.nowPlayingStart,
                opening = appState.nowPlayingOpening,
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
                queueContent = { onInfo ->
                    QueueContent(
                        menuHost = remember(onInfo) {
                            QueueMenuHost(
                                onAddToPlaylist = { addToPlaylist = it },
                                onAlbumClick = onAlbumClick,
                                onArtistClick = onArtistClick,
                                onInfo = onInfo,
                            )
                        },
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
    addToPlaylist?.let { songIds ->
        AddToPlaylistSheet(
            songIds = remember(songIds) { songIds.toImmutableList() },
            onDismissRequest = { addToPlaylist = null },
        )
    }
}

/**
 * The shell: navigation chrome, the player surface, and the nav host. Content draws edge to
 * edge and scrolls under the bottom chrome; screens read [LocalShellContentPadding].
 * [nowPlaying] draws over all of it, which stays in place underneath.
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
    nowPlaying: @Composable () -> Unit = {},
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
    val shellPlayer = remember(player, positionMillis, playerActions, onOpenNowPlaying, volume) {
        ShellPlayer(player, positionMillis, playerActions, onOpenNowPlaying, volume)
    }

    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Text and icons without an explicit color follow the theme, as under a Surface.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            // Under open Now Playing the shell is only a backdrop: screen readers skip it.
            Box(if (appState.isNowPlayingOpen) Modifier.clearAndSetSemantics {} else Modifier) {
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
        nowPlaying()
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

/** Everything the player surfaces need, bundled so each shell layout takes one parameter. */
@Immutable
private class ShellPlayer(
    val state: ShellPlayerState,
    val positionMillis: StateFlow<Long>,
    val actions: ShellPlayerActions,
    val onOpenNowPlaying: (NowPlayingStart) -> Unit,
    /** Collected only by the player bar: phones have no volume slider. */
    val volume: ShellVolume,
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
    Box(Modifier.fillMaxSize()) {
        ShellContent(
            navHost,
            bottomChrome = if (chrome.bottomBar) {
                bottomChromeHeight(systemBottom, miniPlayer = chrome.miniPlayer, navBar = true, chrome.continueBar)
            } else {
                SegueSpacing.none
            },
        )
        Column(Modifier.align(Alignment.BottomCenter)) {
            ChromeVisibility(chrome.continueBar) { ShellContinueBar(player) }
            ChromeVisibility(chrome.miniPlayer, fadeOnly = LocalReduceMotion.current) { ShellMiniPlayer(player) }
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
    Row(Modifier.fillMaxSize()) {
        if (chrome.navigation) SegueNavigationRail(currentTab = appState.currentTab, onTabClick = onTabClick)
        Box(Modifier.weight(1f)) {
            val docked = chrome.miniPlayer || chrome.continueBar
            ShellContent(
                navHost,
                bottomChrome = if (docked) {
                    bottomChromeHeight(systemBottom, chrome.miniPlayer, navBar = false, chrome.continueBar)
                } else {
                    SegueSpacing.none
                },
            )
            Column(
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
            ) {
                ChromeVisibility(chrome.continueBar) { ShellContinueBar(player) }
                ChromeVisibility(chrome.miniPlayer, fadeOnly = LocalReduceMotion.current) { ShellMiniPlayer(player) }
            }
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
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.weight(1f)) {
            if (chrome.navigation) {
                SegueSidebar(
                    currentTab = appState.currentTab,
                    onTabClick = onTabClick,
                    playlists = playlists,
                    onPlaylistClick = onPlaylistClick,
                )
            }
            Box(Modifier.weight(1f)) { ShellContent(navHost, bottomChrome = SegueSpacing.none) }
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

@Composable
private fun ShellMiniPlayer(player: ShellPlayer, modifier: Modifier = Modifier) {
    val state = player.state
    // The queue was just cleared: only the mini player's space is left to close (ChromeVisibility).
    // The next queue gets a new mini player, at rest wherever a swipe left this one.
    val track = state.current ?: return Spacer(modifier.height(SegueSizes.miniPlayer))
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
        modifier = modifier,
    )
}

/** The compact "Continue from <device>" bar (DESIGN.md §4.8). */
@Composable
private fun ShellContinueBar(player: ShellPlayer, modifier: Modifier = Modifier) {
    val offer = player.state.remoteOffer ?: return
    ContinueFromDeviceBar(
        state = ContinueFromDeviceState(deviceName = offer.deviceName, detail = offer.currentTitle.orEmpty()),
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
    )
    val actions = player.actions
    val position = player.positionMillis.collectAsStateWithLifecycle()
    val barActions = remember(actions, player.onOpenNowPlaying, player.volume) {
        val open = player.onOpenNowPlaying
        PlayerBarActions(
            onClick = { open(NowPlayingStart.Default) },
            onPlayPauseClick = actions.onPlayPause,
            onPreviousClick = actions.onPrevious,
            onNextClick = actions.onNext,
            onRepeatClick = actions.onCycleRepeat,
            onLyricsClick = { open(NowPlayingStart(panel = NowPlayingPanel.Lyrics)) },
            // The queue is a Now Playing panel: the first tab in its two-pane layout.
            onQueueClick = { open(NowPlayingStart.Default) },
            onMoreClick = { open(NowPlayingStart(openMenu = true)) },
            onVolumeChange = player.volume.onChange,
            onSeek = actions.onSeek,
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

private fun bottomChromeHeight(systemBottom: Dp, miniPlayer: Boolean, navBar: Boolean, continueBar: Boolean): Dp =
    (if (miniPlayer) SegueSizes.miniPlayer else SegueSpacing.none) +
        (if (continueBar) SegueSizes.miniPlayer else SegueSpacing.none) +
        (if (navBar) SegueSizes.navigationBar else SegueSpacing.none) +
        systemBottom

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

internal fun WindowSizeClass.toShellLayout(): ShellLayout = when {
    isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) -> ShellLayout.Expanded
    isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) -> ShellLayout.Medium
    else -> ShellLayout.Compact
}
