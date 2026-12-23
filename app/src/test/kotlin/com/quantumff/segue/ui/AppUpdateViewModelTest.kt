package com.quantumff.segue.ui

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.AppRelease
import com.quantumff.segue.core.model.SyncPhase
import com.quantumff.segue.core.model.SyncProgress
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.repository.FakeAlbumRepository
import com.quantumff.segue.core.testing.repository.FakeAppUpdateRepository
import com.quantumff.segue.core.testing.repository.FakeLibrarySyncRepository
import org.junit.Rule
import org.junit.Test

/** The update snackbar waits for the first library sync (DESIGN.md §4.10, §4.11). */
class AppUpdateViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val release = AppRelease(version = "9.9.9", url = "https://example.com")
    private val albums = FakeAlbumRepository()
    private val sync = FakeLibrarySyncRepository()

    private val updates = FakeAppUpdateRepository().apply { latest = release }

    private fun viewModel() = AppUpdateViewModel(updates, albums, sync)

    @Test
    fun `it is offered once the first sync has finished, and stays through later ones`() {
        val viewModel = viewModel()
        assertThat(viewModel.availableUpdate.value).isNull()

        sync.progress.value = SyncProgress.Pending
        sync.progress.value = SyncProgress.Running(SyncPhase.Albums, completed = 0, total = 2)
        albums.albumsState.value = listOf(TestData.album("1"))
        sync.progress.value = SyncProgress.Running(SyncPhase.Albums, completed = 1, total = 2)
        assertThat(viewModel.availableUpdate.value).isNull()
        // Closing the app now must not use up the day's check.
        assertThat(updates.checks).isEqualTo(0)

        sync.progress.value = SyncProgress.Succeeded
        assertThat(viewModel.availableUpdate.value).isEqualTo(release)

        sync.progress.value = SyncProgress.Running(SyncPhase.Albums, completed = 0, total = 0)
        assertThat(viewModel.availableUpdate.value).isEqualTo(release)
    }

    @Test
    fun `with a library it is offered at once`() {
        albums.albumsState.value = listOf(TestData.album("1"))

        assertThat(viewModel().availableUpdate.value).isEqualTo(release)
    }

    @Test
    fun `a first sync that failed holds it no longer`() {
        sync.progress.value = SyncProgress.Failed(null)

        assertThat(viewModel().availableUpdate.value).isEqualTo(release)
    }
}
