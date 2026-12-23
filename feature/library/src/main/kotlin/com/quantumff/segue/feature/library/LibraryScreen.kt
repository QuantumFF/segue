package com.quantumff.segue.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabPosition
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.ItemSnapshotList
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.designsystem.component.AccountAction
import com.quantumff.segue.core.designsystem.component.ArtistCard
import com.quantumff.segue.core.designsystem.component.ArtistCardPlaceholder
import com.quantumff.segue.core.designsystem.component.ContextMenuHeader
import com.quantumff.segue.core.designsystem.component.DragSelectState
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.FastScroller
import com.quantumff.segue.core.designsystem.component.FastScrollerState
import com.quantumff.segue.core.designsystem.component.FloatingSelectionToolbar
import com.quantumff.segue.core.designsystem.component.FloatingSelectionToolbarInset
import com.quantumff.segue.core.designsystem.component.GenreTile
import com.quantumff.segue.core.designsystem.component.GenreTileCells
import com.quantumff.segue.core.designsystem.component.LocalShellContentPadding
import com.quantumff.segue.core.designsystem.component.MediaContextMenu
import com.quantumff.segue.core.designsystem.component.MediaRow
import com.quantumff.segue.core.designsystem.component.OfflineStatusChip
import com.quantumff.segue.core.designsystem.component.ScreenReaderFocus
import com.quantumff.segue.core.designsystem.component.SegueIconButton
import com.quantumff.segue.core.designsystem.component.SegueSnackbarHost
import com.quantumff.segue.core.designsystem.component.SelectionState
import com.quantumff.segue.core.designsystem.component.SelectionToolbarState
import com.quantumff.segue.core.designsystem.component.SyncStatusBar
import com.quantumff.segue.core.designsystem.component.TabReselectEffect
import com.quantumff.segue.core.designsystem.component.TopLevelTopBar
import com.quantumff.segue.core.designsystem.component.TrackRow
import com.quantumff.segue.core.designsystem.component.TrackRowLeading
import com.quantumff.segue.core.designsystem.component.TrackRowState
import com.quantumff.segue.core.designsystem.component.TrackSwipeBox
import com.quantumff.segue.core.designsystem.component.TrackTableHeader
import com.quantumff.segue.core.designsystem.component.TrackTableRow
import com.quantumff.segue.core.designsystem.component.extraScreenMargin
import com.quantumff.segue.core.designsystem.component.fadeTrailingEdge
import com.quantumff.segue.core.designsystem.component.rememberFastScrollAdapter
import com.quantumff.segue.core.designsystem.component.rememberScreenReaderFocus
import com.quantumff.segue.core.designsystem.component.screenMargin
import com.quantumff.segue.core.designsystem.component.showsTrackTable
import com.quantumff.segue.core.designsystem.component.text
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.model.toBadgeState
import com.quantumff.segue.core.designsystem.model.toCardState
import com.quantumff.segue.core.designsystem.model.toMenuHeader
import com.quantumff.segue.core.designsystem.model.toTrackRowState
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.AlbumFilter
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.AlbumSortOrder
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.ArtistSortOrder
import com.quantumff.segue.core.model.CurrentSong
import com.quantumff.segue.core.model.DownloadStatus
import com.quantumff.segue.core.model.ExplicitStatus
import com.quantumff.segue.core.model.Genre
import com.quantumff.segue.core.model.GridSize
import com.quantumff.segue.core.model.LibraryTab
import com.quantumff.segue.core.model.LibraryViewMode
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActions
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.ScreenState
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SongDownload
import com.quantumff.segue.core.model.SongSortOrder
import com.quantumff.segue.core.model.SyncProgress
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/** What the Library screen asks of its host or its ViewModel. */
internal sealed interface LibraryEvent {
    data class SelectTab(val tab: LibraryTab) : LibraryEvent

    data class SetAlbumSort(val sort: AlbumSortOrder) : LibraryEvent

    data class SetArtistSort(val sort: ArtistSortOrder) : LibraryEvent

    data class SetSongSort(val sort: SongSortOrder) : LibraryEvent

    data class ToggleViewMode(val tab: LibraryTab) : LibraryEvent

    /** The [tab]'s Favorites chip was tapped. */
    data class CycleFavorites(val tab: LibraryTab) : LibraryEvent

    data class SetGenreFilter(val genre: String?) : LibraryEvent

    data class SetYearFilter(val year: Int?) : LibraryEvent

    /** Turns off the [tab]'s filters. */
    data class ClearFilters(val tab: LibraryTab) : LibraryEvent

    data object Refresh : LibraryEvent

    data object ShuffleAll : LibraryEvent

    /** Plays the Songs tab's list as it shows, from the top. */
    data object PlaySongs : LibraryEvent

    data class PlayAlbums(val order: AlbumOrder, val placement: QueuePlacement) : LibraryEvent

    data object OpenAccount : LibraryEvent

    data object OpenDownloads : LibraryEvent

    /** The offline chip was tapped in Offline mode, which only its setting turns off. */
    data object OpenOfflineModeSetting : LibraryEvent

    data class OpenAlbum(val id: String) : LibraryEvent

    data class OpenArtist(val id: String) : LibraryEvent

    data class OpenGenre(val name: String) : LibraryEvent

    data class PlaySong(val song: Song) : LibraryEvent

    data class AlbumMenu(val album: Album, val action: MediaAction) : LibraryEvent

    data class ArtistMenu(val artist: Artist, val action: MediaAction) : LibraryEvent

    data class SongMenu(val song: Song, val action: MediaAction) : LibraryEvent

    /** A song row was swiped to Play next or Add to queue ([placement]). */
    data class SongSwipe(val song: Song, val placement: QueuePlacement) : LibraryEvent

    data object MessageShown : LibraryEvent

    /** The [tab]'s Downloaded chip was tapped. */
    data class CycleDownloaded(val tab: LibraryTab) : LibraryEvent

    /** Starts multi-select with the item, or picks or drops it. */
    data class ToggleSelected(val item: LibraryItem) : LibraryEvent

    /** A drag after a long-press picks or drops an item, as [picked] says. */
    data class SetPicked(val item: LibraryItem, val picked: Boolean) : LibraryEvent

    data object ClearSelection : LibraryEvent

    /** A pinch stepped the [tab]'s grid to cards of [size]. */
    data class SetGridSize(val tab: LibraryTab, val size: GridSize) : LibraryEvent

    /** A selection menu action, on every pick. */
    data class SelectionAction(val action: MediaAction) : LibraryEvent
}

/**
 * The Playlists tab's body, from the playlist feature: rows, menus, dialogs and empty state.
 * [creating] says whether its create dialog is open, so the Library top bar's "+" can open it;
 * the body reports the dialog opening and closing through [onCreatingChange]. Each of
 * [reselections] scrolls the body to its top.
 */
typealias PlaylistsTabSlot = @Composable (
    creating: Boolean,
    onCreatingChange: (Boolean) -> Unit,
    reselections: Flow<Unit>,
) -> Unit

/** The Downloads tab's body, from the downloads feature. Each of [reselections] scrolls it to its top. */
typealias DownloadsTabSlot = @Composable (reselections: Flow<Unit>) -> Unit

