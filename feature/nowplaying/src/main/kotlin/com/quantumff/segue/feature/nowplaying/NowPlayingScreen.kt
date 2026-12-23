package com.quantumff.segue.feature.nowplaying

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.data.play.MediaActionHost
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.NowPlayingTopBar
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueBaseColors
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.util.fadeOutStops
import com.quantumff.segue.core.model.ArtistRef
import com.quantumff.segue.core.model.LyricsSize
import com.quantumff.segue.core.model.QueueSource
import com.quantumff.segue.core.model.RepeatMode
import com.quantumff.segue.feature.nowplaying.component.ArtPager
import com.quantumff.segue.feature.nowplaying.component.CompactTrackHeader
import com.quantumff.segue.feature.nowplaying.component.NowPlayingBackground
import com.quantumff.segue.feature.nowplaying.component.NowPlayingSeekbar
import com.quantumff.segue.feature.nowplaying.component.PanelBar
import com.quantumff.segue.feature.nowplaying.component.PanelHandle
import com.quantumff.segue.feature.nowplaying.component.SleepTimerChip
import com.quantumff.segue.feature.nowplaying.component.TITLE_LINE
import com.quantumff.segue.feature.nowplaying.component.TITLE_SIZE
import com.quantumff.segue.feature.nowplaying.component.TrackMetadata
import com.quantumff.segue.feature.nowplaying.component.TransportRow
import com.quantumff.segue.feature.nowplaying.component.label
import com.quantumff.segue.feature.nowplaying.component.playButtonSize
import com.quantumff.segue.feature.nowplaying.lyrics.LyricsContent
import com.quantumff.segue.feature.nowplaying.lyrics.LyricsPanel
import com.quantumff.segue.feature.nowplaying.related.RelatedActions
import com.quantumff.segue.feature.nowplaying.related.RelatedPanel
import com.quantumff.segue.feature.nowplaying.sheet.ClearQueueDialog
import com.quantumff.segue.feature.nowplaying.sheet.LoadQueueDialog
import com.quantumff.segue.feature.nowplaying.sheet.NowPlayingMenu
import com.quantumff.segue.feature.nowplaying.sheet.NowPlayingMenuAction
import com.quantumff.segue.feature.nowplaying.sheet.SaveQueueAsPlaylistDialog
import com.quantumff.segue.feature.nowplaying.sheet.SleepTimerSheet
import com.quantumff.segue.feature.nowplaying.sheet.SongMenu
import com.quantumff.segue.feature.nowplaying.sheet.SpeedSheet
import com.quantumff.segue.feature.nowplaying.sheet.isStarred
import com.quantumff.segue.feature.nowplaying.sheet.rememberOpenedSong
import kotlinx.collections.immutable.persistentListOf

/**
 * Now Playing (DESIGN.md §4.7).
 *
 * @param queueContent the Queue panel; the app fills it with the queue feature's content.
 * @param start the panel and menu shown when it opens.
 */
