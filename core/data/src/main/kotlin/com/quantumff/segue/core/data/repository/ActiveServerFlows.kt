package com.quantumff.segue.core.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.map
import com.quantumff.segue.core.data.session.SubsonicClientProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Re-subscribes to [query] whenever the active server changes; emits [empty] when signed out. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> SubsonicClientProvider.forActiveServer(empty: T, query: (serverId: String) -> Flow<T>): Flow<T> =
    activeServerId.flatMapLatest { serverId -> if (serverId == null) flowOf(empty) else query(serverId) }

internal fun <E, M> SubsonicClientProvider.listForActiveServer(
    query: (serverId: String) -> Flow<List<E>>,
    mapper: (E) -> M,
): Flow<ImmutableList<M>> = forActiveServer(persistentListOf()) { serverId ->
    query(serverId).map { rows -> rows.map(mapper).toImmutableList() }
}

internal fun <E : Any, M : Any> SubsonicClientProvider.pagedForActiveServer(
    source: (serverId: String) -> PagingSource<Int, E>,
    mapper: (E) -> M,
): Flow<PagingData<M>> = forActiveServer(PagingData.empty()) { serverId ->
    Pager(PagingConfig(PAGE_SIZE, enablePlaceholders = true, jumpThreshold = JUMP_THRESHOLD)) { source(serverId) }
        .flow
        .map { page -> page.map(mapper) }
}

/**
 * Every row of the paged list that [source] makes, read at once: the same query, so the same order. A
 * source that the database outdated before it was read is replaced by a new one.
 */
internal suspend fun <E : Any> readAll(source: () -> PagingSource<Int, E>): List<E> {
    val params = PagingSource.LoadParams.Refresh<Int>(key = null, Int.MAX_VALUE, placeholdersEnabled = false)
    while (true) {
        when (val result = source().load(params)) {
            is PagingSource.LoadResult.Page -> return result.data
            is PagingSource.LoadResult.Error -> throw result.throwable
            is PagingSource.LoadResult.Invalid -> Unit
        }
    }
}

private const val PAGE_SIZE = 60

/**
 * How far past the loaded items the list must get, as after a fast scroller drag, to load around
 * that place at once instead of every page on the way.
 */
private const val JUMP_THRESHOLD = 3 * PAGE_SIZE
