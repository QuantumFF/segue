package com.quantumff.segue.feature.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.designsystem.R as DesignR
import com.quantumff.segue.core.designsystem.art.rememberHeroTint
import com.quantumff.segue.core.designsystem.component.DetailLoadingSkeleton
import com.quantumff.segue.core.designsystem.component.DetailStateLayout
import com.quantumff.segue.core.designsystem.component.DownloadButton
import com.quantumff.segue.core.designsystem.component.DownloadSheet
import com.quantumff.segue.core.designsystem.component.DragHandle
import com.quantumff.segue.core.designsystem.component.DragHandleInset
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.ErrorState
import com.quantumff.segue.core.designsystem.component.FloatingSelectionToolbarInset
import com.quantumff.segue.core.designsystem.component.HeroDetailLayout
import com.quantumff.segue.core.designsystem.component.HeroHeaderState
import com.quantumff.segue.core.designsystem.component.HeroPills
import com.quantumff.segue.core.designsystem.component.InlineSpinner
import com.quantumff.segue.core.designsystem.component.MediaContextMenu
import com.quantumff.segue.core.designsystem.component.OfflineStatusChip
import com.quantumff.segue.core.designsystem.component.PinnedTrackTableHeader
import com.quantumff.segue.core.designsystem.component.SegueIconButton
import com.quantumff.segue.core.designsystem.component.SegueSnackbarHost
import com.quantumff.segue.core.designsystem.component.SelectableTrack
import com.quantumff.segue.core.designsystem.component.SelectionState
import com.quantumff.segue.core.designsystem.component.SkeletonPulse
import com.quantumff.segue.core.designsystem.component.TrackRow
import com.quantumff.segue.core.designsystem.component.TrackRowLeading
import com.quantumff.segue.core.designsystem.component.TrackRowSkeleton
import com.quantumff.segue.core.designsystem.component.TrackRowState
import com.quantumff.segue.core.designsystem.component.TrackSelectionOverlay
import com.quantumff.segue.core.designsystem.component.TrackSelectionState
import com.quantumff.segue.core.designsystem.component.TrackSwipeBox
import com.quantumff.segue.core.designsystem.component.TrackTableHeader
import com.quantumff.segue.core.designsystem.component.TrackTableRow
import com.quantumff.segue.core.designsystem.component.collapsedHeroBarHeight
import com.quantumff.segue.core.designsystem.component.dragToSelectTracks
import com.quantumff.segue.core.designsystem.component.extraScreenMargin
import com.quantumff.segue.core.designsystem.component.rememberDelayedVisibility
import com.quantumff.segue.core.designsystem.component.rememberTrackSelectionState
import com.quantumff.segue.core.designsystem.component.screenMargin
import com.quantumff.segue.core.designsystem.component.showsTrackTable
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.model.toMenuHeader
import com.quantumff.segue.core.designsystem.model.toTrackRowState
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.HeroPlayback
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActions
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.PinAction
import com.quantumff.segue.core.model.Playlist
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.Song
import kotlinx.collections.immutable.toImmutableList

/** Playlist detail (DESIGN.md §4.5). */
@Composable
fun PlaylistScreen(
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val menuHost = remember(onAddToPlaylist) { MediaActionHost(onAddToPlaylist = onAddToPlaylist) }
    val currentOnBackClick by rememberUpdatedState(onBackClick)
    LaunchedEffect(uiState.isDeleted) {
        if (uiState.isDeleted) currentOnBackClick()
    }
    PlaylistScreenContent(
        uiState = uiState,
        onBackClick = onBackClick,
        onPlayClick = viewModel::onHeroPlay,
        onShuffleClick = { viewModel.play(shuffle = true) },
        onQueueClick = viewModel::queue,
        onTrackClick = { index -> viewModel.play(startIndex = index) },
        onTrackAction = { index, song, action ->
            // Remove from playlist, the one action of this screen's own, removes the row at index.
            val host = MediaActionHost(onAlbumClick, onArtistClick, onAddToPlaylist) { viewModel.removeAt(index) }
            viewModel.onSongAction(song, action, host)
        },
        onTrackSwipe = viewModel::onSongSwipe,
        onSelectionAction = { keys, action ->
            viewModel.onSelectionAction(keys, action, MediaActionHost(onAddToPlaylist = onAddToPlaylist))
        },
        onPlaylistAction = { action -> viewModel.onPlaylistAction(action, menuHost) },
        onEditClick = viewModel::startEditing,
        onCancelEditClick = viewModel::cancelEditing,
        onSaveClick = viewModel::save,
        onEditBack = viewModel::onEditBack,
        onKeepEditingClick = viewModel::keepEditing,
        onMove = viewModel::move,
        onRemoveEntry = viewModel::removeEntry,
        onRename = viewModel::rename,
        onDelete = viewModel::delete,
        onRetryClick = viewModel::retry,
        onMessageDismiss = viewModel::onMessageDismiss,
        modifier = modifier,
        onOfflineModeSettingClick = onOfflineModeSettingClick,
        onDownloadClick = viewModel::download,
        onPinAction = viewModel::onPinAction,
    )
}

