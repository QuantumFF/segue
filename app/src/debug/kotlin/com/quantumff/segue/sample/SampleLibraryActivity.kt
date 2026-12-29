package com.quantumff.segue.sample

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.quantumff.segue.MainActivity
import com.quantumff.segue.core.data.repository.LibrarySyncRepository
import com.quantumff.segue.core.data.repository.ServerRepository
import com.quantumff.segue.core.model.SyncProgress
import dagger.hilt.android.AndroidEntryPoint
import java.io.IOException
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Opens Segue signed in to the [SampleServer], with its library already synced:
 *
 *     adb shell am start -n com.quantumff.segue.debug/com.quantumff.segue.sample.SampleLibraryActivity
 *
 * Other server accounts stay signed in; this one becomes the active one.
 */
@AndroidEntryPoint
internal class SampleLibraryActivity : ComponentActivity() {
    @Inject
    lateinit var servers: ServerRepository

    @Inject
    lateinit var librarySync: LibrarySyncRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            try {
                val address = withContext(Dispatchers.IO) { SampleServerProvider.start(applicationContext) }
                servers.signIn(address, SampleServer.SAMPLE_USERNAME, "sample", name = "Sample library")
                withTimeoutOrNull(SYNC_LIMIT) { librarySync.progress.first { it.isOver() } }
            } catch (e: IOException) {
                Log.e("SampleLibrary", "The sample server did not start", e)
                Toast.makeText(applicationContext, "The sample server did not start: $e", Toast.LENGTH_LONG).show()
            }
            startActivity(
                Intent(this@SampleLibraryActivity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
            finish()
        }
    }

    private fun SyncProgress.isOver() = this is SyncProgress.Succeeded || this is SyncProgress.Failed

    private companion object {
        /** Offline the sync waits for a connection, and Segue should open all the same. */
        val SYNC_LIMIT = 15.seconds
    }
}
