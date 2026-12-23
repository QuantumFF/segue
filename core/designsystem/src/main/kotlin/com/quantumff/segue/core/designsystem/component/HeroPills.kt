package com.quantumff.segue.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.QueuePlacement

/**
 * Feishin's three hero pills (DESIGN.md §5.4): Play, Play next and Add to queue, each 64 by 40 in the
 * `play` color with a 48 touch target. Play shows Pause while [isPlaying]. While the songs of [loading]
 * are being fetched, that pill shows the inline spinner; with [enabled] false all three are dimmed and
 * ignore taps. [playEnabled] is Play's own, for a page that can still pause but has nothing to queue.
 * The pills stay on one line; the hero's other buttons wrap around them.
 */
@Composable
fun HeroPills(
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    enabled: Boolean = true,
    playEnabled: Boolean = enabled,
    loading: QueuePlacement? = null,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm)) {
        HeroPill(
            icon = if (isPlaying) SegueIcons.PauseFilled else SegueIcons.PlayFilled,
            label = stringResource(if (isPlaying) R.string.ds_pause else R.string.ds_play),
            onClick = onPlay,
            enabled = playEnabled,
            loading = loading == QueuePlacement.Replace,
        )
        HeroPill(
            icon = SegueIcons.PlayNext,
            label = stringResource(R.string.ds_action_play_next),
            onClick = onPlayNext,
            enabled = enabled,
            loading = loading == QueuePlacement.Next,
        )
        HeroPill(
            icon = SegueIcons.AddToQueue,
            label = stringResource(R.string.ds_action_add_to_queue),
            onClick = onAddToQueue,
            enabled = enabled,
            loading = loading == QueuePlacement.End,
        )
    }
}

@Composable
private fun HeroPill(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean, loading: Boolean) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) PRESS_SCALE else 1f,
        animationSpec = SegueMotion.short(),
        label = "pillScale",
    )
    // The outer box is what is touched, 48 tall; the pill drawn in it holds the ripple.
    Box(
        modifier = Modifier
            .clickable(
                interactionSource = interactions,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = label }
            .minimumTouchTarget(),
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                // The one that is loading keeps its full color, so the spinner reads.
                .alpha(if (enabled || loading) 1f else SegueAlpha.DISABLED)
                .size(width = SegueSizes.heroPillWidth, height = SegueSizes.heroPillHeight)
                .clip(SegueShapes.full)
                .background(SegueTheme.colors.play)
                .indication(interactions, ripple()),
            contentAlignment = Alignment.Center,
        ) {
            if (loading) {
                InlineSpinner(color = SegueTheme.colors.onPlay)
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = SegueTheme.colors.onPlay,
                    modifier = Modifier.size(SegueSizes.iconSmall),
                )
            }
        }
    }
}

/**
 * A second action row of up to three icon buttons, each on the centre line of a button in the first row
 * (a button, the [HeroPills], a button), so both rows share one rhythm: under the pills where the hero
 * is centered, and from the first button on where it starts at the text's edge.
 */
@Composable
fun RowScope.HeroButtonsUnderPills(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val skipped = if (startsAtText) 0 else 1
    UnderPills(centerOf = { index -> buttonCenter(index + skipped) }, modifier = modifier, content = content)
}

/**
 * The second action row of a page with a rating: the [RatingBar] on the centre line of the first two
 * [HeroPills], which are as wide as its stars, and the favorite button on the third's, so both rows end at the
 * same edges. Beside wide art the row starts at the text's edge instead, by the first star.
 */
@Composable
fun RowScope.HeroRatingUnderPills(
    rating: Int,
    onRatingChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    favorite: @Composable () -> Unit,
) {
    val latestFavorite by rememberUpdatedState(favorite)
    // Keeps its state when the row changes place.
    val favoriteButton = remember { movableContentOf { latestFavorite() } }
    if (startsAtText) {
        RatingBar(rating, onRatingChange, modifier.padding(start = StarInset))
        favoriteButton()
    } else {
        UnderPills(
            centerOf = { index -> if (index == 0) (buttonCenter(1) + buttonCenter(2)) / 2 else buttonCenter(3) },
            modifier = modifier,
        ) {
            RatingBar(rating, onRatingChange)
            favoriteButton()
        }
    }
}

/** Whether the hero's action rows start at its text's edge, beside wide art, rather than under centered text. */
private val RowScope.startsAtText: Boolean get() = (this as? HeroActionsScope)?.alignment == Alignment.Start

/** Places each of [content] by its center, in a row as wide as the first one: a button, the pills, a button. */
@Composable
private fun UnderPills(
    centerOf: Density.(index: Int) -> Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) = Layout(content, modifier) { measurables, constraints ->
    val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
    val width = buttonCenter(0) + buttonCenter(LAST_BUTTON)
    layout(width.coerceAtMost(constraints.maxWidth), placeables.maxOfOrNull { it.height } ?: 0) {
        placeables.forEachIndexed { index, placeable ->
            placeable.placeRelative(centerOf(index) - placeable.width / 2, 0)
        }
    }
}

/** The center of button [index] of the hero's first action row: a button (0), the three pills, a button. */
private fun Density.buttonCenter(index: Int): Int {
    val button = SegueSizes.touchTarget.roundToPx()
    val pill = SegueSizes.heroPillWidth.roundToPx()
    val firstPill = button + HeroActionGap.roundToPx() + pill / 2
    val stride = pill + SegueSpacing.sm.roundToPx()
    return when (index) {
        0 -> button / 2
        LAST_BUTTON -> firstPill * 2 + stride * 2 - button / 2
        else -> firstPill + stride * (index - 1)
    }
}

/** The last button of the hero's first action row, after its three pills. */
private const val LAST_BUTTON = 4

/** How much further in its button a 24 icon is drawn than a 20 star is in its slot. */
private val StarInset =
    (SegueSizes.touchTarget - SegueSizes.icon) / 2 - (SegueSizes.ratingStar - SegueSizes.iconSmall) / 2

private const val PRESS_SCALE = 0.95f

@PreviewSegueThemes
@Composable
private fun HeroPillsPreview() {
    SeguePreview {
        HeroPills(onPlay = {}, onPlayNext = {}, onAddToQueue = {}, loading = QueuePlacement.Next)
    }
}

@PreviewSegueThemes
@Composable
private fun HeroButtonsUnderPillsPreview() {
    SeguePreview {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(HeroActionGap)) {
                SegueIconButton(icon = SegueIcons.Shuffle, contentDescription = null, onClick = {})
                HeroPills(onPlay = {}, onPlayNext = {}, onAddToQueue = {})
                SegueIconButton(icon = SegueIcons.Related, contentDescription = null, onClick = {})
            }
            Row {
                HeroButtonsUnderPills {
                    SegueIconButton(icon = SegueIcons.ShuffleAlbums, contentDescription = null, onClick = {})
                    SegueIconButton(icon = SegueIcons.Heart, contentDescription = null, onClick = {})
                    SegueIconButton(icon = SegueIcons.Download, contentDescription = null, onClick = {})
                }
            }
        }
    }
}
