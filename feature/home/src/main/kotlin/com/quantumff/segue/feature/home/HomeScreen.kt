package com.quantumff.segue.feature.home

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.designsystem.component.AccountAction
import com.quantumff.segue.core.designsystem.component.AlbumCard
import com.quantumff.segue.core.designsystem.component.AlbumCardSkeleton
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.ErrorState
import com.quantumff.segue.core.designsystem.component.GenreTile
import com.quantumff.segue.core.designsystem.component.HorizontalCarousel
import com.quantumff.segue.core.designsystem.component.LocalShellContentPadding
import com.quantumff.segue.core.designsystem.component.MediaContextMenu
import com.quantumff.segue.core.designsystem.component.OfflineStatusChip
import com.quantumff.segue.core.designsystem.component.SectionHeader
import com.quantumff.segue.core.designsystem.component.SegueSnackbarHost
import com.quantumff.segue.core.designsystem.component.SkeletonBlock
import com.quantumff.segue.core.designsystem.component.SkeletonPulse
import com.quantumff.segue.core.designsystem.component.StatusBarScrim
import com.quantumff.segue.core.designsystem.component.SyncStatusBar
import com.quantumff.segue.core.designsystem.component.TabReselectEffect
import com.quantumff.segue.core.designsystem.component.TopLevelTopBar
import com.quantumff.segue.core.designsystem.component.extraScreenMargin
import com.quantumff.segue.core.designsystem.component.isShortWindow
import com.quantumff.segue.core.designsystem.component.rememberDelayedVisibility
import com.quantumff.segue.core.designsystem.component.rememberScreenReaderFocus
import com.quantumff.segue.core.designsystem.component.screenMargin
import com.quantumff.segue.core.designsystem.component.screenReaderFocus
import com.quantumff.segue.core.designsystem.component.scrollToTop
import com.quantumff.segue.core.designsystem.component.text
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.model.toBadgeState
import com.quantumff.segue.core.designsystem.model.toCardState
import com.quantumff.segue.core.designsystem.model.toMenuHeader
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.AlbumListType
import com.quantumff.segue.core.model.DownloadStatus
import com.quantumff.segue.core.model.Genre
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActions
import com.quantumff.segue.core.model.Playlist
import com.quantumff.segue.core.model.ScreenState
import com.quantumff.segue.core.model.SyncPhase
import com.quantumff.segue.core.model.SyncProgress
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

@Composable
fun HomeScreen(
    onAccountClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onGenreClick: (String) -> Unit,
    onSeeAllClick: (AlbumListType) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    onPlaylistsSeeAllClick: () -> Unit,
    onGenresSeeAllClick: () -> Unit,
    onDownloadsClick: () -> Unit,
    modifier: Modifier = Modifier,
    reselections: Flow<Unit> = emptyFlow(),
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val menuHost = remember(onArtistClick, onAddToPlaylist) {
        MediaActionHost(onArtistClick = onArtistClick, onAddToPlaylist = onAddToPlaylist)
    }
    HomeScreen(
        uiState = uiState,
        onAccountClick = onAccountClick,
        onAlbumClick = onAlbumClick,
        onPlaylistClick = onPlaylistClick,
        onGenreClick = onGenreClick,
        onSeeAllClick = onSeeAllClick,
        onPlayAlbum = viewModel::playAlbum,
        onAlbumAction = { album, action -> viewModel.onAlbumAction(album, action, menuHost) },
        onRefresh = viewModel::refresh,
        onRefreshExplore = viewModel::refreshExplore,
        onRetrySync = viewModel::retrySync,
        onMessageDismiss = viewModel::messageShown,
        onOfflineModeSettingClick = onOfflineModeSettingClick,
        modifier = modifier,
        onPlaylistsSeeAllClick = onPlaylistsSeeAllClick,
        onGenresSeeAllClick = onGenresSeeAllClick,
        onDownloadsClick = onDownloadsClick,
        reselections = reselections,
    )
}