/** Library tab root (DESIGN.md §4.2). Stateful wrapper around [LibraryContent]. */
@Suppress("LongParameterList")
@Composable
fun LibraryScreen(
    onAccountClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onGenreClick: (String) -> Unit,
    onDownloadsClick: () -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    downloadsTab: DownloadsTabSlot? = null,
    playlistsTab: PlaylistsTabSlot? = null,
    requestedTab: LibraryTab? = null,
    onRequestedTabShow: () -> Unit = {},
    reselections: Flow<Unit> = emptyFlow(),
    onOfflineModeSettingClick: () -> Unit = onAccountClick,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnRequestedTabShow by rememberUpdatedState(onRequestedTabShow)
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            viewModel.selectTab(requestedTab)
            currentOnRequestedTabShow()
        }
    }
    val menuHost = remember(onAlbumClick, onArtistClick, onAddToPlaylist) {
        MediaActionHost(onAlbumClick = onAlbumClick, onArtistClick = onArtistClick, onAddToPlaylist = onAddToPlaylist)
    }
    val albums = viewModel.albums.collectAsLazyPagingItems()
    val artists = viewModel.artists.collectAsLazyPagingItems()
    val songs = viewModel.songs.collectAsLazyPagingItems()
    LibraryContent(
        state = state,
        albums = albums,
        artists = artists,
        songs = songs,
        onEvent = { event ->
            when (event) {
                is LibraryEvent.SelectTab -> viewModel.selectTab(event.tab)
                is LibraryEvent.SetAlbumSort -> viewModel.setAlbumSort(event.sort)
                is LibraryEvent.SetArtistSort -> viewModel.setArtistSort(event.sort)
                is LibraryEvent.SetSongSort -> viewModel.setSongSort(event.sort)
                is LibraryEvent.ToggleViewMode -> viewModel.toggleViewMode(event.tab)
                is LibraryEvent.CycleFavorites -> viewModel.cycleFavoritesFilter(event.tab)
                is LibraryEvent.SetGenreFilter -> viewModel.setGenreFilter(event.genre)
                is LibraryEvent.SetYearFilter -> viewModel.setYearFilter(event.year)
                is LibraryEvent.ClearFilters -> viewModel.clearFilters(event.tab)
                LibraryEvent.Refresh -> viewModel.refresh()
                LibraryEvent.ShuffleAll -> viewModel.shuffleAll()
                LibraryEvent.PlaySongs -> viewModel.playSongs()
                is LibraryEvent.PlayAlbums -> viewModel.playAlbums(event.order, event.placement)
                LibraryEvent.OpenAccount -> onAccountClick()
                LibraryEvent.OpenDownloads -> onDownloadsClick()
                LibraryEvent.OpenOfflineModeSetting -> onOfflineModeSettingClick()
                is LibraryEvent.OpenAlbum -> onAlbumClick(event.id)
                is LibraryEvent.OpenArtist -> onArtistClick(event.id)
                is LibraryEvent.OpenGenre -> onGenreClick(event.name)
                is LibraryEvent.PlaySong -> viewModel.playSong(event.song)
                is LibraryEvent.AlbumMenu -> viewModel.onAlbumAction(event.album, event.action, menuHost)
                is LibraryEvent.ArtistMenu -> viewModel.onArtistAction(event.artist, event.action, menuHost)
                is LibraryEvent.SongMenu -> viewModel.onSongAction(event.song, event.action, menuHost)
                is LibraryEvent.SongSwipe -> viewModel.onSongSwipe(event.song, event.placement)
                LibraryEvent.MessageShown -> viewModel.onMessageDismiss()
                is LibraryEvent.CycleDownloaded -> viewModel.cycleDownloadedFilter(event.tab)
                is LibraryEvent.ToggleSelected -> viewModel.toggleSelected(event.item)
                is LibraryEvent.SetPicked -> viewModel.setPicked(event.item, event.picked)
                LibraryEvent.ClearSelection -> viewModel.clearSelection()
                is LibraryEvent.SetGridSize -> viewModel.setGridSize(event.tab, event.size)
                is LibraryEvent.SelectionAction -> viewModel.onSelectionAction(event.action, menuHost)
            }
        },
        modifier = modifier,
        downloadsTab = downloadsTab,
        playlistsTab = playlistsTab,
        reselections = reselections,
    )
}

