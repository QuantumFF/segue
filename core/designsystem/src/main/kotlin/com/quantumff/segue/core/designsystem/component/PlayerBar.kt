package com.quantumff.segue.core.designsystem.component

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.max
import androidx.compose.ui.zIndex
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.art.CoverArt
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewData
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.tabularNumbers
import com.quantumff.segue.core.designsystem.util.formatDuration
import com.quantumff.segue.core.model.RepeatMode
import kotlin.math.roundToInt

/** Player bar state (expanded width). Position comes separately, as a lambda. */
@Immutable
data class PlayerBarState(
    val track: MiniPlayerState,
    val durationMillis: Long,
    val repeatMode: RepeatMode,
    /** Media volume, 0 to 1. */
    val volume: Float,
    /** Stops between the volume slider's ends, so the thumb lands on the device's volume steps. */
    val volumeSteps: Int = 0,
    /** A sleep timer is running. */
    val sleepTimerOn: Boolean = false,
)

/** Callbacks for [PlayerBar], grouped so the bar takes one stable parameter. */
@Immutable
data class PlayerBarActions(
    val onClick: () -> Unit,
    val onPlayPauseClick: () -> Unit,
    val onPreviousClick: () -> Unit,
    val onNextClick: () -> Unit,
    val onRepeatClick: () -> Unit,
    val onLyricsClick: () -> Unit,
    val onQueueClick: () -> Unit,
    val onMoreClick: () -> Unit,
    val onVolumeChange: (Float) -> Unit,
    /** Seeks the current song, in milliseconds: the seek line. */
    val onSeek: (Long) -> Unit,
    /** Opens the sleep timer sheet. */
    val onSleepTimerClick: () -> Unit,
)

/**
 * Expanded-width player bar (DESIGN.md §5.5), visual only: 80 tall, `surfaceContainer`, an
 * `outlineVariant` top border, and a 1fr : 2fr : 1fr grid (Feishin). It grows with large text. In a
 * narrower window the end keeps the width its buttons need, and the middle gives way.
 *
 * @param positionMillis read by the elapsed-time text and the seek line only.
 */
