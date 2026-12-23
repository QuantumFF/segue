package com.quantumff.segue.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.designsystem.R as DesignR
import com.quantumff.segue.core.designsystem.component.AlbumCard
import com.quantumff.segue.core.designsystem.component.ArtistCard
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.GenreTile
import com.quantumff.segue.core.designsystem.component.HorizontalCarousel
import com.quantumff.segue.core.designsystem.component.InlineSpinner
import com.quantumff.segue.core.designsystem.component.LocalShellContentPadding
import com.quantumff.segue.core.designsystem.component.MediaContextMenu
import com.quantumff.segue.core.designsystem.component.MediaRow
import com.quantumff.segue.core.designsystem.component.SearchTopBar
import com.quantumff.segue.core.designsystem.component.SectionHeader
import com.quantumff.segue.core.designsystem.component.SegueChoiceChip
import com.quantumff.segue.core.designsystem.component.SegueIconButton
import com.quantumff.segue.core.designsystem.component.SegueSnackbarHost
import com.quantumff.segue.core.designsystem.component.SegueTextButton
import com.quantumff.segue.core.designsystem.component.StatusChip
import com.quantumff.segue.core.designsystem.component.TabReselectEffect
import com.quantumff.segue.core.designsystem.component.TrackRow
import com.quantumff.segue.core.designsystem.component.TrackRowLeading
import com.quantumff.segue.core.designsystem.component.TrackSwipeBox
import com.quantumff.segue.core.designsystem.component.TrackTableHeader
import com.quantumff.segue.core.designsystem.component.TrackTableRow
import com.quantumff.segue.core.designsystem.component.extraScreenMargin
import com.quantumff.segue.core.designsystem.component.fadeTrailingEdge
import com.quantumff.segue.core.designsystem.component.genreTileColumns
import com.quantumff.segue.core.designsystem.component.rememberSearchFieldState
import com.quantumff.segue.core.designsystem.component.screenMargin
import com.quantumff.segue.core.designsystem.component.scrollToTop
import com.quantumff.segue.core.designsystem.component.showsTrackTable
import com.quantumff.segue.core.designsystem.component.text
import com.quantumff.segue.core.designsystem.icon.SegueIcons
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
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.CurrentSong
import com.quantumff.segue.core.model.Genre
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActions
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.Playlist
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.SearchResult
import com.quantumff.segue.core.model.Song
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Search tab (DESIGN.md §4.6). Stateful wrapper: wires the ViewModel and routes play intents. */
@Composable
fun SearchScreen(
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onGenreClick: (String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    onPlaylistClick: (String) -> Unit,
    focusOnArrival: Boolean,
    onArrivalHandle: () -> Unit,
    modifier: Modifier = Modifier,
    reselections: Flow<Unit> = emptyFlow(),
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val callbacks = remember(viewModel, onAlbumClick, onArtistClick, onGenreClick, onAddToPlaylist, onPlaylistClick) {
        val menuHost =
            MediaActionHost(
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onAddToPlaylist = onAddToPlaylist,
            )
        SearchCallbacks(
            onQueryChange = viewModel::onQueryChange,
            onSubmit = viewModel::onSubmit,
            onFilterChange = viewModel::onFilterChange,
            onRecentSearchClick = viewModel::onRecentSearchClick,
            onRemoveRecentSearch = viewModel::onRemoveRecentSearch,
            onClearRecentSearches = viewModel::onClearRecentSearches,
            onGenreClick = onGenreClick,
            onAlbumClick = { id ->
                viewModel.onResultOpened()
                onAlbumClick(id)
            },
            onArtistClick = { id ->
                viewModel.onResultOpened()
                onArtistClick(id)
            },
            onSongClick = viewModel::onSongClick,
            onSongAction = { song, action -> viewModel.onSongAction(song, action, menuHost) },
            onSongSwipe = viewModel::onSongSwipe,
            onMessageDismiss = viewModel::onMessageDismiss,
            onAlbumAction = { album, action -> viewModel.onAlbumAction(album, action, menuHost) },
            onArtistAction = { artist, action -> viewModel.onArtistAction(artist, action, menuHost) },
            onPlaylistClick = { id ->
                viewModel.onResultOpened()
                onPlaylistClick(id)
            },
            onPlaylistAction = { playlist, action -> viewModel.onPlaylistAction(playlist, action, menuHost) },
        )
    }
    SearchContent(
        query = query,
        uiState = uiState,
        callbacks = callbacks,
        modifier = modifier,
        focusOnArrival = focusOnArrival,
        onArrivalHandle = onArrivalHandle,
        reselections = reselections,
    )
}

/** Every user event the search screen raises, so the stateless screen stays a two-argument call. */
data class SearchCallbacks(
    val onQueryChange: (String) -> Unit,
    val onSubmit: () -> Unit,
    val onFilterChange: (SearchFilter) -> Unit,
    val onRecentSearchClick: (String) -> Unit,
    /** A recent search's ✕ or swipe. */
    val onRemoveRecentSearch: (String) -> Unit,
    /** The recent searches header's Clear, once confirmed. */
    val onClearRecentSearches: () -> Unit,
    val onGenreClick: (String) -> Unit,
    val onAlbumClick: (String) -> Unit,
    val onArtistClick: (String) -> Unit,
    /** Index into [SearchUiState.songs]. */
    val onSongClick: (Int) -> Unit,
    val onSongAction: (Song, MediaAction) -> Unit,
    /** A song row's swipe: Play next or Add to queue. */
    val onSongSwipe: (Song, QueuePlacement) -> Unit,
    val onMessageDismiss: () -> Unit,
    val onAlbumAction: (Album, MediaAction) -> Unit,
    val onArtistAction: (Artist, MediaAction) -> Unit,
    /** A playlist result's tap: opens its playlist page. */
    val onPlaylistClick: (String) -> Unit,
    val onPlaylistAction: (Playlist, MediaAction) -> Unit,
) {
    companion object {
        val None =
            SearchCallbacks({
            }, {
            }, {
            }, {
            }, {
            }, {
            }, {
            }, {
            }, {
            }, {
            }, { _, _ ->
            }, { _, _ -> }, {}, { _, _ -> }, { _, _ -> }, {}, { _, _ -> })
    }
}

/**
 * The stateless search screen.
 *
 * @param focusOnArrival the user has just arrived at Search: focus the field if [query] is empty.
 *   Either way [onArrivalHandle] is then called, and should clear it, so that coming back to the
 *   screen doesn't focus the field again.
 * @param reselections Search tapped again: each focuses the field with [query] selected, opens the
 *   keyboard and scrolls the list to the top.
 */
@Composable
fun SearchContent(
    query: String,
    uiState: SearchUiState,
    callbacks: SearchCallbacks,
    modifier: Modifier = Modifier,
    focusOnArrival: Boolean = false,
    onArrivalHandle: () -> Unit = {},
    reselections: Flow<Unit> = emptyFlow(),
) {
    val field = rememberSearchFieldState(query)
    val currentOnArrivalHandle by rememberUpdatedState(onArrivalHandle)
    LaunchedEffect(focusOnArrival) {
        if (!focusOnArrival) return@LaunchedEffect
        if (query.isEmpty()) field.requestFocus()
        currentOnArrivalHandle()
    }
    // Each list scrolls itself to the top, so nothing scrolls later if none is showing now.
    TabReselectEffect(reselections) { field.requestFocusSelectingQuery() }

    val closeKeyboard = rememberCloseKeyboard()
    UnfocusWhenKeyboardCloses()
    val openingCallbacks = remember(callbacks, closeKeyboard) { callbacks.closingKeyboardOnOpen(closeKeyboard) }

    var menu by remember { mutableStateOf<MenuTarget?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val message = uiState.message?.let { stringResource(it.text) }
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            callbacks.onMessageDismiss()
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val margin = screenMargin(maxWidth)
        val sidePadding = Modifier.padding(horizontal = extraScreenMargin(margin))
        Column(Modifier.fillMaxSize()) {
            SearchTopBar(
                modifier = sidePadding,
                query = query,
                onQueryChange = callbacks.onQueryChange,
                state = field,
                onSearch = {
                    closeKeyboard()
                    callbacks.onSubmit()
                },
            )
            when (val results = uiState.results) {
                SearchResults.Idle -> BrowseContent(uiState, openingCallbacks, reselections, sidePadding)

                SearchResults.Loading -> Box(Modifier.fillMaxWidth().padding(SegueSpacing.xl), Alignment.Center) {
                    InlineSpinner()
                }

                is SearchResults.Ready -> ResultsContent(
                    query = query.trim(),
                    results = results,
                    margin = margin,
                    filter = uiState.filter,
                    sections = uiState.allSections,
                    currentSong = uiState.currentSong,
                    callbacks = openingCallbacks,
                    onMoreClick = { menu = it },
                    onUserScroll = closeKeyboard,
                    reselections = reselections,
                )
            }
        }
        SegueSnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
    }

    menu?.let { target -> ResultMenu(target, uiState.pinned, openingCallbacks, onDismissRequest = { menu = null }) }
}

/** The state of a list that each of [reselections] scrolls to the top. */
@Composable
private fun rememberReselectListState(reselections: Flow<Unit>): LazyListState {
    val state = rememberLazyListState()
    val reduceMotion = LocalReduceMotion.current
    TabReselectEffect(reselections) { state.scrollToTop(reduceMotion) }
    return state
}

/** Hides the keyboard and takes focus off the search field. */
@Composable
private fun rememberCloseKeyboard(): () -> Unit {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    return remember(keyboard, focusManager) {
        {
            keyboard?.hide()
            focusManager.clearFocus()
        }
    }
}

/**
 * Takes focus off the field when the user closes the keyboard some other way, such as with the back
 * gesture. A keyboard that goes because another window took over (a sheet, the notification shade)
 * keeps the focus, so the system can bring it back.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnfocusWhenKeyboardCloses() {
    val focusManager = LocalFocusManager.current
    val windowInfo = LocalWindowInfo.current
    val keyboardVisible = WindowInsets.isImeVisible
    var wasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(keyboardVisible) {
        if (wasVisible && !keyboardVisible && windowInfo.isWindowFocused) focusManager.clearFocus()
        wasVisible = keyboardVisible
    }
}

/** These callbacks, with [closeKeyboard] first for a result or genre that is tapped, and for every ⋮ menu action. */
private fun SearchCallbacks.closingKeyboardOnOpen(closeKeyboard: () -> Unit): SearchCallbacks {
    fun <T> closing(open: (T) -> Unit): (T) -> Unit = {
        closeKeyboard()
        open(it)
    }
    fun <T> closingMenu(act: (T, MediaAction) -> Unit): (T, MediaAction) -> Unit = { item, action ->
        closeKeyboard()
        act(item, action)
    }
    return copy(
        onAlbumClick = closing(onAlbumClick),
        onArtistClick = closing(onArtistClick),
        onPlaylistClick = closing(onPlaylistClick),
        onSongClick = closing(onSongClick),
        onGenreClick = closing(onGenreClick),
        onSongAction = closingMenu(onSongAction),
        onAlbumAction = closingMenu(onAlbumAction),
        onArtistAction = closingMenu(onArtistAction),
        onPlaylistAction = closingMenu(onPlaylistAction),
    )
}

/** Calls [onUserScroll] for the user's own scrolls only, not for flings or scrolls from code. */
private class UserScrollConnection(private val onUserScroll: () -> Unit) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput) onUserScroll()
        return Offset.Zero
    }
}

