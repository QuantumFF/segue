package com.quantumff.segue.feature.nowplaying.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.quantumff.segue.core.designsystem.R as DesignR
import com.quantumff.segue.core.designsystem.art.ArtNoise
import com.quantumff.segue.core.designsystem.art.BlurredArt
import com.quantumff.segue.core.designsystem.art.CoverArt
import com.quantumff.segue.core.designsystem.component.TrackSwipePager
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.designsystem.theme.SegueShadows
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.theme.tabularNumbers
import com.quantumff.segue.core.designsystem.util.formatDuration
import com.quantumff.segue.feature.nowplaying.AdjacentArt
import com.quantumff.segue.feature.nowplaying.NowPlayingMotion
import com.quantumff.segue.feature.nowplaying.NowPlayingTrack
import com.quantumff.segue.feature.nowplaying.R

/**
 * The background (DESIGN.md §4.7). "Blurred art": the pre-blurred bitmap scaled to cover, a gradient from
 * black 30% at the top to black 85% at the bottom, and noise. No live blur. The Black theme gets "Plain",
 * its own black alone, so an OLED screen stays dark.
 */
@Composable
internal fun NowPlayingBackground(coverArtId: String?, modifier: Modifier = Modifier) {
    val background = MaterialTheme.colorScheme.background
    if (background == Color.Black) {
        Box(modifier.background(background))
        return
    }
    val shade = SegueTheme.colors.artShade
    val gradient = remember(shade) {
        Brush.verticalGradient(
            listOf(
                shade.copy(alpha = SegueAlpha.NOW_PLAYING_SHADE_TOP),
                shade.copy(alpha = SegueAlpha.NOW_PLAYING_SHADE_BOTTOM),
            ),
        )
    }
    Box(modifier.background(background)) {
        BlurredArt(coverArtId = coverArtId, modifier = Modifier.fillMaxSize())
        Box(
            Modifier
                .fillMaxSize()
                .background(gradient),
        )
        ArtNoise(Modifier.fillMaxSize())
    }
}

/**
 * The square art, as large as fits (at most [maxSide]), radius `lg` with the
 * Now Playing shadow. Swiping it pages to the previous or next track like the mini player; tap
 * plays or pauses once no second tap has followed, long-press opens the track menu. A double-tap
 * favorites the current track and pops a heart over its art; so does the art's "Favorite"
 * accessibility action. While the seekbar is dragged the art dims under the time dragged to.
 *
 * @param seekTarget the time the seekbar is dragged to, in millis, or null. Read only by [SeekTime].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ArtPager(
    track: NowPlayingTrack,
    previous: AdjacentArt?,
    next: AdjacentArt?,
    isPlaying: Boolean,
    seekTarget: () -> Long?,
    durationMillis: Long,
    onSkipTo: (Int) -> Unit,
    onPlayPause: () -> Unit,
    onLongClick: () -> Unit,
    onFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    maxSide: Dp = SegueSizes.nowPlayingArtMax,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(min(maxWidth - SegueSpacing.xl * 2, maxHeight - SegueSpacing.xl), maxSide)
        val current = AdjacentArt(track.coverArtId, track.timelineIndex)
        // Per track, so a heart still fading does not stay over the next track's art.
        var heartPops by remember(current) { mutableIntStateOf(0) }
        val haptics = LocalHapticFeedback.current
        val favoriteLabel = stringResource(R.string.feature_nowplaying_favorite)
        val artDescription = stringResource(R.string.feature_nowplaying_art)
        val playPauseLabel = stringResource(
            if (isPlaying) R.string.feature_nowplaying_pause else R.string.feature_nowplaying_play,
        )
        val menuLabel = stringResource(DesignR.string.ds_more_options)
        val favorite = {
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            heartPops++
            onFavorite()
        }
        TrackSwipePager(
            current = current,
            currentKey = track.timelineIndex,
            previous = previous,
            next = next,
            onSwipeToPrevious = { previous?.let { onSkipTo(it.timelineIndex) } },
            onSwipeToNext = { next?.let { onSkipTo(it.timelineIndex) } },
            modifier = Modifier.fillMaxSize(),
        ) { art, pageModifier ->
            val isCurrent = art == current
            Box(pageModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val shadowColor = SegueTheme.colors.shadow.copy(alpha = SegueShadows.NOW_PLAYING_ART_ALPHA)
                CoverArt(
                    coverArtId = art.coverArtId,
                    displaySize = maxSide,
                    shape = SegueShapes.lg,
                    crossfade = false,
                    modifier = Modifier
                        .size(side)
                        .shadow(
                            elevation = SegueShadows.nowPlayingArt,
                            shape = SegueShapes.lg,
                            ambientColor = shadowColor,
                            spotColor = shadowColor,
                        )
                        .combinedClickable(
                            onClickLabel = playPauseLabel,
                            role = Role.Button,
                            onLongClickLabel = menuLabel,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                onPlayPause()
                            },
                            onLongClick = onLongClick,
                            // Just after a swipe the neighbor shows before it is the current track.
                            onDoubleClick = { if (isCurrent) favorite() },
                        )
                        .then(
                            if (isCurrent) Modifier.currentArt(artDescription, favoriteLabel, favorite) else Modifier,
                        ),
                )
                if (isCurrent) {
                    SeekTime(seekTarget, durationMillis, Modifier.size(side))
                    FavoriteHeart(pops = heartPops)
                }
            }
        }
    }
}

/**
 * Symfonium's seek preview (DESIGN.md §4.7): the art dims under the time the seekbar is dragged to, in
 * large type, over the total. The seekbar itself announces the time, so screen readers skip this one.
 */
