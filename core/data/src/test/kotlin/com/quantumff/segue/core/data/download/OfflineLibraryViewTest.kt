package com.quantumff.segue.core.data.download

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.AlbumFilter
import com.quantumff.segue.core.model.ArtistFilter
import com.quantumff.segue.core.model.ArtistSortOrder
import com.quantumff.segue.core.model.DownloadOverview
import com.quantumff.segue.core.model.DownloadState
import com.quantumff.segue.core.model.DownloadedLibrary
import com.quantumff.segue.core.model.Genre
import com.quantumff.segue.core.model.OfflineStatus
import com.quantumff.segue.core.model.PinKind
import com.quantumff.segue.core.model.PinnedDownload
import com.quantumff.segue.core.model.SectionIndex
import com.quantumff.segue.core.model.SongDownload
import com.quantumff.segue.core.model.SongFilter
import com.quantumff.segue.core.model.SongSortOrder
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.core.testing.repository.FakeArtistRepository
import com.quantumff.segue.core.testing.repository.FakeDownloadRepository
import com.quantumff.segue.core.testing.repository.FakeLibraryRepository
import com.quantumff.segue.core.testing.repository.FakeOfflineModeRepository
import com.quantumff.segue.core.testing.repository.FakePlaylistRepository
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

class OfflineLibraryViewTest {
    private val offlineMode = FakeOfflineModeRepository()
    private val downloads = FakeDownloadRepository()
    private val playlists = FakePlaylistRepository()

    private val artists = FakeArtistRepository().seeded()
    private val library = FakeLibraryRepository().seeded()

    private val view = OfflineLibraryView(offlineMode, downloads, artists, library, playlists)

    private fun FakeArtistRepository.seeded() = apply {
        artistsState.value = listOf(TestData.artist("a1"), TestData.artist("a2"))
        downloadedArtistIds = setOf("a1")
    }

    private fun FakeLibraryRepository.seeded() = apply {
        songsState.value = listOf(TestData.song("s1"), TestData.song("s2"), TestData.song("s3"))
        downloadedSongsState.value = listOf(TestData.song("s1"))
    }

    private fun pin(kind: PinKind, id: String) = PinnedDownload(kind, id, id, null, 1, 1, 0, 0, 1f, 1)

    init {
        playlists.playlistsState.value = listOf(TestData.playlist("p1"), TestData.playlist("p2"))
        downloads.overview.value = DownloadOverview(
            pins = persistentListOf(pin(PinKind.Playlist, "p2"), pin(PinKind.Album, "al1")),
        )
        downloads.downloadedLibrary.value = DownloadedLibrary(songIds = setOf("s1"))
        downloads.songDownloads.value = persistentMapOf(
            "s1" to SongDownload("s1", DownloadState.Completed, 1f),
            "s2" to SongDownload("s2", DownloadState.Downloading, 0.5f),
        )
    }

    @Test
    fun `the offline status tells a missing network apart from offline mode`() = runTest {
        assertThat(view.offlineStatus.first()).isEqualTo(OfflineStatus.Online)

        offlineMode.isOffline.value = true
        assertThat(view.offlineStatus.first()).isEqualTo(OfflineStatus.ShowingDownloads)

        offlineMode.setOfflineMode(true)
        assertThat(view.offlineStatus.first()).isEqualTo(OfflineStatus.ShowingDownloadsInOfflineMode)

        offlineMode.setOfflineMode(false)
        assertThat(view.offlineStatus.first()).isEqualTo(OfflineStatus.Online)
    }

    @Test
    fun `offline narrows to downloaded music and pinned playlists`() = runTest {
        offlineMode.isOffline.value = true
        val songs = listOf("s1", "s2", "s3").map { TestData.song(it) }

        assertThat(view.playlists.first().map { it.id }).containsExactly("p2")
        assertThat(view.artistCount(ArtistFilter()).first()).isEqualTo(1)
        assertThat(view.songCount(SongFilter()).first()).isEqualTo(1)
        assertThat(view.downloadedWhileOffline.first()).isEqualTo(DownloadedLibrary(songIds = setOf("s1")))
        assertThat(view.albumFilter(AlbumFilter(starred = true)))
            .isEqualTo(AlbumFilter(starred = true, downloaded = true))
        // Only a finished download makes a row available; one still downloading does not.
        assertThat(songs.map(view.songAvailability.first()::isAvailable)).containsExactly(true, false, false).inOrder()
    }

    @Test
    fun `genres are those of downloaded music while offline`() = runTest {
        library.genresState.value = listOf(Genre("Jazz", 20, 2), Genre("Rock", 90, 9))
        library.downloadedGenresState.value = listOf(Genre("Rock", 10, 1))

        assertThat(view.genres.first().map { it.name }).containsExactly("Jazz", "Rock").inOrder()

        offlineMode.isOffline.value = true
        assertThat(view.genres.first()).containsExactly(Genre("Rock", 10, 1))
    }

    @Test
    fun `the songs tab keeps its sort and filter, limited to downloaded songs while offline`() = runTest {
        val filter = SongFilter(starred = false, downloaded = false)

        view.songs(SongSortOrder.PlayCount, filter).first()
        assertThat(library.lastSort).isEqualTo(SongSortOrder.PlayCount)
        assertThat(library.lastFilter).isEqualTo(filter)
        assertThat(view.songCount(filter).first()).isEqualTo(2)

        offlineMode.isOffline.value = true
        view.songs(SongSortOrder.RecentlyAdded, filter).first()
        assertThat(library.lastSort).isEqualTo(SongSortOrder.RecentlyAdded)
        assertThat(library.lastFilter).isEqualTo(SongFilter(starred = false, downloaded = true))
        assertThat(view.songCount(filter).first()).isEqualTo(1)
    }

    @Test
    fun `every song of the songs tab is read with its sort and filter, downloaded only while offline`() = runTest {
        val filter = SongFilter(downloaded = false)

        assertThat(view.allSongs(SongSortOrder.Year, filter)).hasSize(2)
        assertThat(library.lastSort).isEqualTo(SongSortOrder.Year)
        assertThat(library.lastFilter).isEqualTo(filter)

        offlineMode.isOffline.value = true
        assertThat(view.allSongs(SongSortOrder.Year, filter)).hasSize(1)
        assertThat(library.lastFilter).isEqualTo(SongFilter(downloaded = true))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `going offline drops the old section index before the new one`() = runTest(UnconfinedTestDispatcher()) {
        val artistCounts = mutableListOf<Int?>()
        val songCounts = mutableListOf<Int?>()
        fun MutableList<Int?>.add(index: SectionIndex?) = add(index?.itemCount)
        view.artistSections(ArtistSortOrder.Name, ArtistFilter()).onEach { artistCounts.add(it) }
            .launchIn(backgroundScope)
        view.songSections(SongSortOrder.Title, SongFilter()).onEach { songCounts.add(it) }.launchIn(backgroundScope)

        offlineMode.isOffline.value = true

        assertThat(artistCounts).containsExactly(null, 2, null, 1).inOrder()
        assertThat(songCounts).containsExactly(null, 3, null, 1).inOrder()
    }
}
