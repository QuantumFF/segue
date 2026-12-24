package com.quantumff.segue.feature.nowplaying

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import org.junit.Test

/** The "Pausing in 30 min" snackbars with Cancel that confirm a sleep timer. */
class SleepTimerConfirmationsTest {
    private val snackbars = Snackbars()
    private val confirmations = SleepTimerConfirmations(snackbars)
    private var cleared = 0

    private fun set(choice: SleepTimerChoice) = confirmations.confirm(choice) { cleared++ }

    private fun shownText() = snackbars.current.value?.text

    @Test
    fun `Cancel on the snackbar clears the timer`() {
        set(SleepTimerChoice.Minutes(30))

        snackbars.onAction(snackbars.current.value!!)

        assertThat(cleared).isEqualTo(1)
        assertThat(snackbars.current.value).isNull()
    }

    @Test
    fun `a newer timer takes the earlier one's snackbar down`() {
        set(SleepTimerChoice.Minutes(30))
        set(SleepTimerChoice.EndOfAlbum)

        // There is one timer, so only the snackbar that names it stays.
        assertThat(shownText()).isEqualTo(SnackbarText.of(R.string.feature_nowplaying_sleep_set_end_of_album))
        snackbars.onDismiss(snackbars.current.value!!)
        assertThat(snackbars.current.value).isNull()
        assertThat(cleared).isEqualTo(0)
    }

    @Test
    fun `cancelling the timer from the sheet takes its snackbar down`() {
        set(SleepTimerChoice.Minutes(30))

        confirmations.takeDown()

        assertThat(snackbars.current.value).isNull()
        assertThat(cleared).isEqualTo(0)
    }
}