@Composable
internal fun NowPlayingScreen(
    onCollapse: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onGenreClick: (String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    queueContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    start: NowPlayingStart = NowPlayingStart.Default,
    dismiss: DismissMotion = remember { DismissMotion() },
    viewModel: NowPlayingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val position = viewModel.positionMillis.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val activeLyricLine = viewModel.activeLyricLine.collectAsStateWithLifecycle()
    val lyricsSize by viewModel.lyricsSize.collectAsStateWithLifecycle()
    val related by viewModel.related.collectAsStateWithLifecycle()
    val actions = remember(
        viewModel,
        onCollapse,
        onAlbumClick,
        onArtistClick,
        onPlaylistClick,
        onGenreClick,
        onAddToPlaylist,
    ) {
        val menuHost = MediaActionHost(onAlbumClick, onArtistClick, onAddToPlaylist)
        NowPlayingActions(
            onCollapse = onCollapse,
            onPlayPause = viewModel::togglePlayPause,
            onPrevious = viewModel::skipToPrevious,
            onNext = viewModel::skipToNext,
            onSkipTo = viewModel::skipTo,
            onSeek = viewModel::seekTo,
            onCycleRepeat = viewModel::cycleRepeatMode,
            onToggleFavorite = viewModel::toggleFavorite,
            onFavorite = viewModel::favoriteCurrent,
            onStartSleepTimer = viewModel::setSleepTimer,
            onCancelSleepTimer = viewModel::cancelSleepTimer,
            onSetSpeed = viewModel::setPlaybackSpeed,
            onExtendSleepTimer = viewModel::extendSleepTimer,
            onInstantMix = viewModel::startInstantMix,
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onSourceClick = { source ->
                when (source) {
                    is QueueSource.Album -> onAlbumClick(source.id)
                    is QueueSource.Playlist -> onPlaylistClick(source.id)
                    is QueueSource.Artist -> onArtistClick(source.id)
                    is QueueSource.Genre -> onGenreClick(source.name)
                    else -> Unit
                }
            },
            onAddToPlaylist = onAddToPlaylist,
            onVisiblePanelsChange = viewModel::setVisiblePanels,
            onRetryLyrics = { viewModel.retryLyrics() },
            onStepLyricsSize = viewModel::stepLyricsSize,
            onRetryRelated = { viewModel.retryRelated() },
            onPlayRelated = viewModel::playRelated,
            onSongAction = { song, action -> viewModel.onSongAction(song, action, menuHost) },
            onInfo = viewModel::showInfo,
            onQueue = viewModel::queue,
            onSaveQueueAsPlaylist = viewModel::saveQueueAsPlaylist,
            onSaveQueueToServer = viewModel::saveQueueToServer,
            onLoadQueueFromServer = viewModel::loadQueueFromServer,
            onConfirmQueueLoad = viewModel::confirmQueueLoad,
            onCancelQueueLoad = viewModel::cancelQueueLoad,
            onClearQueue = viewModel::clearQueue,
        )
    }
    NowPlayingScreen(
        state = state,
        positionMillis = { position.value },
        lyrics = lyrics,
        activeLyricLine = { activeLyricLine.value },
        related = related,
        actions = actions,
        queueContent = queueContent,
        modifier = modifier,
        start = start,
        lyricsSize = lyricsSize,
        dismiss = dismiss,
    )
}

/** Which sheet or dialog is open. */
private enum class NowPlayingSheet {
    Menu,

    /** The current song's context sheet. */
    Song,
    SleepTimer,
    Speed,
    SaveQueue,
    ClearQueue,
}

/**
 * Stateless Now Playing, laid out by [nowPlayingLayout]. Portrait phone: art, metadata and controls,
 * with Lyrics / Queue / Related panels replacing the art. Phone landscape: art | controls | the open
 * panel. Expanded width or a taller landscape window: art and controls on the left (45%), the panels
 * as tabs on the right. Tabletop posture: art above the hinge, controls below it, with panels
 * replacing the art. Drag down or back (predictive) collapses; swipe up opens Queue.
 *
 * @param start the panel and menu shown when it opens; later changes are ignored.
 * @param posture how the device is held; read from the window, which Now Playing fills.
 * @param dismiss how far a drag down or the back gesture has moved it.
 */
@Composable
internal fun NowPlayingScreen(
    state: NowPlayingUiState,
    positionMillis: () -> Long,
    lyrics: LyricsUiState,
    activeLyricLine: () -> Int,
    related: RelatedUiState,
    actions: NowPlayingActions,
    queueContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    start: NowPlayingStart = NowPlayingStart.Default,
    posture: Posture = currentPosture(),
    lyricsSize: LyricsSize = LyricsSize.Default,
    dismiss: DismissMotion = remember { DismissMotion() },
) {
    var openPanel by rememberSaveable { mutableStateOf(start.panel) }
    var sheet by rememberSaveable { mutableStateOf(if (start.openMenu) NowPlayingSheet.Menu else null) }
    val panelDrag = rememberPanelDrag(onClose = { openPanel = null })
    val seekDrag = remember { SeekDrag() }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val layout = nowPlayingLayout(WindowShape(width = maxWidth, height = maxHeight, posture = posture))
        val gestures = rememberDismissGestures(
            motion = dismiss,
            onDismiss = actions.onCollapse,
            onSwipeUp = { if (openPanel == null) openPanel = NowPlayingPanel.Queue },
            // A drag down over an open phone panel closes the panel, not the player.
            panelDrag = if (openPanel != null && layout.panelCoversArt) panelDrag else null,
        )
        val panels = remember(actions, lyrics, lyricsSize, activeLyricLine, related, queueContent) {
            PanelContent(lyrics, lyricsSize, activeLyricLine, related, actions, queueContent)
        }
        val onOpenPanelChange: (NowPlayingPanel?) -> Unit = remember { { openPanel = it } }
        val onMenuClick: () -> Unit = remember { { sheet = NowPlayingSheet.Menu } }
        // A song the library doesn't have, as in another device's queue, has only the player's menu.
        val songSheet = if (state.song != null) NowPlayingSheet.Song else NowPlayingSheet.Menu
        val onSongMenu: () -> Unit = remember(songSheet) { { sheet = songSheet } }
        val onSleepTimerClick: () -> Unit = remember { { sheet = NowPlayingSheet.SleepTimer } }
        val track = state.track
        // Rebuilt when the state or the open panel changes, not on position ticks: the position is a lambda.
        val parts = remember(state, track, positionMillis, actions, panels, openPanel) {
            track?.let {
                NowPlayingParts(
                    state,
                    it,
                    positionMillis,
                    actions,
                    panels,
                    openPanel,
                    onOpenPanelChange,
                    onMenuClick,
                    onSongMenu,
                    onSleepTimerClick,
                    seekDrag,
                )
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .then(gestures.modifier),
        ) {
            NowPlayingContent(
                parts = parts,
                coverArtId = track?.coverArtId,
                layout = layout,
                posture = posture,
                panelDrag = panelDrag,
                onCollapse = actions.onCollapse,
            )
        }
        gestures.predictiveBack()
        // Registered after the predictive collapse, so it wins while a panel is open.
        BackHandler(enabled = openPanel != null && !layout.panelAlwaysShown) { openPanel = null }
    }

    val current = state.track
    // Sheets and dialogs sit on ordinary surfaces, in the app's own colors like every other sheet.
    SegueBaseColors {
        when (sheet) {
            NowPlayingSheet.Menu -> if (current != null) {
                NowPlayingMenu(
                    track = current,
                    speed = state.speed,
                    sleepTimer = state.sleepTimer,
                    onAction = { action ->
                        when (action) {
                            NowPlayingMenuAction.SleepTimer -> sheet = NowPlayingSheet.SleepTimer

                            NowPlayingMenuAction.Speed -> sheet = NowPlayingSheet.Speed

                            NowPlayingMenuAction.InstantMix -> actions.onInstantMix()

                            NowPlayingMenuAction.AddToPlaylist -> actions.onAddToPlaylist(listOf(current.songId))

                            NowPlayingMenuAction.SaveQueueAsPlaylist -> sheet = NowPlayingSheet.SaveQueue

                            NowPlayingMenuAction.SaveQueueToServer -> actions.onSaveQueueToServer()

                            NowPlayingMenuAction.LoadQueueFromServer -> actions.onLoadQueueFromServer()

                            NowPlayingMenuAction.GoToAlbum -> current.albumId?.let(actions.onAlbumClick)

                            NowPlayingMenuAction.GoToArtist ->
                                current.artists.firstOrNull()?.let { actions.onArtistClick(it.id) }

                            NowPlayingMenuAction.Info -> actions.onInfo()

                            NowPlayingMenuAction.ClearQueue -> sheet = NowPlayingSheet.ClearQueue
                        }
                    },
                    onDismissRequest = { if (sheet == NowPlayingSheet.Menu) sheet = null },
                )
            }

            NowPlayingSheet.SleepTimer -> SleepTimerSheet(
                active = state.sleepTimer,
                onStart = actions.onStartSleepTimer,
                onCancel = actions.onCancelSleepTimer,
                onDismissRequest = { sheet = null },
                onExtend = actions.onExtendSleepTimer,
            )

            NowPlayingSheet.Speed -> SpeedSheet(
                speed = state.speed,
                onSelect = actions.onSetSpeed,
                onDismissRequest = { sheet = null },
            )

            NowPlayingSheet.Song -> rememberOpenedSong(state.song)?.let { song ->
                SongMenu(
                    song = song,
                    isStarred = isStarred(song, current),
                    isCurrent = true,
                    onAction = { actions.onSongAction(song, it) },
                    onDismissRequest = { sheet = null },
                )
            }

            NowPlayingSheet.SaveQueue -> SaveQueueAsPlaylistDialog(
                onConfirm = { name ->
                    sheet = null
                    actions.onSaveQueueAsPlaylist(name)
                },
                onDismiss = { sheet = null },
            )

            NowPlayingSheet.ClearQueue -> ClearQueueDialog(
                trackCount = state.queueSize,
                onConfirm = {
                    sheet = null
                    actions.onClearQueue()
                },
                onDismiss = { sheet = null },
            )

            null -> Unit
        }
        state.queueLoadOffer?.let { offer ->
            LoadQueueDialog(offer, onConfirm = actions.onConfirmQueueLoad, onDismiss = actions.onCancelQueueLoad)
        }
    }
}

/** The backdrop and the layout for this window, or [NothingPlaying] without [parts]. The shell draws the snackbar host over it. */
@Composable
private fun NowPlayingContent(
    parts: NowPlayingParts?,
    coverArtId: String?,
    layout: NowPlayingLayout,
    posture: Posture,
    panelDrag: PanelDrag,
    onCollapse: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        NowPlayingBackground(coverArtId = coverArtId, modifier = Modifier.fillMaxSize())
        PanelShade(shown = parts != null && layout.shownPanel(parts.openPanel) != null)
        TopShade()
        when {
            parts == null -> NothingPlaying(onCollapse = onCollapse)

            layout == NowPlayingLayout.TwoPane -> TwoPaneLayout(parts)

            layout == NowPlayingLayout.PhoneLandscape -> PhoneLandscapeLayout(parts)

            layout == NowPlayingLayout.Tabletop && posture is Posture.Tabletop -> TabletopLayout(
                parts,
                posture,
                panelDrag,
            )

            else -> PhoneLayout(parts, panelDrag)
        }
        if (parts != null) {
            val shown = layout.shownPanel(parts.openPanel)
            LaunchedEffect(shown) { parts.actions.onVisiblePanelsChange(setOfNotNull(shown)) }
        }
    }
}