/**
 * Home (DESIGN.md §4.1): feature carousel (after the first section in a short window), then album sections, playlists and genre tiles. The
 * offline chip retries through [onRefresh], or in Offline mode opens the setting through
 * [onOfflineModeSettingClick]. Each of [reselections] (Home tapped again) scrolls it to the top.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onAccountClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onGenreClick: (String) -> Unit,
    onSeeAllClick: (AlbumListType) -> Unit,
    onPlayAlbum: (Album) -> Unit,
    onAlbumAction: (Album, MediaAction) -> Unit,
    onRefresh: () -> Unit,
    onRefreshExplore: () -> Unit,
    onRetrySync: () -> Unit,
    onMessageDismiss: () -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPlaylistsSeeAllClick: () -> Unit = {},
    onGenresSeeAllClick: () -> Unit = {},
    onDownloadsClick: () -> Unit = {},
    reselections: Flow<Unit> = emptyFlow(),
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
    val sections = AlbumSectionCallbacks(
        downloads = uiState.albumDownloads,
        onAlbumClick = { onAlbumClick(it.id) },
        onAlbumLongClick = { menuAlbum = it },
        onSeeAllClick = onSeeAllClick,
        onPlaylistsSeeAllClick = onPlaylistsSeeAllClick,
        onGenresSeeAllClick = onGenresSeeAllClick,
    )

    val listState = rememberLazyListState()
    val titleFocus = rememberScreenReaderFocus()
    val reduceMotion = LocalReduceMotion.current
    TabReselectEffect(reselections) {
        listState.scrollToTop(reduceMotion)
        titleFocus.request()
    }
    val short = isShortWindow()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val margin = screenMargin(maxWidth)
        val featured = featuredCards(maxWidth, margin, short)
        val sidePadding = Modifier.padding(horizontal = extraScreenMargin(margin))
        PullToRefreshBox(
            isRefreshing = uiState.showsRefreshIndicator,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = LocalShellContentPadding.current.calculateBottomPadding()),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "topBar", contentType = "topBar") {
                    TopLevelTopBar(
                        title = stringResource(R.string.feature_home_title),
                        modifier = sidePadding,
                        titleModifier = Modifier.screenReaderFocus(titleFocus),
                    ) {
                        AccountAction(serverName = uiState.serverName, onClick = onAccountClick)
                    }
                }
                // Offline, a sync that waits for the network has nothing to add to the offline chip.
                if (!(uiState.offlineStatus.isShowingDownloads && uiState.syncProgress == SyncProgress.Pending)) {
                    item(key = "sync", contentType = "sync") {
                        SyncStatusBar(
                            progress = uiState.syncProgress,
                            onRetryClick = onRetrySync,
                            modifier = sidePadding,
                        )
                    }
                }
                // Offline the chip explains an empty Home too; an unreachable server with nothing cached has the empty state.
                val status = uiState.offlineStatus
                if (status.showsChip(hasContent = !uiState.isEmpty)) {
                    item(key = "offline", contentType = "offline") {
                        OfflineStatusChip(
                            status = status,
                            onRetry = onRefresh,
                            onOpenOfflineModeSetting = onOfflineModeSettingClick,
                            modifier = Modifier.padding(horizontal = margin, vertical = SegueSpacing.xs),
                        )
                    }
                }
                when (val screen = uiState.screenState) {
                    ScreenState.Loading -> item(key = "skeleton", contentType = "skeleton") {
                        HomeSkeleton(margin, featured)
                    }

                    is ScreenState.Error -> item(key = "error", contentType = "error") {
                        if (screen.cause == ScreenState.Cause.Offline && uiState.hasDownloads) {
                            HomeDownloadsElsewhereState(onDownloadsClick)
                        } else {
                            HomeErrorState(screen.cause, onRefresh)
                        }
                    }

                    ScreenState.Empty -> item(key = "empty", contentType = "empty") { HomeEmptyState(onRefresh) }

                    ScreenState.Content -> homeSections(
                        uiState,
                        margin,
                        short,
                        sections,
                        onPlayAlbum,
                        onPlaylistClick,
                        onGenreClick,
                        onRefreshExplore,
                    )
                }
            }
        }
        StatusBarScrim(listState, Modifier.align(Alignment.TopCenter))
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

/** What the sections share: the cards' download badges, and clicks on an album and on each section's "See all". */
private class AlbumSectionCallbacks(
    val downloads: ImmutableMap<String, DownloadStatus>,
    val onAlbumClick: (Album) -> Unit,
    val onAlbumLongClick: (Album) -> Unit,
    val onSeeAllClick: (AlbumListType) -> Unit,
    val onPlaylistsSeeAllClick: () -> Unit,
    val onGenresSeeAllClick: () -> Unit,
)

