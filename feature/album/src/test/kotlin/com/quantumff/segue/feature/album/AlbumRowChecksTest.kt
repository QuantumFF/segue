package com.quantumff.segue.feature.album

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.component.DownloadBadgeState
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.DownloadStatus
import com.quantumff.segue.core.model.SongAvailability
import com.quantumff.segue.core.model.SongDownload
import kotlinx.collections.immutable.toImmutableMap
import org.junit.Test

/** The rows' download badges beside the hero's own check (DESIGN.md §4.3). */
class AlbumRowChecksTest {
    private val songs = PreviewAlbumState.songs

    @Test
    fun `a wholly downloaded album has its check in the hero alone`() {
        val state = album(DownloadStatus.Downloaded) { DownloadState.Completed }

        assertThat(badges(state).toSet()).containsExactly(null)
    }

    @Test
    fun `a partly downloaded album keeps every row's badge`() {
        val state = album(DownloadStatus.Downloading(0.5f)) {
            if (it == 0) DownloadState.Completed else DownloadState.Queued
        }

        assertThat(badges(state).first()).isEqualTo(DownloadBadgeState.Done)
        assertThat(badges(state).drop(1).toSet()).containsExactly(DownloadBadgeState.Queued)
    }

    @Test
    fun `songs another download brought keep their checks, as the hero has none`() {
        val state = album(pin = null) { DownloadState.Completed }

        assertThat(badges(state).toSet()).containsExactly(DownloadBadgeState.Done)
    }

    @Test
    fun `a song still missing from a finished download brings the checks back`() {
        val state = album(DownloadStatus.Downloaded) { if (it == 0) null else DownloadState.Completed }

        assertThat(badges(state).drop(1).toSet()).containsExactly(DownloadBadgeState.Done)
    }

    private fun badges(state: AlbumUiState.Success) = songs.map { state.trackRow(it).download }

    private fun album(pin: DownloadStatus?, download: (index: Int) -> DownloadState?) = PreviewAlbumState.copy(
        download = pin,
        availability = SongAvailability(
            downloads = songs.withIndex().mapNotNull { (index, song) ->
                download(index)?.let { song.id to SongDownload(song.id, it, progress = 1f) }
            }.toMap().toImmutableMap(),
        ),
    )
}