/**
 * Darkens the backdrop while a panel is open, as its small text needs more contrast than the art's title.
 * The whole window, also where the panel takes only part of it: a shade of one side ends in a seam.
 */
@Composable
private fun PanelShade(shown: Boolean) {
    val alpha by animateFloatAsState(
        targetValue = if (shown) PANEL_SHADE_ALPHA else 0f,
        animationSpec = SegueMotion.medium(),
        label = "panelShade",
    )
    val shade = SegueTheme.colors.artShade
    Box(Modifier.fillMaxSize().drawBehind { drawRect(shade, alpha = alpha) })
}

/**
 * Shades the status bar and top bar, so the source line reads over bright art. It fades out over half
 * the window, too slowly to show where it ends.
 */
@Composable
private fun TopShade() {
    val shade = SegueTheme.colors.artShade.copy(alpha = SegueAlpha.NOW_PLAYING_TOP_BAR_SHADE)
    val statusBar = WindowInsets.statusBars
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val end = size.height * TOP_SHADE_END
            // Full behind the overline; the white name under it needs less.
            val hold = statusBar.getTop(this) + SegueSizes.topBar.toPx() / 2
            val brush = Brush.verticalGradient(*fadeOutStops(shade, from = (hold / end).coerceAtMost(1f)), endY = end)
            onDrawBehind { drawRect(brush, size = Size(size.width, end)) }
        },
    )
}

/** The time the seekbar is being dragged to, in millis, for the art to show; null at rest. */
@Stable
private class SeekDrag {
    var target: Long? by mutableStateOf(null)
}

/**
 * What every Now Playing layout arranges: the playing [track] with its state and controls, the panels,
 * and which panel is open. It's rebuilt when one of them changes; the position is read through
 * [positionMillis], so a position tick doesn't rebuild it or recompose the layouts.
 */
@Immutable
private class NowPlayingParts(
    val state: NowPlayingUiState,
    val track: NowPlayingTrack,
    val positionMillis: () -> Long,
    val actions: NowPlayingActions,
    val panels: PanelContent,
    val openPanel: NowPlayingPanel?,
    val onOpenPanelChange: (NowPlayingPanel?) -> Unit,
    val onMenuClick: () -> Unit,
    val onSongMenu: () -> Unit,
    val onSleepTimerClick: () -> Unit,
    val seekDrag: SeekDrag,
)

