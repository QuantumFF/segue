package com.quantumff.segue.core.playback.sleep

import android.app.AlarmManager
import android.os.Build
import android.os.SystemClock

/** Calls back after a while even if the CPU sleeps meanwhile, which a coroutine's `delay` waits out. */
interface SleepAlarm {
    /** Runs [onAlarm] on the main thread in [delayMillis], replacing an alarm set before. */
    fun set(delayMillis: Long, onAlarm: () -> Unit)

    fun cancel()
}

/**
 * [SleepAlarm] on [AlarmManager], as a listener alarm: it lives and dies with the app's process, and
 * needs no exact-alarm permission from Android 14 on, nor before Android 12. Between them it needs
 * `SCHEDULE_EXACT_ALARM`, which those versions grant until the user takes it away ([exactAllowed]). Then
 * it may come up to [INEXACT_WINDOW_MILLIS] late, the shortest window they allow.
 */
internal class SystemSleepAlarm(
    private val alarms: AlarmManager,
    private val exactAllowed: () -> Boolean = { alarms.allowsExactListeners() },
) : SleepAlarm {
    private var listener: AlarmManager.OnAlarmListener? = null

    override fun set(delayMillis: Long, onAlarm: () -> Unit) {
        cancel()
        val listener = object : AlarmManager.OnAlarmListener {
            override fun onAlarm() {
                // One that went off just before it was cancelled may still arrive.
                if (listener !== this) return
                listener = null
                onAlarm()
            }
        }
        this.listener = listener
        val type = AlarmManager.ELAPSED_REALTIME_WAKEUP
        val at = SystemClock.elapsedRealtime() + delayMillis.coerceAtLeast(0)
        // No handler: the main thread.
        if (exactAllowed()) {
            alarms.setExact(type, at, TAG, listener, null)
        } else {
            alarms.setWindow(type, at, INEXACT_WINDOW_MILLIS, TAG, listener, null)
        }
    }

    override fun cancel() {
        listener?.let(alarms::cancel)
        listener = null
    }

    companion object {
        const val INEXACT_WINDOW_MILLIS = 10 * 60_000L
        private const val TAG = "segue:sleep-timer"

        private fun AlarmManager.allowsExactListeners() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            canScheduleExactAlarms()
    }
}
