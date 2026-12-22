package com.quantumff.segue.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalResources
import com.quantumff.segue.R
import com.quantumff.segue.core.data.repository.CertificateChange

/**
 * Says that a server's certificate changed, with Review, which leads to that server's Advanced
 * editor (DESIGN.md §4.10). Like the update offer, it shows again if a configuration change cuts
 * it short.
 */
@Composable
internal fun CertificateChangeNotice(
    change: CertificateChange?,
    hostState: SnackbarHostState,
    onReview: (serverId: String) -> Unit,
    onAnnounce: () -> Unit,
) {
    val resources = LocalResources.current
    val review by rememberUpdatedState(onReview)
    val announced by rememberUpdatedState(onAnnounce)
    LaunchedEffect(change, hostState) {
        if (change == null) return@LaunchedEffect
        val result = hostState.showSnackbar(
            message = resources.getString(R.string.certificate_changed, change.serverName),
            actionLabel = resources.getString(R.string.certificate_review),
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) review(change.serverId)
        announced()
    }
}