/**
 * Stateless playlist detail. [onPlayClick] is the hero's Play (or Pause, while the playlist is the
 * playing queue source) and the collapsed top bar's. While editing, Back calls [onEditBack], and
 * the discard prompt's Discard is [onCancelEditClick]. The offline chip retries through
 * [onRetryClick], or in Offline mode opens the setting through [onOfflineModeSettingClick].
 * The ⋮ offers [PlaylistUiState.menuActions]: Rename and Delete open their dialogs, Download and
 * Remove download do what the hero's download button does, and the rest go to [onPlaylistAction].
 * The owner's top-bar pencil is [onEditClick]. A long-press on a track starts multi-select, whose
 * actions go to [onSelectionAction] with the picked rows' [PlaylistEntry.key]s; editing ends it.
 */
@Suppress("LongParameterList")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistScreenContent(
    uiState: PlaylistUiState,
    onBackClick: () -> Unit,
    onPlayClick: () -> Unit,
    onShuffleClick: () -> Unit,
    onTrackClick: (index: Int) -> Unit,
    onTrackAction: (index: Int, song: Song, action: MediaAction) -> Unit,
    onTrackSwipe: (Song, QueuePlacement) -> Unit,
    onPlaylistAction: (MediaAction) -> Unit,
    onEditClick: () -> Unit,
    onCancelEditClick: () -> Unit,
    onSaveClick: () -> Unit,
    onEditBack: () -> Unit,
    onKeepEditingClick: () -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    onRemoveEntry: (key: String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onRetryClick: () -> Unit,
    onMessageDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onQueueClick: (QueuePlacement) -> Unit = {},
    onSelectionAction: (keys: List<String>, action: MediaAction) -> Unit = { _, _ -> },
    onDownloadClick: () -> Unit = {},
    onPinAction: (PinAction) -> Unit = {},
    onOfflineModeSettingClick: () -> Unit = {},
) {
    val playlist = uiState.playlist
    var showPlaylistMenu by remember { mutableStateOf(false) }
    var showDownloadMenu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<PlaylistDialog?>(null) }
    var trackMenu by remember { mutableStateOf<Pair<Int, Song>?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val message = uiState.message?.let { stringResource(it.text) }
    val currentOnMessageDismiss by rememberUpdatedState(onMessageDismiss)
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            currentOnMessageDismiss()
        }
    }
    val listState = rememberLazyListState()
    val entries = rememberUpdatedState(uiState.entries)
    val currentOnMove = rememberUpdatedState(onMove)
    val reorder = remember(listState) {
        DragReorderState(
            // Measured, as rows grow with large text.
            rowHeight = { key -> listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.size ?: 0 },
            entries = entries,
            onMove = currentOnMove,
        )
    }
    val selection = rememberTrackSelectionState()

    BackHandler(enabled = uiState.isEditing, onBack = onEditBack)

    BoxWithConstraints(modifier.fillMaxSize()) {
        val margin = screenMargin(maxWidth)
        when {
            uiState.loadState == LoadState.Loading -> DetailLoadingSkeleton(onBackClick, showHero = true)

            uiState.loadState == LoadState.Failed -> DetailStateLayout(onBackClick) {
                ErrorState(
                    title = stringResource(R.string.feature_playlist_load_failed),
                    message = stringResource(R.string.feature_playlist_load_failed_message),
                    onRetryClick = onRetryClick,
                )
            }

            uiState.loadState == LoadState.NotFound || playlist == null -> DetailStateLayout(onBackClick) {
                EmptyState(
                    icon = SegueIcons.Playlists,
                    title = stringResource(R.string.feature_playlist_not_found),
                    message = stringResource(R.string.feature_playlist_not_found_message),
                )
            }

            else -> PlaylistDetail(
                playlist = playlist,
                uiState = uiState,
                listState = listState,
                margin = margin,
                reorder = reorder,
                selection = selection,
                onBackClick = if (uiState.isEditing) onEditBack else onBackClick,
                onPlayClick = onPlayClick,
                onShuffleClick = onShuffleClick,
                onQueueClick = onQueueClick,
                onDownloadClick = { if (uiState.download == null) onDownloadClick() else showDownloadMenu = true },
                onMoreClick = { showPlaylistMenu = true },
                onEditClick = {
                    selection.clear()
                    onEditClick()
                },
                onSaveClick = onSaveClick,
                onRetryClick = onRetryClick,
                onOfflineModeSettingClick = onOfflineModeSettingClick,
                onTrackClick = onTrackClick,
                onTrackMenu = { index, song -> trackMenu = index to song },
                onTrackFavoriteClick = { index, song ->
                    onTrackAction(index, song, if (song.isStarred) MediaAction.Unfavorite else MediaAction.Favorite)
                },
                onTrackSwipe = onTrackSwipe,
                onSelectionAction = onSelectionAction,
                onRemoveEntry = onRemoveEntry,
            )
        }
        SegueSnackbarHost(
            snackbarHostState,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (selection.isActive) FloatingSelectionToolbarInset else SegueSpacing.none),
        )
    }

    if (showPlaylistMenu && playlist != null) {
        MediaContextMenu(
            header = playlist.toMenuHeader(),
            actions = uiState.menuActions,
            onAction = { action ->
                when (action) {
                    MediaAction.Rename -> dialog = PlaylistDialog.Rename(playlist)
                    MediaAction.Delete -> dialog = PlaylistDialog.Delete(playlist)
                    MediaAction.Download -> onDownloadClick()
                    MediaAction.RemoveDownload -> showDownloadMenu = true
                    else -> onPlaylistAction(action)
                }
            },
            onDismissRequest = { showPlaylistMenu = false },
        )
    }
    val download = uiState.download
    if (showDownloadMenu && playlist != null && download != null) {
        DownloadSheet(
            header = playlist.toMenuHeader(),
            status = download,
            onAction = onPinAction,
            onDismissRequest = { showDownloadMenu = false },
        )
    }
    trackMenu?.let { (index, song) ->
        MediaContextMenu(
            header = song.toMenuHeader(),
            actions = MediaActions.song(
                isStarred = song.isStarred,
                hasAlbum = song.albumId != null,
                hasArtist = song.artistId != null,
                inPlaylist = uiState.isEditable,
            ),
            // Play is a tap on the row: the playlist from this song, not the song alone.
            onAction = { action ->
                if (action == MediaAction.Play) onTrackClick(index) else onTrackAction(index, song, action)
            },
            onDismissRequest = { trackMenu = null },
        )
    }
    if (uiState.isDiscardPromptShown) {
        DiscardChangesDialog(onDiscard = onCancelEditClick, onKeepEditing = onKeepEditingClick)
    }
    PlaylistDialogHost(
        dialog = dialog,
        onCreate = {},
        onRename = { _, name -> onRename(name) },
        onDelete = { onDelete() },
        onDismissRequest = { dialog = null },
    )
}

