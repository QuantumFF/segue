package com.quantumff.segue.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumff.segue.core.data.repository.AlbumRepository
import com.quantumff.segue.core.data.repository.AppUpdateRepository
import com.quantumff.segue.core.data.repository.LibrarySyncRepository
import com.quantumff.segue.core.model.AlbumFilter
import com.quantumff.segue.core.model.AppRelease
import com.quantumff.segue.core.model.SyncProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The automatic update check on app start ([AppUpdateRepository.checkAutomatically]), and installing what it finds. */
@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    private val updates: AppUpdateRepository,
    private val albums: AlbumRepository,
    private val sync: LibrarySyncRepository,
) : ViewModel() {
    private val offer = MutableStateFlow<AppRelease?>(null)

    /**
     * A newer release for the shell to offer in a snackbar, once the library's first sync is over: until
     * then it would cover the albums coming in. It stays until [onOffered], so a snackbar cut short by a
     * configuration change shows again.
     */
    val availableUpdate: StateFlow<AppRelease?> = offer.asStateFlow()

    /** Android's confirmation screens to start while the app is in front ([AppUpdateRepository.confirmations]). */
    val confirmations: Flow<Intent> = updates.confirmations

    init {
        viewModelScope.launch {
            // First, as a check whose release was never shown would still be the day's only one.
            firstSyncEnd()
            offer.value = updates.checkAutomatically()
        }
    }

    /** Returns once no sync is running and there are albums, or a sync has ended without any. */
    private suspend fun firstSyncEnd() {
        combine(sync.progress, albums.albumCount(AlbumFilter())) { progress, count ->
            when (progress) {
                is SyncProgress.Running -> false
                SyncProgress.Idle, SyncProgress.Pending -> count > 0
                SyncProgress.Succeeded, is SyncProgress.Failed -> true
            }
        }.first { it }
    }

    /** Update in the snackbar. */
    fun install(release: AppRelease) = updates.install(release)

    /** The snackbar was acted on, dismissed, or timed out. */
    fun onOffered() {
        offer.value = null
    }
}
