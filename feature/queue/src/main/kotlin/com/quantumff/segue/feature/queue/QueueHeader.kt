package com.quantumff.segue.feature.queue

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.quantumff.segue.core.designsystem.component.SegueIconButton
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.tabularNumbers
import java.util.Date

/**
 * The row above the queue (DESIGN.md §4.8): "3 of 11 · 48 min" for the whole queue, over when it
 * ends, then jump to the current track (only while it is off-screen). What acts on the whole queue is in Now
 * Playing's ⋮ menu.
 */
@Composable
internal fun QueueHeader(
    state: QueueUiState,
    endsAtMillis: Long?,
    showJumpToCurrent: Boolean,
    onJumpToCurrent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SegueSizes.touchTarget)
            // No end padding: the last button stands over the rows' ⋮.
            .padding(start = SegueSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {},
            contentAlignment = Alignment.CenterStart,
        ) {
            if (state.trackCount > 0) {
                val place = stringResource(
                    R.string.feature_queue_place,
                    state.currentPlace,
                    state.trackCount,
                    queueLength(state.totalMillis),
                )
                HeaderLines(place, endsAtMillis?.let { stringResource(R.string.feature_queue_ends, clockTime(it)) })
                // On repeat, still both lines' height, so the rows don't move as the end comes and goes.
                if (endsAtMillis == null) HeaderLines(place, ends = "", Modifier.alpha(0f).clearAndSetSemantics {})
            }
        }
        if (showJumpToCurrent) {
            SegueIconButton(
                icon = SegueIcons.ScrollToCurrent,
                contentDescription = stringResource(R.string.feature_queue_scroll_to_current),
                onClick = onJumpToCurrent,
            )
        } else {
            // The button's place, so the text beside it never wraps anew as it comes and goes.
            Spacer(Modifier.width(SegueSizes.touchTarget))
        }
    }
}

/** [place] over when the queue [ends], if it does. */
@Composable
private fun HeaderLines(place: String, ends: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = place,
            style = MaterialTheme.typography.titleSmall.tabularNumbers(),
            color = MaterialTheme.colorScheme.onSurface,
            // Large text or a narrow panel wraps a long queue's numbers rather than cutting them.
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (ends != null) {
            Text(
                text = ends,
                style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The whole queue's length: "48 min" or "1 h 12 min". */
@Composable
private fun queueLength(totalMillis: Long): String {
    val minutes = ((totalMillis + MILLIS_PER_MINUTE / 2) / MILLIS_PER_MINUTE).coerceAtLeast(1).toInt()
    val hours = minutes / MINUTES_PER_HOUR
    return if (hours > 0) {
        stringResource(R.string.feature_queue_hours_minutes, hours, minutes % MINUTES_PER_HOUR)
    } else {
        stringResource(R.string.feature_queue_minutes, minutes)
    }
}

/** [millis] as the device writes the time, 12 or 24 hour. */
@Composable
private fun clockTime(millis: Long): String = DateFormat.getTimeFormat(LocalContext.current).format(Date(millis))

private const val MILLIS_PER_MINUTE = 60_000L
private const val MINUTES_PER_HOUR = 60
