package com.quantumff.segue.navigation

import androidx.activity.BackEventCompat
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.navigation
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.model.LibraryTab
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.feature.album.navigation.albumScreen
import com.quantumff.segue.feature.album.navigation.navigateToAlbum
import com.quantumff.segue.feature.artist.ArtistAlbumGroup
import com.quantumff.segue.feature.artist.navigation.artistListScreens
import com.quantumff.segue.feature.artist.navigation.artistScreen
import com.quantumff.segue.feature.artist.navigation.navigateToArtist
import com.quantumff.segue.feature.artist.navigation.navigateToArtistAlbums
import com.quantumff.segue.feature.artist.navigation.navigateToArtistSongs
import com.quantumff.segue.feature.downloads.DownloadsTab
import com.quantumff.segue.feature.downloads.navigation.downloadsScreen
import com.quantumff.segue.feature.downloads.navigation.navigateToDownloads
import com.quantumff.segue.feature.home.navigation.HomeRoute
import com.quantumff.segue.feature.home.navigation.albumListScreen
import com.quantumff.segue.feature.home.navigation.homeScreen
import com.quantumff.segue.feature.home.navigation.navigateToAlbumList
import com.quantumff.segue.feature.library.navigation.LibraryRoute
import com.quantumff.segue.feature.library.navigation.genreScreen
import com.quantumff.segue.feature.library.navigation.libraryScreen
import com.quantumff.segue.feature.library.navigation.navigateToGenre
import com.quantumff.segue.feature.login.navigation.loginScreen
import com.quantumff.segue.feature.login.navigation.navigateToLogin
import com.quantumff.segue.feature.playlist.PlaylistsTab
import com.quantumff.segue.feature.playlist.navigation.PlaylistsRoute
import com.quantumff.segue.feature.playlist.navigation.navigateToPlaylist
import com.quantumff.segue.feature.playlist.navigation.playlistScreen
import com.quantumff.segue.feature.playlist.navigation.playlistsScreen
import com.quantumff.segue.feature.search.navigation.SearchRoute
import com.quantumff.segue.feature.search.navigation.searchScreen
import com.quantumff.segue.feature.settings.SettingsSection
import com.quantumff.segue.feature.settings.navigation.licensesScreen
import com.quantumff.segue.feature.settings.navigation.navigateToLicenses
import com.quantumff.segue.feature.settings.navigation.navigateToSettings
import com.quantumff.segue.feature.settings.navigation.settingsScreen
import com.quantumff.segue.ui.SegueAppState

/**
 * The only place feature graphs meet. Each tab is a nested graph; detail and secondary screens
 * live at the root so any tab can push them onto its own stack. Features navigate through callbacks
 * wired here; they raise play intents through the injected PlayIntents.
 *
 * @param startDestination [HomeGraph], or a login route when no server is configured.
 * @param onAddToPlaylist shows the add-to-playlist sheet for the song IDs.
 */