/** The three panels' bodies, drawn with light content over the art backdrop. */
private class PanelContent(
    val lyrics: LyricsUiState,
    val lyricsSize: LyricsSize,
    val activeLyricLine: () -> Int,
    val related: RelatedUiState,
    val actions: NowPlayingActions,
    val queueContent: @Composable () -> Unit,
) {
    private val relatedActions = RelatedActions(
        onPlay = actions.onPlayRelated,
        onQueue = actions.onQueue,
        onSongAction = actions.onSongAction,
        onRetry = actions.onRetryRelated,
    )

    @Composable
    fun Panel(panel: NowPlayingPanel, modifier: Modifier = Modifier) {
        OnArtContent {
            when (panel) {
                NowPlayingPanel.Lyrics -> LyricsPanel(
                    state = lyrics,
                    activeLine = activeLyricLine,
                    onSeek = actions.onSeek,
                    onRetry = actions.onRetryLyrics,
                    size = lyricsSize,
                    onStepSize = actions.onStepLyricsSize,
                    modifier = modifier,
                )

                NowPlayingPanel.Queue -> Box(modifier.fillMaxSize().fadeBottomEdge()) { queueContent() }

                NowPlayingPanel.Related -> RelatedPanel(
                    state = related,
                    actions = relatedActions,
                    modifier = modifier.fadeBottomEdge(),
                )
            }
        }
    }
}

/**
 * Panels sit on the dark art backdrop: their `onSurface` text and icons turn light in every theme, and
 * their containers (the lyrics Sync chip, the Continue-from-device banner, a dragged queue row) are the
 * theme's art containers, dark and opaque, so that light content stays readable and nothing under a
 * floating chip or row shows through.
 */
@Composable
private fun OnArtContent(content: @Composable () -> Unit) {
    val colors = SegueTheme.colors
    val containers = colors.artContainers
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            onSurface = colors.onArt,
            onSurfaceVariant = colors.onArtMuted,
            onBackground = colors.onArt,
            // Behind a queue row that is being swiped.
            background = containers.surfaceContainerLowest,
            surfaceContainerLowest = containers.surfaceContainerLowest,
            surfaceContainerLow = containers.surfaceContainerLow,
            surfaceContainer = containers.surfaceContainer,
            surfaceContainerHigh = containers.surfaceContainerHigh,
            surfaceContainerHighest = containers.surfaceContainerHighest,
            // Tonal buttons (Retry): a light veil instead of the accent tint.
            secondaryContainer = colors.onArt.copy(alpha = TONAL_ON_ART_ALPHA),
            onSecondaryContainer = colors.onArt,
            // The current queue row's title and progress line keep the accent's hue, lightened to hold
            // contrast on every backdrop, which makes a button filled with it take dark content.
            primary = MaterialTheme.colorScheme.primary.readableOnArt(),
            onPrimary = Color.Black,
            primaryContainer = colors.onArt.copy(alpha = TONAL_ON_ART_ALPHA),
            onPrimaryContainer = colors.onArt,
            outline = colors.onArt.copy(alpha = OUTLINE_ON_ART_ALPHA),
        ),
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        content = content,
    )
}

/**
 * Fades rows out over the panel's bottom edge, where nothing but the backdrop separates it from the controls.
 * The lists end in as much padding, so their last row is never faded.
 */
private fun Modifier.fadeBottomEdge(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val fade = SegueSpacing.xl.toPx()
        val mask = Brush.verticalGradient(
            *fadeOutStops(Color.Black, from = 0f),
            startY = size.height - fade,
            endY = size.height,
        )
        onDrawWithContent {
            drawContent()
            drawRect(mask, blendMode = BlendMode.DstIn)
        }
    }

/** This accent mixed with white until it reads on the dark backdrop. */
private fun Color.readableOnArt(): Color {
    var color = this
    while (color.luminance() < MIN_ON_ART_LUMINANCE) color = lerp(color, Color.White, LIGHTEN_STEP)
    return color
}

/** Like Symfonium's, stacked: the art, its title, the seekbar, the transport and the panel buttons. */
@Composable
private fun PhoneLayout(parts: NowPlayingParts, panelDrag: PanelDrag) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        val content = maxHeight - WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val compact = content < COMPACT_MAX_HEIGHT
        // The height the art shares with the gaps.
        val stackedRoom = content - SegueSizes.topBar - controlsHeight(compact, stacked = true)
        val stackedArt = if (isLargeText()) stackedPortraitArt(maxWidth, stackedRoom) else null
        val room = if (stackedArt != null) stackedRoom else content - SegueSizes.topBar - controlsHeight(compact)
        val art = stackedArt ?: portraitArt(maxWidth, room)
        val spare = room - art - SegueSpacing.xl
        val gaps = playerGaps(spare, compact, over = parts.openPanel != null).animated()
        PhoneColumn(parts, panelDrag, gaps, compact, art, stacked = stackedArt != null)
    }
}

@Composable
private fun PhoneColumn(
    parts: NowPlayingParts,
    panelDrag: PanelDrag,
    gaps: PlayerGaps,
    compact: Boolean,
    art: Dp,
    stacked: Boolean,
) {
    // The controls stay as wide as the art, with its 24 margins.
    val contentWidth = max(art + SegueSpacing.xl * 2, CONTENT_WIDTH)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        parts.TopBar()
        parts.ArtOrPanel(
            panelDrag = panelDrag,
            panelHeader = {
                PanelHeader(parts, compact)
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                parts.Art(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    maxSide = max(art, SegueSizes.nowPlayingArtMax),
                )
                parts.Metadata(contentWidth, stacked)
            }
        }
        parts.Controls(gaps, compact, contentWidth)
        parts.BottomRow(contentWidth)
    }
}

