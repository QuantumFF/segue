package com.quantumff.segue.feature.library

import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.compose.collectAsLazyPagingItems
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.theme.SegueThemeConfig
import com.quantumff.segue.core.model.AlbumSortOrder
import com.quantumff.segue.core.model.Artist
import com.quantumff.segue.core.model.InitialCount
import com.quantumff.segue.core.model.LibraryTab
import com.quantumff.segue.core.model.sectionIndex
import com.quantumff.segue.core.testing.data.TestData
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Tapping Library again (DESIGN.md §3) after the fast scroller (§4.2) jumped so far that the pages at
 * the top are no longer loaded.
 */
@Config(qualifiers = "w411dp-h891dp-mdpi")
@RunWith(RobolectricTestRunner::class)
class LibraryReselectAfterJumpTest {
    @get:Rule
    val compose = createComposeRule()

    private val reselections = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val index = sectionIndex(listOf(InitialCount("a", TOTAL)))

    /** A test torn down before the thumb is gone stalls the next one's paging. */
    @After
    fun letTheThumbFade() {
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
    }

    @Test
    fun `the album grid goes to its first album`() = assertGoesToTheTop(LibraryTab.Albums)

    @Test
    fun `the song list goes to its first song`() = assertGoesToTheTop(LibraryTab.Songs)

    @Test
    fun `the song list goes to its first song at once with reduce motion`() =
        assertGoesToTheTop(LibraryTab.Songs, reduceMotion = true)

    private fun assertGoesToTheTop(tab: LibraryTab, reduceMotion: Boolean = false) {
        val manager = shadowOf(RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java))
        manager.setEnabled(true)
        manager.setTouchExplorationEnabled(true)
        show(tab, reduceMotion)
        settle()
        dragThumbToTheEnd()
        compose.onNodeWithText(name(TOTAL - 1)).assertIsDisplayed()

        assertThat(reselections.tryEmit(Unit)).isTrue()
        settle()

        compose.onNodeWithText(name(0)).assertIsDisplayed().assertIsFocused()
    }

    private fun dragThumbToTheEnd() {
        val list = compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag(LIBRARY_PAGER_TAG)))
        list.performTouchInput {
            down(center)
            moveBy(Offset(0f, -60f))
            moveBy(Offset(0f, 30f))
            moveBy(Offset(0f, 30f))
            up()
        }
        compose.waitForIdle()
        list.performTouchInput {
            down(Offset(right - 20f, 30f))
            moveTo(Offset(right - 20f, height / 2f))
            moveTo(Offset(right - 20f, height.toFloat()))
            up()
        }
        settle()
    }

    /** Long enough for a scroll and the loads it starts, in steps so each can start the next. */
    private fun settle() = repeat(6) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
    }

    private fun show(tab: LibraryTab, reduceMotion: Boolean) {
        val state = LibraryUiState(
            tab = tab,
            albumSort = AlbumSortOrder.Name,
            albumCount = TOTAL,
            songCount = TOTAL,
            albumSections = index,
            songSections = index,
        )
        val albums = paged { TestData.album(id = "%04d".format(it)).copy(name = name(it)) }
        val songs = paged { TestData.song(id = "%04d".format(it)).copy(title = name(it)) }
        val artists = flowOf(PagingData.empty<Artist>())
        compose.setContent {
            SegueTheme(config = SegueThemeConfig(reduceMotion = reduceMotion)) {
                LibraryContent(
                    state = state,
                    albums = albums.collectAsLazyPagingItems(),
                    artists = artists.collectAsLazyPagingItems(),
                    songs = songs.collectAsLazyPagingItems(),
                    onEvent = {},
                    reselections = reselections,
                )
            }
        }
    }

    private fun name(index: Int) = "Item %04d".format(index)

    /** Pages as the repositories load them: placeholders, and a refresh for a far jump. */
    private fun <T : Any> paged(item: (Int) -> T): Flow<PagingData<T>> =
        Pager(PagingConfig(pageSize = 60, enablePlaceholders = true, jumpThreshold = 180)) { SlowPages(item) }.flow

    private class SlowPages<T : Any>(private val item: (Int) -> T) : PagingSource<Int, T>() {
        override val jumpingSupported = true

        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
            delay(LOAD_MILLIS)
            val key = params.key ?: 0
            val start = if (params is LoadParams.Prepend) (key - params.loadSize).coerceAtLeast(0) else key
            val end = (if (params is LoadParams.Prepend) key else key + params.loadSize).coerceAtMost(TOTAL)
            return LoadResult.Page(
                data = (start until end).map(item),
                prevKey = start.takeIf { it > 0 },
                nextKey = end.takeIf { it < TOTAL },
                itemsBefore = start,
                itemsAfter = TOTAL - end,
            )
        }

        override fun getRefreshKey(state: PagingState<Int, T>): Int? =
            state.anchorPosition?.let { (it - state.config.initialLoadSize / 2).coerceAtLeast(0) }
    }

    private companion object {
        const val TOTAL = 2_000

        /** Longer than the wait before the screen reader is moved. */
        const val LOAD_MILLIS = 400L
    }
}
