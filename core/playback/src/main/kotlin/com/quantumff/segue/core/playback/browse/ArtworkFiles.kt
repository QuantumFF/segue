package com.quantumff.segue.core.playback.browse

import com.quantumff.segue.core.data.download.OfflineModeRepository
import com.quantumff.segue.core.data.image.CoverArtLocation
import com.quantumff.segue.core.data.image.CoverArtUrlResolver
import com.quantumff.segue.core.data.image.KeptCovers
import com.quantumff.segue.core.data.session.ServerCallFactory
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import okhttp3.Request

/**
 * The images [ArtworkProvider] serves: from its own cache of the last [MAX_FILES], else from the
 * server, else the cover kept with downloads. While Offline the kept cover goes before the server.
 * It is served as it is, larger than asked for, and not cached. Everything here blocks.
 */
internal class ArtworkFiles(
    private val directory: File,
    private val resolver: CoverArtUrlResolver,
    private val serverCalls: ServerCallFactory,
    private val keptCovers: KeptCovers,
    private val offlineMode: OfflineModeRepository,
) {
    fun get(coverArtId: String, size: Int): File {
        val location = runBlocking { resolver.resolve(coverArtId, size) } ?: throw FileNotFoundException("Signed out")
        val file = File(directory, sha1(location.cacheKey))
        if (file.length() > 0) {
            file.setLastModified(System.currentTimeMillis())
            return file
        }
        if (offlineMode.isOffline.value) kept(coverArtId)?.let { return it }
        return try {
            fetch(location, file)
        } catch (e: IOException) {
            kept(coverArtId) ?: throw FileNotFoundException(e.message)
        }
    }

    private fun kept(coverArtId: String): File? = runBlocking { keptCovers.find(coverArtId) }

    private fun fetch(location: CoverArtLocation, file: File): File {
        directory.mkdirs()
        val temp = File.createTempFile("art", ".tmp", directory)
        try {
            serverCalls.newCall(Request.Builder().url(location.url).build()).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful) throw FileNotFoundException("Cover art ${response.code}")
                temp.outputStream().use { body.byteStream().copyTo(it) }
            }
            if (!temp.renameTo(file)) throw FileNotFoundException("Could not store cover art")
        } finally {
            temp.delete()
        }
        trim()
        return file
    }

    /** Keeps the newest [MAX_FILES] images. */
    private fun trim() {
        val files = directory.listFiles()?.filter { it.isFile } ?: return
        if (files.size <= MAX_FILES) return
        files.sortedByDescending { it.lastModified() }.drop(MAX_FILES).forEach { it.delete() }
    }

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val MAX_FILES = 300
    }
}
