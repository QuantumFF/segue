package com.quantumff.segue.sample

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import java.io.File
import kotlin.concurrent.thread

/**
 * Starts the [SampleServer] with the app's process, once [SampleLibraryActivity] has been opened. The
 * account it signed in to keeps the server's address, so the server has to be back whenever Segue is.
 */
internal class SampleServerProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val context = requireNotNull(context)
        if (stateFile(context).exists()) start(context)
        return true
    }

    override fun query(
        uri: Uri,
        columns: Array<String>?,
        where: String?,
        args: Array<String>?,
        sort: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, where: String?, args: Array<String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?): Int = 0

    companion object {
        /** Fixed, as it is part of the account's address. Navidrome uses 4533. */
        private const val PORT = 45_330
        private var address: String? = null

        /** Returns the server's address. Waits for it to listen: Segue may ask it something right away. */
        @Synchronized
        fun start(context: Context): String = address ?: run {
            var started: Result<String>? = null
            // Android refuses to open a socket on the main thread.
            thread(name = "start sample server") {
                started = runCatching { SampleServer(stateFile(context), ::drawSampleCover).start(PORT) }
            }.join()
            requireNotNull(started).getOrThrow().also { address = it }
        }

        fun stateFile(context: Context) = File(context.noBackupFilesDir, "sample-server.json")
    }
}
