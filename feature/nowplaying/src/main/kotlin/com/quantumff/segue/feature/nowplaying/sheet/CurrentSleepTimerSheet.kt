package com.quantumff.segue.feature.nowplaying.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.feature.nowplaying.NowPlayingViewModel

/** The sleep timer sheet outside Now Playing: the player bar's sleep timer button opens it (DESIGN.md §5.5). */
@Composable
fun CurrentSleepTimerSheet(onDismissRequest: () -> Unit, viewModel: NowPlayingViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SleepTimerSheet(
        active = state.sleepTimer,
        onStart = viewModel::setSleepTimer,
        onCancel = viewModel::cancelSleepTimer,
        onDismissRequest = onDismissRequest,
        onExtend = viewModel::extendSleepTimer,
    )
}
