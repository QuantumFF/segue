package com.quantumff.segue.ui

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.play.SongInfoRequests
import com.quantumff.segue.core.data.repository.SongFileInfoRepository
import com.quantumff.segue.core.model.SongFileInfo
import com.quantumff.segue.core.testing.MainDispatcherRule
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.repository.FakeLibraryRepository
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SongInfoViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val requests = SongInfoRequests()
    private val library = FakeLibraryRepository().apply { songsState.value = listOf(TestData.song("s1")) }
    private var file: () -> SongFileInfo = { SongFileInfo("a/b.flac", 44_100, 16, 2) }

    // Lazy, so its scope starts on the rule's dispatcher.
    private val viewModel by lazy {
        SongInfoViewModel(
            requests,
            library,
            object : SongFileInfoRepository {
                override suspend fun fileInfo(songId: String) = file()
            },
        )
    }

    private fun TestScope.collectInfo() =
        backgroundScope.launch(UnconfinedTestDispatcher()) { viewModel.info.collect {} }

    @Test
    fun `a menu's Info shows the song and its file until it is dismissed`() = runTest {
        collectInfo()
        assertThat(viewModel.info.value).isNull()

        requests.open("s1")
        runCurrent()

        assertThat(viewModel.info.value?.title).isEqualTo(library.songsState.value.single().title)
        assertThat(viewModel.info.value?.details?.path).isEqualTo("a/b.flac")

        viewModel.close()
        runCurrent()
        assertThat(viewModel.info.value).isNull()
    }

    @Test
    fun `offline the library's details still show`() = runTest {
        file = { throw RemoteException.Unreachable(IOException()) }
        collectInfo()

        requests.open("s1")
        runCurrent()

        assertThat(viewModel.info.value?.details).isNotNull()
        assertThat(viewModel.info.value?.details?.path).isNull()
    }

    @Test
    fun `a song the library doesn't have has no details`() = runTest {
        collectInfo()

        requests.open("elsewhere")
        runCurrent()

        assertThat(viewModel.info.value).isEqualTo(SongInfo(title = null, coverArtId = null, details = null))
    }
}