/** The result whose ⋮ menu is open. */
private sealed interface MenuTarget {
    data class OfSong(val song: Song) : MenuTarget

    data class OfAlbum(val album: Album) : MenuTarget

    data class OfArtist(val artist: Artist) : MenuTarget

    data class OfPlaylist(val playlist: Playlist) : MenuTarget
}

@Composable
private fun ResultMenu(
    target: MenuTarget,
    pinned: ImmutableMap<PinKind, ImmutableSet<String>>,
    callbacks: SearchCallbacks,
    onDismissRequest: () -> Unit,
) {
    fun isDownloaded(kind: PinKind, id: String) = id in pinned[kind].orEmpty()
    when (target) {
        is MenuTarget.OfSong -> MediaContextMenu(
            header = target.song.toMenuHeader(),
            actions = MediaActions.song(
                isStarred = target.song.isStarred,
                hasAlbum = target.song.albumId != null,
                hasArtist = target.song.artistId != null,
            ),
            onAction = { callbacks.onSongAction(target.song, it) },
            onDismissRequest = onDismissRequest,
        )

        is MenuTarget.OfAlbum -> MediaContextMenu(
            header = target.album.toMenuHeader(),
            actions = MediaActions.album(
                isStarred = target.album.isStarred,
                hasArtist = target.album.artistId != null,
                isDownloaded = isDownloaded(PinKind.Album, target.album.id),
            ),
            onAction = { callbacks.onAlbumAction(target.album, it) },
            onDismissRequest = onDismissRequest,
        )

        is MenuTarget.OfArtist -> MediaContextMenu(
            header = target.artist.toMenuHeader(),
            actions = MediaActions.artist(
                isStarred = target.artist.isStarred,
                isDownloaded = isDownloaded(PinKind.Artist, target.artist.id),
            ),
            onAction = { callbacks.onArtistAction(target.artist, it) },
            onDismissRequest = onDismissRequest,
        )

        // Rename and Delete stay on the playlist's own page and on the Playlists tab, with their dialogs.
        is MenuTarget.OfPlaylist -> MediaContextMenu(
            header = target.playlist.toMenuHeader(),
            actions = MediaActions.playlist(
                editable = false,
                isDownloaded = isDownloaded(PinKind.Playlist, target.playlist.id),
            ),
            onAction = { callbacks.onPlaylistAction(target.playlist, it) },
            onDismissRequest = onDismissRequest,
        )
    }
}

