package com.quantumff.segue.feature.artist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.designsystem.R as DesignR
import com.quantumff.segue.core.designsystem.art.rememberHeroTint
import com.quantumff.segue.core.designsystem.component.AlbumCarouselSection
import com.quantumff.segue.core.designsystem.component.ArtistCard
import com.quantumff.segue.core.designsystem.component.DetailLoadingSkeleton
import com.quantumff.segue.core.designsystem.component.DetailStateLayout
import com.quantumff.segue.core.designsystem.component.DownloadButton
import com.quantumff.segue.core.designsystem.component.DownloadSheet
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.ErrorState
import com.quantumff.segue.core.designsystem.component.FloatingSelectionToolbarInset
import com.quantumff.segue.core.designsystem.component.HeroButtonsUnderPills
import com.quantumff.segue.core.designsystem.component.HeroDetailLayout
import com.quantumff.segue.core.designsystem.component.HeroHeaderState
import com.quantumff.segue.core.designsystem.component.HeroPills
import com.quantumff.segue.core.designsystem.component.HorizontalCarousel
import com.quantumff.segue.core.designsystem.component.LiftShellSnackbars
import com.quantumff.segue.core.designsystem.component.MediaContextMenu
import com.quantumff.segue.core.designsystem.component.OfflineStatusChip
import com.quantumff.segue.core.designsystem.component.SectionHeader
import com.quantumff.segue.core.designsystem.component.SegueIconButton
import com.quantumff.segue.core.designsystem.component.SegueSnackbarHost
import com.quantumff.segue.core.designsystem.component.SelectableTrack
import com.quantumff.segue.core.designsystem.component.TrackRow
import com.quantumff.segue.core.designsystem.component.TrackRowLeading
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
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.Album
import com.quantumff.segue.core.model.AlbumOrder
import com.quantumff.segue.core.model.Artist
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

/** Stateful artist detail: binds [ArtistViewModel] to [ArtistScreen]. */
@Composable
fun ArtistDetailRoute(
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ArtistViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val menuHost = remember(onAlbumClick, onArtistClick, onAddToPlaylist) {
        MediaActionHost(onAlbumClick = onAlbumClick, onArtistClick = onArtistClick, onAddToPlaylist = onAddToPlaylist)
    }
    ArtistScreen(
        state = state,
        onBackClick = onBackClick,
        onAlbumClick = onAlbumClick,
        onArtistClick = onArtistClick,
        onPlay = viewModel::play,
        onHeroPlay = viewModel::onHeroPlay,
        onPlayTopSong = viewModel::playTopSong,
        onShuffleAlbums = viewModel::shuffleAlbums,
        onPlayAlbums = viewModel::playAlbums,
        onInstantMix = viewModel::startInstantMix,
        onToggleStar = viewModel::toggleArtistStar,
        onRetry = viewModel::retry,
        onMessageDismiss = viewModel::onMessageDismiss,
        modifier = modifier,
        onOfflineModeSettingClick = onOfflineModeSettingClick,
        onDownload = viewModel::download,
        onPinAction = viewModel::onPinAction,
        onArtistAction = { viewModel.onArtistAction(it, menuHost) },
        onSongAction = { song, action -> viewModel.onSongAction(song, action, menuHost) },
        onSongSwipe = viewModel::onSongSwipe,
        onSelectionAction = { songs, action -> viewModel.onSelectionAction(songs, action, menuHost) },
    )
}

/**
 * Artist detail (DESIGN.md §4.4): circular-art hero, actions, then top songs, albums, appears on,
 * similar artists and the biography. A long-press on a top song starts multi-select, whose actions are
 * [onSelectionAction]. The ⋮ also plays or queues the artist's albums ([onPlayAlbums]), in the order the page
 * lists them. The offline chip retries through [onRetry], or in Offline mode
 * opens the setting through [onOfflineModeSettingClick].
 */