/** Each of [reselections] (Library tapped again) scrolls the visible tab to the top. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryContent(
    state: LibraryUiState,
    albums: LazyPagingItems<Album>,
    artists: LazyPagingItems<Artist>,
    songs: LazyPagingItems<Song>,
    onEvent: (LibraryEvent) -> Unit,
    modifier: Modifier = Modifier,
    downloadsTab: DownloadsTabSlot? = null,
    playlistsTab: PlaylistsTabSlot? = null,
    reselections: Flow<Unit> = emptyFlow(),
) {
    if (state.isRestoring) {
        // Nothing until the last tab is known, so the default tab never flashes first.
        Box(modifier.fillMaxSize())
        return
    }
    var menu by remember { mutableStateOf<LibraryItem?>(null) }
    var creatingPlaylist by rememberSaveable { mutableStateOf(false) }
    var picker by remember { mutableStateOf<LibraryPicker?>(null) }
    var selectionMenu by remember { mutableStateOf(false) }
    val selection = state.selection
    BackHandler(enabled = selection != null) { onEvent(LibraryEvent.ClearSelection) }
    val snackbar = remember { SnackbarHostState() }
    val messageText = state.message?.let { stringResource(it.text) }
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(state.message) {
        if (messageText != null) {
            snackbar.showSnackbar(messageText)
            currentOnEvent(LibraryEvent.MessageShown)
        }
    }

    val scroll = rememberLibraryScrollStates()
    PinTabsToTop(state, albums, artists, songs, scroll)
    val libraryPager = rememberLibraryPager(state.tab)
    SyncLibraryPager(libraryPager, state.tab, onSettle = { onEvent(LibraryEvent.SelectTab(it)) })
    val header = rememberLibraryHeader(isSelecting = selection != null)
    // A tab opens with its header, and one with nothing to scroll never lacks it.
    LaunchedEffect(header, state.tab, state.screenState(state.tab)) { header.show() }
    // The fast scroller, or a new sort or filter, takes the list to its top without scrolling the header back.
    // A list that only fits while the header is away leaves it there: its last row would go off screen again.
    val showsGrid = state.showsGrid(state.tab)
    LaunchedEffect(header, state.tab, showsGrid, selection == null) {
        snapshotFlow { scroll.isAtTopOfMore(state.tab, showsGrid) }.collect { atTop -> if (atTop) header.showIfFree() }
    }
    TabReselectEffect(reselections) { header.show() }
    // A low window has no room for a title that the navigation says already.
    val showsTitle = !isLowWindow()
    val title = stringResource(R.string.feature_library_title)
    val onCreatePlaylistClick = playlistsTab?.let { { creatingPlaylist = true } }
    BoxWithConstraints(
        // Screen readers still hear where they are without the title.
        modifier.fillMaxSize().then(if (showsTitle) Modifier else Modifier.semantics { paneTitle = title }),
    ) {
        val margin = screenMargin(maxWidth)
        val sidePadding = Modifier.padding(horizontal = extraScreenMargin(margin))
        LibraryHeaderLayout(
            header = header,
            modifier = Modifier.fillMaxSize(),
            title = {
                // Sorting lives on each tab's sort chip, not here (DESIGN.md §4.2).
                if (showsTitle) {
                    TopLevelTopBar(title = title, modifier = sidePadding) {
                        LibraryActions(state, onEvent, onCreatePlaylistClick)
                    }
                }
            },
            tabs = {
                LibraryTabRow(
                    pager = libraryPager.pager,
                    margin = margin,
                    onSelect = libraryPager::show,
                    actions = if (showsTitle) null else ({ LibraryActions(state, onEvent, onCreatePlaylistClick) }),
                )
            },
            below = {
                // Says why the lists are shorter offline (DESIGN.md §5.8), where no Downloaded filter does.
                if (state.chipFilters(state.tab) == null) {
                    OfflineStatusChip(
                        status = state.offlineStatus,
                        onRetry = { onEvent(LibraryEvent.Refresh) },
                        onOpenOfflineModeSetting = { onEvent(LibraryEvent.OpenOfflineModeSetting) },
                        modifier = Modifier.padding(start = margin, end = margin),
                    )
                }
                // Offline, a sync that waits for the network has nothing to add to the offline chip.
                if (!(state.offlineStatus.isShowingDownloads && state.syncProgress == SyncProgress.Pending)) {
                    SyncStatusBar(
                        progress = state.syncProgress,
                        onRetryClick = { onEvent(LibraryEvent.Refresh) },
                        // Clear of the tab row's own line.
                        modifier = sidePadding.padding(top = SegueSpacing.xs),
                    )
                }
                if (state.tab != LibraryTab.Downloads) {
                    FilterRow(
                        state = state,
                        onEvent = onEvent,
                        onPickerClick = { picker = it },
                        // Swipes on the row, and the chips' scroll past their end, go to the pager.
                        modifier = Modifier.swipesPages(libraryPager.pager),
                    )
                }
            },
            pages = {
                LibraryPages(
                    libraryPager = libraryPager,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(LIBRARY_PAGER_TAG)
                        // The tab row is how TalkBack changes tabs; the pager isn't a control of its own.
                        .semantics { hideFromAccessibility() },
                ) { tab, pageModifier ->
                    val tabReselections =
                        remember(reselections, libraryPager) { libraryPager.whileShown(tab, reselections) }
                    LibraryTabPage(
                        tab = tab,
                        state = state,
                        albums = albums,
                        artists = artists,
                        songs = songs,
                        scroll = scroll,
                        onEvent = onEvent,
                        modifier = pageModifier.fillMaxSize().then(sidePadding),
                        onMenu = { menu = it },
                        downloadsTab = downloadsTab?.let { slot -> { slot(tabReselections) } },
                        playlistsTab = playlistsTab?.let { slot ->
                            { slot(creatingPlaylist, { creatingPlaylist = it }, tabReselections) }
                        },
                        reselections = tabReselections,
                    )
                }
            },
        )
        FloatingSelectionToolbar(
            state = selection?.let { SelectionToolbarState(count = it.ids.size, allFavorites = it.allFavorites) },
            onClose = { onEvent(LibraryEvent.ClearSelection) },
            onAction = { onEvent(LibraryEvent.SelectionAction(it)) },
            onMoreClick = { selectionMenu = true },
        )
        SegueSnackbarHost(hostState = snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }

    menu?.let { target -> LibraryMenu(target, state, onEvent, onDismissRequest = { menu = null }) }
    picker?.let { which -> LibraryPickerSheet(which, state, onEvent, onDismissRequest = { picker = null }) }
    if (selectionMenu && selection != null) {
        SelectionMenu(selection, state, onEvent, onDismissRequest = { selectionMenu = false })
    }
}

/**
 * Whether the window is under 700 tall, as a small phone or any phone in landscape: the title row then
 * goes, and its buttons sit at the end of the tab row (DESIGN.md §4.2). The same height as the compact
 * hero's smaller art (§5.4).
 */
@Composable
private fun isLowWindow(): Boolean =
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < LOW_WINDOW_HEIGHT

private val LOW_WINDOW_HEIGHT = 700.dp

/**
 * The buttons of the tab on show, for the title bar, or for the tab row where there is none.
 * [onCreatePlaylistClick] is null when no Playlists tab body can create a playlist.
 */
@Composable
private fun LibraryActions(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    onCreatePlaylistClick: (() -> Unit)?,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (state.tab == LibraryTab.Playlists && onCreatePlaylistClick != null) {
        SegueIconButton(
            icon = SegueIcons.Plus,
            contentDescription = stringResource(R.string.feature_library_create_playlist),
            onClick = onCreatePlaylistClick,
            tint = muted,
        )
    }
    state.viewMode(state.tab)?.let { viewMode ->
        SegueIconButton(
            icon = if (viewMode == LibraryViewMode.Grid) SegueIcons.ListView else SegueIcons.GridView,
            contentDescription = stringResource(R.string.feature_library_view_mode),
            onClick = { onEvent(LibraryEvent.ToggleViewMode(state.tab)) },
            tint = muted,
        )
    }
    AccountAction(serverName = state.serverName, onClick = { onEvent(LibraryEvent.OpenAccount) })
}

/**
 * The Library's tabs, driven by [pager]: the indicator follows the finger, and the row scrolls to
 * keep the tab under it in view. A tap goes to [onSelect], which moves the pager. The tabs spread out to the
 * screen margins, closer together on a phone so that all of them fit; where they can't, as with large
 * text, the row fades out at its end while there is more to scroll to. [actions], if any, stay in place at
 * the end, and the tabs scroll before them.
 */
@Composable
private fun LibraryTabRow(
    pager: PagerState,
    margin: Dp,
    onSelect: (LibraryTab) -> Unit,
    actions: (@Composable () -> Unit)? = null,
) {
    Box {
        // Behind the row rather than in it, so the fade leaves the line whole.
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScrollingTabs(pager, margin, onSelect, Modifier.weight(1f))
            if (actions != null) {
                // The last button's icon, not its target, sits on the margin.
                Row(Modifier.padding(end = margin - ICON_BUTTON_INSET)) { actions() }
            }
        }
    }
}

@Composable
private fun ScrollingTabs(
    pager: PagerState,
    margin: Dp,
    onSelect: (LibraryTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = pager.currentPage
    val scroll = rememberScrollState()
    val labels = LibraryTab.entries.map { stringResource(it.label) }
    BoxWithConstraints(modifier) {
        val padding = tabPadding(labels, maxWidth - margin * 2)
        PrimaryScrollableTabRow(
            selectedTabIndex = current,
            scrollState = scroll,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            // With the tabs' own padding, the first label sits on the screen margin.
            edgePadding = margin - padding,
            minTabWidth = SegueSpacing.none,
            indicator = {
                TabRowDefaults.PrimaryIndicator(
                    modifier = Modifier.tabIndicatorLayout { measurable, constraints, positions ->
                        followPager(measurable, constraints, positions, pager, selected = current, padding = padding)
                    },
                    width = Dp.Unspecified,
                    height = TAB_INDICATOR_HEIGHT,
                    color = MaterialTheme.colorScheme.primary,
                )
            },
            divider = {},
            modifier = Modifier.fadeTrailingEdge(scroll),
        ) {
            LibraryTab.entries.forEach { tab ->
                // Not the tab's own text slot, whose padding is fixed at 16.
                Tab(
                    selected = tab.ordinal == current,
                    onClick = { onSelect(tab) },
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.heightIn(min = SegueSizes.touchTarget),
                ) {
                    Text(
                        text = labels[tab.ordinal],
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = padding, vertical = SegueSpacing.sm),
                    )
                }
            }
        }
    }
}