/** The playlist itself: its hero, then its rows, its empty state, or its edit rows. */
@Suppress("LongParameterList", "LongMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistDetail(
    playlist: Playlist,
    uiState: PlaylistUiState,
    listState: LazyListState,
    margin: Dp,
    reorder: DragReorderState,
    selection: TrackSelectionState,
    onBackClick: () -> Unit,
    onPlayClick: () -> Unit,
    onShuffleClick: () -> Unit,
    onQueueClick: (QueuePlacement) -> Unit,
    onDownloadClick: () -> Unit,
    onMoreClick: () -> Unit,
    onEditClick: () -> Unit,
    onSaveClick: () -> Unit,
    onRetryClick: () -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    onTrackClick: (index: Int) -> Unit,
    onTrackMenu: (index: Int, song: Song) -> Unit,
    onTrackFavoriteClick: (index: Int, song: Song) -> Unit,
    onTrackSwipe: (Song, QueuePlacement) -> Unit,
    onSelectionAction: (keys: List<String>, action: MediaAction) -> Unit,
    onRemoveEntry: (key: String) -> Unit,
) {
    val hero = HeroHeaderState(
        overline = stringResource(R.string.feature_playlist_overline),
        title = playlist.name,
        subtitle = playlist.comment?.takeIf { it.isNotBlank() },
        subtitleMaxLines = COMMENT_MAX_LINES,
        metadata = playlistMetadata(
            playlist,
            uiState.entries.size,
            uiState.entries.sumOf { entry -> entry.song.durationSeconds },
        ),
        coverArtId = playlist.coverArtId,
        tint = rememberHeroTint(playlist.coverArtId),
    )
    val isSourcePlaying = uiState.heroPlayback == HeroPlayback.Playing
    // Pause stays in reach while this playlist plays, even if nothing in it is Available any more.
    val canPlayOrPause = uiState.canPlay || isSourcePlaying
    val asTable = showsTrackTable() && !uiState.isEditing
    val tracks = remember(uiState.entries, uiState.availability) {
        uiState.entries.map { SelectableTrack(it.key, it.song, uiState.availability.isAvailable(it.song)) }
            .toImmutableList()
    }

    HeroDetailLayout(
        hero = hero,
        listState = listState,
        // Edit mode has no multi-select: there a long-press drags the row to its new place.
        listModifier = if (uiState.isEditing) {
            Modifier
        } else {
            Modifier.dragToSelectTracks(selection, listState, tracks, collapsedHeroBarHeight())
        },
        extraBottomPadding = if (selection.isActive) FloatingSelectionToolbarInset else SegueSpacing.none,
        overlay = {
            if (asTable) {
                PinnedTrackTableHeader(
                    listState = listState,
                    headerKey = COLUMNS_KEY,
                    rowContentType = TRACK_TYPE,
                    leading = TrackRowLeading.Art,
                    showAlbum = true,
                )
            }
            if (!uiState.isEditing) {
                TrackSelectionOverlay(
                    selection = selection,
                    tracks = tracks,
                    onAction = { picked, action -> onSelectionAction(picked.map { it.key }, action) },
                    onOpenSongMenu = { track ->
                        val index = uiState.entries.indexOfFirst { it.key == track.key }
                        if (index >= 0) onTrackMenu(index, track.song)
                    },
                    canRemove = uiState.isEditable,
                )
            }
        },
        onBackClick = onBackClick,
        onPlayClick = if (canPlayOrPause && !uiState.isEditing) onPlayClick else null,
        isPlaying = isSourcePlaying,
        isSelecting = selection.isActive,
        // The list to edit starts right under the title bar.
        showHero = !uiState.isEditing,
        topBarActions = {
            if (uiState.isEditing) {
                SaveButton(uiState, onSaveClick)
            } else {
                // The owner's way into edit mode (DESIGN.md §4.5); the ⋮ has no Edit.
                if (uiState.isEditable) {
                    SegueIconButton(
                        icon = SegueIcons.Edit,
                        contentDescription = stringResource(R.string.feature_playlist_edit),
                        onClick = onEditClick,
                    )
                }
                // Here rather than through onMoreClick, so it stays last, at the edge.
                SegueIconButton(
                    icon = SegueIcons.MoreVertical,
                    contentDescription = stringResource(DesignR.string.ds_more_options),
                    onClick = onMoreClick,
                )
            }
        },
        heroActions = {
            SegueIconButton(
                icon = SegueIcons.Shuffle,
                contentDescription = stringResource(R.string.feature_playlist_shuffle),
                onClick = onShuffleClick,
                enabled = uiState.canPlay,
            )
            HeroPills(
                onPlay = onPlayClick,
                onPlayNext = { onQueueClick(QueuePlacement.Next) },
                onAddToQueue = { onQueueClick(QueuePlacement.End) },
                isPlaying = isSourcePlaying,
                enabled = uiState.canPlay,
                playEnabled = canPlayOrPause,
            )
            DownloadButton(status = uiState.download, onClick = onDownloadClick)
        },
    ) {
        if (uiState.offlineStatus != OfflineStatus.Online) {
            item(key = "offline", contentType = "offline") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(SegueSpacing.sm),
                    contentAlignment = Alignment.Center,
                ) {
                    OfflineStatusChip(
                        status = uiState.offlineStatus,
                        onRetry = onRetryClick,
                        onOpenOfflineModeSetting = onOfflineModeSettingClick,
                    )
                }
            }
        }
        when {
            uiState.entries.isEmpty() && uiState.isRefreshing -> item(key = "skeleton", contentType = "status") {
                TrackRowsSkeleton()
            }

            uiState.isEmpty -> item(key = "empty", contentType = "status") {
                EmptyState(
                    icon = SegueIcons.Playlists,
                    title = stringResource(R.string.feature_playlist_no_tracks),
                    message = stringResource(R.string.feature_playlist_no_tracks_message),
                )
            }

            uiState.isEditing -> itemsIndexed(
                items = uiState.entries,
                key = { _, entry -> entry.key },
                contentType = { _, _ -> "editableTrack" },
            ) { index, entry ->
                EditableTrackRow(
                    entry = entry,
                    index = index,
                    lastIndex = uiState.entries.lastIndex,
                    reorder = reorder,
                    onRemove = { onRemoveEntry(entry.key) },
                    modifier = Modifier.padding(horizontal = extraScreenMargin(margin)),
                )
            }

            else -> {
                if (asTable) {
                    item(key = COLUMNS_KEY, contentType = COLUMNS_KEY) {
                        TrackTableHeader(leading = TrackRowLeading.Art, showAlbum = true)
                    }
                }
                itemsIndexed(
                    items = uiState.entries,
                    key = { _, entry -> entry.key },
                    contentType = { _, _ -> TRACK_TYPE },
                ) { index, entry ->
                    val row = remember(entry, uiState.availability, uiState.areChecksInHero, uiState.currentSong) {
                        uiState.trackRow(entry)
                    }
                    // Swipes queue the song; while selecting, rows only pick.
                    TrackSwipeBox(
                        onPlayNext = { onTrackSwipe(entry.song, QueuePlacement.Next) },
                        onAddToQueue = { onTrackSwipe(entry.song, QueuePlacement.End) },
                        modifier = Modifier.padding(
                            horizontal = if (asTable) SegueSpacing.none else extraScreenMargin(margin),
                        ),
                        enabled = row.isAvailable && !selection.isActive,
                    ) {
                        PlaylistTrack(
                            row = row,
                            isFavorite = entry.song.isStarred,
                            asTable = asTable,
                            selection = selection.stateOf(entry.key),
                            onClick = { if (selection.isActive) selection.toggle(entry.key) else onTrackClick(index) },
                            onLongClick = { selection.longPress(index, entry.key) },
                            onFavoriteClick = { onTrackFavoriteClick(index, entry.song) },
                            onMoreClick = { onTrackMenu(index, entry.song) },
                        )
                    }
                }
            }
        }
    }
}

