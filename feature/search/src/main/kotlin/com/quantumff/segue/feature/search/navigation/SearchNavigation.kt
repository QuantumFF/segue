package com.quantumff.segue.feature.search.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.quantumff.segue.core.designsystem.component.ScreenBackground
import com.quantumff.segue.feature.search.SearchScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
data object SearchRoute

/**
 * @param focusOnArrival the user has just switched to the Search tab, read where it is used so a
 *   switch recomposes this screen alone. The field takes focus if the query is empty.
 * @param onArrivalHandle the screen has acted on [focusOnArrival]: clear it.
 * @param reselections Search tapped again while this screen is showing.
 */
fun NavGraphBuilder.searchScreen(
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onGenreClick: (String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    onPlaylistClick: (String) -> Unit,
    focusOnArrival: () -> Boolean,
    onArrivalHandle: () -> Unit,
    reselections: Flow<Unit>,
) {
    composable<SearchRoute> {
        ScreenBackground {
            SearchScreen(
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onGenreClick = onGenreClick,
                onAddToPlaylist = onAddToPlaylist,
                onPlaylistClick = onPlaylistClick,
                focusOnArrival = focusOnArrival(),
                onArrivalHandle = onArrivalHandle,
                reselections = reselections,
            )
        }
    }
}
