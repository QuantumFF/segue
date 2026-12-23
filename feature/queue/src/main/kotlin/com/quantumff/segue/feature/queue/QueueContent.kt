package com.quantumff.segue.feature.queue

import android.text.format.DateUtils
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.designsystem.component.ContinueFromDeviceBanner
import com.quantumff.segue.core.designsystem.component.ContinueFromDeviceState
import com.quantumff.segue.core.designsystem.component.EmptyState
import com.quantumff.segue.core.designsystem.component.TrackRowState
import com.quantumff.segue.core.designsystem.component.rememberDelayedVisibility
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.util.formatDuration
import com.quantumff.segue.core.model.RemoteQueueOffer
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** What the queue list can ask for. Grouped so the list takes one stable parameter. */
@Immutable
data class QueueActions(
    val onTrackClick: (QueueListItem.Track) -> Unit = {},
    val onMove: (QueueMove) -> Unit = {},
    val onPlayNext: (QueueListItem.Track) -> Unit = {},
    val onRemove: (QueueListItem.Track) -> Unit = {},
    val onHistoryClick: () -> Unit = {},
    val onContinueFromDevice: () -> Unit = {},
    val onDismissDevice: () -> Unit = {},
    /** A row of a track's ⋮ menu was tapped. */
    val onMenuAction: (QueueListItem.Track, QueueMenuAction) -> Unit = { _, _ -> },
)

/**
 * Where the queue's ⋮ menu leads outside the queue; the app fills these. Album and artist should
 * collapse Now Playing before navigating. [onInfo] shows the song's file details.
 */
@Immutable
data class QueueMenuHost(
    val onAddToPlaylist: (songIds: List<String>) -> Unit = {},
    val onAlbumClick: (albumId: String) -> Unit = {},
    val onArtistClick: (artistId: String) -> Unit = {},
    val onInfo: (songId: String) -> Unit = {},
)

internal fun QueueViewModel.actions(host: QueueMenuHost = QueueMenuHost()) = QueueActions(
    onTrackClick = ::playItem,
    onMove = ::move,
    onPlayNext = ::playNext,
    onRemove = ::remove,
    onHistoryClick = ::toggleHistory,
    onContinueFromDevice = ::continueFromOtherDevice,
    onDismissDevice = ::dismissOtherDevice,
    onMenuAction = { track, action ->
        // Play is the tap's own path, and Play next and Remove the swipes', so Remove shows the same Undo.
        when (action) {
            QueueMenuAction.Play -> playItem(track)
            QueueMenuAction.PlayNext -> playNext(track)
            QueueMenuAction.Remove -> remove(track)
            QueueMenuAction.AddToPlaylist -> host.onAddToPlaylist(listOf(track.song.id))
            QueueMenuAction.GoToAlbum -> track.song.albumId?.let(host.onAlbumClick)
            QueueMenuAction.GoToArtist -> track.song.artistId?.let(host.onArtistClick)
            QueueMenuAction.Favorite -> toggleFavorite(track)
            QueueMenuAction.Info -> host.onInfo(track.song.id)
        }
    },
)

/**
 * The queue (DESIGN.md §4.8), ready to embed in Now Playing's Queue panel: the header (place, times,
 * jump to current), the "Continue from <device>" banner, and the reorderable list. Its
 * snackbars, such as Undo for a removal, show in the app's host, so they outlive the panel.
 *
 * @param menuHost where a row's ⋮ menu leads outside the queue.
 */
@Composable
fun QueueContent(
    modifier: Modifier = Modifier,
    menuHost: QueueMenuHost = QueueMenuHost(),
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: QueueViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val actions = remember(viewModel, menuHost) { viewModel.actions(menuHost) }
    val endsAtMillis by viewModel.endsAtMillis.collectAsStateWithLifecycle()
    // Read only where the current row draws its progress line, so a tick redraws just that.
    val progress = viewModel.progress.collectAsStateWithLifecycle()
    QueueContent(
        state = state,
        actions = actions,
        modifier = modifier,
        contentPadding = contentPadding,
        endsAtMillis = endsAtMillis,
        progress = { progress.value },
    )
}

