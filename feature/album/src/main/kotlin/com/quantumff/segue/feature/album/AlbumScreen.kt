package com.quantumff.segue.feature.album

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.designsystem.R as DesignR
import com.quantumff.segue.core.designsystem.art.rememberHeroTint
import com.quantumff.segue.core.designsystem.component.AlbumCarouselSection
import com.quantumff.segue.core.designsystem.component.ContextMenuHeader
import com.quantumff.segue.core.designsystem.component.ContextMenuItem
import com.quantumff.segue.core.designsystem.component.ContextMenuSheet
import com.quantumff.segue.core.designsystem.component.DetailLoadingSkeleton
import com.quantumff.segue.core.designsystem.component.DetailStateLayout
import com.quantumff.segue.core.designsystem.component.DownloadButton
import com.quantumff.segue.core.designsystem.component.DownloadSheet
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.ErrorState
import com.quantumff.segue.core.designsystem.component.FloatingSelectionToolbarInset
import com.quantumff.segue.core.designsystem.component.HeroDetailLayout
import com.quantumff.segue.core.designsystem.component.HeroHeaderState
import com.quantumff.segue.core.designsystem.component.HeroPills
import com.quantumff.segue.core.designsystem.component.HeroRatingUnderPills
import com.quantumff.segue.core.designsystem.component.MediaContextMenu
import com.quantumff.segue.core.designsystem.component.OfflineStatusChip
import com.quantumff.segue.core.designsystem.component.Pill
import com.quantumff.segue.core.designsystem.component.PinnedTrackTableHeader
import com.quantumff.segue.core.designsystem.component.SegueIconButton
import com.quantumff.segue.core.designsystem.component.SegueSnackbarHost
import com.quantumff.segue.core.designsystem.component.SelectableTrack
import com.quantumff.segue.core.designsystem.component.TrackRow
import com.quantumff.segue.core.designsystem.component.TrackRowLeading
import com.quantumff.segue.core.designsystem.component.TrackRowState
import com.quantumff.segue.core.designsystem.component.TrackSelectionOverlay
import com.quantumff.segue.core.designsystem.component.TrackSelectionState
import com.quantumff.segue.core.designsystem.component.TrackSwipeBox
import com.quantumff.segue.core.designsystem.component.TrackTableHeader
import com.quantumff.segue.core.designsystem.component.TrackTableRow
import com.quantumff.segue.core.designsystem.component.dragToSelectTracks
import com.quantumff.segue.core.designsystem.component.extraScreenMargin
import com.quantumff.segue.core.designsystem.component.rememberTrackSelectionState
import com.quantumff.segue.core.designsystem.component.screenMargin
import com.quantumff.segue.core.designsystem.component.showsTrackTable
import com.quantumff.segue.core.designsystem.component.text
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.model.toCardState
import com.quantumff.segue.core.designsystem.model.toMenuHeader
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.tabularNumbers
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.DiscTitle
import com.quantumff.segue.core.model.ExplicitStatus
import com.quantumff.segue.core.model.HeroPlayback
import com.quantumff.segue.core.model.MediaAction
import com.quantumff.segue.core.model.MediaActions
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.PinAction
import com.quantumff.segue.core.model.QueuePlacement
import com.quantumff.segue.core.model.Song
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/** Stateful album detail: binds [AlbumViewModel] to [AlbumScreen]. */
@Composable
fun AlbumDetailRoute(
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onGenreClick: (String) -> Unit,
    onArtistAlbumsClick: (artistId: String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AlbumViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val menuHost = remember(onArtistClick, onAddToPlaylist) {
        MediaActionHost(onArtistClick = onArtistClick, onAddToPlaylist = onAddToPlaylist)
    }
    AlbumScreen(
        state = state,
        onBackClick = onBackClick,
        onAlbumClick = onAlbumClick,
        onArtistClick = onArtistClick,
        onGenreClick = onGenreClick,
        onPlay = viewModel::play,
        onHeroPlay = viewModel::onHeroPlay,
        onShuffleAlbums = viewModel::shuffleAlbums,
        onToggleStar = viewModel::toggleAlbumStar,
        onRatingChange = viewModel::setRating,
        onRetry = viewModel::retry,
        onMessageDismiss = viewModel::onMessageDismiss,
        modifier = modifier,
        onArtistAlbumsClick = onArtistAlbumsClick,
        onOfflineModeSettingClick = onOfflineModeSettingClick,
        onDownload = viewModel::download,
        onPinAction = viewModel::onPinAction,
        onAlbumAction = { viewModel.onAlbumAction(it, menuHost) },
        onSongAction = { song, action -> viewModel.onSongAction(song, action, menuHost) },
        onSongSwipe = viewModel::onSongSwipe,
        onSelectionAction = { songs, action -> viewModel.onSelectionAction(songs, action, menuHost) },
    )
}

/**
 * Album detail (DESIGN.md §4.3): tint hero with the actions and rating, genres, disc-grouped tracks,
 * "More by", whose header opens all of the artist's albums ([onArtistAlbumsClick]). A long-press on a track starts
 * multi-select, whose actions are [onSelectionAction].
 * The offline chip retries through [onRetry], or in Offline mode opens the setting through
 * [onOfflineModeSettingClick].
 */
@Suppress("LongParameterList")
@Composable
fun AlbumScreen(
    state: AlbumUiState,
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onGenreClick: (String) -> Unit,
    onPlay: (startIndex: Int, shuffle: Boolean) -> Unit,
    onHeroPlay: () -> Unit,
    onShuffleAlbums: (ShuffleAlbumsOption) -> Unit,
    onToggleStar: () -> Unit,
    onRatingChange: (Int) -> Unit,
    onRetry: () -> Unit,
    onMessageDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onArtistAlbumsClick: (artistId: String) -> Unit = {},
    onDownload: () -> Unit = {},
    onPinAction: (PinAction) -> Unit = {},
    onAlbumAction: (MediaAction) -> Unit = {},
    onSongAction: (Song, MediaAction) -> Unit = { _, _ -> },
    onSongSwipe: (Song, QueuePlacement) -> Unit = { _, _ -> },
    onSelectionAction: (List<Song>, MediaAction) -> Unit = { _, _ -> },
    onOfflineModeSettingClick: () -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val selection = rememberTrackSelectionState()

    BoxWithConstraints(modifier.fillMaxSize()) {
        val margin = screenMargin(maxWidth)
        when (state) {
            AlbumUiState.Loading -> DetailLoadingSkeleton(onBackClick)

            AlbumUiState.Error -> DetailStateLayout(onBackClick) {
                ErrorState(
                    title = stringResource(R.string.feature_album_error_title),
                    message = stringResource(R.string.feature_album_error_message),
                    onRetryClick = onRetry,
                )
            }

            AlbumUiState.NotFound -> DetailStateLayout(onBackClick) {
                EmptyState(
                    icon = SegueIcons.Disc3,
                    title = stringResource(R.string.feature_album_not_found_title),
                    message = stringResource(R.string.feature_album_not_found_message),
                )
            }

            is AlbumUiState.Success -> AlbumContent(
                state = state,
                selection = selection,
                margin = margin,
                onBackClick = onBackClick,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onArtistAlbumsClick = onArtistAlbumsClick,
                onGenreClick = onGenreClick,
                onPlay = onPlay,
                onHeroPlay = onHeroPlay,
                onShuffleAlbums = onShuffleAlbums,
                onToggleStar = onToggleStar,
                onRatingChange = onRatingChange,
                onRetry = onRetry,
                onOfflineModeSettingClick = onOfflineModeSettingClick,
                onDownload = onDownload,
                onPinAction = onPinAction,
                onAlbumAction = onAlbumAction,
                onSongAction = onSongAction,
                onSongSwipe = onSongSwipe,
                onSelectionAction = onSelectionAction,
            )
        }
        SegueSnackbarHost(
            snackbarHostState,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (selection.isActive) FloatingSelectionToolbarInset else SegueSpacing.none),
        )
    }

    val message = (state as? AlbumUiState.Success)?.message
    val messageText = message?.let {
        stringResource(
            when (it) {
                is AlbumMessage.ActionFailed -> it.failure.text
                AlbumMessage.RatingFailed -> R.string.feature_album_rating_failed
            },
        )
    }
    val currentOnMessageDismiss by rememberUpdatedState(onMessageDismiss)
    LaunchedEffect(message) {
        if (messageText != null) {
            snackbarHostState.showSnackbar(messageText)
            currentOnMessageDismiss()
        }
    }
}

