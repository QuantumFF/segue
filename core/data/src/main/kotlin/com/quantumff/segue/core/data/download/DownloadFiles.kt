package com.quantumff.segue.core.data.download

import android.content.Context
import android.os.StatFs
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where downloaded songs live: `files/downloads/<server>/<song>.<ext>`, in app storage that the
 * system never clears and apart from the stream cache's LRU, so downloads are never evicted.
 * A download in progress writes `<song>.<ext>.part`, with a note beside it of which file on the
 * server it is part of ([PartSource]), and is renamed when complete. The covers kept with the songs
 * are in the server's `covers` folder ([DownloadedCovers]).
 */
@Singleton
internal class DownloadFiles private constructor(
    rootDirectory: () -> File,
    private val availableBytes: (File) -> Long,
) {
    /** For tests: [availableBytes] is the free space, which the volume they run on does not decide. */
    constructor(root: File, availableBytes: () -> Long = { Long.MAX_VALUE }) : this({ root }, { availableBytes() })

    /** Resolves `filesDir` on first use: it is built during `Application.onCreate`, on the main thread. */
    @Inject
    constructor(@ApplicationContext context: Context) :
        this({ File(context.filesDir, DIRECTORY) }, { StatFs(it.path).availableBytes })

    val root: File by lazy(rootDirectory)

    fun serverDirectory(serverId: String): File = File(root, safeName(serverId))

    fun coversDirectory(serverId: String): File = File(serverDirectory(serverId), COVERS_DIRECTORY)

    fun fileFor(serverId: String, songId: String, extension: String): File =
        File(serverDirectory(serverId), "${safeName(songId)}.${safeName(extension)}")

    fun partFileFor(target: File): File = File(target.parentFile, target.name + PART_SUFFIX)

    /** Which file on the server [part] was begun from; null when that was never known. */
    fun sourceOf(part: File): PartSource? {
        val lines = sourceFileFor(part).takeIf { it.isFile }?.readLines() ?: return null
        return PartSource(
            validator = lines.getOrNull(1)?.takeIf { it.isNotEmpty() },
            total = lines.firstOrNull()?.toLongOrNull(),
        )
    }

    fun saveSource(part: File, source: PartSource) =
        sourceFileFor(part).writeText("${source.total ?: ""}\n${source.validator.orEmpty()}")

    fun deleteSource(part: File) {
        sourceFileFor(part).delete()
    }

    private fun sourceFileFor(part: File): File = File(part.parentFile, part.name + SOURCE_SUFFIX)

    /** Deletes a song's finished and partial files. */
    fun delete(path: String?) {
        if (path == null) return
        val file = File(path)
        file.delete()
        val part = partFileFor(file)
        part.delete()
        deleteSource(part)
    }

    /** Deletes every partial or finished file of [songId] on [serverId], whatever its extension. */
    fun deleteSong(serverId: String, songId: String) {
        val prefix = safeName(songId) + "."
        serverDirectory(serverId).listFiles { file -> file.name.startsWith(prefix) }?.forEach { it.delete() }
    }

    /** Removes the folders of servers that are no longer signed in. */
    fun deleteServersExcept(serverIds: Set<String>) {
        val keep = serverIds.mapTo(HashSet(), ::safeName)
        root.listFiles()?.filter { it.isDirectory && it.name !in keep }?.forEach { it.deleteRecursively() }
    }

    fun freeBytes(): Long {
        root.mkdirs()
        return availableBytes(root)
    }

    /**
     * Whether so little space is left on the volume that no new song may start. Android and other apps
     * need some too: on a full disk nothing saves, the app's own settings and queue included.
     */
    fun isDeviceFull(): Boolean = freeBytes() < RESERVED_BYTES

    private fun safeName(value: String): String = value.replace(UNSAFE, "_")

    companion object {
        const val DIRECTORY = "downloads"
        const val PART_SUFFIX = ".part"

        /** Free space downloads leave alone. */
        const val RESERVED_BYTES = 500_000_000L
        private const val COVERS_DIRECTORY = "covers"
        private const val SOURCE_SUFFIX = ".source"
        private val UNSAFE = Regex("[^A-Za-z0-9._-]")
    }
}

/**
 * The server's file a partial download belongs to: its [validator] (a strong `ETag` or
 * `Last-Modified`, for `If-Range`) and its [total] size, each null when the server did not say.
 */
internal data class PartSource(val validator: String?, val total: Long?)
