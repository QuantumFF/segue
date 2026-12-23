package com.quantumff.segue.feature.nowplaying.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quantumff.segue.core.designsystem.R as DesignR
import com.quantumff.segue.core.designsystem.component.BadgeDot
import com.quantumff.segue.core.designsystem.component.BufferingRing
import com.quantumff.segue.core.designsystem.component.stateLabel
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.RepeatMode
import com.quantumff.segue.core.model.SleepTimer
import com.quantumff.segue.feature.nowplaying.NowPlayingPanel
import com.quantumff.segue.feature.nowplaying.R

/**
 * Transport row (DESIGN.md §4.7): sleep timer · previous · play/pause (72 white circle) · next ·
 * repeat. There is no shuffle button: music is shuffled when it is queued, never once it plays. The
 * sleep timer balances repeat, so play/pause stays centered. A [compact] row has a 56 circle, for a
 * window too short for the full one.
 */
@Composable
internal fun TransportRow(
    isPlaying: Boolean,
    isBuffering: Boolean,
    repeatMode: RepeatMode,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onRepeatClick: () -> Unit,
    sleepTimer: SleepTimer?,
    onSleepTimerClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val playButton = playButtonSize(compact)
    Box(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SleepTimerButton(sleepTimer, onSleepTimerClick)
            TransportButton(
                icon = SegueIcons.SkipPrevious,
                contentDescription = stringResource(R.string.feature_nowplaying_previous),
                onClick = onPreviousClick,
            )
            BufferingRing(
                isBuffering = isBuffering,
                diameter = playButton + PLAY_BUTTON_RING_CLEARANCE * 2,
                color = SegueTheme.colors.onArt,
            ) {
                FilledIconButton(
                    onClick = onPlayPauseClick,
                    shape = SegueShapes.full,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = SegueTheme.colors.onArt,
                        contentColor = Color.Black,
                    ),
                    modifier = Modifier.size(playButton),
                ) {
                    Icon(
                        imageVector = if (isPlaying) SegueIcons.PauseFilled else SegueIcons.PlayFilled,
                        contentDescription = stringResource(
                            if (isPlaying) R.string.feature_nowplaying_pause else R.string.feature_nowplaying_play,
                        ),
                        modifier = Modifier.size(SegueSizes.iconTransport),
                    )
                }
            }
            TransportButton(
                icon = SegueIcons.SkipNext,
                contentDescription = stringResource(R.string.feature_nowplaying_next),
                onClick = onNextClick,
            )
            ModeButton(
                icon = if (repeatMode == RepeatMode.One) SegueIcons.RepeatOne else SegueIcons.Repeat,
                active = repeatMode != RepeatMode.Off,
                contentDescription = stringResource(DesignR.string.ds_repeat),
                stateDescription = stringResource(repeatMode.stateLabel),
                onClick = onRepeatClick,
            )
        }
    }
}

/** Previous/next: a 28 icon in a 56 target. */
@Composable
private fun TransportButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(TRANSPORT_TARGET)) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = SegueTheme.colors.onArt,
            modifier = Modifier.size(SegueSizes.iconTransport),
        )
    }
}

/** Its own scope, so the minutes left, which only screen readers hear, recompose nothing else. */
@Composable
private fun SleepTimerButton(timer: SleepTimer?, onClick: () -> Unit) {
    ModeButton(
        icon = SegueIcons.Timer,
        active = timer != null,
        contentDescription = stringResource(R.string.feature_nowplaying_sleep_title),
        stateDescription = sleepTimerLabel(timer),
        onClick = onClick,
    )
}

/** Sleep timer and repeat: white 50% when off; white with a 4dp dot under the icon when on. Announces its state. */
@Composable
private fun ModeButton(
    icon: ImageVector,
    active: Boolean,
    contentDescription: String,
    stateDescription: String,
    onClick: () -> Unit,
) {
    val onArt = SegueTheme.colors.onArt
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(SegueSizes.touchTarget)
            .semantics { this.stateDescription = stateDescription },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) onArt else onArt.copy(alpha = OFF_ALPHA),
            )
            if (active) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = DOT_OFFSET)
                        .size(DOT)
                        .background(onArt, SegueShapes.full),
                )
            }
        }
    }
}

/**
 * Bottom row of the phone layout: Lyrics · Queue · Related · ⋮, each 48 tall with a label.
 * The open panel's button is full white with a pill behind its icon; tapping it again closes the
 * panel. ⋮ shows a dot with [moreBadge]: while the speed isn't 1×.
 */
