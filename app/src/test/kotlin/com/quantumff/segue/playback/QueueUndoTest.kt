package com.quantumff.segue.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.snackbar.SnackbarMessage
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.playback.ClearedQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** "Queue cleared · Undo", on the app's snackbars. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class QueueUndoTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val snackbars = Snackbars()
    private val canUndo = MutableStateFlow(true)
    private val calls = mutableListOf<String>()

    private fun offer(): SnackbarMessage {
        val cleared = ClearedQueue(canUndo, undo = { calls += "undo" }, keepCleared = { calls += "keep" })
        snackbars.offerUndo(cleared, CoroutineScope(UnconfinedTestDispatcher()))
        return snackbars.current.value!!
    }

    @Test
    fun `it says the queue was cleared, and Undo brings it back`() {
        val message = offer()
        assertThat(message.text.resolve(resources)).isEqualTo("Queue cleared")
        assertThat(message.action!!.label.resolve(resources)).isEqualTo("Undo")
        assertThat(message.duration).isEqualTo(SnackbarMessage.Duration.Long)

        snackbars.onAction(message)
        canUndo.value = false

        assertThat(calls).containsExactly("undo")
    }

    @Test
    fun `gone without Undo, the queue stays cleared`() {
        snackbars.onDismiss(offer())
        canUndo.value = false

        assertThat(calls).containsExactly("keep")
    }

    @Test
    fun `it goes once there is nothing left to undo`() {
        offer()

        canUndo.value = false

        assertThat(snackbars.current.value).isNull()
    }
}