/**
 * What stands over the open panel and leads back to the art: the current track, or a drag handle over the
 * queue, whose own rows show that track. It stays as it was while the panel closes.
 */
@Composable
private fun PanelHeader(parts: NowPlayingParts, compact: Boolean) {
    var shown by remember { mutableStateOf(parts.openPanel) }
    if (parts.openPanel != null) shown = parts.openPanel
    val onClick = { parts.onOpenPanelChange(null) }
    AnimatedContent(
        targetState = shown == NowPlayingPanel.Queue,
        transitionSpec = {
            fadeIn(SegueMotion.medium()) togetherWith fadeOut(SegueMotion.medium()) using
                SizeTransform(clip = false) { _, _ -> SegueMotion.medium() }
        },
        label = "panelHeader",
        // The handle's target reaches over the queue's own header.
        modifier = Modifier.zIndex(1f),
    ) { isQueue ->
        if (isQueue) PanelHandle(onClick) else CompactTrackHeader(parts.track, onClick, compact = compact)
    }
}

/** These gaps, gliding to their new values as a panel opens or closes. */
@Composable
private fun PlayerGaps.animated(): PlayerGaps {
    val spec: AnimationSpec<Dp> = if (LocalReduceMotion.current) snap() else SegueMotion.longEnter()
    val aboveSeekbar by animateDpAsState(aboveSeekbar, spec, label = "aboveSeekbar")
    val belowTimes by animateDpAsState(belowTimes, spec, label = "belowTimes")
    val belowTransport by animateDpAsState(belowTransport, spec, label = "belowTransport")
    return PlayerGaps(aboveSeekbar, belowTimes, belowTransport)
}

/** Whether the text is too large for the artist and the album to share a line. */
@Composable
private fun isLargeText(): Boolean = LocalDensity.current.fontScale >= LARGE_FONT_SCALE

/**
 * What the metadata, with a line each for the artist and the album if [stacked], the seekbar, transport
 * and, [withBottomRow], the panel buttons need without any gaps.
 */
@Composable
private fun controlsHeight(compact: Boolean, withBottomRow: Boolean = true, stacked: Boolean = false): Dp {
    val type = MaterialTheme.typography
    val title = lineHeight(type.titleLarge.copy(fontSize = TITLE_SIZE, lineHeight = TITLE_LINE))
    val names = lineHeight(type.bodyLarge) * if (stacked) 2 else 1
    val label = lineHeight(type.labelMedium)
    val times = label + TIMES_PADDING
    val bottomRow = if (withBottomRow) PANEL_BAR_ICONS_HEIGHT + label else 0.dp
    return title + names + METADATA_PADDING + times + SEEK_SLOT_HEIGHT + playButtonSize(compact) + bottomRow
}

/**
 * How tall a line of [style] is. It grows with its font size, which the system scales less the larger it
 * is, so converting the line height itself would come out short.
 */
@Composable
private fun lineHeight(style: TextStyle): Dp =
    with(LocalDensity.current) { style.fontSize.toDp() } * (style.lineHeight.value / style.fontSize.value)

/**
 * The art, drawn by [art], or the open panel in its place under an optional [panelHeader]: a panel
 * opening or closing slides (or, with reduce motion, crossfades) over the art.
 */
@Composable
private fun NowPlayingParts.ArtOrPanel(
    panelDrag: PanelDrag,
    modifier: Modifier = Modifier,
    panelHeader: @Composable () -> Unit = {},
    art: @Composable () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    AnimatedContent(
        targetState = openPanel != null,
        transitionSpec = { NowPlayingMotion.panelTransition(reduceMotion, draggedDown = panelDrag.isClosing) },
        label = "panel",
        modifier = modifier.clipToBounds(),
    ) { showingPanel ->
        if (showingPanel) PanelInPlaceOfArt(this@ArtOrPanel, panelDrag, panelHeader) else art()
    }
}

/**
 * The open panel where the art was, under an optional [header]: it pages between panels and follows a
 * drag down, fading, until [panelDrag] closes it.
 */
@Composable
private fun PanelInPlaceOfArt(parts: NowPlayingParts, panelDrag: PanelDrag, header: @Composable () -> Unit = {}) {
    Column(
        Modifier
            .fillMaxSize()
            .onSizeChanged { panelDrag.height = it.height.toFloat() }
            .graphicsLayer {
                val pulled = panelDrag.value
                translationY = pulled
                if (panelDrag.height > 0f) {
                    alpha = 1f - PANEL_DRAG_FADE * (pulled / panelDrag.height).coerceIn(0f, 1f)
                }
            }
            .nestedScroll(panelDrag.nestedScroll),
    ) {
        DisposableEffect(panelDrag) { onDispose(panelDrag::onPanelGone) }
        header()
        val pagerState = rememberPagerState(initialPage = (parts.openPanel ?: NowPlayingPanel.Lyrics).ordinal) {
            NowPlayingPanel.entries.size
        }
        SyncPager(pagerState, parts.openPanel) { parts.onOpenPanelChange(it) }
        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f), key = { it }) { page ->
            val panel = NowPlayingPanel.entries[page]
            // Rows keep 16 of their own: with 8 more they line up with the header and controls at 24.
            val inset = if (panel == NowPlayingPanel.Lyrics) 0.dp else SegueSpacing.sm
            parts.panels.Panel(panel, Modifier.fillMaxSize().padding(horizontal = inset))
        }
    }
}