/** One track outside edit mode: a table row [asTable] (DESIGN.md §5.2), else a phone's. */
@Composable
private fun PlaylistTrack(
    row: TrackRowState,
    isFavorite: Boolean,
    asTable: Boolean,
    selection: SelectionState,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val selectLabel = stringResource(DesignR.string.ds_select)
    if (asTable) {
        TrackTableRow(
            state = row,
            isFavorite = isFavorite,
            onClick = onClick,
            onFavoriteClick = onFavoriteClick,
            onMoreClick = onMoreClick,
            leading = TrackRowLeading.Art,
            showAlbum = true,
            onLongClick = onLongClick,
            selection = selection,
            onLongClickLabel = selectLabel,
        )
    } else {
        TrackRow(
            state = row,
            onClick = onClick,
            leading = TrackRowLeading.Art,
            onLongClick = onLongClick,
            onMoreClick = onMoreClick.takeIf { selection == SelectionState.Off },
            selection = selection,
            onLongClickLabel = selectLabel,
        )
    }
}

/** A cached playlist's rows while its first refresh runs, after 150ms. */
@Composable
private fun TrackRowsSkeleton() {
    if (rememberDelayedVisibility()) {
        SkeletonPulse {
            Column { repeat(SKELETON_ROWS) { TrackRowSkeleton() } }
        }
    }
}