@Composable
private fun BrowseContent(
    uiState: SearchUiState,
    callbacks: SearchCallbacks,
    reselections: Flow<Unit>,
    modifier: Modifier = Modifier,
) {
    val bottom = LocalShellContentPadding.current.calculateBottomPadding()
    var confirmingClear by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val genreColumns = with(LocalDensity.current) { genreTileColumns(maxWidth - SegueSpacing.lg * 2) }
        val genreRows = remember(uiState.genres, genreColumns) { uiState.genres.chunked(genreColumns) }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = rememberReselectListState(reselections),
            contentPadding = PaddingValues(bottom = bottom),
        ) {
            if (uiState.recentSearches.isNotEmpty()) {
                item(key = "recentHeader", contentType = "header") {
                    RecentSearchesHeader(onClearClick = { confirmingClear = true })
                }
                items(uiState.recentSearches, key = { "recent:$it" }, contentType = { "recent" }) { recent ->
                    RecentSearchRow(
                        query = recent,
                        onClick = { callbacks.onRecentSearchClick(recent) },
                        onRemove = { callbacks.onRemoveRecentSearch(recent) },
                    )
                }
            }
            if (uiState.genres.isNotEmpty()) {
                item(key = "genresHeader", contentType = "header") {
                    SectionHeader(title = stringResource(R.string.feature_search_browse_genres))
                }
                items(genreRows, key = { "genres:${it.first().name}" }, contentType = { "genres" }) { row ->
                    GenreTileRow(row, genreColumns, callbacks.onGenreClick)
                }
            }
        }
    }

    if (confirmingClear) {
        ClearRecentSearchesDialog(
            onConfirm = {
                confirmingClear = false
                callbacks.onClearRecentSearches()
            },
            onDismissRequest = { confirmingClear = false },
        )
    }
}

