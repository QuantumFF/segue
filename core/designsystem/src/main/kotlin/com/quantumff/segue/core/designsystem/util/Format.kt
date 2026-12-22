package com.quantumff.segue.core.designsystem.util

import java.util.Locale

/** Formats a duration as `m:ss`, or `h:mm:ss` from one hour. Negative input reads as zero. */
fun formatDuration(totalSeconds: Long): String {
    val seconds = totalSeconds.coerceAtLeast(0)
    val hours = seconds / SECONDS_PER_HOUR
    val minutes = seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val secs = seconds % SECONDS_PER_MINUTE
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, secs)
    }
}

/** A sample rate in kilohertz: 44100 → "44.1", 48000 → "48". */
fun formatKiloHertz(hertz: Int): String {
    val tenths = (hertz + HERTZ_PER_TENTH_KHZ / 2) / HERTZ_PER_TENTH_KHZ
    val whole = tenths / TENTHS
    val fraction = tenths % TENTHS
    return if (fraction == 0) whole.toString() else "$whole.$fraction"
}

private const val SECONDS_PER_MINUTE = 60
private const val SECONDS_PER_HOUR = 3600
private const val HERTZ_PER_TENTH_KHZ = 100
private const val TENTHS = 10