/**
 * Edit mode's Save, in the top bar so it stays in reach (DESIGN.md §4.5). The bar's back arrow is the one
 * way to leave without saving, and asks first when there are changes to lose. With nothing to save yet it is an
 * outline, whose label still reads on the bar's tint.
 */
@Composable
private fun SaveButton(uiState: PlaylistUiState, onClick: () -> Unit) {
    val filled = uiState.canSave || uiState.isSaving
    val unavailable = MaterialTheme.colorScheme.onSurface.copy(alpha = SAVE_UNAVAILABLE_ALPHA)
    Button(
        onClick = onClick,
        enabled = uiState.canSave && !uiState.isSaving,
        shape = SegueShapes.full,
        colors = ButtonDefaults.buttonColors(
            containerColor = SegueTheme.colors.play,
            contentColor = SegueTheme.colors.onPlay,
            // While it saves, the pill stays as it was, around the spinner.
            disabledContainerColor = if (uiState.isSaving) SegueTheme.colors.play else Color.Transparent,
            disabledContentColor = unavailable,
        ),
        border = if (filled) null else BorderStroke(SegueSizes.hairline, unavailable),
        contentPadding = PaddingValues(horizontal = SegueSpacing.lg),
        modifier = Modifier
            .padding(end = SegueSpacing.sm)
            .heightIn(min = SegueSizes.detailTopBarPlay),
    ) {
        if (uiState.isSaving) {
            InlineSpinner(color = SegueTheme.colors.onPlay)
        } else {
            Text(stringResource(R.string.feature_playlist_save), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LazyItemScope.EditableTrackRow(
    entry: PlaylistEntry,
    index: Int,
    lastIndex: Int,
    reorder: DragReorderState,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // As in the queue, the art stands for the album, whose name would push the artist out.
    val state = remember(entry) { entry.song.toTrackRowState(rowKey = entry.key).copy(album = null) }
    val description = listOf(state.title, state.artist).filter { it.isNotEmpty() }.joinToString(", ")
    val moveUp = stringResource(R.string.feature_playlist_move_up)
    val moveDown = stringResource(R.string.feature_playlist_move_down)
    val remove = stringResource(R.string.feature_playlist_remove)
    val dragging = reorder.draggingKey == entry.key
    val dismissState = rememberSwipeToDismissBoxState()
    // Only a swiped row covers the remove background, so the hero's color shows through the others.
    val swiped by remember(dismissState) {
        derivedStateOf { dismissState.dismissDirection != SwipeToDismissBoxValue.Settled }
    }
    val background = when {
        dragging -> MaterialTheme.colorScheme.surfaceContainerHigh
        swiped -> MaterialTheme.colorScheme.background
        else -> Color.Transparent
    }
    val dragGestures = Modifier.pointerInput(entry.key) {
        detectDragGestures(
            onDragStart = { reorder.start(entry.key) },
            onDragEnd = reorder::end,
            onDragCancel = reorder::end,
            onDrag = { change, amount ->
                change.consume()
                reorder.drag(amount.y)
            },
        )
    }
    val longPressDrag = Modifier.pointerInput(entry.key) {
        detectDragGesturesAfterLongPress(
            onDragStart = { reorder.start(entry.key) },
            onDragEnd = reorder::end,
            onDragCancel = reorder::end,
            onDrag = { change, amount ->
                change.consume()
                reorder.drag(amount.y)
            },
        )
    }
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        gesturesEnabled = !dragging,
        onDismiss = { onRemove() },
        backgroundContent = { if (swiped) RemoveBackground() },
        modifier = modifier.then(
            if (dragging) {
                Modifier
                    .zIndex(1f)
                    .graphicsLayer { translationY = reorder.offset }
            } else {
                Modifier.animateItem()
            },
        ),
    ) {
        // Laid out as a queue row, so reordering is the same in both: the handle at the left edge.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(background)
                .then(longPressDrag),
            contentAlignment = Alignment.CenterStart,
        ) {
            TrackRow(
                state = state,
                // Not tappable while editing: rows only drag, swipe and take the actions below.
                onClick = null,
                leading = TrackRowLeading.Art,
                modifier = Modifier
                    .padding(start = DragHandleInset, end = REMOVE_INSET)
                    // One TalkBack stop, not clickable: the drag and swipe gestures become actions.
                    .clearAndSetSemantics {
                        contentDescription = description
                        customActions = listOfNotNull(
                            CustomAccessibilityAction(moveUp) {
                                reorder.move(index, index - 1).let { true }
                            }.takeIf { index > 0 },
                            CustomAccessibilityAction(moveDown) { reorder.move(index, index + 1).let { true } }
                                .takeIf { index < lastIndex },
                            CustomAccessibilityAction(remove) { onRemove().let { true } },
                        )
                    },
            )
            // TalkBack reorders with the row's Move up and Move down actions.
            DragHandle(label = null, modifier = dragGestures)
            IconButton(
                onClick = onRemove,
                modifier = Modifier.align(Alignment.CenterEnd).size(SegueSizes.touchTarget),
            ) {
                Icon(
                    imageVector = SegueIcons.RemoveFromList,
                    contentDescription = stringResource(R.string.feature_playlist_remove_song, state.title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(SegueSizes.iconSmall),
                )
            }
        }
    }
}

/** Swipe-left background: `error` with a trash icon at the end. */
@Composable
private fun RemoveBackground() {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = SegueSpacing.lg),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = SegueIcons.Remove,
            // Decoration behind the row; TalkBack removes with the row's Remove action.
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
        )
    }
}