@Composable
fun SegueNavHost(
    appState: SegueAppState,
    startDestination: Any,
    onAddToPlaylist: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val transitions = rememberSegueTransitions(appState)
    val onAccountClick = { appState.navigate { navigateToSettings() } }
    // The offline chip in Offline mode: Settings at Downloads & storage, where the switch is.
    val onOfflineModeSettingClick = { appState.navigate { navigateToSettings(SettingsSection.DownloadsAndStorage) } }
    val onAlbumClick = { id: String -> appState.navigate { navigateToAlbum(id) } }
    val onArtistClick = { id: String -> appState.navigate { navigateToArtist(id) } }
    val onPlaylistClick = { id: String -> appState.navigate { navigateToPlaylist(id) } }
    val onGenreClick = { genre: String -> appState.navigate { navigateToGenre(genre) } }
    val onDownloadsClick = { appState.navigate { navigateToDownloads() } }
    val onPinnedClick = { kind: PinKind, id: String ->
        when (kind) {
            PinKind.Album -> onAlbumClick(id)
            PinKind.Playlist -> onPlaylistClick(id)
            PinKind.Artist -> onArtistClick(id)
            PinKind.Song -> Unit
        }
    }
    val onBackClick = appState::navigateBack

    NavHost(
        navController = appState.navController,
        startDestination = startDestination,
        modifier = modifier,
        enterTransition = transitions.enter,
        exitTransition = transitions.exit,
        popEnterTransition = transitions.popEnter,
        popExitTransition = transitions.popExit,
        predictivePopEnterTransition = transitions.predictivePopEnter,
        predictivePopExitTransition = transitions.predictivePopExit,
    ) {
        navigation<HomeGraph>(startDestination = HomeRoute) {
            homeScreen(
                onAccountClick = onAccountClick,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onPlaylistClick = onPlaylistClick,
                onGenreClick = onGenreClick,
                onSeeAllClick = { type -> appState.navigate { navigateToAlbumList(type) } },
                onAddToPlaylist = onAddToPlaylist,
                onOfflineModeSettingClick = onOfflineModeSettingClick,
                onPlaylistsSeeAllClick = { appState.navigateToTabRoot(TopLevelDestination.Playlists) },
                onGenresSeeAllClick = { appState.openLibrary(LibraryTab.Genres) },
                reselections = appState.reselections(TopLevelDestination.Home),
            )
        }
        navigation<LibraryGraph>(startDestination = LibraryRoute) {
            libraryScreen(
                onAccountClick = onAccountClick,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onGenreClick = onGenreClick,
                onDownloadsClick = onDownloadsClick,
                onAddToPlaylist = onAddToPlaylist,
                downloadsTab = { reselections -> DownloadsTab(onOpen = onPinnedClick, reselections = reselections) },
                playlistsTab = { creating, onCreatingChange, reselections ->
                    PlaylistsTab(
                        onPlaylistClick = onPlaylistClick,
                        creating = creating,
                        onCreatingChange = onCreatingChange,
                        onAddToPlaylist = onAddToPlaylist,
                        reselections = reselections,
                    )
                },
                requestedTab = { appState.requestedLibraryTab },
                onRequestedTabShow = appState::clearLibraryTabRequest,
                reselections = appState.reselections(TopLevelDestination.Library),
            )
        }
        navigation<PlaylistsGraph>(startDestination = PlaylistsRoute) {
            playlistsScreen(
                onAccountClick = onAccountClick,
                onOfflineModeSettingClick = onOfflineModeSettingClick,
                onPlaylistClick = onPlaylistClick,
                onAddToPlaylist = onAddToPlaylist,
                reselections = appState.reselections(TopLevelDestination.Playlists),
            )
        }
        navigation<SearchGraph>(startDestination = SearchRoute) {
            searchScreen(
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onGenreClick = onGenreClick,
                onAddToPlaylist = onAddToPlaylist,
                onPlaylistClick = onPlaylistClick,
                focusOnArrival = { appState.arrivedAtSearch },
                onArrivalHandle = appState::clearSearchArrival,
                reselections = appState.reselections(TopLevelDestination.Search),
            )
        }

        albumScreen(
            onBackClick = onBackClick,
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onGenreClick = onGenreClick,
            onArtistAlbumsClick = { id ->
                appState.navigate { navigateToArtistAlbums(id, ArtistAlbumGroup.Albums) }
            },
            onAddToPlaylist = onAddToPlaylist,
            onOfflineModeSettingClick = onOfflineModeSettingClick,
        )
        artistScreen(
            onBackClick = onBackClick,
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onTopSongsClick = { id -> appState.navigate { navigateToArtistSongs(id) } },
            onAlbumsClick = { id, group -> appState.navigate { navigateToArtistAlbums(id, group) } },
            onAddToPlaylist = onAddToPlaylist,
            onOfflineModeSettingClick = onOfflineModeSettingClick,
        )
        artistListScreens(
            onBackClick = onBackClick,
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onAddToPlaylist = onAddToPlaylist,
            onOfflineModeSettingClick = onOfflineModeSettingClick,
        )
        playlistScreen(
            onBackClick = onBackClick,
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onAddToPlaylist = onAddToPlaylist,
            onOfflineModeSettingClick = onOfflineModeSettingClick,
        )
        genreScreen(
            onBackClick = onBackClick,
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onAddToPlaylist = onAddToPlaylist,
            onOfflineModeSettingClick = onOfflineModeSettingClick,
        )
        albumListScreen(
            onBackClick = onBackClick,
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onAddToPlaylist = onAddToPlaylist,
            onOfflineModeSettingClick = onOfflineModeSettingClick,
        )
        settingsScreen(
            onBackClick = onBackClick,
            onDownloadsClick = onDownloadsClick,
            onAddServerClick = { appState.navigate { navigateToLogin(canGoBack = true) } },
            onLicensesClick = { appState.navigate { navigateToLicenses() } },
        )
        licensesScreen(onBackClick = onBackClick)
        downloadsScreen(onBackClick = onBackClick, onOpen = onPinnedClick)
        loginScreen(onBackClick = onBackClick, onSignedIn = appState::onSignedIn)
    }
}