@Composable
private fun SeekTime(target: () -> Long?, durationMillis: Long, modifier: Modifier = Modifier) {
    val latestTarget by rememberUpdatedState(target)
    val seconds by remember { derivedStateOf { latestTarget()?.div(MILLIS_PER_SECOND) } }
    AnimatedVisibility(
        visible = seconds != null,
        enter = fadeIn(SegueMotion.medium()),
        exit = fadeOut(SegueMotion.medium()),
        modifier = modifier.clearAndSetSemantics { testTag = SEEK_TIME_TAG },
    ) {
        // Keeps the last time while it fades out.
        var shown by remember { mutableLongStateOf(0L) }
        seconds?.let { shown = it }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SegueTheme.colors.artShade.copy(alpha = SEEK_SHADE_ALPHA), SegueShapes.lg)
                .padding(SegueSpacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = formatDuration(shown),
                style = MaterialTheme.typography.displaySmall.tabularNumbers()
                    .copy(fontSize = SEEK_TIME_SIZE, lineHeight = SEEK_TIME_LINE),
                color = SegueTheme.colors.onArt,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = SEEK_TIME_MIN_SIZE, maxFontSize = SEEK_TIME_SIZE),
            )
            Text(
                text = formatDuration(durationMillis / MILLIS_PER_SECOND),
                // As bright and heavy as the time over it: a muted line gets lost in busy art.
                style = MaterialTheme.typography.titleLarge.tabularNumbers(),
                color = SegueTheme.colors.onArt,
                maxLines = 1,
            )
        }
    }
}

/** The playing track's art: its test tag and name, and a double-tap's favorite as an accessibility action. */
private fun Modifier.currentArt(description: String, favoriteLabel: String, onFavorite: () -> Unit): Modifier =
    testTag(NOW_PLAYING_ART_TAG).semantics {
        contentDescription = description
        customActions = listOf(
            CustomAccessibilityAction(favoriteLabel) {
                onFavorite()
                true
            },
        )
    }

/** Tags the time shown over the art while seeking, for tests. */
internal const val SEEK_TIME_TAG = "seekTime"

/** Tags the playing track's art, for tests that measure it. */
internal const val NOW_PLAYING_ART_TAG = "nowPlayingArt"

/**
 * Title (22sp, marquee while resumed, unless reduce motion is on), then the artists and album as links at 70%, with the
 * favorite heart on the right. [stacked], the artists and the album have a line each, for large text.
 */
