package com.quantumff.segue.core.data.repository

import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.testing.FakeClientProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A fast scroller drag lands far from the loaded pages. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PagedJumpTest {
    private val loadedRanges = mutableListOf<IntRange>()

    @Test
    fun `a jump far into a paged list loads the destination and not the pages on the way`() = runTest {
        val flow = FakeClientProvider().pagedForActiveServer(source = { Numbers() }, mapper = { it })
        val list = object : PagingDataPresenter<Int>(StandardTestDispatcher(testScheduler)) {
            override suspend fun presentPagingDataEvent(event: PagingDataEvent<Int>) = Unit
        }
        val job = launch { flow.collectLatest(list::collectFrom) }
        advanceUntilIdle()
        assertThat(list.size).isEqualTo(TOTAL)
        loadedRanges.clear()

        // The drag passes other places on its way.
        list[2_000]
        list[4_000]
        advanceUntilIdle()

        assertThat(list.size).isEqualTo(TOTAL)
        assertThat(list.peek(4_000)).isEqualTo(4_000)
        assertThat(loadedRanges.filter { 1_000 in it || 3_000 in it }).isEmpty()
        job.cancel()
    }

    /** The numbers up to [TOTAL], loaded by position as Room's paging source does. */
    private inner class Numbers : PagingSource<Int, Int>() {
        override val jumpingSupported = true

        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Int> {
            // A query takes a while, in which a jump can overtake it.
            delay(1)
            val key = params.key ?: 0
            val start = if (params is LoadParams.Prepend) (key - params.loadSize).coerceAtLeast(0) else key
            val end = (if (params is LoadParams.Prepend) key else key + params.loadSize).coerceAtMost(TOTAL)
            loadedRanges += start until end
            return LoadResult.Page(
                data = (start until end).toList(),
                prevKey = start.takeIf { it > 0 },
                nextKey = end.takeIf { it < TOTAL },
                itemsBefore = start,
                itemsAfter = TOTAL - end,
            )
        }

        override fun getRefreshKey(state: PagingState<Int, Int>): Int? =
            state.anchorPosition?.let { (it - state.config.initialLoadSize / 2).coerceAtLeast(0) }
    }

    private companion object {
        const val TOTAL = 5_000
    }
}