/** Ends an edit row where a queue row does, before its ⋮: the row's own end padding makes up the rest. */
private val REMOVE_INSET = SegueSizes.overflowButton + SegueSpacing.xs - SegueSpacing.lg
private const val SKELETON_ROWS = 4
private const val COMMENT_MAX_LINES = 2
private const val COLUMNS_KEY = "columns"
private const val TRACK_TYPE = "track"

/** Save's outline and label while there is nothing to save: dimmed, but still readable on the hero's tint. */
private const val SAVE_UNAVAILABLE_ALPHA = 0.60f

private val PreviewPlaylist =
    Playlist("1", "Road trip", "Songs for the long drive", "demo", true, 3, 720, null, null, null, readonly = false)

private val PreviewEntries = listOf(
    Song(id = "s1", title = "15 Step", albumId = "a1", album = "In Rainbows", artist = "Radiohead", artistId = "r1"),
    Song(id = "s2", title = "Nude", albumId = "a1", album = "In Rainbows", artist = "Radiohead", artistId = "r1"),
    Song(id = "s3", title = "Reckoner", albumId = "a1", album = "In Rainbows", artist = "Radiohead", artistId = "r1"),
).map { song -> PlaylistEntry(song.copy(durationSeconds = 240)) }
    .toImmutableList()

