package com.quantumff.segue.core.playback

/**
 * Favoriting without ever unfavoriting: the part of [PlaybackController] a double-tap on the Now
 * Playing art uses (DESIGN.md §4.7), so it can be tested without a playback service.
 */
fun interface FavoriteControls {
    /** Stars the queued song [songId]; a favorite stays one. If it can't be saved, the heart reverts and a snackbar says so. */
    fun favorite(songId: String)
}
