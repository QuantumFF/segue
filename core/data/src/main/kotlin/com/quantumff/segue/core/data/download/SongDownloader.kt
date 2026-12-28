package com.quantumff.segue.core.data.download

import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.download.DownloadOutcome.Trouble
import com.quantumff.segue.core.data.session.SubsonicClientProvider
import com.quantumff.segue.core.data.util.executeCancellably
import com.quantumff.segue.core.database.dao.SongDao
import com.quantumff.segue.core.database.model.DownloadEntity
import com.quantumff.segue.core.model.StreamingQuality
import com.quantumff.segue.core.network.SubsonicClient
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Request
import okhttp3.Response

/** How one download attempt ended. */
internal sealed interface DownloadOutcome {
    data class Completed(val file: File, val bytes: Long) : DownloadOutcome

    /** The row stopped being Downloading (paused or unpinned) while the file was being written. */
    data object Stopped : DownloadOutcome

    /** Trouble that may pass; the partial file is kept for resuming. */
    data class Retry(val bytes: Long, val total: Long?, val reason: String, val trouble: Trouble) : DownloadOutcome

    /** The server will not serve this song (gone, forbidden): retrying will not help. */
    data class Failed(val reason: String) : DownloadOutcome

    /** What a [Retry] says about the other songs. */
    enum class Trouble {
        /** The server is there but cannot deliver this song: others may well work. */
        ThisSong,

        /** The connection broke while this song was served: its own fault, or the network going away. */
        BrokenOff,

        /** The server, the network or the device's storage is out: no other song would work now. */
        Everything,
    }
}

/** Downloads one song to its file. */
internal interface SongDownloader {
    /**
     * [onProgress] gets bytes written and the total if known. [stillWanted] is checked every few
     * hundred KB; when it turns false the attempt ends as [DownloadOutcome.Stopped].
     */
    suspend fun download(
        row: DownloadEntity,
        quality: StreamingQuality,
        onProgress: (bytes: Long, total: Long?) -> Unit,
        stillWanted: suspend () -> Boolean,
    ): DownloadOutcome
}

/**
 * Fetches `stream` (`format=raw` for the original file, else the chosen transcode) with the
 * account's client into a `.part` file, resuming with a `Range` request when part of it is already there. A server
 * that ignores the range answers 200 and the file restarts from zero.
 *
 * A file only counts as downloaded when it is whole and audio, since a bad one cannot be fetched
 * again offline: a partial file is resumed only while the server still has the same file
 * ([PartSource]), and web pages and Subsonic errors sent in place of a song are never saved.
 */