/**
 * The room on each side of a tab's label: what spreads the [labels] over [width], within
 * [MIN_TAB_PADDING] and [MAX_TAB_PADDING]. Labels that can't fit scroll, with room between them.
 */
@Composable
private fun tabPadding(labels: List<String>, width: Dp): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    return remember(labels, width, style, density, measurer) {
        val text = with(density) { labels.sumOf { measurer.measure(it, style, maxLines = 1).size.width }.toDp() }
        val padding = (width - text) / ((labels.size - 1) * 2)
        if (padding < MIN_TAB_PADDING) SCROLLING_TAB_PADDING else minOf(padding, MAX_TAB_PADDING)
    }
}

private val MIN_TAB_PADDING = 6.dp
private val SCROLLING_TAB_PADDING = SegueSpacing.md
private val MAX_TAB_PADDING = SegueSpacing.lg

/**
 * Lays the tab indicator out under the text of the tab the finger is on, eased toward the neighbour
 * it's moving to: a tab less the [padding] on each side of it. The row places the indicator from its own origin plus half the [selected] tab's
 * width, so the indicator measures as zero wide and draws itself from there.
 */
private fun MeasureScope.followPager(
    measurable: Measurable,
    constraints: Constraints,
    positions: List<TabPosition>,
    pager: PagerState,
    selected: Int,
    padding: Dp,
): MeasureResult {
    if (positions.isEmpty()) return layout(0, 0) {}
    val page = pager.currentPage.coerceIn(positions.indices)
    val fraction = pager.currentPageOffsetFraction
    val next = (page + sign(fraction).toInt()).coerceIn(positions.indices)
    val progress = abs(fraction)
    fun centre(index: Int) = (positions[index].left + positions[index].width / 2).toPx()
    fun textWidth(index: Int) = (positions[index].width - padding * 2).toPx()
    val width = lerp(textWidth(page), textWidth(next), progress).roundToInt()
    val centre = lerp(centre(page), centre(next), progress)
    val origin = positions[selected.coerceIn(positions.indices)].width.toPx() / 2
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    return layout(0, placeable.height) {
        placeable.placeRelative((centre - origin - width / 2f).roundToInt(), 0)
    }
}

private val TAB_INDICATOR_HEIGHT = 2.dp

/**
 * One Library tab's page: what [tab] shows, whichever tab is selected, so a pager can render any
 * tab. Its place in its list or grid lives in [scroll], so it survives the page leaving and coming
 * back. [downloadsTab] and [playlistsTab] are the app's bodies for those tabs. Each of [reselections]
 * scrolls the tab to its top, except the app's bodies, which get their own.
 */
@Suppress("LongParameterList")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryTabPage(
    tab: LibraryTab,
    state: LibraryUiState,
    albums: LazyPagingItems<Album>,
    artists: LazyPagingItems<Artist>,
    songs: LazyPagingItems<Song>,
    scroll: LibraryScrollStates,
    onEvent: (LibraryEvent) -> Unit,
    modifier: Modifier = Modifier,
    onMenu: (LibraryItem) -> Unit = {},
    downloadsTab: (@Composable () -> Unit)? = null,
    playlistsTab: (@Composable () -> Unit)? = null,
    reselections: Flow<Unit> = emptyFlow(),
) {
    when {
        tab == LibraryTab.Downloads && downloadsTab != null -> Box(modifier) { downloadsTab() }

        tab == LibraryTab.Playlists && playlistsTab != null -> Box(modifier) { playlistsTab() }

        else -> PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { onEvent(LibraryEvent.Refresh) },
            modifier = modifier,
        ) {
            val firstItemFocus = rememberScreenReaderFocus()
            // Without items there is nothing to scroll, and a waiting scroll would run once they load.
            if (state.screenState(tab) == ScreenState.Content) {
                val reduceMotion = LocalReduceMotion.current
                TabReselectEffect(reselections) {
                    scroll.scrollToTop(tab, state.showsGrid(tab), reduceMotion)
                    // A far fast scroller jump unloads the top, and only a loaded item takes the focus.
                    val paged = when (tab) {
                        LibraryTab.Albums -> albums
                        LibraryTab.Artists -> artists
                        LibraryTab.Songs -> songs
                        LibraryTab.Playlists, LibraryTab.Genres, LibraryTab.Downloads -> null
                    }
                    if (paged != null) snapshotFlow { paged.itemSnapshotList.firstOrNull() }.first { it != null }
                    firstItemFocus.request()
                }
            }
            TabContent(tab, state, albums, artists, songs, scroll, onEvent, onMenu, firstItemFocus)
        }
    }
}

private fun LibraryUiState.showsGrid(tab: LibraryTab): Boolean =
    tab == LibraryTab.Genres || viewMode(tab) == LibraryViewMode.Grid

/** Starts each sorted tab back at the top when its sort, filter or offline state changes. */
@Composable
private fun PinTabsToTop(
    state: LibraryUiState,
    albums: LazyPagingItems<Album>,
    artists: LazyPagingItems<Artist>,
    songs: LazyPagingItems<Song>,
    scroll: LibraryScrollStates,
) {
    PinToTopOnViewChange(
        view = ListView(state.albumSort, state.albumFilter, state.isOffline),
        items = albums,
        gridState = scroll.grid(LibraryTab.Albums),
        listState = scroll.list(LibraryTab.Albums),
    )
    PinToTopOnViewChange(
        view = ListView(state.artistSort, state.artistFilter, state.isOffline),
        items = artists,
        gridState = scroll.grid(LibraryTab.Artists),
        listState = scroll.list(LibraryTab.Artists),
    )
    PinToTopOnViewChange(
        view = ListView(state.songSort, state.songFilter, state.isOffline),
        items = songs,
        listState = scroll.list(LibraryTab.Songs),
    )
}