@Composable
internal fun PanelBar(
    openPanel: NowPlayingPanel?,
    moreBadge: Boolean,
    onPanelClick: (NowPlayingPanel) -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth()) {
        NowPlayingPanel.entries.forEach { panel ->
            PanelBarItem(
                modifier = Modifier.weight(1f),
                icon = panel.icon,
                label = stringResource(panel.label),
                selected = panel == openPanel,
                onClick = { onPanelClick(panel) },
            )
        }
        PanelBarItem(
            modifier = Modifier.weight(1f),
            icon = SegueIcons.MoreVertical,
            label = stringResource(R.string.feature_nowplaying_more),
            selected = null,
            onClick = onMoreClick,
            badge = moreBadge,
        )
    }
}

/** @param selected whether its panel is open; null for ⋮, a plain button. */
@Composable
private fun PanelBarItem(
    icon: ImageVector,
    label: String,
    selected: Boolean?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: Boolean = false,
) {
    val onArt = SegueTheme.colors.onArt
    val color by animateColorAsState(
        targetValue = if (selected == true) onArt else SegueTheme.colors.onArtMuted,
        animationSpec = SegueMotion.short(),
        label = "panelItem",
    )
    val pill by animateColorAsState(
        targetValue = onArt.copy(alpha = if (selected == true) SELECTED_PILL_ALPHA else 0f),
        animationSpec = SegueMotion.medium(),
        label = "panelPill",
    )
    val indication = ripple(bounded = false, radius = PANEL_ITEM_RIPPLE)
    val target = if (selected == null) {
        Modifier.clickable(interactionSource = null, indication = indication, role = Role.Button, onClick = onClick)
    } else {
        Modifier.selectable(
            selected = selected,
            onClick = onClick,
            role = Role.Tab,
            interactionSource = null,
            indication = indication,
        )
    }
    Column(
        // Grows with the text, so a large label is not cut off.
        modifier = modifier
            .heightIn(min = SegueSizes.touchTarget)
            .then(target),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(width = PANEL_PILL_WIDTH, height = SegueSizes.pill)
                .drawBehind { drawRoundRect(pill, cornerRadius = CornerRadius(size.height / 2)) },
            contentAlignment = Alignment.Center,
        ) {
            Box {
                Icon(imageVector = icon, contentDescription = null, tint = color)
                if (badge) BadgeDot(Modifier.align(Alignment.TopEnd))
            }
        }
        Spacer(Modifier.height(SegueSpacing.xxs))
        val style = MaterialTheme.typography.labelMedium
        Text(
            text = label,
            style = style,
            color = color,
            maxLines = 1,
            // Shrunk rather than cut where large text makes it too wide for its share of the row.
            autoSize = TextAutoSize.StepBased(minFontSize = MIN_LABEL_SIZE, maxFontSize = style.fontSize),
        )
    }
}

internal val NowPlayingPanel.label: Int
    get() = when (this) {
        NowPlayingPanel.Lyrics -> R.string.feature_nowplaying_panel_lyrics
        NowPlayingPanel.Queue -> R.string.feature_nowplaying_panel_queue
        NowPlayingPanel.Related -> R.string.feature_nowplaying_panel_related
    }

internal val NowPlayingPanel.icon: ImageVector
    get() = when (this) {
        NowPlayingPanel.Lyrics -> SegueIcons.Lyrics
        NowPlayingPanel.Queue -> SegueIcons.UpNext
        NowPlayingPanel.Related -> SegueIcons.Related
    }

/** The play circle: 72, or 56 in a [compact] row. */
internal fun playButtonSize(compact: Boolean): Dp = if (compact) SegueSizes.primaryPlayButton else PLAY_BUTTON

private val PLAY_BUTTON = 72.dp

/** The buffering ring's 2 stroke, 2 clear of the play circle. */
private val PLAY_BUTTON_RING_CLEARANCE = 4.dp
private val TRANSPORT_TARGET = 56.dp
private val DOT = 4.dp
private val DOT_OFFSET = 8.dp
private val PANEL_ITEM_RIPPLE = 36.dp
private val PANEL_PILL_WIDTH = 56.dp
private const val SELECTED_PILL_ALPHA = 0.2f
private val MIN_LABEL_SIZE = 8.sp
private const val OFF_ALPHA = 0.5f