@Composable
private fun PreviewPlaylistScreen(uiState: PlaylistUiState) {
    PlaylistScreenContent(
        uiState = uiState,
        onBackClick = {},
        onPlayClick = {},
        onShuffleClick = {},
        onTrackClick = {},
        onTrackAction = { _, _, _ -> },
        onTrackSwipe = { _, _ -> },
        onPlaylistAction = {},
        onEditClick = {},
        onCancelEditClick = {},
        onSaveClick = {},
        onEditBack = {},
        onKeepEditingClick = {},
        onMove = { _, _ -> },
        onRemoveEntry = {},
        onRename = {},
        onDelete = {},
        onRetryClick = {},
        onMessageDismiss = {},
    )
}

@PreviewSegueThemes
@Composable
private fun PlaylistScreenPreview() {
    SeguePreview {
        PreviewPlaylistScreen(
            PlaylistUiState(playlist = PreviewPlaylist, entries = PreviewEntries, loadState = LoadState.Loaded),
        )
    }
}

@PreviewSegueThemes
@Composable
private fun PlaylistScreenEditingPreview() {
    SeguePreview {
        PreviewPlaylistScreen(
            PlaylistUiState(
                playlist = PreviewPlaylist,
                entries = PreviewEntries,
                loadState = LoadState.Loaded,
                isEditing = true,
                hasChanges = true,
            ),
        )
    }
}