private fun LazyListScope.homeSections(
    uiState: HomeUiState,
    margin: Dp,
    short: Boolean,
    callbacks: AlbumSectionCallbacks,
    onPlayAlbum: (Album) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onGenreClick: (String) -> Unit,
    onRefreshExplore: () -> Unit,
) {
    val featured = {
        if (uiState.featured.isNotEmpty()) {
            item(key = "featured", contentType = "featured") {
                FeaturedCarousel(
                    albums = uiState.featured,
                    onAlbumClick = callbacks.onAlbumClick,
                    onPlayClick = onPlayAlbum,
                    margin = margin,
                    modifier = Modifier.padding(top = if (short) SegueSpacing.sectionGap else SegueSpacing.sm),
                )
            }
        }
    }
    // A short window has room for one of them on arrival, and whole cards say more than the feature card does.
    if (!short) featured()
    val lists = listOf(
        AlbumSection("recent", R.string.feature_home_recently_played, uiState.recentlyPlayed, AlbumListType.Recent),
        AlbumSection("newest", R.string.feature_home_recently_added, uiState.recentlyAdded, AlbumListType.Newest),
        AlbumSection("frequent", R.string.feature_home_most_played, uiState.mostPlayed, AlbumListType.Frequent),
    ).filter { it.albums.isNotEmpty() }
    lists.forEachIndexed { index, list ->
        // With no feature card above it, there is nothing to stand apart from.
        val opens = index == 0 && (short || uiState.featured.isEmpty())
        albumSection(list, margin, callbacks, topGap = if (opens) SegueSpacing.none else SegueSpacing.sectionGap)
        if (short && index == 0) featured()
    }
    if (short && lists.isEmpty()) featured()
    if (uiState.explore.isNotEmpty()) {
        item(key = "explore", contentType = "albumSection") {
            Column(Modifier.padding(top = SegueSpacing.sectionGap)) {
                SectionHeader(
                    title = stringResource(R.string.feature_home_explore),
                    onSeeAllClick = { callbacks.onSeeAllClick(AlbumListType.Random) },
                    extraIcon = SegueIcons.Refresh,
                    extraIconDescription = stringResource(R.string.feature_home_explore_refresh),
                    onExtraIconClick = onRefreshExplore,
                    extraIconLoading = uiState.isRefreshingExplore,
                    extraIconEnabled = uiState.canRefreshExplore,
                    horizontalPadding = margin,
                )
                AlbumRow(uiState.explore, AlbumListType.Random, margin, callbacks)
            }
        }
    }
    albumSection(
        AlbumSection("favorites", R.string.feature_home_favorites, uiState.favorites, AlbumListType.Starred),
        margin,
        callbacks,
    )
    if (uiState.playlists.isNotEmpty()) {
        item(key = "playlists", contentType = "playlistSection") {
            PlaylistSection(
                uiState.playlists,
                uiState.playlistDownloads,
                margin,
                onPlaylistClick,
                callbacks.onPlaylistsSeeAllClick,
            )
        }
    }
    if (uiState.genres.isNotEmpty()) {
        item(key = "genres", contentType = "genreSection") {
            GenreSection(uiState.genres, margin, onGenreClick, callbacks.onGenresSeeAllClick)
        }
    }
    item(key = "bottomGap", contentType = "spacer") { Spacer(Modifier.height(SegueSpacing.sectionGap)) }
}

/** One of Home's album lists: its header's [title], its [albums], and the [type] its "See all" opens. */
private class AlbumSection(
    val key: String,
    @param:StringRes val title: Int,
    val albums: ImmutableList<Album>,
    val type: AlbumListType,
)

private fun LazyListScope.albumSection(
    section: AlbumSection,
    margin: Dp,
    callbacks: AlbumSectionCallbacks,
    topGap: Dp = SegueSpacing.sectionGap,
) {
    if (section.albums.isEmpty()) return
    item(key = section.key, contentType = "albumSection") {
        Column(Modifier.padding(top = topGap)) {
            SectionHeader(
                title = stringResource(section.title),
                onSeeAllClick = { callbacks.onSeeAllClick(section.type) },
                horizontalPadding = margin,
            )
            AlbumRow(section.albums, section.type, margin, callbacks)
        }
    }
}

/** A section's cards, ending in "See all" for [type]'s full list. Favorites leave out the heart they would all have. */
@Composable
private fun AlbumRow(albums: ImmutableList<Album>, type: AlbumListType, margin: Dp, callbacks: AlbumSectionCallbacks) {
    val cardWidth = cardWidth()
    HorizontalCarousel(
        items = albums,
        key = { it.id },
        itemWidth = cardWidth,
        onSeeAllClick = { callbacks.onSeeAllClick(type) }.takeIf { albums.isCutShort },
        contentType = "albumCard",
        horizontalPadding = margin,
    ) { album ->
        val download = callbacks.downloads[album.id]
        AlbumCard(
            state = remember(album, download, type) {
                album.toCardState(download = download?.toBadgeState())
                    .copy(isFavorite = album.isStarred && type != AlbumListType.Starred)
            },
            onClick = { callbacks.onAlbumClick(album) },
            onLongClick = { callbacks.onAlbumLongClick(album) },
            artDisplaySize = cardWidth,
            modifier = Modifier.width(cardWidth),
        )
    }
}

