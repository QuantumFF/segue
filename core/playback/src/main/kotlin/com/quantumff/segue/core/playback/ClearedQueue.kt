package com.quantumff.segue.core.playback

import kotlinx.coroutines.flow.Flow

/** A queue "Stop and clear queue" just cleared ([PlaybackController.stopAndClearQueue]), for its Undo. */
class ClearedQueue(
    /**
     * False once [undo] has nothing to bring back: the queue changed or stays cleared, or the
     * playback service went.
     */
    val canUndo: Flow<Boolean>,
    /** Brings the queue back at the same song and position, paused. */
    val undo: () -> Unit,
    /** Undo is no longer offered: the queue stays cleared, and queue sync uploads that. */
    val keepCleared: () -> Unit,
)
