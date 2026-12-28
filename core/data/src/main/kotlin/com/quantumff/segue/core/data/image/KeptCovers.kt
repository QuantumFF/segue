package com.quantumff.segue.core.data.image

import java.io.File

/**
 * Covers kept on the device with downloads, for when a cover can be had neither from a cache nor
 * from the server (DESIGN.md §6). They are large enough for Now Playing: downsample on decode.
 */
interface KeptCovers {
    /**
     * The active server's kept image for [coverArtId]; a song without one of its own gets its
     * album's. Null when nothing downloaded shows it. Reads files and Room, off the caller's thread.
     */
    suspend fun find(coverArtId: String): File?
}
