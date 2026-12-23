package com.quantumff.segue.feature.artist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.designsystem.component.AlbumCard
import com.quantumff.segue.core.designsystem.component.AlbumCardSkeleton
import com.quantumff.segue.core.designsystem.component.AlbumGridCells
import com.quantumff.segue.core.designsystem.component.AlbumPlayActions
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.ErrorState
import com.quantumff.segue.core.designsystem.component.LocalShellContentPadding
import com.quantumff.segue.core.designsystem.component.MediaContextMenu
import com.quantumff.segue.core.designsystem.component.OfflineStatusChip
import com.quantumff.segue.core.designsystem.component.SectionHeader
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
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActions
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.ScreenState

@Composable
fun ArtistAlbumsScreen(
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ArtistAlbumsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val menuHost = remember(onArtistClick, onAddToPlaylist) {
        MediaActionHost(onArtistClick = onArtistClick, onAddToPlaylist = onAddToPlaylist)
    }
    ArtistAlbumsScreen(
        state = state,
        onBackClick = onBackClick,
        onAlbumClick = onAlbumClick,
        onAlbumAction = { album, action -> viewModel.onAlbumAction(album, action, menuHost) },
        onPlayAlbums = viewModel::playAlbums,
        onRefresh = viewModel::refresh,
        onOfflineModeSettingClick = onOfflineModeSettingClick,
        onMessageDismiss = viewModel::onMessageDismiss,
        modifier = modifier,
    )
}

/**
 * All of an artist's albums, which the artist page's album headers open: the count with Shuffle and Play
 * albums over one grid, under the page's own group headings when there is more than one group. It starts at
 * the group whose header was tapped. A long-press opens an album's menu.
 */
@Suppress("LongParameterList")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistAlbumsScreen(
    state: ArtistAlbumsUiState,
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onAlbumAction: (Album, MediaAction) -> Unit,
    onPlayAlbums: (AlbumOrder, QueuePlacement) -> Unit,
    onRefresh: () -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    onMessageDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuAlbum by remember { mutableStateOf<Album?>(null) }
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
                title = stringResource(R.string.feature_artist_section_albums),
                onBackClick = onBackClick,
                modifier = Modifier.padding(horizontal = extraScreenMargin(margin)),
                subtitle = state.artist?.name,
            )
            if (state.offlineStatus.showsChip(hasContent = state.albumCount > 0)) {
                OfflineStatusChip(
                    status = state.offlineStatus,
                    onRetry = onRefresh,
                    onOpenOfflineModeSetting = onOfflineModeSettingClick,
                    modifier = Modifier.padding(horizontal = margin, vertical = SegueSpacing.xs),
                )
            }
            if (state.albumCount > 0) {
                ListCountLine(
                    count = pluralStringResource(R.plurals.feature_artist_albums, state.albumCount, state.albumCount),
                    margin = margin,
                ) { AlbumPlayActions(onPlay = onPlayAlbums) }
            }
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.weight(1f),
            ) {
                when (state.screen) {
                    ScreenState.Content -> AlbumGroupGrid(state, margin, onAlbumClick) { menuAlbum = it }

                    ScreenState.Loading -> AlbumGridSkeleton(margin)

                    is ScreenState.Error -> ErrorState(
                        title = stringResource(R.string.feature_artist_albums_error_title),
                        message = stringResource(R.string.feature_artist_albums_error_message),
                        onRetryClick = onRefresh,
                        modifier = Modifier.fillMaxSize(),
                    )

                    ScreenState.Empty -> AlbumsEmpty(isOffline = state.offlineStatus.isShowingDownloads)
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
                // The artist's own albums don't lead back to the page this list came from.
                hasArtist = album.artistId != null && album.artistId != state.artist?.id,
                isDownloaded = album.id in state.albumDownloads,
            ),
            onAction = { onAlbumAction(album, it) },
            onDismissRequest = { menuAlbum = null },
        )
    }
}

@Composable
private fun AlbumGroupGrid(
    state: ArtistAlbumsUiState,
    margin: Dp,
    onAlbumClick: (String) -> Unit,
    onAlbumLongClick: (Album) -> Unit,
) {
    val sections = state.sections
    val hasHeadings = sections.size > 1
    LazyVerticalGrid(
        columns = AlbumGridCells,
        state = rememberLazyGridState(
            initialFirstVisibleItemIndex = remember {
                // Each group before it is its heading and its albums.
                sections.takeWhile { it.group != state.startGroup }.sumOf { it.albums.size + 1 }
                    .takeIf { hasHeadings && sections.any { it.group == state.startGroup } } ?: 0
            },
        ),
        contentPadding = PaddingValues(
            start = margin,
            end = margin,
            top = SegueSpacing.sm,
            bottom = LocalShellContentPadding.current.calculateBottomPadding() + SegueSpacing.lg,
        ),
        horizontalArrangement = Arrangement.spacedBy(SegueSpacing.gutter),
        verticalArrangement = Arrangement.spacedBy(SegueSpacing.md),
        modifier = Modifier.fillMaxSize(),
    ) {
        sections.forEach { section ->
            if (hasHeadings) {
                item(key = section.group, span = { GridItemSpan(maxLineSpan) }, contentType = "heading") {
                    SectionHeader(title = stringResource(section.group.title), horizontalPadding = SegueSpacing.none)
                }
            }
            items(section.albums, key = { it.id }, contentType = { "albumCard" }) { album ->
                val download = state.albumDownloads[album.id]
                AlbumCard(
                    state = remember(album, download) {
                        album.toCardState(album.year?.toString().orEmpty(), download?.toBadgeState())
                    },
                    onClick = { onAlbumClick(album.id) },
                    onLongClick = { onAlbumLongClick(album) },
                    artDisplaySize = SegueSizes.albumGridCell,
                    titleLines = 2,
                )
            }
        }
    }
}

/** No albums to show: none on the server, or offline none of them downloaded. */
@Composable
private fun AlbumsEmpty(isOffline: Boolean) {
    if (isOffline) {
        EmptyState(
            icon = SegueIcons.Offline,
            title = stringResource(R.string.feature_artist_albums_offline_empty_title),
            message = stringResource(R.string.feature_artist_albums_offline_empty_message),
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        EmptyState(
            icon = SegueIcons.Disc3,
            title = stringResource(R.string.feature_artist_albums_empty_title),
            message = stringResource(R.string.feature_artist_albums_empty_message),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun AlbumGridSkeleton(margin: Dp) {
    if (!rememberDelayedVisibility()) return
    SkeletonPulse {
        LazyVerticalGrid(
            columns = AlbumGridCells,
            contentPadding = PaddingValues(horizontal = margin, vertical = SegueSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(SegueSpacing.gutter),
            verticalArrangement = Arrangement.spacedBy(SegueSpacing.md),
            userScrollEnabled = false,
        ) {
            items(SKELETON_COUNT, contentType = { "skeleton" }) { AlbumCardSkeleton(width = SegueSizes.albumGridCell) }
        }
    }
}

private const val SKELETON_COUNT = 12

@PreviewSegueThemes
@Composable
private fun ArtistAlbumsScreenPreview() {
    SeguePreview {
        ArtistAlbumsScreen(
            state = ArtistAlbumsUiState(
                artist = PreviewArtistState.artist,
                sections = PreviewArtistState.albumSections,
                isLoading = false,
            ),
            onBackClick = {},
            onAlbumClick = {},
            onAlbumAction = { _, _ -> },
            onPlayAlbums = { _, _ -> },
            onRefresh = {},
            onOfflineModeSettingClick = {},
            onMessageDismiss = {},
        )
    }
}