/**
 * Stateless queue: see the stateful overload.
 *
 * @param endsAtMillis when the queue ends, as epoch millis, if it plays on to its end.
 * @param progress how far into the current song playback is, from 0 to 1; read only while drawing.
 */
@Composable
fun QueueContent(
    state: QueueUiState,
    actions: QueueActions,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    endsAtMillis: Long? = null,
    progress: () -> Float = { 0f },
) {
    val scope = rememberCoroutineScope()
    val currentVisible by rememberCurrentTrackVisible(listState, state.currentKey)
    Column(modifier.fillMaxSize()) {
        QueueHeader(
            state = state,
            endsAtMillis = endsAtMillis,
            showJumpToCurrent = !currentVisible,
            onJumpToCurrent = {
                val key = state.currentKey
                val index = if (key ==
                    null
                ) {
                    -1
                } else {
                    queueIndexOf(state.items, key, hasBanner = state.remoteOffer != null)
                }
                if (index >= 0) scope.launch { listState.animateScrollToItem((index - 1).coerceAtLeast(0)) }
            },
        )
        if (state.items.isEmpty() && state.remoteOffer == null) {
            if (!state.isLoading && rememberDelayedVisibility()) {
                EmptyState(
                    icon = SegueIcons.UpNext,
                    title = stringResource(R.string.feature_queue_empty_title),
                    message = stringResource(R.string.feature_queue_empty_message),
                    modifier = Modifier.padding(contentPadding),
                )
            }
        } else {
            ReorderableQueueList(state, actions, listState, contentPadding, progress)
        }
    }
}

/** A drag in progress: the rows as they were ([origin]) and as dragged so far ([local]). */
private data class DragSession(
    val origin: List<QueueListItem>,
    val local: List<QueueListItem>,
    val key: Any,
    val dropped: Boolean = false,
)