@Composable
fun PlayerBar(
    state: PlayerBarState,
    positionMillis: () -> Long,
    actions: PlayerBarActions,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        val sideWidth = (maxWidth - SegueSpacing.lg * 2) / GRID_FRACTIONS
        val endWidth = max(sideWidth, ACTIONS_WIDTH + VOLUME_WIDTH)
        HorizontalDivider(thickness = SegueSizes.hairline, color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SegueSizes.playerBar)
                .padding(start = SegueSpacing.lg, top = SegueSizes.hairline, end = SegueSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .width(sideWidth)
                    .clickable(
                        onClickLabel = stringResource(R.string.ds_open_now_playing),
                        role = Role.Button,
                        onClick = actions.onClick,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArt(
                    coverArtId = state.track.coverArtId,
                    displaySize = SegueSizes.playerBarArt,
                    shape = SegueShapes.sm,
                    modifier = Modifier.size(SegueSizes.playerBarArt),
                )
                Spacer(Modifier.width(SegueSpacing.md))
                TrackTitleAndArtist(state = state.track, modifier = Modifier.weight(1f))
            }
            TransportAndSeek(
                state = state,
                positionMillis = positionMillis,
                actions = actions,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = SegueSpacing.lg),
            )
            Row(
                // The end buttons' own space around their icons stands in for the end padding.
                modifier = Modifier.width(endWidth),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SegueIconButton(
                    icon = SegueIcons.Lyrics,
                    contentDescription = stringResource(R.string.ds_lyrics),
                    onClick = actions.onLyricsClick,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SegueIconButton(
                    icon = SegueIcons.UpNext,
                    contentDescription = stringResource(R.string.ds_queue),
                    onClick = actions.onQueueClick,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = SegueIcons.Volume,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    // As far from the queue icon as two icon buttons are.
                    modifier = Modifier
                        .padding(start = SegueSpacing.md)
                        .size(SegueSizes.icon),
                )
                VolumeSlider(
                    volume = state.volume,
                    steps = state.volumeSteps,
                    onVolumeChange = actions.onVolumeChange,
                    modifier = Modifier.padding(start = SegueSpacing.md),
                )
                SegueIconButton(
                    icon = SegueIcons.MoreVertical,
                    contentDescription = stringResource(R.string.ds_more_options),
                    onClick = actions.onMoreClick,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TransportAndSeek(
    state: PlayerBarState,
    positionMillis: () -> Long,
    actions: PlayerBarActions,
    modifier: Modifier = Modifier,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val repeatState = stringResource(state.repeatMode.stateLabel)
    val sleepTimerState = stringResource(
        if (state.sleepTimerOn) R.string.ds_sleep_timer_on else R.string.ds_sleep_timer_off,
    )
    Column(modifier) {
        Row(
            // Above the seek row, so these buttons keep the touches where the seek line's 48 overlaps them.
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(1f),
            horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Across from repeat, so play sits in the middle of the seek line.
            SegueIconButton(
                icon = SegueIcons.Timer,
                contentDescription = stringResource(R.string.ds_sleep_timer),
                onClick = actions.onSleepTimerClick,
                tint = if (state.sleepTimerOn) MaterialTheme.colorScheme.primary else muted,
                modifier = Modifier.semantics { stateDescription = sleepTimerState },
            )
            SegueIconButton(
                icon = SegueIcons.SkipPrevious,
                contentDescription = stringResource(R.string.ds_previous),
                onClick = actions.onPreviousClick,
            )
            BufferingRing(
                isBuffering = state.track.isBuffering,
                diameter = SegueSizes.playerBarBufferingRing,
                color = MaterialTheme.colorScheme.onSurface,
            ) {
                PlayButton(
                    onClick = actions.onPlayPauseClick,
                    isPlaying = state.track.isPlaying,
                    size = SegueSizes.playerBarPlay,
                    modifier = Modifier.minimumTouchTarget(),
                )
            }
            SegueIconButton(
                icon = SegueIcons.SkipNext,
                contentDescription = stringResource(R.string.ds_next),
                onClick = actions.onNextClick,
            )
            SegueIconButton(
                icon = if (state.repeatMode == RepeatMode.One) SegueIcons.RepeatOne else SegueIcons.Repeat,
                contentDescription = stringResource(R.string.ds_repeat),
                onClick = actions.onRepeatClick,
                tint = if (state.repeatMode == RepeatMode.Off) muted else MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { stateDescription = repeatState },
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            ElapsedText(positionMillis)
            Spacer(Modifier.width(SegueSpacing.sm))
            SeekLine(
                positionMillis = positionMillis,
                durationMillis = state.durationMillis,
                onSeek = actions.onSeek,
                style = SeekLineStyle.playerBar(
                    active = MaterialTheme.colorScheme.onSurface,
                    inactive = MaterialTheme.colorScheme.onSurface.copy(alpha = SegueAlpha.SEEK_TRACK),
                ),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(SegueSpacing.sm))
            Text(
                text = formatDuration(state.durationMillis / MILLIS_PER_SECOND),
                style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                color = muted,
            )
        }
    }
}

/**
 * Named "Volume" for screen readers, which read its level as a percentage. It snaps to [steps]
 * without drawing them: a tick per volume step crowds a 96 slider. Feishin's plain filled bar with
 * no thumb, the same as the seek line's.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VolumeSlider(volume: Float, steps: Int, onVolumeChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.ds_volume)
    val level = stringResource(R.string.ds_volume_level, (volume * PERCENT).roundToInt())
    val slider = remember(steps) { SliderState(value = volume, steps = steps) }
    // The device's volume can change from outside the slider, so it always shows [volume].
    slider.value = volume
    Slider(
        state = slider,
        onValueChange = onVolumeChange,
        thumb = { Spacer(Modifier) },
        track = { sliderState ->
            SliderDefaults.Track(
                sliderState = sliderState,
                colors = SliderDefaults.colors(
                    activeTrackColor = MaterialTheme.colorScheme.onSurface,
                    inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = SegueAlpha.SEEK_TRACK),
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
                drawStopIndicator = null,
                thumbTrackGapSize = SegueSpacing.none,
                trackInsideCornerSize = SegueSpacing.none,
                modifier = Modifier.height(PLAYER_BAR_TRACK),
            )
        },
        modifier = modifier
            .width(SegueSizes.volumeSlider)
            .semantics {
                contentDescription = label
                stateDescription = level
            },
    )
}

/** Its own scope, so the position tick recomposes only this text, once per shown second. */
@Composable
private fun ElapsedText(positionMillis: () -> Long) {
    val latestPosition by rememberUpdatedState(positionMillis)
    val seconds by remember { derivedStateOf { latestPosition() / MILLIS_PER_SECOND } }
    Text(
        text = formatDuration(seconds),
        style = MaterialTheme.typography.labelMedium.tabularNumbers(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@PreviewSegueThemes
@Composable
private fun PlayerBarPreview() {
    SeguePreview {
        PlayerBar(
            state = PlayerBarState(
                track = PreviewData.miniPlayer,
                durationMillis = PREVIEW_DURATION,
                repeatMode = RepeatMode.All,
                volume = PREVIEW_VOLUME,
            ),
            positionMillis = { PREVIEW_POSITION },
            actions = PlayerBarActions(
                onClick = {},
                onPlayPauseClick = {},
                onPreviousClick = {},
                onNextClick = {},
                onRepeatClick = {},
                onLyricsClick = {},
                onQueueClick = {},
                onMoreClick = {},
                onVolumeChange = {},
                onSeek = {},
                onSleepTimerClick = {},
            ),
            modifier = Modifier.width(PREVIEW_WIDTH),
        )
    }
}

/** The repeat button's state for screen readers, "Off", "All" or "One"; its name is [R.string.ds_repeat]. */
@get:StringRes
val RepeatMode.stateLabel: Int
    get() = when (this) {
        RepeatMode.Off -> R.string.ds_repeat_off
        RepeatMode.All -> R.string.ds_repeat_all
        RepeatMode.One -> R.string.ds_repeat_one
    }

/** The bar's 1fr : 2fr : 1fr. */
private const val GRID_FRACTIONS = 4

/** Lyrics, queue and ⋮. */
private val ACTIONS_WIDTH = SegueSizes.touchTarget * 3

/** The volume icon and slider, with the space around them. */
private val VOLUME_WIDTH = SegueSpacing.md + SegueSizes.icon + SegueSizes.volumeSlider + SegueSpacing.md
private const val MILLIS_PER_SECOND = 1_000L
private const val PERCENT = 100
private const val PREVIEW_DURATION = 255_000L
private const val PREVIEW_POSITION = 112_000L
private const val PREVIEW_VOLUME = 0.7f
private val PREVIEW_WIDTH = SegueSizes.sidebar * 4
