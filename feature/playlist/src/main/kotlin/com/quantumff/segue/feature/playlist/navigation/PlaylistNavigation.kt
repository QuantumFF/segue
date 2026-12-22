package com.quantumff.segue.feature.playlist.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.quantumff.segue.core.designsystem.component.ScreenBackground
import com.quantumff.segue.feature.playlist.PlaylistScreen
import com.quantumff.segue.feature.playlist.PlaylistsScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.Serializable

/** The Playlists tab root. */
@Serializable
data object PlaylistsRoute

/** [playlistId] is read by name from the SavedStateHandle (PlaylistViewModel.PLAYLIST_ID_KEY). */
@Serializable
data class PlaylistRoute(val playlistId: String)

fun NavController.navigateToPlaylist(playlistId: String, navOptions: NavOptions? = null) =
    navigate(PlaylistRoute(playlistId), navOptions)

fun NavGraphBuilder.playlistsScreen(
    onAccountClick: () -> Unit,
    onOfflineModeSettingClick: () -> Unit,
    onPlaylistClick: (String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    reselections: Flow<Unit> = emptyFlow(),
) {
    composable<PlaylistsRoute> {
        ScreenBackground {
            PlaylistsScreen(
                onAccountClick = onAccountClick,
                onOfflineModeSettingClick = onOfflineModeSettingClick,
                onPlaylistClick = onPlaylistClick,
                onAddToPlaylist = onAddToPlaylist,
                reselections = reselections,
            )
        }
    }
}

fun NavGraphBuilder.playlistScreen(
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    onOfflineModeSettingClick: () -> Unit,
) {
    composable<PlaylistRoute> {
        ScreenBackground {
            PlaylistScreen(
                onBackClick = onBackClick,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onAddToPlaylist = onAddToPlaylist,
                onOfflineModeSettingClick = onOfflineModeSettingClick,
            )
        }
    }
}