@Composable
private fun ReorderableQueueList(
    state: QueueUiState,
    actions: QueueActions,
    listState: LazyListState,
    contentPadding: PaddingValues,
    progress: () -> Float,
) {
    val haptics = LocalHapticFeedback.current
    var drag by remember { mutableStateOf<DragSession?>(null) }
    // After a drop, keep the dragged order on screen until the player reports the new queue.
    LaunchedEffect(state.items) { if (drag?.dropped == true) drag = null }
    val rows = drag?.local ?: state.items
    val historyOpen = (rows.firstOrNull() as? QueueListItem.History)?.expanded == true
    val latestState by rememberUpdatedState(state)

    val reorderState = rememberReorderableLazyListState(listState, contentPadding) { from, to ->
        val session = drag ?: DragSession(latestState.items, latestState.items, from.key)
        val moved = QueueList.moveLocally(session.local, from.key, to.key)
        if (moved !== session.local) {
            drag = session.copy(local = moved)
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
    }
    fun startDrag(key: Any) {
        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        drag = DragSession(latestState.items, latestState.items, key)
    }
    fun endDrag() {
        val session = drag ?: return
        val move = QueueList.dropMove(session.origin, session.local, session.key)
        if (move == null) {
            drag = null
        } else {
            drag = session.copy(dropped = true)
            actions.onMove(move)
        }
    }

    /** The reorder gesture for the row [key]: on its grip handle, or after a long press anywhere. */
    fun ReorderableCollectionItemScope.dragModifier(key: Any, longPress: Boolean = false): Modifier = if (longPress) {
        Modifier.longPressDraggableHandle(onDragStarted = { startDrag(key) }, onDragStopped = ::endDrag)
    } else {
        Modifier.draggableHandle(onDragStarted = { startDrag(key) }, onDragStopped = ::endDrag)
    }

    AutoScrollToCurrent(listState, state, hasBanner = state.remoteOffer != null, rows = rows, dragging = drag != null)

    // The ⋮ menu's row, by key: it acts on the row as the queue has it now, and closes once the row is gone.
    var menuKey by remember { mutableStateOf<String?>(null) }
    val menuTrack = menuKey?.let { key -> state.items.firstOrNull { it.key == key } as? QueueListItem.Track }
    if (menuKey != null && menuTrack == null) SideEffect { menuKey = null }

    BoxWithConstraints {
        val narrow = maxWidth < NARROW_WIDTH || LocalDensity.current.fontScale >= LARGE_FONT_SCALE
        LazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
            state.remoteOffer?.let { offer ->
                item(key = BANNER_KEY, contentType = BANNER_KEY) {
                    ContinueFromDeviceBanner(
                        state = offer.toBannerState(),
                        onContinueClick = actions.onContinueFromDevice,
                        onDismissClick = actions.onDismissDevice,
                        modifier = Modifier.padding(horizontal = SegueSpacing.lg, vertical = SegueSpacing.sm),
                    )
                }
            }
            itemsIndexed(rows, key = { _, row -> row.key }, contentType = { _, row -> row::class }) { index, row ->
                when (row) {
                    is QueueListItem.History -> HistoryRow(
                        history = row,
                        onClick = actions.onHistoryClick,
                        modifier = Modifier.animateItem(),
                    )

                    is QueueListItem.Track -> ReorderableItem(reorderState, key = row.key) { isDragging ->
                        // Past the current song, one of the two would vanish into the history unless that is open.
                        fun moveTo(neighbor: QueueListItem?) = (neighbor as? QueueListItem.Track)
                            ?.takeIf { historyOpen || state.currentKey !in listOf(row.key, it.key) }
                            ?.let { to -> { actions.onMove(QueueMove(row.position, to.position)) } }
                        QueueSwipeBox(
                            onPlayNext = { actions.onPlayNext(row) },
                            onRemove = { actions.onRemove(row) },
                            onMoveUp = moveTo(rows.getOrNull(index - 1)),
                            onMoveDown = moveTo(rows.getOrNull(index + 1)),
                            enabled = !isDragging,
                        ) {
                            QueueTrackRow(
                                state = row.row,
                                isDragging = isDragging,
                                narrow = narrow,
                                progress = progress,
                                onClick = { actions.onTrackClick(row) },
                                onMoreClick = { menuKey = row.key },
                                modifier = dragModifier(row.key, longPress = true),
                                handleModifier = dragModifier(row.key),
                            )
                        }
                    }
                }
            }
        }
    }

    menuTrack?.let { track ->
        QueueTrackMenu(
            track = track,
            onAction = { action -> actions.onMenuAction(track, action) },
            onDismissRequest = { menuKey = null },
        )
    }
}

/**
 * Keeps the current track in view, with the row above it: on first show, and when the track
 * changes while the previous current track was on screen (so browsing further down is not
 * interrupted). A newly offered queue from another device scrolls its banner into view.
 */
@Composable
private fun AutoScrollToCurrent(
    listState: LazyListState,
    state: QueueUiState,
    hasBanner: Boolean,
    rows: List<QueueListItem>,
    dragging: Boolean,
) {
    var previousKey by remember { mutableStateOf<String?>(null) }
    val latestRows by rememberUpdatedState(rows)
    LaunchedEffect(state.currentKey) {
        val key = state.currentKey ?: return@LaunchedEffect
        val previous = previousKey
        previousKey = key
        if (dragging) return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo.map { it.key }
        val index = queueIndexOf(latestRows, key, hasBanner)
        if (index < 0 || key in visible.drop(1).dropLast(1)) return@LaunchedEffect
        when {
            previous == null -> listState.scrollToItem((index - 1).coerceAtLeast(0))
            previous in visible -> listState.animateScrollToItem((index - 1).coerceAtLeast(0))
        }
    }
    LaunchedEffect(hasBanner) {
        if (hasBanner && !dragging) listState.animateScrollToItem(0)
    }
}

