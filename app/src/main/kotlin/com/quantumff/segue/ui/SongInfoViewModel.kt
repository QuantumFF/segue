package com.quantumff.segue.ui

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumff.segue.core.data.exceptionOrNull
import com.quantumff.segue.core.data.getOrNull
import com.quantumff.segue.core.data.play.SongInfoRequests
import com.quantumff.segue.core.data.remoteOutcome
import com.quantumff.segue.core.data.repository.LibraryRepository
import com.quantumff.segue.core.data.repository.SongFileInfoRepository
import com.quantumff.segue.core.model.SongDetails
import com.quantumff.segue.core.model.details
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

/** What the details sheet shows. A song the library doesn't have has no [title] and no [details]. */
@Immutable
data class SongInfo(val title: String?, val coverArtId: String?, val details: SongDetails?)

/** The app's one details sheet: the song a menu's Info asked for on any screen ([SongInfoRequests]). */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SongInfoViewModel @Inject constructor(
    private val requests: SongInfoRequests,
    private val library: LibraryRepository,
    private val fileInfo: SongFileInfoRepository,
) : ViewModel() {
    /** Null while the sheet is closed. The library's details show at once; the server's join them. */
    val info: StateFlow<SongInfo?> = requests.songId
        .flatMapLatest { id -> if (id == null) flowOf(null) else songInfo(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    private fun songInfo(songId: String): Flow<SongInfo> = combine(
        library.song(songId),
        flow {
            emit(null)
            val file = remoteOutcome { fileInfo.fileInfo(songId) }
            file.exceptionOrNull()?.let { Log.w(TAG, "Could not load file info", it) }
            emit(file.getOrNull())
        },
    ) { song, file -> SongInfo(song?.title, song?.coverArtId, song?.details(file)) }

    fun open(songId: String) = requests.open(songId)

    fun close() = requests.close()

    /** The activity finished: the requests outlive it, and the sheet must not come back with the next one. */
    override fun onCleared() = close()

    private companion object {
        const val TAG = "SongInfoViewModel"
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