@Composable
internal fun TrackMetadata(
    track: NowPlayingTrack,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
    onFavoriteClick: () -> Unit,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
) {
    val onArt = SegueTheme.colors.onArt
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val marquee = NowPlayingMotion.titleMarquees(resumed, LocalReduceMotion.current)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = TITLE_SIZE, lineHeight = TITLE_LINE),
                color = onArt,
                maxLines = 1,
                overflow = if (marquee) TextOverflow.Clip else TextOverflow.Ellipsis,
                modifier = if (marquee) Modifier.basicMarquee() else Modifier,
            )
            rememberArtistAlbumLinks(track, stacked, onArtistClick, onAlbumClick).forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodyLarge,
                    color = SegueTheme.colors.onArtMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onFavoriteClick, modifier = Modifier.size(SegueSizes.touchTarget)) {
            Icon(
                imageVector = if (track.isStarred) SegueIcons.HeartFilled else SegueIcons.Heart,
                contentDescription = stringResource(
                    if (track.isStarred) {
                        R.string.feature_nowplaying_unfavorite
                    } else {
                        R.string.feature_nowplaying_favorite
                    },
                ),
                tint = onArt,
            )
        }
    }
}

/** "Artist A, Artist B · Album", or a line for each half when [stacked]. Each name is a link when its ID is known. */
@Composable
private fun rememberArtistAlbumLinks(
    track: NowPlayingTrack,
    stacked: Boolean,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
) = remember(track.artists, track.artist, track.album, track.albumId, stacked, onArtistClick, onAlbumClick) {
    val linkStyle = TextLinkStyles(SpanStyle())
    val artists = buildAnnotatedString {
        if (track.artists.isNotEmpty()) {
            track.artists.forEachIndexed { index, artist ->
                if (index > 0) append(", ")
                withLink(LinkAnnotation.Clickable("artist:${artist.id}", linkStyle) { onArtistClick(artist.id) }) {
                    append(artist.name)
                }
            }
        } else {
            track.artist?.let(::append)
        }
    }
    val album = buildAnnotatedString {
        val name = track.album ?: return@buildAnnotatedString
        val albumId = track.albumId
        if (albumId == null) {
            append(name)
        } else {
            withLink(LinkAnnotation.Clickable("album:$albumId", linkStyle) { onAlbumClick(albumId) }) { append(name) }
        }
    }
    val named = listOf(artists, album).filter { it.isNotEmpty() }
    if (stacked || named.size < 2) {
        named
    } else {
        listOf(artists + AnnotatedString(" · ") + album)
    }
}

/**
 * The header that stays while a panel replaces the art (DESIGN.md §4.7): 48 art, title and
 * artist. Tapping it returns to the art. A [compact] one is 48 tall, for a short window.
 */
@Composable
internal fun CompactTrackHeader(
    track: NowPlayingTrack,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val artSize = if (compact) SegueSizes.trackRowArt else SegueSizes.sheetHeaderArt
    val backLabel = stringResource(R.string.feature_nowplaying_back_to_art)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClickLabel = backLabel, onClick = onClick)
            .padding(horizontal = SegueSpacing.xl, vertical = if (compact) SegueSpacing.xs else SegueSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(
            coverArtId = track.coverArtId,
            displaySize = SegueSizes.sheetHeaderArt,
            shape = SegueShapes.sm,
            modifier = Modifier.size(artSize),
        )
        Spacer(Modifier.width(SegueSpacing.md))
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall,
                color = SegueTheme.colors.onArt,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = SegueTheme.colors.onArtMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * What stands over the queue instead of a [CompactTrackHeader], which its first row would repeat: a drag
 * handle that, tapped or pulled down, returns to the art. 24 tall, but 48 to touch.
 */
@Composable
internal fun PanelHandle(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val backLabel = stringResource(R.string.feature_nowplaying_back_to_art)
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(
            modifier = Modifier
                .targetBelow()
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = backLabel }
                .padding(horizontal = SegueSpacing.xxl, vertical = SegueSpacing.sm),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                Modifier
                    .size(width = SegueSpacing.xxl, height = SegueSpacing.xs)
                    .background(SegueTheme.colors.onArtMuted, SegueShapes.full),
            )
        }
    }
}

private const val MILLIS_PER_SECOND = 1_000L
private const val SEEK_SHADE_ALPHA = 0.7f
private val SEEK_TIME_SIZE = 56.sp
private val SEEK_TIME_LINE = 64.sp
private val SEEK_TIME_MIN_SIZE = 24.sp

/** The metadata's title. */
internal val TITLE_SIZE = 22.sp
internal val TITLE_LINE = 28.sp