@Suppress("LongParameterList")
@Composable
fun ArtistScreen(
    state: ArtistUiState,
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlay: (shuffle: Boolean) -> Unit,
    onHeroPlay: () -> Unit,
    onPlayTopSong: (index: Int) -> Unit,
    onShuffleAlbums: () -> Unit,
    onInstantMix: () -> Unit,
    onToggleStar: () -> Unit,
    onRetry: () -> Unit,
    onMessageDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onPlayAlbums: (AlbumOrder, QueuePlacement) -> Unit = { _, _ -> },
    onDownload: () -> Unit = {},
    onPinAction: (PinAction) -> Unit = {},
    onArtistAction: (MediaAction) -> Unit = {},
    onSongAction: (Song, MediaAction) -> Unit = { _, _ -> },
    onSongSwipe: (Song, QueuePlacement) -> Unit = { _, _ -> },
    onSelectionAction: (List<Song>, MediaAction) -> Unit = { _, _ -> },
    onOfflineModeSettingClick: () -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val selection = rememberTrackSelectionState()
    // The selection's toolbar floats over the end of the page.
    val bottomInset = if (selection.isActive) FloatingSelectionToolbarInset else SegueSpacing.none
    BoxWithConstraints(modifier.fillMaxSize()) {
        val margin = screenMargin(maxWidth)
        when (state) {
            ArtistUiState.Loading -> DetailLoadingSkeleton(onBackClick)

            ArtistUiState.Error -> DetailStateLayout(onBackClick) {
                ErrorState(
                    title = stringResource(R.string.feature_artist_error_title),
                    message = stringResource(R.string.feature_artist_error_message),
                    onRetryClick = onRetry,
                )
            }

            ArtistUiState.NotFound -> DetailStateLayout(onBackClick) {
                EmptyState(
                    icon = SegueIcons.Artist,
                    title = stringResource(R.string.feature_artist_not_found_title),
                    message = stringResource(R.string.feature_artist_not_found_message),
                )
            }

            is ArtistUiState.Success -> ArtistContent(
                state = state,
                selection = selection,
                bottomInset = bottomInset,
                margin = margin,
                onBackClick = onBackClick,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onPlay = onPlay,
                onHeroPlay = onHeroPlay,
                onPlayTopSong = onPlayTopSong,
                onShuffleAlbums = onShuffleAlbums,
                onPlayAlbums = onPlayAlbums,
                onInstantMix = onInstantMix,
                onToggleStar = onToggleStar,
                onRetry = onRetry,
                onOfflineModeSettingClick = onOfflineModeSettingClick,
                onDownload = onDownload,
                onPinAction = onPinAction,
                onArtistAction = onArtistAction,
                onSongAction = onSongAction,
                onSongSwipe = onSongSwipe,
                onSelectionAction = onSelectionAction,
            )
        }
        // Above what floats there: this page's snackbars and the app's (queue, download and playback
        // feedback).
        LiftShellSnackbars(bottom = bottomInset)
        SegueSnackbarHost(
            snackbarHostState,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomInset),
        )
    }

    val message = (state as? ArtistUiState.Success)?.message
    val messageText = message?.let { stringResource(it.text) }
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
private fun ArtistContent(
    state: ArtistUiState.Success,
    selection: TrackSelectionState,
    bottomInset: Dp,
    margin: Dp,
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlay: (shuffle: Boolean) -> Unit,
    onHeroPlay: () -> Unit,
    onPlayTopSong: (index: Int) -> Unit,
    onShuffleAlbums: () -> Unit,
    onPlayAlbums: (AlbumOrder, QueuePlacement) -> Unit,
    onInstantMix: () -> Unit,
    onToggleStar: () -> Unit,
    onRetry: () -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    onDownload: () -> Unit,
    onPinAction: (PinAction) -> Unit,
    onArtistAction: (MediaAction) -> Unit,
    onSongAction: (Song, MediaAction) -> Unit,
    onSongSwipe: (Song, QueuePlacement) -> Unit,
    onSelectionAction: (List<Song>, MediaAction) -> Unit,
) {
    val artist = state.artist
    var artistMenuOpen by rememberSaveable { mutableStateOf(false) }
    var downloadMenuOpen by rememberSaveable { mutableStateOf(false) }
    var playAlbumsOpen by rememberSaveable { mutableStateOf(false) }
    var menuSongId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAllTopSongs by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val asTable = showsTrackTable()
    // All of them, shown or not: picks count and are queued even once "Show less" hides their rows.
    val tracks = remember(state.topSongs, state.availability) {
        state.topSongs.mapIndexed { index, song ->
            SelectableTrack(topSongKey(index, song), song, state.availability.isAvailable(song))
        }.toImmutableList()
    }

    HeroDetailLayout(
        listState = listState,
        listModifier = Modifier.dragToSelectTracks(selection, listState, tracks),
        extraBottomPadding = bottomInset,
        overlay = {
            TrackSelectionOverlay(
                selection = selection,
                tracks = tracks,
                onAction = { picked, action -> onSelectionAction(picked.map { it.song }, action) },
                onOpenSongMenu = { menuSongId = it.song.id },
            )
        },
        hero = HeroHeaderState(
            overline = stringResource(R.string.feature_artist_overline),
            title = artist.name,
            subtitle = null,
            metadata = listOf(
                pluralStringResource(R.plurals.feature_artist_albums, state.albumCount, state.albumCount),
                pluralStringResource(R.plurals.feature_artist_tracks, state.trackCount, state.trackCount),
            ).joinToString(" · "),
            coverArtId = artist.coverArtId,
            tint = rememberHeroTint(artist.coverArtId),
            circularArt = true,
        ),
        onBackClick = onBackClick,
        onPlayClick = onHeroPlay,
        isPlaying = state.heroPlayback == HeroPlayback.Playing,
        onMoreClick = { artistMenuOpen = true },
        heroActions = {
            // While a play resolves, the pills, Shuffle and Instant mix wait, and the tapped one spins.
            val idle = !state.isPreparingPlayback
            SegueIconButton(
                icon = SegueIcons.Shuffle,
                contentDescription = stringResource(R.string.feature_artist_shuffle),
                onClick = { onPlay(true) },
                enabled = idle,
                loading = state.preparing == PreparingPlayback.Shuffle,
            )
            HeroPills(
                onPlay = onHeroPlay,
                onPlayNext = { onArtistAction(MediaAction.PlayNext) },
                onAddToQueue = { onArtistAction(MediaAction.AddToQueue) },
                isPlaying = state.heroPlayback == HeroPlayback.Playing,
                enabled = idle,
                loading = state.preparing.pill,
            )
            SegueIconButton(
                icon = SegueIcons.Related,
                contentDescription = stringResource(R.string.feature_artist_instant_mix),
                onClick = onInstantMix,
                enabled = idle,
                loading = state.preparing == PreparingPlayback.InstantMix,
            )
        },
        heroSecondaryActions = {
            HeroButtonsUnderPills {
                SegueIconButton(
                    icon = SegueIcons.ShuffleAlbums,
                    contentDescription = stringResource(R.string.feature_artist_shuffle_albums),
                    onClick = onShuffleAlbums,
                )
                SegueIconButton(
                    icon = if (artist.isStarred) SegueIcons.HeartFilled else SegueIcons.Heart,
                    contentDescription = stringResource(
                        if (artist.isStarred) R.string.feature_artist_unfavorite else R.string.feature_artist_favorite,
                    ),
                    onClick = onToggleStar,
                    tint = if (artist.isStarred) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                DownloadButton(
                    status = state.download,
                    onClick = { if (state.download == null) onDownload() else downloadMenuOpen = true },
                )
            }
        },
    ) {
        if (state.offlineStatus != OfflineStatus.Online) {
            item(key = "status", contentType = "status") {
                Box(Modifier.padding(horizontal = margin, vertical = SegueSpacing.xs)) {
                    OfflineStatusChip(
                        status = state.offlineStatus,
                        onRetry = onRetry,
                        onOpenOfflineModeSetting = onOfflineModeSettingClick,
                    )
                }
            }
        }
        if (state.topSongs.isNotEmpty()) {
            item(key = "topSongsHeader", contentType = "sectionHeader") {
                SectionHeader(
                    title = stringResource(R.string.feature_artist_top_songs),
                    onSeeAllClick = if (!showAllTopSongs && state.topSongs.size > TOP_SONGS_PREVIEW) {
                        { showAllTopSongs = true }
                    } else {
                        null
                    },
                    horizontalPadding = margin,
                )
            }
            if (asTable) {
                item(key = "topSongsColumns", contentType = "columns") {
                    TrackTableHeader(leading = TrackRowLeading.Art, showAlbum = true)
                }
            }
            val shown = if (showAllTopSongs) state.topSongs else state.topSongs.take(TOP_SONGS_PREVIEW)
            itemsIndexed(shown, key = { index, song -> topSongKey(index, song) }, contentType = { _, _ -> "track" }) {
                    index,
                    song,
                ->
                val key = topSongKey(index, song)
                val row = remember(song, state.availability, state.currentSong) { state.trackRow(song) }
                // Swipes queue the song; while selecting, rows only pick.
                TrackSwipeBox(
                    onPlayNext = { onSongSwipe(song, QueuePlacement.Next) },
                    onAddToQueue = { onSongSwipe(song, QueuePlacement.End) },
                    modifier = Modifier.padding(
                        horizontal = if (asTable) SegueSpacing.none else extraScreenMargin(margin),
                    ),
                    enabled = row.isAvailable && !selection.isActive,
                ) {
                    val onClick = { if (selection.isActive) selection.toggle(key) else onPlayTopSong(index) }
                    val onLongClick = { selection.longPress(index, key) }
                    if (asTable) {
                        TrackTableRow(
                            state = row,
                            isFavorite = song.isStarred,
                            onClick = onClick,
                            onFavoriteClick = {
                                onSongAction(song, if (song.isStarred) MediaAction.Unfavorite else MediaAction.Favorite)
                            },
                            onMoreClick = { menuSongId = song.id },
                            leading = TrackRowLeading.Art,
                            showAlbum = true,
                            onLongClick = onLongClick,
                            selection = selection.stateOf(key),
                            onLongClickLabel = stringResource(DesignR.string.ds_select),
                        )
                    } else {
                        TrackRow(
                            state = row,
                            onClick = onClick,
                            onLongClick = onLongClick,
                            onMoreClick = if (selection.isActive) null else ({ menuSongId = song.id }),
                            selection = selection.stateOf(key),
                            onLongClickLabel = stringResource(DesignR.string.ds_select),
                        )
                    }
                }
            }
            if (showAllTopSongs) {
                item(key = "topSongsLess", contentType = "button") {
                    TextButton(
                        onClick = { showAllTopSongs = false },
                        modifier = Modifier.padding(horizontal = margin - TEXT_BUTTON_INSET),
                    ) { Text(stringResource(R.string.feature_artist_show_less)) }
                }
            }
        }
        // Grouped by release type (DESIGN.md §4.4), in the order Play albums queues them.
        albumSection("albums", R.string.feature_artist_section_albums, state.albums, margin, onAlbumClick)
        albumSection(
            "epsAndSingles",
            R.string.feature_artist_section_eps_and_singles,
            state.epsAndSingles,
            margin,
            onAlbumClick,
        )
        albumSection(
            "compilations",
            R.string.feature_artist_section_compilations,
            state.compilations,
            margin,
            onAlbumClick,
        )
        albumSection("appearsOn", R.string.feature_artist_section_appears_on, state.appearsOn, margin, onAlbumClick)
        if (state.similarArtists.isNotEmpty()) {
            item(key = "similar", contentType = "artistCarousel") {
                SimilarArtists(state.similarArtists, margin, onArtistClick)
            }
        }
        state.biography?.let { biography ->
            item(key = "about", contentType = "about") { About(biography, margin = margin) }
        }
    }

    if (artistMenuOpen) {
        ArtistMenu(
            artist = artist,
            isDownloaded = state.download != null,
            // Download does what the hero's button does: it pins the artist, or once pinned opens the
            // download sheet for the pin's status.
            onAction = { action ->
                when (action) {
                    MediaAction.Download -> onDownload()
                    MediaAction.RemoveDownload -> downloadMenuOpen = true
                    else -> onArtistAction(action)
                }
            },
            onPlayAlbumsClick = if (state.hasAlbums) ({ playAlbumsOpen = true }) else null,
            onDismissRequest = { artistMenuOpen = false },
        )
    }
    if (playAlbumsOpen) {
        PlayAlbumsSheet(
            artist = artist,
            onPlay = { onPlayAlbums(AlbumOrder.InOrder, it) },
            onDismissRequest = { playAlbumsOpen = false },
        )
    }
    if (downloadMenuOpen) {
        state.download?.let { status ->
            DownloadSheet(
                header = artist.toMenuHeader(),
                status = status,
                onAction = onPinAction,
                onDismissRequest = { downloadMenuOpen = false },
            )
        }
    }
    state.topSongs.firstOrNull { it.id == menuSongId }?.let { song ->
        MediaContextMenu(
            header = song.toMenuHeader(),
            actions = MediaActions.song(
                isStarred = song.isStarred,
                hasAlbum = song.albumId != null,
                hasArtist = song.artistId != null && song.artistId != artist.id,
            ),
            onAction = { onSongAction(song, it) },
            onDismissRequest = { menuSongId = null },
        )
    }
}

/** A top song row's key in the list, which names it in the selection too. */
private fun topSongKey(index: Int, song: Song) = "top-$index-${song.id}"

/** The pill that is fetching its songs, if it is one of them. */
private val PreparingPlayback.pill: QueuePlacement?
    get() = when (this) {
        PreparingPlayback.Play -> QueuePlacement.Replace
        PreparingPlayback.PlayNext -> QueuePlacement.Next
        PreparingPlayback.AddToQueue -> QueuePlacement.End
        PreparingPlayback.None, PreparingPlayback.Shuffle, PreparingPlayback.InstantMix -> null
    }

private fun androidx.compose.foundation.lazy.LazyListScope.albumSection(
    key: String,
    title: Int,
    albums: ImmutableList<Album>,
    margin: Dp,
    onAlbumClick: (String) -> Unit,
) {
    if (albums.isEmpty()) return
    item(key = key, contentType = "albumCarousel") {
        val cards = remember(albums) { albums.map { it.toCardState(it.year?.toString().orEmpty()) }.toImmutableList() }
        AlbumCarouselSection(
            title = stringResource(title),
            albums = cards,
            onAlbumClick = { onAlbumClick(it.id) },
            modifier = Modifier.padding(top = SegueSpacing.lg),
            horizontalPadding = margin,
        )
    }
}

@Composable
private fun SimilarArtists(artists: ImmutableList<Artist>, margin: Dp, onArtistClick: (String) -> Unit) {
    val cards = remember(artists) { artists.map { it.toCardState(subtitle = null) }.toImmutableList() }
    Column(Modifier.padding(top = SegueSpacing.lg)) {
        SectionHeader(title = stringResource(R.string.feature_artist_section_similar), horizontalPadding = margin)
        HorizontalCarousel(
            items = cards,
            key = { it.id },
            itemWidth = SegueSizes.artistCircle,
            contentType = "artistCard",
            horizontalPadding = margin,
        ) { card ->
            ArtistCard(
                state = card,
                onClick = { onArtistClick(card.id) },
                modifier = Modifier.width(SegueSizes.artistCircle),
            )
        }
    }
}

/**
 * The biography, [BIOGRAPHY_LINES] lines until expanded. "More" shows only when it runs longer than
 * that, and stays as "Less" once expanded.
 */
@Composable
internal fun About(biography: String, modifier: Modifier = Modifier, margin: Dp = SegueSpacing.screenMarginCompact) {
    var expanded by rememberSaveable(biography) { mutableStateOf(false) }
    var overflows by remember(biography) { mutableStateOf(false) }
    Column(modifier.padding(top = SegueSpacing.lg, bottom = SegueSpacing.lg)) {
        SectionHeader(title = stringResource(R.string.feature_artist_section_about), horizontalPadding = margin)
        Text(
            text = biography,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else BIOGRAPHY_LINES,
            overflow = TextOverflow.Ellipsis,
            // Measured while collapsed; expanded, the text never overflows, so keep the last answer.
            onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
            modifier = Modifier.padding(horizontal = margin),
        )
        if (expanded || overflows) {
            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.padding(horizontal = margin - TEXT_BUTTON_INSET),
            ) {
                Text(stringResource(if (expanded) R.string.feature_artist_less else R.string.feature_artist_more))
            }
        }
    }
}