/** True while the current track's row is on screen (or there is none): hides jump to current. */
@Composable
private fun rememberCurrentTrackVisible(listState: LazyListState, currentKey: String?): State<Boolean> =
    remember(listState, currentKey) {
        derivedStateOf { currentKey == null || listState.layoutInfo.visibleItemsInfo.any { it.key == currentKey } }
    }

/** The LazyColumn index of the row with [key], counting the banner. -1 if absent. */
internal fun queueIndexOf(rows: List<QueueListItem>, key: String, hasBanner: Boolean): Int {
    val index = rows.indexOfFirst { it.key == key }
    return if (index < 0) -1 else index + if (hasBanner) 1 else 0
}

/**
 * "Nude · Radiohead · 2:31 · 5 min ago". The age compares the server's save time with this device's clock;
 * under a minute, or in the future (a skewed clock), it reads "Just now". Display only: sync
 * decisions never use the device clock.
 */
@Composable
private fun RemoteQueueOffer.toBannerState(): ContinueFromDeviceState {
    val now = System.currentTimeMillis()
    val justNow = stringResource(R.string.feature_queue_just_now)
    val detail = listOfNotNull(
        currentTitle,
        currentArtist,
        formatDuration(positionMillis / MILLIS_PER_SECOND).takeIf { positionMillis > 0 },
        changedAt?.let {
            if (now - it < DateUtils.MINUTE_IN_MILLIS) {
                justNow
            } else {
                DateUtils.getRelativeTimeSpanString(it, now, DateUtils.MINUTE_IN_MILLIS).toString()
            }
        },
    ).joinToString(" · ")
    return ContinueFromDeviceState(deviceName = deviceName, detail = detail)
}

private const val BANNER_KEY = "banner"

/** Narrower than this, beside the art of a phone held sideways, the rows' durations go under their titles. */
private val NARROW_WIDTH = 320.dp

/** From this text size they do at any width: beside them a title keeps only a few words. */
private const val LARGE_FONT_SCALE = 1.5f
private const val MILLIS_PER_SECOND = 1_000L

internal val PreviewQueue = QueueUiState(
    items = persistentListOf(
        QueueListItem.History(count = 3, expanded = false),
        QueueListItem.Track(
            key = "s1#1",
            position = 3,
            row = TrackRowState("s1#1", "Nude", "Radiohead", "In Rainbows", 255, isCurrent = true, isPlaying = true),
            song = QueueSong("s1", albumId = "al", artistId = "ar", isStarred = false),
            canPlayNext = false,
        ),
        QueueListItem.Track(
            key = "s2#1",
            position = 4,
            row = TrackRowState("s2#1", "Weird Fishes/Arpeggi", "Radiohead", "In Rainbows", 318),
            song = QueueSong("s2", albumId = "al", artistId = "ar", isStarred = true),
            canPlayNext = false,
        ),
        QueueListItem.Track(
            key = "s3#1",
            position = 5,
            row = TrackRowState("s3#1", "Everything in Its Right Place", "Radiohead", "Kid A", 251),
            song = QueueSong("s3", albumId = "al2", artistId = "ar", isStarred = false),
        ),
    ),
    currentKey = "s1#1",
    trackCount = 6,
    currentPlace = 4,
    totalMillis = 1_500_000,
    remoteOffer = RemoteQueueOffer(
        "Feishin",
        trackCount = 12,
        currentTitle = "Nude",
        currentArtist = "Radiohead",
        positionMillis = 151_000,
    ),
    isLoading = false,
)

@PreviewSegueThemes
@Composable
private fun QueueContentPreview() {
    SeguePreview { QueueContent(state = PreviewQueue, actions = QueueActions(), progress = { 0.4f }) }
}

@PreviewSegueThemes
@Composable
private fun QueueContentEmptyPreview() {
    SeguePreview { QueueContent(state = QueueUiState(isLoading = false), actions = QueueActions()) }
}
