package com.quantumff.segue.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumff.segue.core.data.repository.CertificateChange
import com.quantumff.segue.core.data.repository.ServerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The changed certificate of the active server, found on app start ([ServerRepository.certificateChange]). */
@HiltViewModel
class CertificateChangeViewModel @Inject constructor(private val servers: ServerRepository) : ViewModel() {
    /** The change the user has not been told about yet. */
    val unannounced: StateFlow<CertificateChange?> = servers.certificateChange
        .map { change -> change?.takeUnless { it.announced } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The snackbar was acted on, dismissed, or timed out. */
    fun onAnnounced() = servers.onCertificateChangeAnnounced()
}