/** A section's cards: small in a short window, so that a header and its cards show whole on arrival. */
@Composable
private fun cardWidth(): Dp = if (isShortWindow()) SegueSizes.albumCardSmall else SegueSizes.albumCard

/**
 * Whether a section leaves items out, so a trailing "See all" tile leads somewhere new. A short row, such
 * as one download while Offline, shows everything it has; its header still opens the list.
 */
private val ImmutableList<*>.isCutShort: Boolean get() = size >= HOME_SECTION_SIZE

@Composable
private fun PlaylistSection(
    playlists: ImmutableList<Playlist>,
    downloads: ImmutableMap<String, DownloadStatus>,
    margin: Dp,
    onPlaylistClick: (String) -> Unit,
    onSeeAllClick: () -> Unit,
) {
    val cardWidth = cardWidth()
    Column(Modifier.padding(top = SegueSpacing.sectionGap)) {
        SectionHeader(
            title = stringResource(R.string.feature_home_playlists),
            onSeeAllClick = onSeeAllClick,
            horizontalPadding = margin,
        )
        HorizontalCarousel(
            items = playlists,
            key = { it.id },
            itemWidth = cardWidth,
            onSeeAllClick = onSeeAllClick.takeIf { playlists.isCutShort },
            contentType = "playlistCard",
            horizontalPadding = margin,
        ) { playlist ->
            val subtitle =
                pluralStringResource(R.plurals.feature_home_track_count, playlist.songCount, playlist.songCount)
            AlbumCard(
                state = playlist.toCardState(subtitle).copy(download = downloads[playlist.id]?.toBadgeState()),
                onClick = { onPlaylistClick(playlist.id) },
                artDisplaySize = cardWidth,
                modifier = Modifier.width(cardWidth),
            )
        }
    }
}

@Composable
private fun GenreSection(
    genres: ImmutableList<Genre>,
    margin: Dp,
    onGenreClick: (String) -> Unit,
    onSeeAllClick: () -> Unit,
) {
    Column(Modifier.padding(top = SegueSpacing.sectionGap)) {
        SectionHeader(
            title = stringResource(R.string.feature_home_genres),
            onSeeAllClick = onSeeAllClick,
            horizontalPadding = margin,
        )
        val tileWidth = GENRE_TILE_WIDTH * LocalDensity.current.fontScale.coerceIn(1f, GENRE_TILE_MAX_SCALE)
        HorizontalCarousel(
            items = genres,
            key = { it.name },
            itemWidth = tileWidth,
            contentType = "genreTile",
            horizontalPadding = margin,
        ) {
            GenreTile(
                name = it.name,
                onClick = { onGenreClick(it.name) },
                subtitle = pluralStringResource(R.plurals.feature_home_album_count, it.albumCount, it.albumCount),
                modifier = Modifier.width(tileWidth),
            )
        }
    }
}

@Composable
private fun HomeEmptyState(onRefresh: () -> Unit) {
    EmptyState(
        icon = SegueIcons.Disc3,
        title = stringResource(R.string.feature_home_empty_title),
        message = stringResource(R.string.feature_home_empty_message),
        actionLabel = stringResource(R.string.feature_home_refresh),
        onActionClick = onRefresh,
        modifier = Modifier.padding(vertical = SegueSpacing.xxxl),
    )
}

/**
 * Home with nothing in Room, still loading: skeletons after the feature card and album carousels,
 * shown only once loading has taken longer than 150ms (DESIGN.md §5.8).
 */
@Composable
private fun HomeSkeleton(margin: Dp, featured: FeaturedCards) {
    if (!rememberDelayedVisibility()) return
    SkeletonPulse {
        Column(Modifier.padding(top = SegueSpacing.sm)) {
            val short = featured.style == FeaturedStyle.Strip
            if (short) CarouselSkeleton(margin, topGap = SegueSpacing.none)
            Row(
                horizontalArrangement = Arrangement.spacedBy(SegueSpacing.gutter),
                modifier = Modifier
                    .padding(featuredPadding(margin))
                    .padding(top = if (short) SegueSpacing.sectionGap else SegueSpacing.none),
            ) {
                repeat(featured.perView) {
                    SkeletonBlock(Modifier.weight(1f).height(cardHeight(featured.style)), shape = SegueShapes.md)
                }
            }
            repeat(SKELETON_SECTIONS) { CarouselSkeleton(margin) }
        }
    }
}

