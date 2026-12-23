package com.quantumff.segue.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.designsystem.component.AlbumCard
import com.quantumff.segue.core.designsystem.component.AlbumCardSkeleton
import com.quantumff.segue.core.designsystem.component.AlbumGridCells
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.ErrorState
import com.quantumff.segue.core.designsystem.component.LocalShellContentPadding
import com.quantumff.segue.core.designsystem.component.MediaContextMenu
import com.quantumff.segue.core.designsystem.component.OfflineStatusChip
import com.quantumff.segue.core.designsystem.component.SegueSnackbarHost
import com.quantumff.segue.core.designsystem.component.SkeletonPulse
import com.quantumff.segue.core.designsystem.component.SubScreenTopBar
import com.quantumff.segue.core.designsystem.component.extraScreenMargin
import com.quantumff.segue.core.designsystem.component.rememberDelayedVisibility
import com.quantumff.segue.core.designsystem.component.screenMargin
import com.quantumff.segue.core.designsystem.component.text
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.model.toBadgeState
import com.quantumff.segue.core.designsystem.model.toCardState
import com.quantumff.segue.core.designsystem.model.toMenuHeader
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.AlbumListType
import com.quantumff.segue.core.model.DownloadStatus
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActions
import com.quantumff.segue.core.model.ScreenState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap

@Composable
fun AlbumListScreen(
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AlbumListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val menuHost = remember(onArtistClick, onAddToPlaylist) {
        MediaActionHost(onArtistClick = onArtistClick, onAddToPlaylist = onAddToPlaylist)
    }
    AlbumListScreen(
        uiState = uiState,
        onBackClick = onBackClick,
        onAlbumClick = onAlbumClick,
        onAlbumAction = { album, action -> viewModel.onAlbumAction(album, action, menuHost) },
        onRefresh = viewModel::refresh,
        onMessageDismiss = viewModel::messageShown,
        onOfflineModeSettingClick = onOfflineModeSettingClick,
        modifier = modifier,
    )
}