@Suppress("LongParameterList")
@Composable
private fun TabContent(
    tab: LibraryTab,
    state: LibraryUiState,
    albums: LazyPagingItems<Album>,
    artists: LazyPagingItems<Artist>,
    songs: LazyPagingItems<Song>,
    scroll: LibraryScrollStates,
    onEvent: (LibraryEvent) -> Unit,
    onMenu: (LibraryItem) -> Unit,
    firstItemFocus: ScreenReaderFocus,
) {
    val selected = state.selection?.ids ?: persistentSetOf()
    // While selecting, the last items stay clear of the floating toolbar.
    val bottom = LocalShellContentPadding.current.calculateBottomPadding() +
        if (selected.isEmpty()) SegueSpacing.none else FloatingSelectionToolbarInset
    val gridPadding = PaddingValues(
        start = SegueSpacing.lg,
        end = SegueSpacing.lg,
        top = SegueSpacing.sm,
        bottom = bottom + SegueSpacing.lg,
    )
    val listPadding = PaddingValues(bottom = bottom)
    val albumGridState = scroll.grid(LibraryTab.Albums)
    val albumListState = scroll.list(LibraryTab.Albums)
    val artistGridState = scroll.grid(LibraryTab.Artists)
    val artistListState = scroll.list(LibraryTab.Artists)
    val songListState = scroll.list(LibraryTab.Songs)
    val scroller = remember { FastScrollerState() }
    // The page is the tab's own, so a drag-select never carries over to another tab.
    val picker = Picker(selected, remember { DragSelectState<LibraryItem> { it.id } }, scroller, onEvent)
    val isGrid = state.viewMode(tab) == LibraryViewMode.Grid
    val sync = { onEvent(LibraryEvent.Refresh) }
    val screen = state.screenState(tab)
    when (tab) {
        LibraryTab.Albums -> when {
            screen != ScreenState.Content -> TabWithoutContent(
                screen = screen,
                skeleton = if (isGrid) TabSkeleton.Cards else TabSkeleton.Rows,
                contentPadding = if (isGrid) gridPadding else listPadding,
                onRetry = sync,
            ) {
                when {
                    state.isOffline -> OfflineEmpty(listPadding)

                    state.albumFilter.isActive -> FilteredEmpty(
                        icon = SegueIcons.Disc3,
                        title = stringResource(R.string.feature_library_empty_filtered_title),
                        contentPadding = listPadding,
                        onClearClick = { onEvent(LibraryEvent.ClearFilters(LibraryTab.Albums)) },
                    )

                    else -> TabEmpty(LibraryTab.Albums, listPadding, sync)
                }
            }

            state.albumViewMode == LibraryViewMode.Grid -> FastScroller(
                sections = state.albumSections,
                adapter = rememberFastScrollAdapter(albumGridState),
                contentPadding = gridPadding,
                state = scroller,
            ) {
                PinchResizableGrid(
                    size = state.albumGridSize,
                    horizontalPadding = SegueSpacing.lg,
                    state = albumGridState,
                    onResize = { onEvent(LibraryEvent.SetGridSize(LibraryTab.Albums, it)) },
                ) { layout ->
                    PagedAlbumGrid(
                        albums = albums,
                        onAlbumClick = {
                            onEvent(tapEvent(selected, LibraryItem.OfAlbum(it), LibraryEvent.OpenAlbum(it.id)))
                        },
                        onAlbumLongClick = { index, album -> picker.longPress(index, LibraryItem.OfAlbum(album)) },
                        contentPadding = gridPadding,
                        modifier = Modifier
                            .fillMaxSize()
                            .dragToSelect(
                                state = picker.drag,
                                grid = albumGridState,
                                items = albums,
                                toItem = { LibraryItem.OfAlbum(it) },
                                onPick = picker::pick,
                                startPadding = SegueSpacing.lg,
                            ),
                        downloads = state.pinnedAlbums,
                        state = albumGridState,
                        selected = selected,
                        onAlbumLongClickLabel = stringResource(R.string.feature_library_select),
                        columns = layout.cells,
                        horizontalArrangement = layout.arrangement,
                        artDisplaySize = layout.cellWidth,
                        zoom = layout.zoom,
                        firstItemFocus = firstItemFocus,
                    )
                }
            }

            else -> FastScroller(
                sections = state.albumSections,
                adapter = rememberFastScrollAdapter(albumListState),
                contentPadding = listPadding,
                state = scroller,
            ) {
                LazyColumn(
                    state = albumListState,
                    contentPadding = listPadding,
                    modifier = Modifier
                        .fillMaxSize()
                        .dragToSelect(picker.drag, albumListState, albums, { LibraryItem.OfAlbum(it) }, picker::pick),
                ) {
                    items(
                        count = albums.itemCount,
                        key = albums.itemKey { it.id },
                        contentType = albums.itemContentType { "album" },
                    ) { index ->
                        val album = albums[index]
                        val target = album?.let { LibraryItem.OfAlbum(it) }
                        MediaRow(
                            title = album?.name.orEmpty(),
                            subtitle = album?.artist,
                            coverArtId = album?.coverArtId,
                            onClick = {
                                target?.let { onEvent(tapEvent(selected, it, LibraryEvent.OpenAlbum(it.album.id))) }
                            },
                            onLongClick = target?.let { { picker.longPress(index, it) } },
                            onMoreClick = target?.takeIf { selected.isEmpty() }?.let { { onMenu(it) } },
                            download = album?.let { state.pinnedAlbums[it.id]?.toBadgeState() },
                            selection = SelectionState.of(selected.isNotEmpty(), target?.id in selected),
                            onLongClickLabel = stringResource(R.string.feature_library_select),
                            isFavorite = album?.isStarred == true,
                            modifier = Modifier.focusIfFirst(index, firstItemFocus),
                        )
                    }
                }
            }
        }

        LibraryTab.Artists -> when {
            screen != ScreenState.Content -> TabWithoutContent(
                screen = screen,
                skeleton = if (isGrid) TabSkeleton.Cards else TabSkeleton.Rows,
                contentPadding = if (isGrid) gridPadding else listPadding,
                onRetry = sync,
            ) {
                when {
                    state.isOffline -> OfflineEmpty(listPadding)

                    state.artistFilter.isActive -> FilteredEmpty(
                        icon = SegueIcons.Artist,
                        title = stringResource(R.string.feature_library_empty_filtered_artists_title),
                        contentPadding = listPadding,
                        onClearClick = { onEvent(LibraryEvent.ClearFilters(LibraryTab.Artists)) },
                    )

                    else -> TabEmpty(LibraryTab.Artists, listPadding, sync)
                }
            }

            state.artistViewMode == LibraryViewMode.Grid -> FastScroller(
                sections = state.artistSections,
                adapter = rememberFastScrollAdapter(artistGridState),
                contentPadding = gridPadding,
                state = scroller,
            ) {
                ArtistGrid(
                    artists,
                    gridPadding,
                    state.artistGridSize,
                    artistGridState,
                    picker,
                    firstItemFocus,
                    onEvent,
                )
            }

            else -> FastScroller(
                sections = state.artistSections,
                adapter = rememberFastScrollAdapter(artistListState),
                contentPadding = listPadding,
                state = scroller,
            ) {
                ArtistList(
                    artists,
                    listPadding,
                    artistListState,
                    onEvent,
                    onMenu,
                    state.pinnedArtists,
                    picker,
                    firstItemFocus,
                )
            }
        }

        LibraryTab.Songs -> when {
            screen != ScreenState.Content -> TabWithoutContent(screen, TabSkeleton.Rows, listPadding, sync) {
                when {
                    state.isOffline -> OfflineEmpty(listPadding)

                    state.songFilter.isActive -> FilteredEmpty(
                        icon = SegueIcons.Music,
                        title = stringResource(R.string.feature_library_empty_filtered_songs_title),
                        contentPadding = listPadding,
                        onClearClick = { onEvent(LibraryEvent.ClearFilters(LibraryTab.Songs)) },
                    )

                    else -> TabEmpty(LibraryTab.Songs, listPadding, sync)
                }
            }

            else -> FastScroller(
                sections = state.songSections,
                adapter = rememberFastScrollAdapter(songListState),
                contentPadding = listPadding,
                state = scroller,
            ) {
                SongList(
                    songs,
                    listPadding,
                    songListState,
                    onEvent,
                    onMenu,
                    state.songDownloads,
                    state.currentSong,
                    picker,
                    firstItemFocus,
                )
            }
        }

        // The app's playlistsTab slot shows this tab.
        LibraryTab.Playlists -> Unit

        LibraryTab.Genres -> when {
            screen != ScreenState.Content -> TabWithoutContent(screen, TabSkeleton.Tiles, gridPadding, sync) {
                if (state.isOffline) OfflineGenresEmpty(listPadding) else TabEmpty(LibraryTab.Genres, listPadding, sync)
            }

            else -> GenreGrid(state.genres, gridPadding, scroll.grid(LibraryTab.Genres), firstItemFocus, onEvent)
        }

        LibraryTab.Downloads -> ScrollableEmpty(listPadding) {
            EmptyState(
                icon = SegueIcons.Download,
                title = stringResource(R.string.feature_library_downloads_title),
                message = stringResource(R.string.feature_library_downloads_message),
                actionLabel = stringResource(R.string.feature_library_open_downloads),
                onActionClick = { onEvent(LibraryEvent.OpenDownloads) },
            )
        }
    }
}