@Suppress("LongParameterList", "LongMethod")
@Composable
private fun AlbumContent(
    state: AlbumUiState.Success,
    selection: TrackSelectionState,
    margin: Dp,
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onArtistAlbumsClick: (artistId: String) -> Unit,
    onGenreClick: (String) -> Unit,
    onPlay: (startIndex: Int, shuffle: Boolean) -> Unit,
    onHeroPlay: () -> Unit,
    onShuffleAlbums: (ShuffleAlbumsOption) -> Unit,
    onToggleStar: () -> Unit,
    onRatingChange: (Int) -> Unit,
    onRetry: () -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    onDownload: () -> Unit,
    onPinAction: (PinAction) -> Unit,
    onAlbumAction: (MediaAction) -> Unit,
    onSongAction: (Song, MediaAction) -> Unit,
    onSongSwipe: (Song, QueuePlacement) -> Unit,
    onSelectionAction: (List<Song>, MediaAction) -> Unit,
) {
    val album = state.album
    var albumMenuOpen by rememberSaveable { mutableStateOf(false) }
    var downloadMenuOpen by rememberSaveable { mutableStateOf(false) }
    var shuffleSheetOpen by rememberSaveable { mutableStateOf(false) }
    var menuSongId by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val asTable = showsTrackTable()
    val tracks = remember(state.songs, state.availability) {
        state.songs.mapIndexed { index, song ->
            SelectableTrack(trackKey(index, song), song, state.availability.isAvailable(song))
        }.toImmutableList()
    }

    HeroDetailLayout(
        hero = HeroHeaderState(
            overline = stringResource(R.string.feature_album_overline),
            title = album.name,
            subtitle = album.artist,
            metadata = heroMetadata(album.year, state.trackCount, state.durationSeconds),
            coverArtId = album.coverArtId,
            tint = rememberHeroTint(album.coverArtId),
        ),
        listState = listState,
        listModifier = Modifier.dragToSelectTracks(selection, listState, tracks),
        extraBottomPadding = if (selection.isActive) FloatingSelectionToolbarInset else SegueSpacing.none,
        overlay = {
            if (asTable) PinnedTrackTableHeader(listState, headerKey = COLUMNS_KEY, rowContentType = TRACK_TYPE)
            TrackSelectionOverlay(
                selection = selection,
                tracks = tracks,
                onAction = { picked, action -> onSelectionAction(picked.map { it.song }, action) },
                onOpenSongMenu = { menuSongId = it.song.id },
            )
        },
        onBackClick = onBackClick,
        onPlayClick = onHeroPlay,
        isPlaying = state.heroPlayback == HeroPlayback.Playing,
        onMoreClick = { albumMenuOpen = true },
        isSelecting = selection.isActive,
        onSubtitleClick = album.artistId?.let { id -> { onArtistClick(id) } },
        heroActions = {
            ShuffleButton(
                onClick = { onPlay(0, true) },
                onLongClick = if (state.shuffleOptions.isEmpty()) null else ({ shuffleSheetOpen = true }),
            )
            // Play next and Add to queue are the ⋮ menu's, so they confirm the same way.
            HeroPills(
                onPlay = onHeroPlay,
                onPlayNext = { onAlbumAction(MediaAction.PlayNext) },
                onAddToQueue = { onAlbumAction(MediaAction.AddToQueue) },
                isPlaying = state.heroPlayback == HeroPlayback.Playing,
            )
            DownloadButton(
                status = state.download,
                onClick = { if (state.download == null) onDownload() else downloadMenuOpen = true },
            )
        },
        heroSecondaryActions = {
            HeroRatingUnderPills(rating = album.userRating ?: 0, onRatingChange = onRatingChange) {
                SegueIconButton(
                    icon = if (album.isStarred) SegueIcons.HeartFilled else SegueIcons.Heart,
                    contentDescription = stringResource(
                        if (album.isStarred) R.string.feature_album_unfavorite else R.string.feature_album_favorite,
                    ),
                    onClick = onToggleStar,
                    tint = if (album.isStarred) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        },
    ) {
        if (album.genres.isNotEmpty() || state.offlineStatus != OfflineStatus.Online) {
            item(key = "details", contentType = "details") {
                AlbumDetailsRow(
                    genres = album.genres,
                    offlineStatus = state.offlineStatus,
                    margin = margin,
                    onGenreClick = onGenreClick,
                    onRetry = onRetry,
                    onOpenOfflineModeSetting = onOfflineModeSettingClick,
                )
            }
        }
        trackItems(
            state = state,
            selection = selection,
            asTable = asTable,
            margin = margin,
            onPlay = { onPlay(it, false) },
            onMoreClick = { menuSongId = it.id },
            onSongAction = onSongAction,
            onSongSwipe = onSongSwipe,
        )
        album.year?.takeIf { it > 0 }?.let { year ->
            item(key = "footer", contentType = "footer") { AlbumFooter(year, margin) }
        }
        if (state.moreByArtist.isNotEmpty()) {
            item(key = "moreBy", contentType = "carousel") {
                val cards = remember(state.moreByArtist) {
                    state.moreByArtist.map { it.toCardState(it.year?.toString().orEmpty()) }.toImmutableList()
                }
                AlbumCarouselSection(
                    title = stringResource(R.string.feature_album_more_by, album.artist.orEmpty()),
                    albums = cards,
                    onAlbumClick = { onAlbumClick(it.id) },
                    modifier = Modifier.padding(top = SegueSpacing.sectionGap, bottom = SegueSpacing.lg),
                    onSeeAllClick = album.artistId?.let { id -> { onArtistAlbumsClick(id) } },
                    horizontalPadding = margin,
                )
            }
        }
    }

    if (albumMenuOpen) {
        MediaContextMenu(
            header = album.toMenuHeader(),
            actions = MediaActions.album(
                isStarred = album.isStarred,
                hasArtist = album.artistId != null,
                isDownloaded = state.download != null,
            ),
            onAction = onAlbumAction,
            onDismissRequest = { albumMenuOpen = false },
        )
    }
    if (downloadMenuOpen) {
        state.download?.let { status ->
            DownloadSheet(
                header = album.toMenuHeader(),
                status = status,
                onAction = onPinAction,
                onDismissRequest = { downloadMenuOpen = false },
            )
        }
    }
    if (shuffleSheetOpen) {
        ShuffleAlbumsSheet(
            album = album,
            options = state.shuffleOptions,
            onOptionClick = onShuffleAlbums,
            onDismissRequest = { shuffleSheetOpen = false },
        )
    }
    val menuIndex = if (menuSongId == null) -1 else state.songs.indexOfFirst { it.id == menuSongId }
    state.songs.getOrNull(menuIndex)?.let { song ->
        MediaContextMenu(
            header = song.toMenuHeader(),
            actions = MediaActions.song(
                isStarred = song.isStarred,
                hasAlbum = false,
                hasArtist = song.artistId != null,
            ),
            // Play is a tap on the row: the album from this song, not the song alone.
            onAction = { if (it == MediaAction.Play) onPlay(menuIndex, false) else onSongAction(song, it) },
            onDismissRequest = { menuSongId = null },
        )
    }
}

/** A track row's key in the list, which names it in the selection too: [index] is its place in the album. */
private fun trackKey(index: Int, song: Song) = "track-$index-${song.id}"

/** The tracks under their disc headers: rows on the side [margin], or with [asTable] a table (DESIGN.md §5.2). */
@Suppress("LongParameterList")
private fun LazyListScope.trackItems(
    state: AlbumUiState.Success,
    selection: TrackSelectionState,
    asTable: Boolean,
    margin: Dp,
    onPlay: (Int) -> Unit,
    onMoreClick: (Song) -> Unit,
    onSongAction: (Song, MediaAction) -> Unit,
    onSongSwipe: (Song, QueuePlacement) -> Unit,
) {
    if (asTable) item(key = COLUMNS_KEY, contentType = COLUMNS_KEY) { TrackTableHeader() }
    state.discs.forEach { disc ->
        if (state.showDiscHeaders) {
            item(key = "disc-${disc.number}", contentType = "discHeader") {
                DiscHeader(number = disc.number, title = disc.title, margin = margin)
            }
        }
        items(items = disc.tracks, key = { trackKey(it.index, it.song) }, contentType = { TRACK_TYPE }) { entry ->
            val key = trackKey(entry.index, entry.song)
            val row = remember(entry.song, state.availability, state.currentSong) { state.trackRow(entry.song) }
            // Swipes queue the song; while selecting, rows only pick.
            TrackSwipeBox(
                onPlayNext = { onSongSwipe(entry.song, QueuePlacement.Next) },
                onAddToQueue = { onSongSwipe(entry.song, QueuePlacement.End) },
                modifier = Modifier.padding(horizontal = if (asTable) SegueSpacing.none else extraScreenMargin(margin)),
                enabled = row.isAvailable && !selection.isActive,
            ) {
                val onClick = { if (selection.isActive) selection.toggle(key) else onPlay(entry.index) }
                val onLongClick = { selection.longPress(entry.index, key) }
                if (asTable) {
                    val starred = entry.song.isStarred
                    TrackTableRow(
                        state = row,
                        isFavorite = starred,
                        onClick = onClick,
                        onFavoriteClick = {
                            onSongAction(entry.song, if (starred) MediaAction.Unfavorite else MediaAction.Favorite)
                        },
                        onMoreClick = { onMoreClick(entry.song) },
                        onLongClick = onLongClick,
                        selection = selection.stateOf(key),
                        onLongClickLabel = stringResource(DesignR.string.ds_select),
                    )
                } else {
                    TrackRow(
                        state = row,
                        onClick = onClick,
                        leading = TrackRowLeading.Number,
                        onLongClick = onLongClick,
                        onMoreClick = if (selection.isActive) null else ({ onMoreClick(entry.song) }),
                        selection = selection.stateOf(key),
                        onLongClickLabel = stringResource(DesignR.string.ds_select),
                    )
                }
            }
        }
    }
}

/** "2019 · 12 songs · 48 min", or "1 h 12 min" from an hour on. */
@Composable
private fun heroMetadata(year: Int?, trackCount: Int, durationSeconds: Long): String {
    val minutes = ((durationSeconds + SECONDS_PER_MINUTE / 2) / SECONDS_PER_MINUTE).toInt()
    val hours = minutes / MINUTES_PER_HOUR
    return listOfNotNull(
        year?.takeIf { it > 0 }?.toString(),
        pluralStringResource(R.plurals.feature_album_tracks, trackCount, trackCount),
        if (hours > 0) {
            stringResource(R.string.feature_album_hours_minutes, hours, minutes % MINUTES_PER_HOUR)
        } else {
            pluralStringResource(R.plurals.feature_album_minutes, minutes, minutes)
        },
    ).joinToString(" · ")
}

@Composable
private fun ShuffleButton(onClick: () -> Unit, onLongClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(SegueSizes.touchTarget)
            .clip(SegueShapes.full)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = stringResource(R.string.feature_album_shuffle_long_press),
                role = Role.Button,
                interactionSource = null,
                indication = ripple(),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = SegueIcons.Shuffle,
            contentDescription = stringResource(R.string.feature_album_shuffle),
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(SegueSizes.icon),
        )
    }
}