private const val TOP_SONGS_PREVIEW = 5
private const val BIOGRAPHY_LINES = 3

/** A text button's own side padding, so its label lines up with the text above it. */
private val TEXT_BUTTON_INSET = SegueSpacing.md

internal val PreviewArtistState = run {
    val artist = Artist("ar-1", "Radiohead", albumCount = 9, coverArtId = null, starredAt = null, null, null)
    fun album(id: String, name: String, year: Int, artistId: String = "ar-1") = Album(
        id = id, name = name, artist = "Radiohead", artistId = artistId, artists = persistentListOf(),
        coverArtId = null, songCount = 10, durationSeconds = 2600, year = year, genre = null, createdAt = null,
        starredAt = null, userRating = null, playCount = null, playedAt = null, isCompilation = false,
        discTitles = persistentListOf(), musicBrainzId = null, explicitStatus = ExplicitStatus.None,
    )
    ArtistUiState.Success(
        artist = artist,
        albums = persistentListOf(album("a1", "In Rainbows", 2007), album("a2", "Kid A", 2000)),
        appearsOn = persistentListOf(album("a3", "Help!", 1995, artistId = "va")),
        topSongs = listOf("Creep", "Karma Police", "No Surprises", "Reckoner", "Everything in Its Right Place")
            .mapIndexed { index, title ->
                Song(
                    id = "s$index",
                    title = title,
                    albumId = "a1",
                    album = "OK Computer",
                    artist = "Radiohead",
                    artistId = "ar-1",
                    durationSeconds = 230 + index * 11,
                )
            }.toImmutableList(),
        similarArtists = persistentListOf(artist.copy(id = "ar-2", name = "Portishead")),
        biography = "Radiohead are an English rock band formed in Abingdon, Oxfordshire, in 1985.",
        trackCount = 30,
    )
}

@PreviewSegueThemes
@Composable
private fun ArtistScreenPreview() {
    SeguePreview {
        ArtistScreen(
            state = PreviewArtistState,
            onBackClick = {},
            onAlbumClick = {},
            onArtistClick = {},
            onPlay = {},
            onHeroPlay = {},
            onPlayTopSong = {},
            onShuffleAlbums = {},
            onInstantMix = {},
            onToggleStar = {},
            onRetry = {},
            onMessageDismiss = {},
        )
    }
}