/**
 * A foldable in tabletop posture: the top bar and the art, or the open panel in its place, above the
 * hinge; the metadata, seekbar, transport and bottom row below it, where the device rests.
 */
@Composable
private fun TabletopLayout(parts: NowPlayingParts, hinge: Posture.Tabletop, panelDrag: PanelDrag) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(hinge.hingeTop),
        ) {
            parts.TopBar()
            parts.ArtOrPanel(
                panelDrag = panelDrag,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                parts.Art(Modifier.fillMaxSize())
            }
        }
        // Nothing is drawn across the hinge itself.
        Spacer(Modifier.height(hinge.hingeBottom - hinge.hingeTop))
        parts.MetadataControlsAndBottomRow(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding(),
        )
    }
}

/** The posture of the window Now Playing fills, from its folding feature. */
@Composable
private fun currentPosture(): Posture {
    val hinges = currentWindowAdaptiveInfo().windowPosture.hingeList
    val density = LocalDensity.current
    return remember(hinges, density) { postureOf(hinges, density) }
}

/**
 * A phone held sideways: the art, sized from the height, then the metadata, seekbar, transport and
 * bottom row, then the open panel. The panel's area appears only while a panel is open; the widths
 * come from [phoneLandscapeWidths], which keeps the art large.
 */
@Composable
private fun PhoneLandscapeLayout(parts: NowPlayingParts) {
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        val closed = phoneLandscapeWidths(maxWidth, maxHeight, statusBar, panelOpen = false)
        val open = phoneLandscapeWidths(maxWidth, maxHeight, statusBar, panelOpen = true)
        val panelWidth = if (parts.openPanel == null) 0.dp else open.panel
        val grows = NowPlayingMotion.sidePanelGrows(LocalReduceMotion.current)
        val panelSpec: AnimationSpec<Dp> = if (grows) SegueMotion.longEnter() else snap()
        val animatedPanelWidth by animateDpAsState(panelWidth, panelSpec, label = "panelWidth")
        // The art gives up to the growing panel only the width the open layout takes from it.
        val artSide = min(closed.art, open.art + open.panel - animatedPanelWidth).coerceAtLeast(open.art)
        Row(Modifier.fillMaxSize()) {
            parts.Art(
                Modifier
                    .padding(top = statusBar)
                    .width(artSide + LANDSCAPE_ART_PADDING * 2)
                    .fillMaxHeight(),
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                // Lined up with the controls under it, not the column.
                parts.TopBar(
                    Modifier
                        .widthIn(max = CONTENT_WIDTH)
                        .align(Alignment.CenterHorizontally),
                )
                parts.MetadataControlsAndBottomRow(Modifier.weight(1f).fillMaxWidth())
            }
            // The panel keeps its full width while its area grows or shrinks, so its pager never
            // lays out at a sliver of a page.
            var laidOutWidth by remember { mutableStateOf(panelWidth) }
            if (panelWidth > 0.dp) laidOutWidth = panelWidth
            Box(
                Modifier
                    .width(animatedPanelWidth)
                    .fillMaxHeight(),
            ) {
                SidePanel(
                    parts = parts,
                    modifier = Modifier
                        .clipToBounds()
                        .wrapContentWidth(Alignment.Start, unbounded = true)
                        .width(laidOutWidth)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

/** The phone landscape panel area: the open panel, which crossfades in and out. */
@Composable
private fun SidePanel(parts: NowPlayingParts, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = parts.openPanel != null,
        enter = fadeIn(SegueMotion.medium()),
        exit = fadeOut(SegueMotion.medium()),
        modifier = modifier,
    ) {
        // Keeps the closing panel's page while it fades.
        var shown by remember { mutableStateOf(parts.openPanel ?: NowPlayingPanel.Lyrics) }
        if (parts.openPanel != null) shown = parts.openPanel
        val pagerState = rememberPagerState(initialPage = shown.ordinal) { NowPlayingPanel.entries.size }
        SyncPager(pagerState, parts.openPanel) { parts.onOpenPanelChange(it) }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
            key = { it },
        ) { page ->
            parts.panels.Panel(NowPlayingPanel.entries[page], Modifier.fillMaxSize())
        }
    }
}

/**
 * Art and controls on the left, the panels as tabs on the right, in the order of the other layouts'
 * buttons. The tab shown is the open panel, the same one the other layouts show, or Queue when none is
 * open; choosing a tab opens that panel.
 */
@Composable
private fun TwoPaneLayout(parts: NowPlayingParts) {
    val tabs = NowPlayingPanel.entries
    val shown = NowPlayingLayout.TwoPane.shownPanel(parts.openPanel) ?: NowPlayingPanel.Queue
    val pagerState = rememberPagerState(initialPage = shown.ordinal) { tabs.size }
    // A swipe to another tab opens it; settling on Queue with no panel open leaves none open.
    SyncPager(pagerState, parts.openPanel) { settled -> if (settled != shown) parts.onOpenPanelChange(settled) }
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            Column(Modifier.weight(ART_PANE_WEIGHT)) {
                parts.TopBar()
                ArtPane(
                    parts,
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
            Column(
                Modifier
                    .weight(1f - ART_PANE_WEIGHT)
                    .padding(top = statusBar),
            ) {
                PrimaryTabRow(
                    selectedTabIndex = pagerState.currentPage,
                    containerColor = Color.Transparent,
                    contentColor = SegueTheme.colors.onArt,
                    indicator = {
                        TabRowDefaults.PrimaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(pagerState.currentPage, matchContentSize = false),
                            width = Dp.Unspecified,
                            height = INDICATOR_HEIGHT,
                            color = MaterialTheme.colorScheme.primary,
                            shape = SegueShapes.xs,
                        )
                    },
                    divider = {},
                ) {
                    tabs.forEachIndexed { index, panel ->
                        Tab(
                            selected = pagerState.currentPage == index,
                            onClick = { parts.onOpenPanelChange(panel) },
                            selectedContentColor = SegueTheme.colors.onArt,
                            unselectedContentColor = SegueTheme.colors.onArtMuted,
                            text = { Text(stringResource(panel.label), style = MaterialTheme.typography.labelLarge) },
                        )
                    }
                }
                HorizontalPager(state = pagerState, modifier = Modifier.weight(1f), key = { it }) { page ->
                    // The header rows keep clear of the tab indicator; lyrics fade out under it.
                    val top = if (tabs[page] == NowPlayingPanel.Lyrics) 0.dp else SegueSpacing.sm
                    parts.panels.Panel(tabs[page], Modifier.fillMaxSize().padding(top = top))
                }
            }
        }
    }
}

/**
 * The left pane's art, metadata and controls, together and centered, instead of the art floating in a
 * tall pane far from its title and controls.
 */
@Composable
private fun ArtPane(parts: NowPlayingParts, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val compact = maxHeight < COMPACT_MAX_HEIGHT - SegueSizes.topBar
        val art = min(maxWidth - SegueSpacing.xl * 2, SegueSizes.nowPlayingArtMax) + SegueSpacing.xl
        val stackedControls = controlsHeight(compact, withBottomRow = false, stacked = true)
        val stacked = isLargeText() && maxHeight - stackedControls - SegueSpacing.xl >= MIN_STACKED_ART
        val controls = if (stacked) stackedControls else controlsHeight(compact, withBottomRow = false)
        val gaps = playerGaps(maxHeight - art - controls, compact)
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            parts.Art(
                Modifier
                    .weight(1f, fill = false)
                    .height(art)
                    .fillMaxWidth(),
            )
            parts.Metadata(CONTENT_WIDTH, stacked)
            parts.Controls(gaps, compact, CONTENT_WIDTH)
        }
    }
}

