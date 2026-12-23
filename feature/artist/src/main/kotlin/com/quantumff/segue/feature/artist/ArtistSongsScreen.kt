package com.quantumff.segue.feature.artist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.designsystem.R as DesignR
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.ErrorState
import com.quantumff.segue.core.designsystem.component.FloatingSelectionToolbarInset
import com.quantumff.segue.core.designsystem.component.LiftShellSnackbars
import com.quantumff.segue.core.designsystem.component.LocalShellContentPadding
import com.quantumff.segue.core.designsystem.component.OfflineStatusChip
import com.quantumff.segue.core.designsystem.component.PlayButton
import com.quantumff.segue.core.designsystem.component.SegueIconButton
import com.quantumff.segue.core.designsystem.component.SegueSnackbarHost
import com.quantumff.segue.core.designsystem.component.SelectableTrack
import com.quantumff.segue.core.designsystem.component.SkeletonPulse
import com.quantumff.segue.core.designsystem.component.SubScreenTopBar
import com.quantumff.segue.core.designsystem.component.TrackRowLeading
import com.quantumff.segue.core.designsystem.component.TrackRowSkeleton
import com.quantumff.segue.core.designsystem.component.TrackSelectionOverlay
import com.quantumff.segue.core.designsystem.component.TrackSelectionState
import com.quantumff.segue.core.designsystem.component.TrackTableHeader
import com.quantumff.segue.core.designsystem.component.dragToSelectTracks
import com.quantumff.segue.core.designsystem.component.extraScreenMargin
import com.quantumff.segue.core.designsystem.component.rememberDelayedVisibility
import com.quantumff.segue.core.designsystem.component.rememberTrackSelectionState
import com.quantumff.segue.core.designsystem.component.screenMargin
import com.quantumff.segue.core.designsystem.component.showsTrackTable
import com.quantumff.segue.core.designsystem.component.text
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.ScreenState
import com.quantumff.segue.core.model.Song
import kotlinx.collections.immutable.ImmutableList

@Composable
fun ArtistSongsScreen(
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ArtistSongsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val menuHost = remember(onAlbumClick, onArtistClick, onAddToPlaylist) {
        MediaActionHost(onAlbumClick = onAlbumClick, onArtistClick = onArtistClick, onAddToPlaylist = onAddToPlaylist)
    }
    ArtistSongsScreen(
        state = state,
        onBackClick = onBackClick,
        onPlayFrom = viewModel::playFrom,
        onPlay = viewModel::play,
        onSongAction = { song, action -> viewModel.onSongAction(song, action, menuHost) },
        onSongSwipe = viewModel::onSongSwipe,
        onSelectionAction = { songs, action -> viewModel.onSelectionAction(songs, action, menuHost) },
        onRefresh = viewModel::refresh,
        onOfflineModeSettingClick = onOfflineModeSettingClick,
        onMessageDismiss = viewModel::onMessageDismiss,
        modifier = modifier,
    )
}

/**
 * All of an artist's songs, which the artist page's Top songs header opens: the count with Shuffle,
 * Play, Play next and Add to queue, over the page's own rows. A tap plays the song and the ones after it
 * ([onPlayFrom]), and a long-press starts multi-select.
 */
@Suppress("LongParameterList")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistSongsScreen(
    state: ArtistSongsUiState,
    onBackClick: () -> Unit,
    onPlayFrom: (index: Int) -> Unit,
    onPlay: (placement: QueuePlacement, shuffle: Boolean) -> Unit,
    onSongAction: (Song, MediaAction) -> Unit,
    onSongSwipe: (Song, QueuePlacement) -> Unit,
    onSelectionAction: (List<Song>, MediaAction) -> Unit,
    onRefresh: () -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    onMessageDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuSongId by rememberSaveable { mutableStateOf<String?>(null) }
    val selection = rememberTrackSelectionState()
    val rows = state.rows
    val tracks = remember(state.songs, rows) { rows.selectable(state.songs) }
    // The selection's toolbar floats over the end of the list.
    val bottomInset = if (selection.isActive) FloatingSelectionToolbarInset else SegueSpacing.none
    val snackbarHostState = remember { SnackbarHostState() }
    val message = state.message?.let { stringResource(it.text) }
    val currentOnMessageDismiss by rememberUpdatedState(onMessageDismiss)
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            currentOnMessageDismiss()
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val margin = screenMargin(maxWidth)
        Column(Modifier.fillMaxSize()) {
            SubScreenTopBar(
                title = stringResource(R.string.feature_artist_songs),
                onBackClick = onBackClick,
                modifier = Modifier.padding(horizontal = extraScreenMargin(margin)),
                subtitle = state.artist?.name,
            )
            if (state.offlineStatus.showsChip(hasContent = state.songs.isNotEmpty())) {
                OfflineStatusChip(
                    status = state.offlineStatus,
                    onRetry = onRefresh,
                    onOpenOfflineModeSetting = onOfflineModeSettingClick,
                    modifier = Modifier.padding(horizontal = margin, vertical = SegueSpacing.xs),
                )
            }
            if (state.songs.isNotEmpty()) {
                ListCountLine(
                    count = pluralStringResource(R.plurals.feature_artist_tracks, state.songs.size, state.songs.size),
                    margin = margin,
                    order = stringResource(
                        if (state.startsWithTopSongs) {
                            R.string.feature_artist_songs_popular_first
                        } else {
                            R.string.feature_artist_songs_most_played_first
                        },
                    ).takeIf { state.songs.size > 1 },
                ) { SongPlayActions(enabled = tracks.any { it.isAvailable }, onPlay = onPlay) }
            }
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.weight(1f),
            ) {
                when (val screen = state.screen) {
                    ScreenState.Content -> TopSongList(
                        songs = state.songs,
                        rows = rows,
                        tracks = tracks,
                        selection = selection,
                        margin = margin,
                        bottomInset = bottomInset,
                        onPlayFrom = onPlayFrom,
                        onMoreClick = { menuSongId = it.id },
                        onSongAction = onSongAction,
                        onSongSwipe = onSongSwipe,
                    )

                    ScreenState.Loading -> SongsSkeleton()

                    is ScreenState.Error -> ErrorState(
                        title = stringResource(R.string.feature_artist_songs_error_title),
                        message = stringResource(R.string.feature_artist_songs_error_message),
                        onRetryClick = onRefresh,
                        modifier = Modifier.fillMaxSize(),
                    )

                    ScreenState.Empty -> NoSongs(offline = state.offlineStatus.isShowingDownloads)
                }
            }
        }
        TrackSelectionOverlay(
            selection = selection,
            tracks = tracks,
            onAction = { picked, action -> onSelectionAction(picked.map { it.song }, action) },
            onOpenSongMenu = { menuSongId = it.song.id },
        )
        LiftShellSnackbars(bottom = bottomInset)
        SegueSnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset))
    }

    val menuIndex = if (menuSongId == null) -1 else state.songs.indexOfFirst { it.id == menuSongId }
    state.songs.getOrNull(menuIndex)?.let { song ->
        TopSongMenu(
            song = song,
            artistId = state.artist?.id,
            onPlay = { onPlayFrom(menuIndex) },
            onAction = { onSongAction(song, it) },
            onDismissRequest = { menuSongId = null },
        )
    }
}