/** What a sorted tab shows: a change of any of it starts the tab back at the top. */
private data class ListView(val sort: Enum<*>, val filter: Any, val isOffline: Boolean)

/**
 * A new sort or filter starts a tab at the top, where "Play albums" starts too.
 *
 * The new items land a few frames after [view] changes, and a lazy grid keeps its first visible
 * item in view across a data change, so a reset at the change alone would follow the item that
 * was showing to its spot in the new order. So after a change the items stay pinned to the top
 * through every update until the user scrolls.
 */
@Composable
private fun PinToTopOnViewChange(
    view: ListView,
    items: LazyPagingItems<*>,
    listState: LazyListState,
    gridState: LazyGridState? = null,
) {
    val pin = remember { TopPin(view) }
    val shown = items.itemSnapshotList
    val scrolling = gridState?.isScrollInProgress == true || listState.isScrollInProgress
    // A side effect runs before this frame's layout, so the request wins over the grid's anchoring.
    SideEffect {
        if (pin.holdsTop(view, shown, scrolling)) {
            gridState?.requestScrollToItem(0)
            listState.requestScrollToItem(0)
        }
    }
}

private class TopPin(private var view: ListView) {
    private var pinned = false
    private var shown: ItemSnapshotList<*>? = null

    /** Whether this frame needs the top again: a new [view], or new items before the user scrolls. */
    fun holdsTop(view: ListView, shown: ItemSnapshotList<*>, scrolling: Boolean): Boolean {
        val changed = view != this.view || shown !== this.shown
        if (view != this.view) {
            this.view = view
            pinned = true
        } else if (scrolling) {
            pinned = false
        }
        this.shown = shown
        return pinned && changed
    }
}

@Composable
private fun ArtistGrid(
    artists: LazyPagingItems<Artist>,
    contentPadding: PaddingValues,
    size: GridSize,
    gridState: LazyGridState,
    picker: Picker,
    firstItemFocus: ScreenReaderFocus,
    onEvent: (LibraryEvent) -> Unit,
) {
    val format = NumberFormat.getIntegerInstance()
    PinchResizableGrid(
        size = size,
        horizontalPadding = SegueSpacing.lg,
        state = gridState,
        onResize = { onEvent(LibraryEvent.SetGridSize(LibraryTab.Artists, it)) },
    ) { layout ->
        LazyVerticalGrid(
            columns = layout.cells,
            state = gridState,
            contentPadding = contentPadding,
            horizontalArrangement = layout.arrangement,
            // Names mostly take one of their two lines, so there is room to spare.
            verticalArrangement = Arrangement.spacedBy(SegueSpacing.sm),
            modifier = Modifier
                .fillMaxSize()
                .dragToSelect(
                    state = picker.drag,
                    grid = gridState,
                    items = artists,
                    toItem = { LibraryItem.OfArtist(it) },
                    onPick = picker::pick,
                    startPadding = SegueSpacing.lg,
                ),
        ) {
            artistItems(artists, format, layout.cellWidth, layout.zoom, picker, firstItemFocus, onEvent)
        }
    }
}

private fun LazyGridScope.artistItems(
    artists: LazyPagingItems<Artist>,
    format: NumberFormat,
    cellWidth: Dp,
    zoom: GridZoom,
    picker: Picker,
    firstItemFocus: ScreenReaderFocus,
    onEvent: (LibraryEvent) -> Unit,
) {
    val selected = picker.selected
    items(
        count = artists.itemCount,
        key = artists.itemKey { it.id },
        contentType = artists.itemContentType { "artist" },
    ) { index ->
        val artist = artists[index]
        if (artist == null) {
            ArtistCardPlaceholder(Modifier.reflow(zoom, index), titleLines = 2)
            return@items
        }
        ArtistCard(
            state = artist.toCardState(
                pluralStringResource(
                    R.plurals.feature_library_album_count,
                    artist.albumCount,
                    format.format(artist.albumCount),
                ),
            ),
            onClick = {
                onEvent(tapEvent(selected, LibraryItem.OfArtist(artist), LibraryEvent.OpenArtist(artist.id)))
            },
            onLongClick = { picker.longPress(index, LibraryItem.OfArtist(artist)) },
            artDisplaySize = cellWidth,
            selection = SelectionState.of(selected.isNotEmpty(), artist.id in selected),
            onLongClickLabel = stringResource(R.string.feature_library_select),
            titleLines = 2,
            modifier = Modifier.reflow(zoom, index).focusIfFirst(index, firstItemFocus),
        )
    }
}

@Composable
private fun ArtistList(
    artists: LazyPagingItems<Artist>,
    contentPadding: PaddingValues,
    listState: LazyListState,
    onEvent: (LibraryEvent) -> Unit,
    onMenu: (LibraryItem) -> Unit,
    downloads: ImmutableMap<String, DownloadStatus>,
    picker: Picker,
    firstItemFocus: ScreenReaderFocus,
) {
    val format = NumberFormat.getIntegerInstance()
    val selected = picker.selected
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = Modifier
            .fillMaxSize()
            .dragToSelect(picker.drag, listState, artists, { LibraryItem.OfArtist(it) }, picker::pick),
    ) {
        items(
            count = artists.itemCount,
            key = artists.itemKey { it.id },
            contentType = artists.itemContentType { "artist" },
        ) { index ->
            val artist = artists[index]
            val target = artist?.let { LibraryItem.OfArtist(it) }
            MediaRow(
                title = artist?.name.orEmpty(),
                subtitle = artist?.let {
                    pluralStringResource(
                        R.plurals.feature_library_album_count,
                        it.albumCount,
                        format.format(it.albumCount),
                    )
                },
                coverArtId = artist?.coverArtId,
                onClick = { target?.let { onEvent(tapEvent(selected, it, LibraryEvent.OpenArtist(it.artist.id))) } },
                onLongClick = target?.let { { picker.longPress(index, it) } },
                onMoreClick = target?.takeIf { selected.isEmpty() }?.let { { onMenu(it) } },
                artShape = SegueShapes.full,
                placeholderIcon = SegueIcons.Artist,
                download = artist?.let { downloads[it.id]?.toBadgeState() },
                selection = SelectionState.of(selected.isNotEmpty(), target?.id in selected),
                onLongClickLabel = stringResource(R.string.feature_library_select),
                isFavorite = artist?.isStarred == true,
                modifier = Modifier.focusIfFirst(index, firstItemFocus),
            )
        }
    }
}

