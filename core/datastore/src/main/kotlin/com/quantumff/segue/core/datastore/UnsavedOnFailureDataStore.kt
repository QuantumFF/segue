package com.quantumff.segue.core.datastore

import android.util.Log
import androidx.datastore.core.DataStore
import java.io.IOException
import kotlinx.coroutines.flow.first

/**
 * [store], but a change that can't be written, as on a full disk, is dropped: the data stays as it was.
 * Settings are changed all over the app, even by opening a Library tab, and none is worth a crash.
 */
internal class UnsavedOnFailureDataStore<T>(private val store: DataStore<T>) : DataStore<T> by store {
    override suspend fun updateData(transform: suspend (t: T) -> T): T = try {
        store.updateData(transform)
    } catch (e: IOException) {
        Log.w(TAG, "Could not save a setting", e)
        store.data.first()
    }

    private companion object {
        const val TAG = "UnsavedOnFailure"
    }
}