internal class HttpSongDownloader @Inject constructor(
    private val clients: SubsonicClientProvider,
    private val songDao: SongDao,
    private val files: DownloadFiles,
    @Dispatcher(SegueDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : SongDownloader {
    override suspend fun download(
        row: DownloadEntity,
        quality: StreamingQuality,
        onProgress: (bytes: Long, total: Long?) -> Unit,
        stillWanted: suspend () -> Boolean,
    ): DownloadOutcome = withContext(ioDispatcher) {
        val original = quality.maxBitRateKbps == 0 && quality.format == null
        val calls: Call.Factory
        val client: SubsonicClient
        val url = try {
            client = clients.client(row.serverId)
            calls = client.callFactory
            if (original) {
                client.streamUrl(row.songId, maxBitRateKbps = null, format = RAW, timeOffsetSeconds = null)
            } else {
                client.streamUrl(row.songId, quality.maxBitRateKbps, quality.format, timeOffsetSeconds = null)
            }
        } catch (e: RemoteException) {
            return@withContext DownloadOutcome.Failed(e.message ?: "Not signed in")
        }
        val suffix = songDao.getByIds(row.serverId, listOf(row.songId)).firstOrNull()?.suffix
        val extension = if (original) suffix ?: "audio" else "${quality.maxBitRateKbps}.${quality.format ?: "audio"}"
        val target = files.fileFor(row.serverId, row.songId, extension)
        val part = files.partFileFor(target)
        target.parentFile?.mkdirs()
        if (target.length() > 0) return@withContext DownloadOutcome.Completed(target, target.length())

        val source = files.sourceOf(part) ?: PartSource(validator = null, total = row.totalBytes)
        // Two runs of a transcode need not give the same bytes, so one of unknown size starts over.
        val resumable = part.length() > 0 && (original || source.total != null)
        try {
            val resumed = if (resumable) {
                val request = Request.Builder().url(url)
                    .header("Range", "bytes=${part.length()}-")
                    .apply { source.validator?.let { header("If-Range", it) } }
                    .build()
                calls.newCall(request).executeCancellably { response ->
                    receive(client, response, part, target, source, onProgress, stillWanted)
                }
            } else {
                null
            }
            resumed ?: calls.newCall(Request.Builder().url(url).build()).executeCancellably { response ->
                receive(client, response, part, target, resuming = null, onProgress, stillWanted)
            } ?: DownloadOutcome.Retry(0, null, "Not the range asked for", Trouble.ThisSong)
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            DownloadOutcome.Retry(part.length(), null, e.message ?: e::class.java.simpleName, e.trouble())
        }
    }

    /**
     * Writes the answer to [part], after what is there when [resuming] a file, and completes it.
     * Null when [part] cannot be continued with it: the file changed, or the range is another one.
     */
    @Suppress("CyclomaticComplexMethod", "ReturnCount", "LongParameterList")
    private suspend fun receive(
        client: SubsonicClient,
        response: Response,
        part: File,
        target: File,
        resuming: PartSource?,
        onProgress: (Long, Long?) -> Unit,
        stillWanted: suspend () -> Boolean,
    ): DownloadOutcome? {
        val code = response.code
        val existing = if (resuming == null) 0L else part.length()
        val range = response.header("Content-Range")?.let(CONTENT_RANGE::matchEntire)
        val rangeStart = range?.groupValues?.get(1)?.toLongOrNull()
        val rangeTotal = range?.groupValues?.get(2)?.toLongOrNull()
        if (code == HTTP_RANGE_NOT_SATISFIABLE && resuming != null) {
            // Nothing after what we have: whole if it is as long as the server's file.
            val sizes = listOfNotNull(rangeTotal, resuming.total)
            return if (sizes.isNotEmpty() && sizes.all { it == existing }) finish(part, target) else null
        }
        val append = code == HTTP_PARTIAL && resuming != null
        refusal(client, response, existing, append)?.let { return it }

        val length = response.body.contentLength().takeIf { it >= 0 }
        val validator = response.validator()
        val total = when {
            code == HTTP_PARTIAL -> rangeTotal ?: resuming?.total ?: length?.let { it + existing }
            else -> length
        }
        if (code == HTTP_PARTIAL && rangeStart != null && rangeStart != existing) return null
        if (append) {
            // Without a range there is no telling where these bytes belong.
            if (rangeStart == null) return null
            val otherSize = total != null && resuming.total != null && total != resuming.total
            val otherVersion = validator != null && resuming.validator != null && validator != resuming.validator
            if (otherSize || otherVersion) return null
        }

        var written = existing.takeIf { append } ?: 0L
        onProgress(written, total)
        val buffer = ByteArray(BUFFER_BYTES)
        var sinceCheck = 0L
        storing { FileOutputStream(part, append) }.use { out ->
            // After the old bytes are gone, so they never pass for this file's.
            if (!append) storing { files.saveSource(part, PartSource(validator, total)) }
            val input = response.body.byteStream()
            while (true) {
                val read = try {
                    input.read(buffer)
                } catch (e: IOException) {
                    currentCoroutineContext().ensureActive()
                    val reason = e.message ?: e::class.java.simpleName
                    return DownloadOutcome.Retry(written, total, reason, Trouble.BrokenOff)
                }
                // After the read, which may have waited long: a cancelled download writes nothing more.
                currentCoroutineContext().ensureActive()
                if (read == -1) break
                storing { out.write(buffer, 0, read) }
                written += read
                sinceCheck += read
                if (sinceCheck >= CHECK_EVERY_BYTES) {
                    sinceCheck = 0
                    onProgress(written, total)
                    if (!stillWanted()) return DownloadOutcome.Stopped
                }
            }
            // On the disk before the rename, or a power cut could leave an empty file that looks complete.
            storing { out.fd.sync() }
        }
        return when {
            written == 0L -> DownloadOutcome.Retry(0, null, "The server sent an empty file", Trouble.ThisSong)

            total != null && written < total ->
                DownloadOutcome.Retry(written, total, "Connection closed early", Trouble.BrokenOff)

            // Longer than the server's file: not a copy of it, so start over.
            total != null && written > total -> {
                part.delete()
                DownloadOutcome.Retry(0, null, "The server sent too much", Trouble.ThisSong)
            }

            else -> finish(part, target)
        }
    }

    /**
     * The outcome of an answer that is not the song: an HTTP error, a Subsonic error or a web page.
     * Only the server itself can fail a song for good. A proxy in front of a stopped server answers with
     * errors too, so an HTTP error that could be about the song alone counts once the server [answers].
     */
    @Suppress("ReturnCount")
    private suspend fun refusal(
        client: SubsonicClient,
        response: Response,
        existing: Long,
        append: Boolean,
    ): DownloadOutcome? {
        val code = response.code
        val failure = "HTTP $code"
        if (!response.isSuccessful) {
            return when {
                code in SERVER_OUT || code in NOT_LET_IN || !client.answers() ->
                    DownloadOutcome.Retry(existing, null, failure, Trouble.Everything)

                code == HTTP_NOT_FOUND || code == HTTP_GONE -> DownloadOutcome.Failed(failure)

                else -> DownloadOutcome.Retry(existing, null, failure, Trouble.ThisSong)
            }
        }
        val type = response.header("Content-Type").orEmpty().lowercase()
        // The rest of a file can hold any bytes; only its start tells what it is.
        val start = if (append) "" else response.start().trimStart('\uFEFF').trim()
        val markup = start.startsWith("<")
        val isPage = "html" in type || (markup && HTML.containsMatchIn(start))
        val isError = type.startsWith("application/json") || "xml" in type || start.startsWith("<?xml") ||
            start.startsWith("<subsonic-response") || (start.startsWith("{") && "subsonic-response" in start)
        val isPlainText =
            (type.isEmpty() || type.startsWith("text/")) && start.isNotEmpty() && start.count(::isBinary) <= 1
        return when {
            // The login page of a Wi-Fi or a proxy: every song would get it.
            isPage -> DownloadOutcome.Retry(existing, null, "Got a web page instead of the song", Trouble.Everything)

            // Subsonic reports errors (song not found, transcoding failed) as a 200 JSON or XML body.
            isError -> subsonicError(ERROR_CODE.find(start)?.groupValues?.get(1)?.toIntOrNull(), existing)

            isPlainText -> DownloadOutcome.Retry(existing, null, "Got text instead of the song", Trouble.Everything)

            else -> null
        }
    }

    /** Busy or rejecting the login, the server says nothing about the song: only "not found" is final. */
    private fun subsonicError(code: Int?, existing: Long): DownloadOutcome {
        val reason = "The server refused the download"
        return when (code) {
            SUBSONIC_NOT_FOUND -> DownloadOutcome.Failed(reason)
            in SUBSONIC_LOGIN_ERRORS -> DownloadOutcome.Retry(existing, null, reason, Trouble.Everything)
            else -> DownloadOutcome.Retry(existing, null, reason, Trouble.ThisSong)
        }
    }

    /** The first bytes as text, without consuming them; fewer when the connection breaks before. */
    private fun Response.start(): String {
        val source = body.source()
        try {
            source.request(PEEK_BYTES)
        } catch (_: IOException) {
            // Reading the body runs into it again, after keeping what did arrive.
        }
        return source.buffer.snapshot(minOf(source.buffer.size, PEEK_BYTES).toInt()).utf8()
    }

    /** Audio is full of these from the first bytes on; text has one at most, where the peek cut a letter in two. */
    private fun isBinary(char: Char) = char == '\uFFFD' || (char < ' ' && !char.isWhitespace())

    /** What `If-Range` can compare: a weak `ETag` does not promise the same bytes. */
    private fun Response.validator(): String? =
        header("ETag")?.takeUnless { it.startsWith("W/") } ?: header("Last-Modified")

    private fun finish(part: File, target: File): DownloadOutcome {
        if (!part.renameTo(target)) {
            return DownloadOutcome.Retry(part.length(), null, "Could not save the file", Trouble.ThisSong)
        }
        files.deleteSource(part)
        return DownloadOutcome.Completed(target, target.length())
    }

    /** Failing to write is not the server's doing, and most likely a full disk. */
    private inline fun <T> storing(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw StorageException(e)
    }

    private class StorageException(cause: IOException) : IOException(cause.message, cause)

    /** No answer at all means the server is out, unless it took the request and then went silent or hung up. */
    private fun IOException.trouble(): Trouble {
        val silent = this is SocketTimeoutException && !message.orEmpty().contains("connect", ignoreCase = true)
        val hungUp = this is EOFException || cause is EOFException
        return if (this !is StorageException && (silent || hungUp)) Trouble.BrokenOff else Trouble.Everything
    }

    private companion object {
        const val RAW = "raw"
        const val BUFFER_BYTES = 64 * 1024
        const val CHECK_EVERY_BYTES = 512L * 1024
        const val PEEK_BYTES = 1024L
        const val HTTP_PARTIAL = 206
        const val HTTP_NOT_FOUND = 404
        const val HTTP_GONE = 410
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
        const val SUBSONIC_NOT_FOUND = 70
        val SUBSONIC_LOGIN_ERRORS = 40..44

        /**
         * Too many requests, bad gateway, unavailable, gateway timeout, a network login, and a proxy that
         * cannot reach the server.
         */
        val SERVER_OUT = setOf(429, 502, 503, 504, 511) + (520..530)

        /** The server or a proxy wants a login: every song would get it. */
        val NOT_LET_IN = setOf(401, 403, 407)

        /** The code of a Subsonic error, in XML or JSON. */
        val ERROR_CODE = Regex("""\bcode"?\s*[=:]\s*"?(\d+)""")
        val CONTENT_RANGE = Regex("""bytes (?:(\d+)-\d+|\*)/(\d+|\*)""")
        val HTML = Regex("""<(?:!doctype\s+html|html)\b""", RegexOption.IGNORE_CASE)
    }
}
