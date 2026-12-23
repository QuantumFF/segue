package com.quantumff.segue.feature.queue

import com.quantumff.segue.core.model.PlayerUiState
import com.quantumff.segue.core.model.RepeatMode
import kotlin.math.abs

/**
 * When the queue ends, as epoch millis, if it plays on from [nowMillis] at the current speed: while
 * paused, when it would end if resumed now. Null while repeat is on, when it doesn't end.
 */
internal fun PlayerUiState.queueEndsAt(nowMillis: Long): Long? {
    if (repeatMode != RepeatMode.Off || currentQueueIndex !in queue.indices || speed <= 0f) return null
    val after = queue.subList(currentQueueIndex + 1, queue.size).sumOf { it.durationMillis }
    val left = (durationMillis - positionMillis).coerceAtLeast(0) + after
    return nowMillis + (left / speed).toLong()
}

/** How far into the current song playback is, from 0 to 1. 0 while its duration is unknown. */
internal fun PlayerUiState.currentProgress(): Float =
    if (durationMillis > 0) (positionMillis.toFloat() / durationMillis).coerceIn(0f, 1f) else 0f

/**
 * Whether two end times are close enough to show the first: each position sample gives one a few
 * millis off the last, which must not flip the shown minute back and forth.
 */
internal fun isSameEnd(shown: Long?, new: Long?): Boolean =
    if (shown == null || new == null) shown == new else abs(shown - new) < END_DRIFT_MILLIS

private const val END_DRIFT_MILLIS = 5_000L
