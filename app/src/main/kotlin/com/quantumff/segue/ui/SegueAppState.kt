package com.quantumff.segue.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.quantumff.segue.core.model.LibraryTab
import com.quantumff.segue.feature.login.navigation.LoginRoute
import com.quantumff.segue.feature.nowplaying.NowPlayingStart
import com.quantumff.segue.navigation.TopLevelDestination
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/** How the shell lays out navigation and the player (DESIGN.md §3). */
enum class ShellLayout {
    /** < 600dp: bottom navigation bar, mini player docked above it. */
    Compact,

    /** 600 to 839dp: navigation rail, mini player across the content area. */
    Medium,

    /** ≥ 840dp: permanent sidebar and a full-width player bar. */
    Expanded,
}

@Composable
fun rememberSegueAppState(
    shellLayout: ShellLayout,
    navController: NavHostController = rememberNavController(),
): SegueAppState {
    val currentTab = rememberSaveable { mutableStateOf(TopLevelDestination.Home) }
    val nowPlayingOpen = rememberSaveable { mutableStateOf(false) }
    val nowPlayingOpening = rememberSaveable { mutableIntStateOf(0) }
    val arrivedAtSearch = rememberSaveable { mutableStateOf(false) }
    // Outlives a layout change, so a root screen collecting it keeps hearing its tab.
    val reselectedTabs = remember { reselectedTabsFlow() }
    return remember(navController, shellLayout, currentTab, nowPlayingOpen, nowPlayingOpening, arrivedAtSearch) {
        SegueAppState(
            navController = navController,
            shellLayout = shellLayout,
            currentTabState = currentTab,
            nowPlayingOpenState = nowPlayingOpen,
            nowPlayingOpeningState = nowPlayingOpening,
            arrivedAtSearchState = arrivedAtSearch,
            reselectedTabs = reselectedTabs,
        )
    }
}

/** No replay, and the buffer lets a tap emit without suspending. */
private fun reselectedTabsFlow() = MutableSharedFlow<TopLevelDestination>(
    extraBufferCapacity = 1,
    onBufferOverflow = BufferOverflow.DROP_OLDEST,
)

/**
 * Shell navigation state.
 *
 * Per-tab back stacks: switching tabs pops the current tab's graph with `saveState` and navigates
 * to the new tab's graph with `restoreState`. Only the current tab's stack is ever on the back
 * stack, and every tab, Home included, gets its saved stack back. Back at a non-Home tab root goes
 * to Home.
 *
 * Now Playing is not a destination: it opens over the shell, so the screen behind it stays composed
 * and is drawn while it slides.
 */