/** The art pager: swipe to skip, tap to play or pause, double-tap to favorite, long-press for the song's context sheet. */
@Composable
private fun NowPlayingParts.Art(modifier: Modifier = Modifier, maxSide: Dp = SegueSizes.nowPlayingArtMax) {
    ArtPager(
        track = track,
        previous = state.previous,
        next = state.next,
        onSkipTo = actions.onSkipTo,
        isPlaying = state.isPlaying,
        seekTarget = { seekDrag.target },
        durationMillis = state.durationMillis,
        onPlayPause = actions.onPlayPause,
        onLongClick = onSongMenu,
        onFavorite = actions.onFavorite,
        modifier = modifier,
        maxSide = maxSide,
    )
}

/** The title, artists, album and heart, at most [maxWidth] wide. [stacked] gives the album its own line. */
@Composable
private fun NowPlayingParts.Metadata(maxWidth: Dp, stacked: Boolean) {
    TrackMetadata(
        track = track,
        onArtistClick = actions.onArtistClick,
        onAlbumClick = actions.onAlbumClick,
        onFavoriteClick = actions.onToggleFavorite,
        stacked = stacked,
        // The heart's 48 target reaches past its icon, whose edge lines up with the art's at 24.
        modifier = Modifier
            .widthIn(max = maxWidth)
            .padding(start = SegueSpacing.xl, end = SegueSpacing.md),
    )
}

/**
 * The metadata, seekbar and transport, centered in the space above the bottom row, for the layouts
 * that keep them apart from the art.
 */
@Composable
private fun NowPlayingParts.MetadataControlsAndBottomRow(modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val compact = maxHeight < COMPACT_CONTROLS_MAX_HEIGHT
        val stackedSpare = maxHeight - controlsHeight(compact, stacked = true)
        val stacked = isLargeText() && stackedSpare >= MIN_STACKED_GAPS
        val gaps = playerGaps(if (stacked) stackedSpare else maxHeight - controlsHeight(compact), compact)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Metadata(CONTENT_WIDTH, stacked)
                Controls(gaps, compact, CONTENT_WIDTH)
            }
            BottomRow(CONTENT_WIDTH)
        }
    }
}

/** Seekbar and transport, pinned under the art or panels, spaced by [gaps]. */
@Composable
private fun NowPlayingParts.Controls(gaps: PlayerGaps, compact: Boolean, maxWidth: Dp) {
    // Rotating or closing the player mid-drag must not leave the art dimmed.
    DisposableEffect(seekDrag) { onDispose { seekDrag.target = null } }
    Column(Modifier.widthIn(max = maxWidth).fillMaxWidth()) {
        Spacer(Modifier.height(gaps.aboveSeekbar))
        NowPlayingSeekbar(
            positionMillis = positionMillis,
            durationMillis = state.durationMillis,
            quality = state.quality,
            onSeek = actions.onSeek,
            onDrag = { seekDrag.target = it },
            modifier = Modifier.padding(horizontal = SegueSpacing.xl),
        )
        Spacer(Modifier.height(gaps.belowTimes))
        TransportRow(
            isPlaying = state.isPlaying,
            isBuffering = state.isBuffering,
            repeatMode = state.repeatMode,
            onPreviousClick = actions.onPrevious,
            onPlayPauseClick = actions.onPlayPause,
            onNextClick = actions.onNext,
            onRepeatClick = actions.onCycleRepeat,
            sleepTimer = state.sleepTimer,
            onSleepTimerClick = onSleepTimerClick,
            compact = compact,
            modifier = Modifier.padding(horizontal = SegueSpacing.md),
        )
        Spacer(Modifier.height(gaps.belowTransport))
    }
}