/** A carousel section's skeleton: its header's title, then a row of album cards. */
@Composable
private fun CarouselSkeleton(margin: Dp, topGap: Dp = SegueSpacing.sectionGap) {
    Column(Modifier.padding(top = topGap)) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .height(SegueSizes.sectionHeader)
                .padding(horizontal = margin),
        ) {
            SkeletonBlock(
                Modifier
                    .width(SKELETON_HEADER_WIDTH)
                    .height(SegueSpacing.lg),
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(SegueSpacing.gutter),
            modifier = Modifier
                .horizontalScroll(rememberScrollState(), enabled = false)
                .padding(horizontal = margin),
        ) {
            repeat(SKELETON_CARDS) { AlbumCardSkeleton(width = cardWidth()) }
        }
    }
}

/** Offline, with downloads that are in none of Home's lists. */
@Composable
private fun HomeDownloadsElsewhereState(onDownloadsClick: () -> Unit) {
    EmptyState(
        icon = SegueIcons.Download,
        title = stringResource(R.string.feature_home_error_offline_title),
        message = stringResource(R.string.feature_home_offline_downloads_message),
        actionLabel = stringResource(R.string.feature_home_offline_downloads_action),
        onActionClick = onDownloadsClick,
        modifier = Modifier.padding(vertical = SegueSpacing.xxxl),
    )
}

/** No data because loading failed: offline with nothing downloaded, or the server failed. */
@Composable
private fun HomeErrorState(cause: ScreenState.Cause, onRetry: () -> Unit) {
    val (title, message) = when (cause) {
        ScreenState.Cause.Offline ->
            R.string.feature_home_error_offline_title to
                R.string.feature_home_error_offline_message

        ScreenState.Cause.Server ->
            R.string.feature_home_error_server_title to
                R.string.feature_home_error_server_message
    }
    ErrorState(
        title = stringResource(title),
        message = stringResource(message),
        onRetryClick = onRetry,
        modifier = Modifier.padding(vertical = SegueSpacing.xxxl),
    )
}

private val GENRE_TILE_WIDTH = 168.dp

/** Genre tiles widen with the text up to this much, so that at least one stays whole on a phone. */
private const val GENRE_TILE_MAX_SCALE = 1.5f
private const val SKELETON_SECTIONS = 3
private const val SKELETON_CARDS = 4
private val SKELETON_HEADER_WIDTH = 140.dp

@PreviewSegueThemes
@Composable
private fun HomeScreenPreview() {
    SeguePreview {
        HomeScreen(
            uiState = PreviewHomeState,
            onAccountClick = {},
            onAlbumClick = {},
            onPlaylistClick = {},
            onGenreClick = {},
            onSeeAllClick = {},
            onPlayAlbum = {},
            onAlbumAction = { _, _ -> },
            onRefresh = {},
            onRefreshExplore = {},
            onRetrySync = {},
            onMessageDismiss = {},
            onOfflineModeSettingClick = {},
        )
    }
}

@PreviewSegueThemes
@Composable
private fun HomeScreenEmptyPreview() {
    SeguePreview {
        HomeScreen(
            uiState = HomeUiState(isLoading = false, syncProgress = SyncProgress.Running(SyncPhase.Albums, 120, 900)),
            onAccountClick = {},
            onAlbumClick = {},
            onPlaylistClick = {},
            onGenreClick = {},
            onSeeAllClick = {},
            onPlayAlbum = {},
            onAlbumAction = { _, _ -> },
            onRefresh = {},
            onRefreshExplore = {},
            onRetrySync = {},
            onMessageDismiss = {},
            onOfflineModeSettingClick = {},
        )
    }
}

internal val PreviewHomeState = HomeUiState(
    serverName = "demo.navidrome.org",
    featured = PreviewAlbums,
    recentlyPlayed = PreviewAlbums,
    recentlyAdded = PreviewAlbums.reversed().toImmutableList(),
    genres = persistentListOf(Genre("Rock", 120, 12), Genre("Electronic", 80, 9), Genre("Jazz", 40, 4)),
    isLoading = false,
)
