package com.quantumff.segue.core.designsystem.component

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.designsystem.util.formatDuration

/**
 * How a [SeekLine] looks: its track and thumb, at rest and while dragging, and its slot. It takes
 * touches over 48 ([overflowingTouchTarget]), centered on the line, whatever its slot.
 */
@Immutable
data class SeekLineStyle(
    val active: Color,
    val inactive: Color,
    val trackHeight: Dp,
    val trackHeightDragging: Dp,
    /** 0 draws no thumb at rest. */
    val thumb: Dp,
    val thumbDragging: Dp,
    /** The height the line takes in its layout. */
    val height: Dp,
) {
    companion object {
        /**
         * Now Playing (DESIGN.md §4.7): Feishin's 8 tall bar with no thumb. While dragging the bar
         * grows to 12 and a 20 thumb appears. It takes 32 in the layout but touches over 48,
         * overlapping its neighbors.
         */
        fun nowPlaying(active: Color, inactive: Color) = SeekLineStyle(
            active = active,
            inactive = inactive,
            trackHeight = 8.dp,
            trackHeightDragging = 12.dp,
            thumb = 0.dp,
            thumbDragging = 20.dp,
            height = 32.dp,
        )

        /**
         * The player bar (DESIGN.md §5.5): Feishin's bar, as thick as the volume's beside it, with no
         * thumb until it is dragged. It takes 24 in the layout but touches over 48, overlapping its neighbors (which win where they
         * overlap, being drawn above it).
         */
        fun playerBar(active: Color, inactive: Color) = SeekLineStyle(
            active = active,
            inactive = inactive,
            trackHeight = PLAYER_BAR_TRACK,
            trackHeightDragging = PLAYER_BAR_TRACK,
            thumb = 0.dp,
            thumbDragging = 12.dp,
            height = 24.dp,
        )
    }
}

/**
 * A seek slider: tap or drag to seek; a drag seeks once, where it ends, so it never fights the
 * position ticker. Screen readers get "Seek", "elapsed of total" (e.g. "1:52 of 4:15"), and a `setProgress` action.
 *
 * The line steps with the position samples, one per second of the song. A step is a few pixels, and
 * gliding between samples would redraw the screen at the display's full rate for as long as music plays.
 *
 * @param positionMillis read inside this composable only, in the draw phase and by the semantics.
 * @param onDrag the drag position as a fraction while dragging, null when the drag ends.
 */
@Composable
fun SeekLine(
    positionMillis: () -> Long,
    durationMillis: Long,
    onSeek: (Long) -> Unit,
    style: SeekLineStyle,
    modifier: Modifier = Modifier,
    onDrag: (Float?) -> Unit = {},
) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val latestOnDrag by rememberUpdatedState(onDrag)
    fun drag(fraction: Float?) {
        dragFraction = fraction
        latestOnDrag(fraction)
    }
    val latestPosition by rememberUpdatedState(positionMillis)
    val thumbRadius by animateDpAsState(
        targetValue = if (dragFraction != null) style.thumbDragging / 2 else style.thumb / 2,
        animationSpec = SegueMotion.short(),
        label = "thumb",
    )
    val trackHeight by animateDpAsState(
        targetValue = if (dragFraction != null) style.trackHeightDragging else style.trackHeight,
        animationSpec = SegueMotion.short(),
        label = "track",
    )
    val latestDuration by rememberUpdatedState(durationMillis)
    val latestOnSeek by rememberUpdatedState(onSeek)
    val seekDescription = stringResource(R.string.ds_seek)
    val resources = LocalResources.current

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(style.height)
            .overflowingTouchTarget(
                Modifier
                    .semantics {
                        contentDescription = seekDescription
                        val position = latestPosition()
                        stateDescription = resources.getString(
                            R.string.ds_seek_position,
                            formatDuration(position / MILLIS_PER_SECOND),
                            formatDuration(latestDuration / MILLIS_PER_SECOND),
                        )
                        progressBarRangeInfo = ProgressBarRangeInfo(fractionOf(position, latestDuration), 0f..1f)
                        setProgress { fraction ->
                            latestOnSeek((fraction * latestDuration).toLong())
                            true
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                            latestOnSeek((fraction * latestDuration).toLong())
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset -> drag((offset.x / size.width).coerceIn(0f, 1f)) },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                drag((change.position.x / size.width).coerceIn(0f, 1f))
                            },
                            onDragEnd = {
                                dragFraction?.let { latestOnSeek((it * latestDuration).toLong()) }
                                drag(null)
                            },
                            onDragCancel = { drag(null) },
                        )
                    },
            ),
    ) {
        val fraction = dragFraction ?: fractionOf(latestPosition(), latestDuration)
        val height = trackHeight.toPx()
        val top = (size.height - height) / 2
        val corner = CornerRadius(height / 2)
        drawRoundRect(style.inactive, Offset(0f, top), Size(size.width, height), corner)
        if (fraction > 0f) {
            // Never narrower than its round ends, which would square off just after a song starts.
            val played = (size.width * fraction).coerceAtLeast(height)
            drawRoundRect(style.active, Offset(0f, top), Size(played, height), corner)
        }
        if (thumbRadius > 0.dp) {
            drawCircle(style.active, thumbRadius.toPx(), Offset(size.width * fraction, size.height / 2))
        }
    }
}

private fun fractionOf(positionMillis: Long, durationMillis: Long): Float =
    if (durationMillis > 0) (positionMillis.toFloat() / durationMillis).coerceIn(0f, 1f) else 0f

/** The player bar's seek line and volume slider. */
internal val PLAYER_BAR_TRACK = 6.dp

private const val MILLIS_PER_SECOND = 1_000L