/** Blank rather than empty: an empty line can be shorter than one with text. */
private val LoadingTrack = TrackRowState(id = "", title = " ", artist = " ", album = null, durationSeconds = 0)

@Composable
private fun SongList(
    songs: LazyPagingItems<Song>,
    contentPadding: PaddingValues,
    listState: LazyListState,
    onEvent: (LibraryEvent) -> Unit,
    onMenu: (LibraryItem) -> Unit,
    downloads: ImmutableMap<String, SongDownload>,
    currentSong: CurrentSong?,
    picker: Picker,
    firstItemFocus: ScreenReaderFocus,
) {
    val selected = picker.selected
    val asTable = showsTrackTable()
    Column {
        // Above the list like the tabs, so the columns stay named as the songs scroll.
        if (asTable) TrackTableHeader(leading = TrackRowLeading.Art, showAlbum = true)
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier
                .fillMaxSize()
                .dragToSelect(picker.drag, listState, songs, { LibraryItem.OfSong(it) }, picker::pick),
        ) {
            items(
                count = songs.itemCount,
                key = songs.itemKey { it.id },
                contentType = songs.itemContentType { "song" },
            ) { index ->
                val song = songs[index]
                if (song == null) {
                    // A row's height grows with the text, so a real one, unseen, keeps the place.
                    TrackRow(LoadingTrack, onClick = null, modifier = Modifier.alpha(0f).clearAndSetSemantics {})
                } else {
                    val download = downloads[song.id]
                    val item = LibraryItem.OfSong(song)
                    val row = remember(song, download, currentSong) {
                        song.toTrackRowState(download = download?.status?.toBadgeState(), current = currentSong)
                    }
                    val onClick = { onEvent(tapEvent(selected, item, LibraryEvent.PlaySong(song))) }
                    val onLongClick = { picker.longPress(index, item) }
                    val selection = SelectionState.of(selected.isNotEmpty(), song.id in selected)
                    val selectLabel = stringResource(R.string.feature_library_select)
                    val rowModifier = Modifier.focusIfFirst(index, firstItemFocus)
                    // Swipes queue the song; while selecting, rows only pick.
                    TrackSwipeBox(
                        onPlayNext = { onEvent(LibraryEvent.SongSwipe(song, QueuePlacement.Next)) },
                        onAddToQueue = { onEvent(LibraryEvent.SongSwipe(song, QueuePlacement.End)) },
                        enabled = selected.isEmpty(),
                    ) {
                        if (asTable) {
                            TrackTableRow(
                                state = row,
                                isFavorite = song.isStarred,
                                onClick = onClick,
                                onFavoriteClick = { onEvent(LibraryEvent.SongMenu(song, favoriteToggle(song))) },
                                onMoreClick = { onMenu(item) },
                                leading = TrackRowLeading.Art,
                                showAlbum = true,
                                onLongClick = onLongClick,
                                selection = selection,
                                onLongClickLabel = selectLabel,
                                modifier = rowModifier,
                            )
                        } else {
                            TrackRow(
                                state = row,
                                onClick = onClick,
                                onLongClick = onLongClick,
                                onMoreClick = if (selected.isEmpty()) ({ onMenu(item) }) else null,
                                selection = selection,
                                onLongClickLabel = selectLabel,
                                modifier = rowModifier,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun favoriteToggle(song: Song): MediaAction =
    if (song.isStarred) MediaAction.Unfavorite else MediaAction.Favorite

@Composable
private fun GenreGrid(
    genres: ImmutableList<Genre>,
    gridPadding: PaddingValues,
    gridState: LazyGridState,
    firstItemFocus: ScreenReaderFocus,
    onEvent: (LibraryEvent) -> Unit,
) {
    LazyVerticalGrid(
        columns = GenreTileCells,
        state = gridState,
        contentPadding = gridPadding,
        horizontalArrangement = Arrangement.spacedBy(SegueSpacing.gutter),
        verticalArrangement = Arrangement.spacedBy(SegueSpacing.gutter),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(genres, key = { _, genre -> genre.name }, contentType = { _, _ -> "genre" }) { index, genre ->
            GenreTile(
                name = genre.name,
                onClick = { onEvent(LibraryEvent.OpenGenre(genre.name)) },
                subtitle = pluralStringResource(
                    R.plurals.feature_library_album_count,
                    genre.albumCount,
                    NumberFormat.getIntegerInstance().format(genre.albumCount),
                ),
                modifier = Modifier.focusIfFirst(index, firstItemFocus),
            )
        }
    }
}

/** Offline with nothing downloaded in this tab. */
@Composable
private fun OfflineEmpty(contentPadding: PaddingValues) {
    ScrollableEmpty(contentPadding) {
        EmptyState(
            icon = SegueIcons.Offline,
            title = stringResource(R.string.feature_library_offline_empty_title),
            message = stringResource(R.string.feature_library_offline_empty_message),
        )
    }
}

/** Offline with no genre among the downloads, whether or not there are any. */
@Composable
private fun OfflineGenresEmpty(contentPadding: PaddingValues) {
    ScrollableEmpty(contentPadding) {
        EmptyState(
            icon = SegueIcons.Offline,
            title = stringResource(R.string.feature_library_offline_empty_title),
            message = stringResource(R.string.feature_library_offline_genres_empty_message),
        )
    }
}

/** A tab whose filters leave nothing, with a way to clear them. */
@Composable
private fun FilteredEmpty(icon: ImageVector, title: String, contentPadding: PaddingValues, onClearClick: () -> Unit) {
    ScrollableEmpty(contentPadding) {
        EmptyState(
            icon = icon,
            title = title,
            message = stringResource(R.string.feature_library_empty_filtered_message),
            actionLabel = stringResource(R.string.feature_library_clear_filters),
            onActionClick = onClearClick,
        )
    }
}

/** An empty state inside a scrollable, so pull-to-refresh still works on it. */
@Composable
internal fun ScrollableEmpty(contentPadding: PaddingValues, content: @Composable () -> Unit) {
    LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        emptyItem(content)
    }
}

private fun LazyListScope.emptyItem(content: @Composable () -> Unit) {
    item(key = "empty", contentType = "empty") {
        Box(Modifier.fillParentMaxSize()) { content() }
    }
}

@Composable
private fun LibraryMenu(
    target: LibraryItem,
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    onDismissRequest: () -> Unit,
) {
    when (target) {
        is LibraryItem.OfAlbum -> {
            val album = target.album
            MediaContextMenu(
                header = album.toMenuHeader(),
                actions = MediaActions.album(
                    isStarred = album.isStarred,
                    hasArtist = album.artistId != null,
                    isDownloaded = album.id in state.pinnedAlbums,
                ),
                onAction = { onEvent(LibraryEvent.AlbumMenu(album, it)) },
                onDismissRequest = onDismissRequest,
            )
        }

        is LibraryItem.OfArtist -> MediaContextMenu(
            header = target.artist.toMenuHeader(),
            actions = MediaActions.artist(
                isStarred = target.artist.isStarred,
                isDownloaded = target.artist.id in state.pinnedArtists,
            ),
            onAction = { onEvent(LibraryEvent.ArtistMenu(target.artist, it)) },
            onDismissRequest = onDismissRequest,
        )

        is LibraryItem.OfSong -> {
            val song = target.song
            MediaContextMenu(
                header = song.toMenuHeader(),
                actions = MediaActions.song(
                    isStarred = song.isStarred,
                    hasAlbum = song.albumId != null,
                    hasArtist = song.artistId != null,
                ),
                onAction = { onEvent(LibraryEvent.SongMenu(song, it)) },
                onDismissRequest = onDismissRequest,
            )
        }
    }
}

/**
 * Multi-select for a Library list: the [selected] ids, and the long-press that picks or drops an
 * item and lets a drag carry on from it ([drag], DESIGN.md §4.2). Holding [scroller]'s thumb picks
 * nothing.
 */
@Stable
private class Picker(
    val selected: ImmutableSet<String>,
    val drag: DragSelectState<LibraryItem>,
    private val scroller: FastScrollerState,
    private val onEvent: (LibraryEvent) -> Unit,
) {
    fun longPress(index: Int, item: LibraryItem) {
        if (scroller.isHeld) return
        drag.start(index, item.id, selected)
        onEvent(LibraryEvent.ToggleSelected(item))
    }

    fun pick(item: LibraryItem, picked: Boolean) = onEvent(LibraryEvent.SetPicked(item, picked))
}

/** While selecting (anything [selected]), a tap picks or drops [item]; otherwise it is [event]. */
private fun tapEvent(selected: ImmutableSet<String>, item: LibraryItem, event: LibraryEvent): LibraryEvent =
    if (selected.isNotEmpty()) LibraryEvent.ToggleSelected(item) else event

/**
 * The selection's ⋮ (DESIGN.md §4.2): one pick gets its own context menu, so a long-press
 * followed by ⋮ reaches everything the menu used to; several get the menu for all of them. Either
 * way an action ends multi-select.
 */
@Composable
private fun SelectionMenu(
    selection: LibrarySelection,
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val single = when (selection) {
        is LibrarySelection.Albums -> selection.albums.singleOrNull()?.let { LibraryItem.OfAlbum(it) }
        is LibrarySelection.Artists -> selection.artists.singleOrNull()?.let { LibraryItem.OfArtist(it) }
        is LibrarySelection.Songs -> selection.songs.singleOrNull()?.let { LibraryItem.OfSong(it) }
    }
    if (single != null) {
        LibraryMenu(
            target = single,
            state = state,
            onEvent = { event ->
                onEvent(event)
                onEvent(LibraryEvent.ClearSelection)
            },
            onDismissRequest = onDismissRequest,
        )
        return
    }
    MediaContextMenu(
        header = selectionHeader(selection),
        actions = state.selectionActions ?: return,
        onAction = { onEvent(LibraryEvent.SelectionAction(it)) },
        onDismissRequest = onDismissRequest,
    )
}

/** "3 albums" over their names, with the first pick's art. */
@Composable
private fun selectionHeader(selection: LibrarySelection): ContextMenuHeader {
    val count = selection.ids.size
    val formatted = NumberFormat.getIntegerInstance().format(count)
    return when (selection) {
        is LibrarySelection.Albums -> ContextMenuHeader(
            title = pluralStringResource(R.plurals.feature_library_album_count, count, formatted),
            subtitle = selection.albums.joinToString { it.name },
            coverArtId = selection.albums.firstOrNull()?.coverArtId,
        )

        is LibrarySelection.Artists -> ContextMenuHeader(
            title = pluralStringResource(R.plurals.feature_library_artist_count, count, formatted),
            subtitle = selection.artists.joinToString { it.name },
            coverArtId = selection.artists.firstOrNull()?.coverArtId,
            circularArt = true,
        )

        is LibrarySelection.Songs -> ContextMenuHeader(
            title = pluralStringResource(R.plurals.feature_library_song_count, count, formatted),
            subtitle = selection.songs.joinToString { it.title },
            coverArtId = selection.songs.firstOrNull()?.coverArtId,
        )
    }
}

internal val LibraryUiState.isLoaded: Boolean get() = albumCount != null

private val LibraryTab.label: Int
    get() = when (this) {
        LibraryTab.Albums -> R.string.feature_library_tab_albums
        LibraryTab.Artists -> R.string.feature_library_tab_artists
        LibraryTab.Songs -> R.string.feature_library_tab_songs
        LibraryTab.Playlists -> R.string.feature_library_tab_playlists
        LibraryTab.Genres -> R.string.feature_library_tab_genres
        LibraryTab.Downloads -> R.string.feature_library_tab_downloads
    }

private val LibraryMessage.text: Int
    get() = when (this) {
        is LibraryMessage.ActionFailed -> failure.text
        LibraryMessage.RefreshFailed -> R.string.feature_library_error_refresh
    }

private val PreviewAlbums = List(6) { index ->
    Album(
        id = "al-$index",
        name = listOf("In Rainbows", "Kid A", "OK Computer", "Amnesiac", "Hail to the Thief", "The Bends")[index],
        artist = "Radiohead",
        artistId = "ar-1",
        artists = persistentListOf(),
        coverArtId = null,
        songCount = 10,
        durationSeconds = 2_520,
        year = 2000 + index,
        genre = "Alternative",
        createdAt = null,
        starredAt = null,
        userRating = null,
        playCount = null,
        playedAt = null,
        isCompilation = false,
        discTitles = persistentListOf(),
        musicBrainzId = null,
        explicitStatus = ExplicitStatus.None,
    )
}

@Composable
private fun <T : Any> previewItems(items: List<T>): LazyPagingItems<T> =
    remember(items) { flowOf(PagingData.from(items)) }.collectAsLazyPagingItems()

@PreviewSegueThemes
@Composable
private fun LibraryContentPreview() {
    SeguePreview {
        LibraryContent(
            state = LibraryUiState(
                albumCount = PreviewAlbums.size,
                artistCount = 1,
                songCount = 60,
                genres = persistentListOf(Genre("Alternative", 60, 6)),
                playlists = persistentListOf(),
                albumFilter = AlbumFilter(starred = true),
            ),
            albums = previewItems(PreviewAlbums),
            artists = previewItems(emptyList()),
            songs = previewItems(emptyList()),
            onEvent = {},
        )
    }
}

@PreviewSegueThemes
@Composable
private fun LibraryGenresPreview() {
    SeguePreview {
        LibraryContent(
            state = LibraryUiState(
                tab = LibraryTab.Genres,
                albumCount = 3,
                genres = persistentListOf(
                    Genre("Alternative", 60, 6),
                    Genre("Electronic", 30, 3),
                    Genre("Jazz", 10, 1),
                ),
            ),
            albums = previewItems(emptyList()),
            artists = previewItems(emptyList()),
            songs = previewItems(emptyList()),
            onEvent = {},
        )
    }
}