/** The list's play buttons, in the order and look of the ones above an album grid (DESIGN.md §5.9). */
@Composable
private fun SongPlayActions(enabled: Boolean, onPlay: (placement: QueuePlacement, shuffle: Boolean) -> Unit) {
    SegueIconButton(
        icon = SegueIcons.Shuffle,
        contentDescription = stringResource(DesignR.string.ds_shuffle),
        onClick = { onPlay(QueuePlacement.Replace, true) },
        enabled = enabled,
    )
    Box(Modifier.size(SegueSizes.touchTarget), contentAlignment = Alignment.Center) {
        PlayButton(
            onClick = { onPlay(QueuePlacement.Replace, false) },
            size = SegueSizes.detailTopBarPlay,
            enabled = enabled,
        )
    }
    SegueIconButton(
        icon = SegueIcons.PlayNext,
        contentDescription = stringResource(DesignR.string.ds_action_play_next),
        onClick = { onPlay(QueuePlacement.Next, false) },
        enabled = enabled,
    )
    SegueIconButton(
        icon = SegueIcons.AddToQueue,
        contentDescription = stringResource(DesignR.string.ds_action_add_to_queue),
        onClick = { onPlay(QueuePlacement.End, false) },
        enabled = enabled,
    )
}

@Suppress("LongParameterList")
@Composable
private fun TopSongList(
    songs: ImmutableList<Song>,
    rows: TopSongRows,
    tracks: ImmutableList<SelectableTrack>,
    selection: TrackSelectionState,
    margin: Dp,
    bottomInset: Dp,
    onPlayFrom: (index: Int) -> Unit,
    onMoreClick: (Song) -> Unit,
    onSongAction: (Song, MediaAction) -> Unit,
    onSongSwipe: (Song, QueuePlacement) -> Unit,
) {
    val listState = rememberLazyListState()
    val asTable = showsTrackTable()
    Column {
        if (asTable) TrackTableHeader(leading = TrackRowLeading.Art, showAlbum = true)
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                bottom = LocalShellContentPadding.current.calculateBottomPadding() + bottomInset + SegueSpacing.lg,
            ),
            modifier = Modifier.fillMaxSize().dragToSelectTracks(selection, listState, tracks),
        ) {
            topSongItems(
                songs = songs,
                rows = rows,
                selection = selection,
                asTable = asTable,
                margin = margin,
                onPlay = onPlayFrom,
                onMoreClick = onMoreClick,
                onSongAction = onSongAction,
                onSongSwipe = onSongSwipe,
            )
        }
    }
}

@Composable
private fun NoSongs(offline: Boolean) {
    EmptyState(
        icon = if (offline) SegueIcons.Offline else SegueIcons.Music,
        title = stringResource(
            if (offline) {
                R.string.feature_artist_songs_offline_empty_title
            } else {
                R.string.feature_artist_songs_empty_title
            },
        ),
        message = stringResource(
            if (offline) {
                R.string.feature_artist_songs_offline_empty_message
            } else {
                R.string.feature_artist_songs_empty_message
            },
        ),
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun SongsSkeleton() {
    if (!rememberDelayedVisibility()) return
    SkeletonPulse(Modifier.fillMaxSize()) {
        Column { repeat(SKELETON_ROWS) { TrackRowSkeleton() } }
    }
}

private const val SKELETON_ROWS = 10

@PreviewSegueThemes
@Composable
private fun ArtistSongsScreenPreview() {
    SeguePreview {
        ArtistSongsScreen(
            state = ArtistSongsUiState(
                artist = PreviewArtistState.artist,
                songs = PreviewArtistState.topSongs,
                isLoading = false,
            ),
            onBackClick = {},
            onPlayFrom = {},
            onPlay = { _, _ -> },
            onSongAction = { _, _ -> },
            onSongSwipe = { _, _ -> },
            onSelectionAction = { _, _ -> },
            onRefresh = {},
            onOfflineModeSettingClick = {},
            onMessageDismiss = {},
        )
    }
}