/**
 * A Home section's "See all": the albums in a [AlbumGridCells] grid. The offline chip
 * behaves as Home's: it retries through [onRefresh], or in Offline mode opens the setting through
 * [onOfflineModeSettingClick].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumListScreen(
    uiState: AlbumListUiState,
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onAlbumAction: (Album, MediaAction) -> Unit,
    onRefresh: () -> Unit,
    onMessageDismiss: () -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuAlbum by remember { mutableStateOf<Album?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val message = uiState.message?.let { stringResource(it.text) }
    val currentOnMessageDismiss by rememberUpdatedState(onMessageDismiss)
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            currentOnMessageDismiss()
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = extraScreenMargin(screenMargin(maxWidth)))) {
            SubScreenTopBar(title = stringResource(uiState.type.title), onBackClick = onBackClick)
            // Offline the chip explains an empty grid too; an unreachable server with nothing cached has the empty state.
            val status = uiState.offlineStatus
            if (status.showsChip(hasContent = uiState.albums.isNotEmpty())) {
                OfflineStatusChip(
                    status = status,
                    onRetry = onRefresh,
                    onOpenOfflineModeSetting = onOfflineModeSettingClick,
                    modifier = Modifier.padding(horizontal = SegueSpacing.lg, vertical = SegueSpacing.xs),
                )
            }
            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.weight(1f),
            ) {
                when (uiState.screenState) {
                    ScreenState.Content -> AlbumGrid(
                        albums = uiState.albums,
                        downloads = uiState.albumDownloads,
                        onAlbumClick = { onAlbumClick(it.id) },
                        onAlbumLongClick = { menuAlbum = it },
                    )

                    ScreenState.Loading -> AlbumGridSkeleton()

                    is ScreenState.Error -> ErrorState(
                        title = stringResource(R.string.feature_home_album_list_error_title),
                        message = stringResource(R.string.feature_home_album_list_error_message),
                        onRetryClick = onRefresh,
                        modifier = Modifier.fillMaxSize(),
                    )

                    ScreenState.Empty -> if (uiState.offlineStatus.isShowingDownloads) {
                        EmptyState(
                            icon = SegueIcons.Offline,
                            title = stringResource(R.string.feature_home_album_list_offline_empty_title),
                            message = stringResource(R.string.feature_home_album_list_offline_empty_message),
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        EmptyState(
                            icon = SegueIcons.Disc3,
                            title = stringResource(R.string.feature_home_album_list_empty_title),
                            message = null,
                            actionLabel = stringResource(R.string.feature_home_refresh),
                            onActionClick = onRefresh,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        SegueSnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
    }

    menuAlbum?.let { album ->
        MediaContextMenu(
            header = album.toMenuHeader(),
            actions = MediaActions.album(
                isStarred = album.isStarred,
                hasArtist = album.artistId != null,
                isDownloaded = album.id in uiState.albumDownloads,
            ),
            onAction = { onAlbumAction(album, it) },
            onDismissRequest = { menuAlbum = null },
        )
    }
}

@Composable
private fun AlbumGrid(
    albums: ImmutableList<Album>,
    downloads: ImmutableMap<String, DownloadStatus>,
    onAlbumClick: (Album) -> Unit,
    onAlbumLongClick: (Album) -> Unit,
) {
    val bottom = LocalShellContentPadding.current.calculateBottomPadding()
    LazyVerticalGrid(
        columns = AlbumGridCells,
        contentPadding = PaddingValues(
            start = SegueSpacing.lg,
            end = SegueSpacing.lg,
            top = SegueSpacing.sm,
            bottom = bottom + SegueSpacing.lg,
        ),
        horizontalArrangement = Arrangement.spacedBy(SegueSpacing.gutter),
        verticalArrangement = Arrangement.spacedBy(SegueSpacing.md),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(albums, key = { it.id }, contentType = { "albumCard" }) { album ->
            val download = downloads[album.id]
            AlbumCard(
                state = remember(album, download) { album.toCardState(download = download?.toBadgeState()) },
                onClick = { onAlbumClick(album) },
                onLongClick = { onAlbumLongClick(album) },
                artDisplaySize = SegueSizes.albumGridCell,
                titleLines = 2,
            )
        }
    }
}

@Composable
private fun AlbumGridSkeleton() {
    if (!rememberDelayedVisibility()) return
    SkeletonPulse {
        LazyVerticalGrid(
            columns = AlbumGridCells,
            contentPadding = PaddingValues(SegueSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(SegueSpacing.gutter),
            verticalArrangement = Arrangement.spacedBy(SegueSpacing.md),
            userScrollEnabled = false,
        ) {
            items(SKELETON_COUNT, contentType = { "skeleton" }) { AlbumCardSkeleton(width = SegueSizes.albumGridCell) }
        }
    }
}

private const val SKELETON_COUNT = 12

private val AlbumListType.title: Int
    get() = when (this) {
        AlbumListType.Recent -> R.string.feature_home_album_list_title_recent

        AlbumListType.Newest -> R.string.feature_home_album_list_title_newest

        AlbumListType.Frequent -> R.string.feature_home_album_list_title_frequent

        AlbumListType.Random -> R.string.feature_home_album_list_title_random

        AlbumListType.Starred -> R.string.feature_home_album_list_title_starred

        AlbumListType.Highest -> R.string.feature_home_album_list_title_highest

        AlbumListType.AlphabeticalByName, AlbumListType.AlphabeticalByArtist ->
            R.string.feature_home_album_list_title_alphabetical
    }

@PreviewSegueThemes
@Composable
private fun AlbumListScreenPreview() {
    SeguePreview {
        AlbumListScreen(
            uiState = AlbumListUiState(type = AlbumListType.Newest, albums = PreviewAlbums, isLoading = false),
            onBackClick = {},
            onAlbumClick = {},
            onAlbumAction = { _, _ -> },
            onRefresh = {},
            onMessageDismiss = {},
            onOfflineModeSettingClick = {},
        )
    }
}
