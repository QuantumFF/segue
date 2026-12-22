package com.quantumff.segue.core.playback.service

import com.quantumff.segue.core.model.SleepTimer
import com.quantumff.segue.core.playback.sleep.SleepTimerController
import com.quantumff.segue.core.playback.sync.QueueSyncEngine

/**
 * "Stop and clear queue": stops playback and clears the queue at once, with an Undo. The cleared
 * queue is kept as [QueueEditor] keeps one an Instant mix replaced, and the sleep timer, which ends
 * with playback, is kept beside it. The Undo window it opens ends with [undo], with [keepCleared]
 * (the snackbar went without Undo, or the app left the foreground), with any other queue change, or
 * with [close]. Queue sync uploads nothing until then ([QueueSyncEngine.holdClear]).
 *
 * Call on the player's thread.
 */
class StopAndClear(
    private val player: SeguePlayer,
    private val editor: QueueEditor,
    private val queueSync: QueueSyncEngine,
    private val sleepTimer: SleepTimerController,
) {
    /** The sleep timer that ran when the queue was last cleared. */
    private var keptTimer: SleepTimer? = null

    /**
     * Stops playback and clears the queue. Returns the cleared queue's number for [undo] and
     * [keepCleared] ([QueueEditor.replacedQueue]), or 0 if the queue was already empty.
     */
    fun clear(): Int {
        if (player.mediaItemCount == 0) return 0
        // Before stopping, which is a queue sync event of its own.
        queueSync.holdClear()
        keptTimer = sleepTimer.timer
        sleepTimer.set(null)
        return editor.stopAndClear()
    }

    /**
     * Brings back the cleared queue numbered [number], paused, with its sleep timer. False if it is
     * gone: the window ended.
     */
    fun undo(number: Int): Boolean {
        if (!editor.restoreReplaced(number)) return false
        queueSync.markClearUndone(player.queueState())
        sleepTimer.set(keptTimer)
        return true
    }

    /** The window of the cleared queue numbered [number] ended without Undo. Nothing if it had ended. */
    fun keepCleared(number: Int) {
        if (number != editor.replacedQueue) return
        editor.dropReplaced()
        queueSync.settleClear()
    }

    /** The service stops: a window still open ends without Undo. */
    fun close() = keepCleared(editor.replacedQueue)
}
