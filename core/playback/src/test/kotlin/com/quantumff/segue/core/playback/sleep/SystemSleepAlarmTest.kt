package com.quantumff.segue.core.playback.sleep

import android.app.AlarmManager
import android.content.Context
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SystemSleepAlarmTest {
    private val alarms =
        ApplicationProvider.getApplicationContext<Context>().getSystemService(AlarmManager::class.java)
    private val scheduled get() = shadowOf(alarms).scheduledAlarms
    private var rings = 0

    @Test
    fun `it wakes the device at the exact time, without a permission`() {
        val alarm = SystemSleepAlarm(alarms)

        alarm.set(60_000) { rings++ }

        val set = scheduled.single()
        assertThat(set.type).isEqualTo(AlarmManager.ELAPSED_REALTIME_WAKEUP)
        assertThat(set.triggerAtMs).isEqualTo(SystemClock.elapsedRealtime() + 60_000)
        assertThat(set.windowLengthMs).isEqualTo(0)
        checkNotNull(set.onAlarmListener).onAlarm()
        assertThat(rings).isEqualTo(1)
    }

    @Test
    fun `where exact alarms need a permission it takes the shortest window`() {
        SystemSleepAlarm(alarms, exactAllowed = { false }).set(60_000) { rings++ }

        assertThat(scheduled.single().windowLengthMs).isEqualTo(SystemSleepAlarm.INEXACT_WINDOW_MILLIS)
    }

    @Test
    fun `a cancelled or replaced alarm does not ring, even if it was already on its way`() {
        val alarm = SystemSleepAlarm(alarms)
        alarm.set(60_000) { rings++ }
        val first = checkNotNull(scheduled.single().onAlarmListener)

        alarm.set(90_000) { rings++ }
        val second = checkNotNull(scheduled.single().onAlarmListener)
        alarm.cancel()

        assertThat(scheduled).isEmpty()
        first.onAlarm()
        second.onAlarm()
        assertThat(rings).isEqualTo(0)
    }
}