@Stable
class SegueAppState(
    val navController: NavHostController,
    val shellLayout: ShellLayout,
    private val currentTabState: MutableState<TopLevelDestination>,
    private val nowPlayingOpenState: MutableState<Boolean>,
    private val nowPlayingOpeningState: MutableIntState,
    private val arrivedAtSearchState: MutableState<Boolean>,
    private val reselectedTabs: MutableSharedFlow<TopLevelDestination> = reselectedTabsFlow(),
) {
    val currentTab: TopLevelDestination by currentTabState

    /** Now Playing is open over the shell. */
    val isNowPlayingOpen: Boolean by nowPlayingOpenState

    /**
     * The panel and menu Now Playing shows as it opens; read when it opens, not while it is open. Not
     * saved: a restored Now Playing keeps its own panel and menu.
     */
    var nowPlayingStart: NowPlayingStart by mutableStateOf(NowPlayingStart.Default)
        private set

    /**
     * Counts Now Playing's openings, so each starts as [nowPlayingStart] asks, even one that comes
     * while it is still sliding down.
     */
    val nowPlayingOpening: Int by nowPlayingOpeningState

    /**
     * Opens Now Playing as [start] asks: the player bar's Lyrics and ⋮ open it on the Lyrics panel or
     * with its menu open; every other way opens it as before. Already open, it stays as it is.
     */
    fun openNowPlaying(start: NowPlayingStart = NowPlayingStart.Default) {
        if (isNowPlayingOpen) return
        prepareNowPlaying(start)
        nowPlayingOpenState.value = true
    }

    /** The mini player starts pulling Now Playing open: it shows as [start] asks, but isn't open yet. */
    fun prepareNowPlaying(start: NowPlayingStart = NowPlayingStart.Default) {
        nowPlayingStart = start
        nowPlayingOpeningState.intValue++
    }

    /** The pull that [prepareNowPlaying] started went far enough. */
    fun finishOpeningNowPlaying() {
        nowPlayingOpenState.value = true
    }

    fun closeNowPlaying() {
        nowPlayingOpenState.value = false
    }

    /** True while the last navigation was a tab switch: tab switches crossfade (DESIGN.md §2.5). */
    var isTabSwitch: Boolean by mutableStateOf(false)
        private set

    val currentDestination: NavDestination?
        @Composable get() = navController.currentBackStackEntryAsState().value?.destination

    /** Full-screen destinations hide the navigation chrome and the mini player. */
    fun isFullScreen(destination: NavDestination?): Boolean = destination != null &&
        FullScreenRoutes.any { destination.hasRoute(it) }

    /** True at the root screen of [currentTab]. */
    fun isAtTabRoot(destination: NavDestination?): Boolean = destination?.hasRoute(currentTab.root) == true

    /**
     * Emits when [tab] is tapped while its root screen is already showing, for that screen to scroll
     * to its top. A screen that starts collecting later doesn't get earlier taps.
     */
    fun reselections(tab: TopLevelDestination): Flow<Unit> = reselectedTabs.filter { it == tab }.map { }

    /** A tap on [tab] in the navigation. Tapped at its root, the current tab reports to [reselections]. */
    fun navigateToTab(tab: TopLevelDestination) {
        if (tab == currentTab && isAtTabRoot(navController.currentDestination)) {
            reselectedTabs.tryEmit(tab)
            return
        }
        switchToTab(tab)
    }

    private fun switchToTab(tab: TopLevelDestination) {
        isTabSwitch = true
        if (tab == currentTab) {
            // Re-selecting the current tab returns to its root.
            navController.popBackStack(tab.root, inclusive = false)
            return
        }
        val previous = currentTab
        currentTabState.value = tab
        navController.navigate(tab.graph) {
            // Popping the previous tab's graph (inclusive) saves its stack under that graph's id,
            // which is what restoreState looks up when the tab is selected again.
            popUpTo(previous.graph) {
                inclusive = true
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
        // The restored stack may show a screen above the root; coming back from that is no arrival.
        arrivedAtSearchState.value = tab == TopLevelDestination.Search && isAtTabRoot(navController.currentDestination)
    }

    /**
     * The user has just switched to the Search tab and landed on its root: Search focuses its field
     * if the query is empty, then calls [clearSearchArrival]. Coming back to Search from a screen
     * opened in it is not an arrival, nor is re-selecting the tab.
     */
    val arrivedAtSearch: Boolean by arrivedAtSearchState

    /** Drops [arrivedAtSearch] once Search has acted on it. */
    fun clearSearchArrival() {
        arrivedAtSearchState.value = false
    }

    /** Switches to [tab] at its root, whatever its stack last showed. */
    private fun navigateToTabRoot(tab: TopLevelDestination) {
        switchToTab(tab)
        navController.popBackStack(tab.root, inclusive = false)
    }

    /**
     * The Library tab Library should switch to, once: set by [openLibrary], cleared by
     * [clearLibraryTabRequest]. Not saved; a request outlives only the switch it came with.
     */
    var requestedLibraryTab: LibraryTab? by mutableStateOf(null)
        private set

    /** Opens the Library at its root on [libraryTab]: Home's "See all" on Playlists and Genres. */
    fun openLibrary(libraryTab: LibraryTab) {
        requestedLibraryTab = libraryTab
        navigateToTabRoot(TopLevelDestination.Library)
    }

    /** Drops [requestedLibraryTab] once the Library has switched to it. */
    fun clearLibraryTabRequest() {
        requestedLibraryTab = null
    }

    /** Forward navigation inside the current tab (shared-axis transition). */
    fun navigate(action: NavHostController.() -> Unit) {
        isTabSwitch = false
        navController.action()
    }

    fun navigateBack() {
        isTabSwitch = false
        navController.navigateUp()
    }

    /** No server is configured (first launch, or the last one was removed): show login alone. */
    fun navigateToLogin() {
        isTabSwitch = false
        closeNowPlaying()
        currentTabState.value = TopLevelDestination.Home
        navController.navigate(LoginRoute()) {
            popUpTo(navController.graph.id) { inclusive = true }
        }
    }

    /**
     * Login finished. Opened from Settings ("Add server") it returns there; on first launch there
     * is nothing behind it, so it replaces itself with Home.
     */
    fun onSignedIn() {
        if (navController.previousBackStackEntry != null) {
            navigateBack()
            return
        }
        isTabSwitch = true
        currentTabState.value = TopLevelDestination.Home
        navController.navigate(TopLevelDestination.Home.graph) {
            popUpTo(navController.graph.id) { inclusive = true }
        }
    }

    private companion object {
        val FullScreenRoutes = listOf(LoginRoute::class)
    }
}
