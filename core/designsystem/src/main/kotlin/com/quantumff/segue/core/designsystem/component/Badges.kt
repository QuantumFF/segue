package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.theme.clampHsl
import com.quantumff.segue.core.model.DownloadStatus
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.model.SongAvailability
import kotlinx.coroutines.delay

/**
 * The dot badge at a ⋮'s top end while something in its menu is set, such as the sleep timer or
 * a speed other than 1×. Place it with [modifier], such as `align(Alignment.TopEnd)` over the icon.
 */
@Composable
fun BadgeDot(modifier: Modifier = Modifier) {
    Box(modifier.size(BADGE_DOT).background(MaterialTheme.colorScheme.primary, SegueShapes.full))
}

private val BADGE_DOT = 6.dp

/** Download state shown on art and rows (DESIGN.md §4.9). Null means "not downloaded". */
@Immutable
sealed interface DownloadBadgeState {
    data object Queued : DownloadBadgeState

    data class InProgress(val progress: Float) : DownloadBadgeState

    data object Done : DownloadBadgeState
}

/**
 * Whether a page's hero, whose [pin] shows a check, already says that every one of its [songs] is downloaded. Its
 * rows then leave their own checks out ([withoutDoneCheck]): the same mark on each says nothing more.
 */
fun SongAvailability.isSaidByHero(pin: DownloadStatus?, songs: List<Song>): Boolean =
    pin == DownloadStatus.Downloaded && songs.all { downloads[it.id]?.status == DownloadStatus.Downloaded }

/** 16dp download badge: outline arrow (queued), ring progress, or a filled check in `success`. */
@Composable
fun DownloadBadge(state: DownloadBadgeState, modifier: Modifier = Modifier) {
    val badgeModifier = modifier
        .size(SegueSizes.badge)
        .background(MaterialTheme.colorScheme.surfaceContainerHighest, SegueShapes.full)
    when (state) {
        DownloadBadgeState.Queued -> {
            val label = stringResource(R.string.ds_download_queued)
            Box(badgeModifier.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = SegueIcons.DownloadQueued,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(SegueSizes.badge - SegueSpacing.xs),
                )
            }
        }

        is DownloadBadgeState.InProgress -> {
            val label = stringResource(R.string.ds_downloading)
            CircularProgressIndicator(
                progress = { state.progress },
                strokeWidth = SegueSizes.spinnerStroke,
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                gapSize = SegueSpacing.none,
                modifier = badgeModifier.semantics { contentDescription = label },
            )
        }

        DownloadBadgeState.Done -> {
            Icon(
                imageVector = SegueIcons.DownloadDone,
                contentDescription = stringResource(R.string.ds_downloaded),
                tint = SegueTheme.colors.success,
                modifier = badgeModifier,
            )
        }
    }
}

/** Explicit "E" badge: 14 square, radius `xs`. */
@Composable
fun ExplicitBadge(modifier: Modifier = Modifier) {
    val description = stringResource(R.string.ds_explicit_description)
    Box(
        modifier = modifier
            .size(SegueSizes.explicitBadge)
            .background(MaterialTheme.colorScheme.onSurfaceVariant, SegueShapes.xs)
            .semantics { this.contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.ds_explicit),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.surface,
        )
    }
}

/**
 * Three-bar equalizer for the playing track. Playing, the bars jump to new heights twice a second, like
 * an LED meter: a smooth animation would redraw the screen at the display's full rate for as long as
 * music plays (battery). Paused, or with reduce motion on, it draws static bars. The step is read in the draw phase, so animating
 * does not recompose. Compose only for the visible playing row.
 */
@Composable
fun EqualizerBars(animating: Boolean, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val moving = animating && !LocalReduceMotion.current
    var step by remember { mutableIntStateOf(0) }
    if (moving) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(EQ_STEP_MILLIS)
                // Waits for as long as the app is in the background, where no frames come.
                withFrameNanos { step++ }
            }
        }
    }
    Canvas(modifier.size(SegueSizes.iconSmall)) {
        val heights = if (moving) PlayingHeights[step % PlayingHeights.size] else StaticHeights
        val barWidth = SegueSizes.equalizerBar.toPx()
        val gap = (size.width - barWidth * heights.size) / (heights.size - 1)
        heights.forEachIndexed { index, height ->
            val barHeight = size.height * height
            drawRoundRect(
                color = color,
                topLeft = Offset(index * (barWidth + gap), size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2),
            )
        }
    }
}

private const val EQ_STEP_MILLIS = 500L
private val StaticHeights = listOf(0.5f, 0.85f, 0.35f)

/** Each bar's height at each step: every bar moves at every step, and no two move alike. */
private val PlayingHeights = listOf(
    listOf(0.4f, 1f, 0.6f),
    listOf(0.9f, 0.45f, 0.3f),
    listOf(0.6f, 0.75f, 1f),
    listOf(1f, 0.3f, 0.55f),
    listOf(0.3f, 0.9f, 0.8f),
    listOf(0.75f, 0.55f, 0.4f),
)

@PreviewSegueThemes
@Composable
private fun BadgesPreview() {
    SeguePreview {
        Row(horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm)) {
            DownloadBadge(DownloadBadgeState.Queued)
            DownloadBadge(DownloadBadgeState.InProgress(0.6f))
            DownloadBadge(DownloadBadgeState.Done)
            ExplicitBadge()
            EqualizerBars(animating = false)
        }
    }
}

/**
 * The heart on a favorite's art (DESIGN.md §5.1): a 14 filled heart on a 24 dark disc, or a 9 one on 14 when
 * [small], for a row's art. The heart is `primary`, lightened to stand out on the disc whatever the theme:
 * accents are made for the theme's own surfaces, and the disc over art is the same in all of them.
 */
@Composable
internal fun FavoriteBadge(modifier: Modifier = Modifier, small: Boolean = false) {
    Box(
        modifier = modifier
            .size(if (small) SMALL_DISC else SegueSizes.icon)
            .background(SegueTheme.colors.artShade.copy(alpha = HEART_DISC_ALPHA), SegueShapes.full),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = SegueIcons.HeartFilled,
            contentDescription = stringResource(R.string.ds_is_favorite),
            tint = MaterialTheme.colorScheme.primary.clampHsl(maxSaturation = 1f, lightness = HEART_LIGHTNESS),
            modifier = Modifier.size(if (small) SMALL_HEART else SegueSizes.favoriteBadgeIcon),
        )
    }
}

/** Denser than the selection ring's disc: a solid heart has no outline of its own to hold it off pale art. */
private const val HEART_DISC_ALPHA = 0.7f
private val HEART_LIGHTNESS = 0.72f..1f
private val SMALL_DISC = 14.dp
private val SMALL_HEART = 9.dp