private typealias Enter = AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition
private typealias Exit = AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition

/** Back gesture transitions take the edge the swipe started from. */
private typealias GestureEnter = AnimatedContentTransitionScope<NavBackStackEntry>.(swipeEdge: Int) -> EnterTransition
private typealias GestureExit = AnimatedContentTransitionScope<NavBackStackEntry>.(swipeEdge: Int) -> ExitTransition

private class SegueTransitions(
    val enter: Enter,
    val exit: Exit,
    val popEnter: Enter,
    val popExit: Exit,
    val predictivePopEnter: GestureEnter,
    val predictivePopExit: GestureExit,
)

/**
 * Shared-axis X (fade through plus 30dp slide, `long`) forward and back; tab switches crossfade (`medium`).
 * With reduced motion every transition is a `medium` crossfade (DESIGN.md §2.5).
 *
 * The back gesture doesn't fade through: the gesture can hold the transition at any point, and the
 * middle of a fade through is a black screen. The screen behind is drawn from the start, and the
 * leaving screen slides 30dp toward the finger while it fades, in step with the gesture's progress.
 */
@Composable
private fun rememberSegueTransitions(appState: SegueAppState): SegueTransitions {
    val reduceMotion = LocalReduceMotion.current
    val offset = with(LocalDensity.current) { SegueMotion.sharedAxisOffset.roundToPx() }
    return remember(appState, reduceMotion, offset) {
        val crossIn = fadeIn(SegueMotion.medium())
        val crossOut = fadeOut(SegueMotion.medium())
        val slideIn = { from: Int ->
            slideInHorizontally(SegueMotion.longEnter<IntOffset>()) { from } + fadeIn(SegueMotion.sharedAxisFadeIn())
        }
        val slideOut = { to: Int ->
            slideOutHorizontally(SegueMotion.longExit<IntOffset>()) { to } + fadeOut(SegueMotion.sharedAxisFadeOut())
        }
        // Linear over `long`, so the gesture's progress maps straight onto the slide and the fade.
        val gestureFadeOut = fadeOut(tween<Float>(SegueMotion.LONG_MS, easing = LinearEasing))
        val gestureSlideOut = { swipeEdge: Int ->
            val to = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -offset else offset
            slideOutHorizontally(tween<IntOffset>(SegueMotion.LONG_MS, easing = LinearEasing)) { to } +
                gestureFadeOut
        }
        // Read at transition time: the flag is set by the navigation that starts the transition.
        val crossfade = { reduceMotion || appState.isTabSwitch }
        SegueTransitions(
            enter = { if (crossfade()) crossIn else slideIn(offset) },
            exit = { if (crossfade()) crossOut else slideOut(-offset) },
            popEnter = { if (reduceMotion) crossIn else slideIn(-offset) },
            popExit = { if (reduceMotion) crossOut else slideOut(offset) },
            predictivePopEnter = { EnterTransition.None },
            predictivePopExit = { swipeEdge -> if (reduceMotion) gestureFadeOut else gestureSlideOut(swipeEdge) },
        )
    }
}