/** One line of "Browse genres": tiles as on the Library's Genres tab, [columns] to a line. */
@Composable
private fun GenreTileRow(genres: List<Genre>, columns: Int, onGenreClick: (String) -> Unit) {
    Row(
        modifier = Modifier.padding(start = SegueSpacing.lg, end = SegueSpacing.lg, bottom = SegueSpacing.gutter),
        horizontalArrangement = Arrangement.spacedBy(SegueSpacing.gutter),
    ) {
        genres.forEach { genre ->
            GenreTile(
                name = genre.name,
                onClick = { onGenreClick(genre.name) },
                subtitle = pluralStringResource(
                    R.plurals.feature_search_album_count,
                    genre.albumCount,
                    genre.albumCount,
                ),
                modifier = Modifier.weight(1f),
            )
        }
        // The last line's tiles keep their width when there are too few to fill it.
        repeat(columns - genres.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** "Recent searches" with a trailing Clear, which asks first. */
@Composable
private fun RecentSearchesHeader(onClearClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionHeader(title = stringResource(R.string.feature_search_recent), modifier = Modifier.weight(1f))
        TextButton(
            onClick = onClearClick,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
            modifier = Modifier.padding(end = SegueSpacing.xs),
        ) {
            Text(stringResource(DesignR.string.ds_clear), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun ClearRecentSearchesDialog(onConfirm: () -> Unit, onDismissRequest: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(R.string.feature_search_clear_title)) },
        text = { Text(stringResource(R.string.feature_search_clear_message)) },
        confirmButton = {
            SegueTextButton(onClick = onConfirm) {
                Text(stringResource(DesignR.string.ds_clear), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            SegueTextButton(onClick = onDismissRequest) { Text(stringResource(R.string.feature_search_cancel)) }
        },
        shape = SegueShapes.xl,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = SegueSizes.noElevation,
    )
}

/** A recent search: tap to search it again; its ✕, or a swipe, removes it. */
@Composable
private fun RecentSearchRow(query: String, onClick: () -> Unit, onRemove: () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = state,
        onDismiss = { onRemove() },
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = SegueSpacing.lg),
                contentAlignment = if (state.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                    Alignment.CenterStart
                } else {
                    Alignment.CenterEnd
                },
            ) {
                Icon(SegueIcons.Remove, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SegueSizes.sheetRow)
                .background(MaterialTheme.colorScheme.background)
                .clickable(onClick = onClick)
                .padding(start = SegueSpacing.lg, end = SegueSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = SegueIcons.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(SegueSizes.iconSmall),
            )
            Spacer(Modifier.width(SegueSpacing.lg))
            Text(
                text = query,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            SegueIconButton(
                icon = SegueIcons.Close,
                contentDescription = stringResource(R.string.feature_search_remove, query),
                onClick = onRemove,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ResultsContent(
    query: String,
    results: SearchResults.Ready,
    margin: Dp,
    filter: SearchFilter,
    sections: ImmutableList<SearchFilter>,
    currentSong: CurrentSong?,
    callbacks: SearchCallbacks,
    onMoreClick: (MenuTarget) -> Unit,
    onUserScroll: () -> Unit,
    reselections: Flow<Unit>,
) {
    val result = results.result
    val bottom = LocalShellContentPadding.current.calculateBottomPadding()
    Column(Modifier.fillMaxSize()) {
        FilterRow(filter = filter, results = results, margin = margin, onFilterChange = callbacks.onFilterChange)
        // Its own line under the chips (DESIGN.md §5.8), so it never covers a filter chip.
        if (results.offline && !result.isEmpty(filter)) {
            StatusChip(
                label = stringResource(R.string.feature_search_offline_results),
                modifier = Modifier.padding(horizontal = margin, vertical = SegueSpacing.xs),
            )
        }
        if (result.isEmpty(filter)) {
            EmptyState(
                icon = SegueIcons.Search,
                title = stringResource(R.string.feature_search_no_results),
                message = when {
                    !result.isEmpty(SearchFilter.All) -> stringResource(R.string.feature_search_no_results_filter)
                    results.offline -> stringResource(R.string.feature_search_no_results_offline)
                    else -> stringResource(R.string.feature_search_no_results_message, query)
                },
                // In the middle of what shows above the mini player.
                modifier = Modifier.weight(1f).padding(bottom = bottom),
            )
            return
        }
        val userScroll = remember(onUserScroll) { UserScrollConnection(onUserScroll) }
        val rowModifier = Modifier.padding(horizontal = extraScreenMargin(margin))
        val asTable = showsTrackTable()
        LazyColumn(
            modifier = Modifier.fillMaxSize().nestedScroll(userScroll),
            state = rememberReselectListState(reselections),
            contentPadding = PaddingValues(bottom = bottom),
        ) {
            when (filter) {
                SearchFilter.All -> allResults(sections, result, currentSong, margin, asTable, callbacks, onMoreClick)

                SearchFilter.Songs -> songRows(result.songs, currentSong, asTable, rowModifier, callbacks, onMoreClick)

                SearchFilter.Albums -> albumRows(result.albums, rowModifier, callbacks.onAlbumClick, onMoreClick)

                SearchFilter.Artists -> artistRows(result.artists, rowModifier, callbacks.onArtistClick, onMoreClick)

                SearchFilter.Playlists ->
                    playlistRows(result.playlists, rowModifier, callbacks.onPlaylistClick, onMoreClick)
            }
        }
    }
}

/**
 * The kinds to filter by. While the server's results are still on their way, a thin line runs under
 * the chips: they fill a phone's width, so anything beside them would cut the last one.
 */
@Composable
private fun FilterRow(
    filter: SearchFilter,
    results: SearchResults.Ready,
    margin: Dp,
    onFilterChange: (SearchFilter) -> Unit,
) {
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxWidth().heightIn(min = SegueSizes.touchTarget)) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fadeTrailingEdge(scroll)
                .horizontalScroll(scroll)
                .padding(horizontal = margin),
            horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm),
        ) {
            SearchFilter.entries.forEach { value ->
                SegueChoiceChip(
                    label = stringResource(value.label),
                    selected = value == filter,
                    onClick = { onFilterChange(value) },
                )
            }
        }
        if (results.serverPending) {
            LinearProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                strokeCap = StrokeCap.Butt,
                gapSize = SegueSpacing.none,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = margin)
                    .height(SegueSizes.progressLine),
            )
        }
    }
}

/** The All filter: [sections] (see [SearchUiState.allSections]) in that order. */
private fun LazyListScope.allResults(
    sections: List<SearchFilter>,
    result: SearchResult,
    currentSong: CurrentSong?,
    margin: Dp,
    asTable: Boolean,
    callbacks: SearchCallbacks,
    onMoreClick: (MenuTarget) -> Unit,
) {
    val rowModifier = Modifier.padding(horizontal = extraScreenMargin(margin))
    if (SearchFilter.Artists in sections) {
        item(key = "artistsHeader", contentType = "header") {
            SectionHeader(title = stringResource(R.string.feature_search_artists), horizontalPadding = margin)
        }
        item(key = "artists", contentType = "artistRow") {
            HorizontalCarousel(
                items = result.artists,
                key = { it.id },
                itemWidth = ARTIST_CIRCLE,
                horizontalPadding = margin,
                contentType = "artistCard",
            ) { artist ->
                ArtistCard(
                    state = artist.toCardState(subtitle = albumCount(artist)),
                    onClick = { callbacks.onArtistClick(artist.id) },
                    onLongClick = { onMoreClick(MenuTarget.OfArtist(artist)) },
                    artDisplaySize = ARTIST_CIRCLE,
                    modifier = Modifier.width(ARTIST_CIRCLE),
                )
            }
        }
    }
    if (SearchFilter.Albums in sections) {
        item(key = "albumsHeader", contentType = "header") {
            SectionHeader(title = stringResource(R.string.feature_search_albums), horizontalPadding = margin)
        }
        item(key = "albums", contentType = "albumRow") {
            HorizontalCarousel(
                items = result.albums,
                key = { it.id },
                itemWidth = ALBUM_CARD,
                horizontalPadding = margin,
                contentType = "albumCard",
            ) { album ->
                AlbumCard(
                    state = album.toCardState(),
                    onClick = { callbacks.onAlbumClick(album.id) },
                    onLongClick = { onMoreClick(MenuTarget.OfAlbum(album)) },
                    artDisplaySize = ALBUM_CARD,
                    modifier = Modifier.width(ALBUM_CARD),
                )
            }
        }
    }
    if (SearchFilter.Playlists in sections) {
        item(key = "playlistsHeader", contentType = "header") {
            SectionHeader(
                title = stringResource(R.string.feature_search_playlists),
                horizontalPadding = margin,
                onSeeAllClick = if (result.playlists.size > ALL_PLAYLIST_LIMIT) {
                    { callbacks.onFilterChange(SearchFilter.Playlists) }
                } else {
                    null
                },
            )
        }
        playlistRows(
            result.playlists.take(ALL_PLAYLIST_LIMIT),
            rowModifier,
            callbacks.onPlaylistClick,
            onMoreClick,
        )
    }
    if (SearchFilter.Songs in sections) {
        item(key = "songsHeader", contentType = "header") {
            SectionHeader(
                title = stringResource(R.string.feature_search_songs),
                horizontalPadding = margin,
                onSeeAllClick = if (result.songs.size > ALL_SONG_LIMIT) {
                    { callbacks.onFilterChange(SearchFilter.Songs) }
                } else {
                    null
                },
            )
        }
        songRows(result.songs.take(ALL_SONG_LIMIT), currentSong, asTable, rowModifier, callbacks, onMoreClick)
    }
}

private fun LazyListScope.songRows(
    songs: List<Song>,
    currentSong: CurrentSong?,
    asTable: Boolean,
    rowModifier: Modifier,
    callbacks: SearchCallbacks,
    onMoreClick: (MenuTarget) -> Unit,
) {
    if (asTable) {
        item(key = "songColumns", contentType = "songColumns") {
            TrackTableHeader(leading = TrackRowLeading.Art, showAlbum = true)
        }
    }
    itemsIndexed(songs, key = { _, song -> "song:${song.id}" }, contentType = { _, _ -> "song" }) { index, song ->
        TrackSwipeBox(
            onPlayNext = { callbacks.onSongSwipe(song, QueuePlacement.Next) },
            onAddToQueue = { callbacks.onSongSwipe(song, QueuePlacement.End) },
        ) {
            val row = song.toTrackRowState(current = currentSong)
            val onClick = { callbacks.onSongClick(index) }
            val onMenu = { onMoreClick(MenuTarget.OfSong(song)) }
            if (asTable) {
                TrackTableRow(
                    state = row,
                    isFavorite = song.isStarred,
                    onClick = onClick,
                    onFavoriteClick = {
                        callbacks.onSongAction(
                            song,
                            if (song.isStarred) MediaAction.Unfavorite else MediaAction.Favorite,
                        )
                    },
                    onMoreClick = onMenu,
                    leading = TrackRowLeading.Art,
                    showAlbum = true,
                    onLongClick = onMenu,
                )
            } else {
                TrackRow(
                    state = row,
                    onClick = onClick,
                    onLongClick = onMenu,
                    onMoreClick = onMenu,
                    modifier = rowModifier,
                )
            }
        }
    }
}

private fun LazyListScope.albumRows(
    albums: List<Album>,
    rowModifier: Modifier,
    onAlbumClick: (String) -> Unit,
    onMoreClick: (MenuTarget) -> Unit,
) {
    items(albums, key = { "album:${it.id}" }, contentType = { "album" }) { album ->
        MediaRow(
            title = album.name,
            subtitle = album.artist,
            coverArtId = album.coverArtId,
            onClick = { onAlbumClick(album.id) },
            onLongClick = { onMoreClick(MenuTarget.OfAlbum(album)) },
            onMoreClick = { onMoreClick(MenuTarget.OfAlbum(album)) },
            compact = true,
            isFavorite = album.isStarred,
            modifier = rowModifier,
        )
    }
}

private fun LazyListScope.artistRows(
    artists: List<Artist>,
    rowModifier: Modifier,
    onArtistClick: (String) -> Unit,
    onMoreClick: (MenuTarget) -> Unit,
) {
    items(artists, key = { "artist:${it.id}" }, contentType = { "artist" }) { artist ->
        MediaRow(
            title = artist.name,
            subtitle = albumCount(artist),
            coverArtId = artist.coverArtId,
            onClick = { onArtistClick(artist.id) },
            onLongClick = { onMoreClick(MenuTarget.OfArtist(artist)) },
            onMoreClick = { onMoreClick(MenuTarget.OfArtist(artist)) },
            compact = true,
            isFavorite = artist.isStarred,
            artShape = SegueShapes.full,
            placeholderIcon = SegueIcons.Artist,
            modifier = rowModifier,
        )
    }
}

/** "N albums", which tells artists with the same name apart. */
@Composable
private fun albumCount(artist: Artist): String =
    pluralStringResource(R.plurals.feature_search_album_count, artist.albumCount, artist.albumCount)

private fun LazyListScope.playlistRows(
    playlists: List<Playlist>,
    rowModifier: Modifier,
    onPlaylistClick: (String) -> Unit,
    onMoreClick: (MenuTarget) -> Unit,
) {
    items(playlists, key = { "playlist:${it.id}" }, contentType = { "playlist" }) { playlist ->
        MediaRow(
            title = playlist.name,
            subtitle = pluralStringResource(
                R.plurals.feature_search_song_count,
                playlist.songCount,
                playlist.songCount,
            ),
            coverArtId = playlist.coverArtId,
            onClick = { onPlaylistClick(playlist.id) },
            onLongClick = { onMoreClick(MenuTarget.OfPlaylist(playlist)) },
            onMoreClick = { onMoreClick(MenuTarget.OfPlaylist(playlist)) },
            compact = true,
            placeholderIcon = SegueIcons.Playlists,
            modifier = rowModifier,
        )
    }
}

/** Whether [filter] has nothing to list. */
private fun SearchResult.isEmpty(filter: SearchFilter): Boolean = when (filter) {
    SearchFilter.All -> artists.isEmpty() && albums.isEmpty() && songs.isEmpty() && playlists.isEmpty()
    SearchFilter.Songs -> songs.isEmpty()
    SearchFilter.Albums -> albums.isEmpty()
    SearchFilter.Artists -> artists.isEmpty()
    SearchFilter.Playlists -> playlists.isEmpty()
}

private val SearchFilter.label: Int
    get() = when (this) {
        SearchFilter.All -> R.string.feature_search_filter_all
        SearchFilter.Songs -> R.string.feature_search_songs
        SearchFilter.Albums -> R.string.feature_search_albums
        SearchFilter.Artists -> R.string.feature_search_artists
        SearchFilter.Playlists -> R.string.feature_search_playlists
    }

/** "All" shows up to this many songs, then "See all" (DESIGN.md §4.6). */
private const val ALL_SONG_LIMIT = 20

/** "All" shows up to this many playlists, then "See all". */
private const val ALL_PLAYLIST_LIMIT = 5

/** Wide enough for most artists' names. */
private val ARTIST_CIRCLE = SegueSizes.artistCircle
private val ALBUM_CARD = 128.dp

@PreviewSegueThemes
@Composable
private fun SearchBrowsePreview() {
    SeguePreview {
        SearchContent(
            query = "",
            uiState = SearchUiState(
                recentSearches = persistentListOf("radiohead", "in rainbows"),
                genres = PreviewSearch.genres,
            ),
            callbacks = SearchCallbacks.None,
        )
    }
}

@PreviewSegueThemes
@Composable
private fun SearchResultsPreview() {
    SeguePreview {
        SearchContent(
            query = "radio",
            uiState = SearchUiState(
                results = SearchResults.Ready(PreviewSearch.result, serverPending = false, offline = true),
            ),
            callbacks = SearchCallbacks.None,
        )
    }
}

@PreviewSegueThemes
@Composable
private fun SearchEmptyPreview() {
    SeguePreview {
        SearchContent(
            query = "zzz",
            uiState = SearchUiState(
                results = SearchResults.Ready(SearchResult.Empty, serverPending = false, offline = false),
            ),
            callbacks = SearchCallbacks.None,
        )
    }
}
