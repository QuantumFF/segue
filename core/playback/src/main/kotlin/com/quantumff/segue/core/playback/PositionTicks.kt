package com.quantumff.segue.core.playback

import kotlin.math.ceil

/** When the position ticker samples: once per second of the song, just after the shown time changes. */
internal object PositionTicks {
    /**
     * How long to wait, playing at [speed] from [positionMillis], for the song's next whole second.
     * While the position is not [moving] (buffering, or another app has audio focus) that second never
     * comes, so it looks again a second later instead of over and over.
     */
    fun millisToNext(positionMillis: Long, speed: Float, moving: Boolean): Long {
        if (!moving) return SECOND_MILLIS
        val left = SECOND_MILLIS - positionMillis.mod(SECOND_MILLIS)
        return ceil(left / speed).toLong() + MARGIN_MILLIS
    }

    private const val SECOND_MILLIS = 1_000L

    /** Position and timer both round to a millisecond: past the second, so it is not sampled twice. */
    private const val MARGIN_MILLIS = 5L
}