/**
 * What sits between the hero and the tracks: the genre pills and the offline chip, on one line when they
 * fit. It lines up with the hero's text: centered on compact width, at the start beside wide art.
 */
@Composable
private fun AlbumDetailsRow(
    genres: ImmutableList<String>,
    offlineStatus: OfflineStatus,
    margin: Dp,
    onGenreClick: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenOfflineModeSetting: () -> Unit,
) {
    val alignment = if (margin == SegueSpacing.screenMarginWide) Alignment.Start else Alignment.CenterHorizontally
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = margin),
        horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm, alignment),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        genres.forEach { genre -> Pill(label = genre, onClick = { onGenreClick(genre) }) }
        OfflineStatusChip(
            status = offlineStatus,
            onRetry = onRetry,
            onOpenOfflineModeSetting = onOpenOfflineModeSetting,
        )
    }
}

@Composable
private fun DiscHeader(number: Int, title: String?, margin: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(DISC_HEADER_HEIGHT)
            .padding(horizontal = margin),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = if (title == null) {
                stringResource(R.string.feature_album_disc, number)
            } else {
                stringResource(R.string.feature_album_disc_titled, number, title)
            },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
    }
}

/** "Released 2019" (the server gives the year, not the full date). The hero has the count and length. */
@Composable
private fun AlbumFooter(year: Int, margin: Dp) {
    Text(
        text = stringResource(R.string.feature_album_released, year),
        style = MaterialTheme.typography.bodySmall.tabularNumbers(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = margin, vertical = SegueSpacing.lg),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShuffleAlbumsSheet(
    album: Album,
    options: ImmutableList<ShuffleAlbumsOption>,
    onOptionClick: (ShuffleAlbumsOption) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val labels = options.map { option ->
        when (option) {
            is ShuffleAlbumsOption.ByArtist -> stringResource(
                R.string.feature_album_shuffle_by_artist,
                option.artistName,
            )

            is ShuffleAlbumsOption.ByGenre -> stringResource(R.string.feature_album_shuffle_by_genre, option.genre)
        }
    }
    val items = remember(options, labels) {
        options.mapIndexed { index, _ ->
            ContextMenuItem(id = index.toString(), label = labels[index], icon = SegueIcons.ShuffleAlbums)
        }.toImmutableList()
    }
    ContextMenuSheet(
        header = ContextMenuHeader(
            title = stringResource(R.string.feature_album_shuffle_albums_title),
            subtitle = album.name,
            coverArtId = album.coverArtId,
        ),
        items = items,
        onItemClick = { item ->
            onOptionClick(options[item.id.toInt()])
            onDismissRequest()
        },
        onDismissRequest = onDismissRequest,
    )
}

private const val SECONDS_PER_MINUTE = 60L
private const val MINUTES_PER_HOUR = 60
private const val COLUMNS_KEY = "columns"
private const val TRACK_TYPE = "track"
private val DISC_HEADER_HEIGHT = SegueSizes.touchTarget - SegueSpacing.sm

internal val PreviewAlbumState = run {
    val album = Album(
        id = "al-1",
        name = "In Rainbows",
        artist = "Radiohead",
        artistId = "ar-1",
        artists = persistentListOf(),
        coverArtId = null,
        songCount = 5,
        durationSeconds = 1290,
        year = 2007,
        genre = "Alternative",
        createdAt = null,
        starredAt = 1L,
        userRating = 4,
        playCount = null,
        playedAt = null,
        isCompilation = false,
        discTitles = persistentListOf(DiscTitle(2, "Bonus")),
        musicBrainzId = null,
        explicitStatus = ExplicitStatus.None,
    )
    val titles = listOf("15 Step", "Bodysnatchers", "Nude", "MK 1", "Down Is the New Up")
    val songs = titles.mapIndexed { index, title ->
        Song(
            id = "s$index",
            title = title,
            albumId = album.id,
            album = album.name,
            artist = "Radiohead",
            artistId = "ar-1",
            track = if (index < 3) index + 1 else index - 2,
            discNumber = if (index < 3) 1 else 2,
            durationSeconds = 240 + index * 13,
        )
    }.toImmutableList()
    AlbumUiState.Success(
        album = album,
        songs = songs,
        discs = groupDiscs(album, songs),
        moreByArtist = persistentListOf(
            album.copy(id = "al-2", name = "OK Computer", year = 1997),
            album.copy(id = "al-3", name = "Kid A", year = 2000),
        ),
    )
}

@PreviewSegueThemes
@Composable
private fun AlbumScreenPreview() {
    SeguePreview {
        AlbumScreen(
            state = PreviewAlbumState,
            onBackClick = {},
            onAlbumClick = {},
            onArtistClick = {},
            onGenreClick = {},
            onPlay = { _, _ -> },
            onHeroPlay = {},
            onShuffleAlbums = {},
            onToggleStar = {},
            onRatingChange = {},
            onRetry = {},
            onMessageDismiss = {},
        )
    }
}

@PreviewSegueThemes
@Composable
private fun AlbumScreenErrorPreview() {
    SeguePreview {
        AlbumScreen(
            state = AlbumUiState.Error,
            onBackClick = {},
            onAlbumClick = {},
            onArtistClick = {},
            onGenreClick = {},
            onPlay = { _, _ -> },
            onHeroPlay = {},
            onShuffleAlbums = {},
            onToggleStar = {},
            onRatingChange = {},
            onRetry = {},
            onMessageDismiss = {},
        )
    }
}