/** Lyrics · Queue · Related · ⋮: tapping the open panel's button closes it. */
@Composable
private fun NowPlayingParts.BottomRow(maxWidth: Dp) {
    PanelBar(
        openPanel = openPanel,
        moreBadge = state.moreBadge,
        onPanelClick = { panel -> onOpenPanelChange(if (panel == openPanel) null else panel) },
        onMoreClick = onMenuClick,
        modifier = Modifier
            .widthIn(max = maxWidth)
            .padding(start = SegueSpacing.md, end = SegueSpacing.md, bottom = SegueSpacing.sm),
    )
}

@Composable
private fun NowPlayingParts.TopBar(modifier: Modifier = Modifier) {
    val source = state.source
    NowPlayingTopBar(
        sourceLabel = stringResource(source.overline),
        sourceName = source.name,
        onCollapseClick = actions.onCollapse,
        onMoreClick = onMenuClick,
        onSourceClick = source.opens?.let { opens -> { actions.onSourceClick(opens) } },
        sourceClickLabel = source.name?.let { stringResource(R.string.feature_nowplaying_open_source, it) },
        modifier = modifier,
        moreBadge = state.moreBadge,
        status = state.sleepTimer?.let { timer -> { SleepTimerChip(timer, onClick = onSleepTimerClick) } },
    )
}

@Composable
private fun NothingPlaying(onCollapse: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        NowPlayingTopBar(
            sourceLabel = stringResource(R.string.feature_nowplaying_source_queue),
            sourceName = stringResource(R.string.feature_nowplaying_nothing_playing),
            onCollapseClick = onCollapse,
            onMoreClick = null,
        )
        OnArtContent {
            EmptyState(
                icon = SegueIcons.Music,
                title = stringResource(R.string.feature_nowplaying_nothing_playing),
                message = null,
            )
        }
    }
}

/** Keeps a panel pager and the open panel in step, both ways. */
@Composable
private fun SyncPager(pagerState: PagerState, openPanel: NowPlayingPanel?, onSettle: (NowPlayingPanel) -> Unit) {
    val reduceMotion = LocalReduceMotion.current
    LaunchedEffect(openPanel) {
        val page = openPanel?.ordinal ?: return@LaunchedEffect
        if (pagerState.currentPage != page) pagerState.showPanelPage(page, reduceMotion)
    }
    val latestOnSettle by rememberUpdatedState(onSettle)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { latestOnSettle(NowPlayingPanel.entries[it]) }
    }
}

private val INDICATOR_HEIGHT = 2.dp

/** The art at its largest with its 24 margins: past this the controls stay under the art, centered. */
private val CONTENT_WIDTH = SegueSizes.nowPlayingArtMax + SegueSpacing.xl * 2

/** Under this height, less the system bars, the stacked layout has a shorter transport and panel header. */
private val COMPACT_MAX_HEIGHT = 620.dp

/** The same for the controls' own column beside or below the art. */
private val COMPACT_CONTROLS_MAX_HEIGHT = 320.dp

/** What stands around the metadata's and the seekbar times' lines. */
private val METADATA_PADDING = 4.dp
private val TIMES_PADDING = 8.dp

/** From this text size the artist and the album get a line each where the window has the height. */
private const val LARGE_FONT_SCALE = 1.5f

/** What the gaps around the seekbar and transport need at least, for the album's line to fit beside the art. */
private val MIN_STACKED_GAPS = 40.dp
private val SEEK_SLOT_HEIGHT = 32.dp

/** The panel buttons' icons with the space around them; a label stands under each. */
private val PANEL_BAR_ICONS_HEIGHT = 40.dp
private const val ART_PANE_WEIGHT = 0.45f

/** How much a panel fades when pulled down its whole height. */
private const val PANEL_DRAG_FADE = 0.5f
private const val PANEL_SHADE_ALPHA = 0.35f

/** Where the top shade has faded out, as a share of the window's height. */
private const val TOP_SHADE_END = 0.5f
private const val MIN_ON_ART_LUMINANCE = 0.4f
private const val LIGHTEN_STEP = 0.1f
private const val TONAL_ON_ART_ALPHA = 0.16f
private const val OUTLINE_ON_ART_ALPHA = 0.32f

@PreviewSegueThemes
@Composable
private fun NowPlayingScreenPreview() {
    SeguePreview {
        NowPlayingScreen(
            state = PreviewState,
            positionMillis = { PREVIEW_POSITION },
            lyrics = LyricsUiState.Loaded(LyricsContent.Unsynced(persistentListOf("Don't get any big ideas"))),
            activeLyricLine = { -1 },
            related = RelatedUiState.Loading,
            actions = NowPlayingActions.None,
            queueContent = {},
        )
    }
}

internal val PreviewState = NowPlayingUiState(
    track = NowPlayingTrack(
        songId = "s-3",
        timelineIndex = 2,
        title = "Nude",
        artist = "Radiohead",
        artists = persistentListOf(ArtistRef("ar-1", "Radiohead")),
        album = "In Rainbows",
        albumId = "al-1",
        coverArtId = null,
        isStarred = true,
    ),
    isPlaying = true,
    durationMillis = 255_000,
    repeatMode = RepeatMode.All,
    quality = "FLAC · 16/44.1",
)

private const val PREVIEW_POSITION = 112_000L
