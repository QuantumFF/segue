package com.quantumff.segue.feature.artist.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.quantumff.segue.core.designsystem.component.ScreenBackground
import com.quantumff.segue.feature.artist.ArtistAlbumGroup
import com.quantumff.segue.feature.artist.ArtistAlbumsScreen
import com.quantumff.segue.feature.artist.ArtistDetailRoute
import com.quantumff.segue.feature.artist.ArtistSongsScreen
import kotlinx.serialization.Serializable

/** [artistId] is read by [com.quantumff.segue.feature.artist.ArtistViewModel] under the same key. */
@Serializable
data class ArtistRoute(val artistId: String)

fun NavController.navigateToArtist(artistId: String, navOptions: NavOptions? = null) =
    navigate(ArtistRoute(artistId), navOptions)

/** All of an artist's albums, starting at [group], an [ArtistAlbumGroup] name. */
@Serializable
data class ArtistAlbumsRoute(val artistId: String, val group: String)

fun NavController.navigateToArtistAlbums(artistId: String, group: ArtistAlbumGroup, navOptions: NavOptions? = null) =
    navigate(ArtistAlbumsRoute(artistId, group.name), navOptions)

/** All of an artist's songs, the server's top songs first. */
@Serializable
data class ArtistSongsRoute(val artistId: String)

fun NavController.navigateToArtistSongs(artistId: String, navOptions: NavOptions? = null) =
    navigate(ArtistSongsRoute(artistId), navOptions)

@Suppress("LongParameterList")
fun NavGraphBuilder.artistScreen(
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onTopSongsClick: (artistId: String) -> Unit,
    onAlbumsClick: (artistId: String, group: ArtistAlbumGroup) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    onOfflineModeSettingClick: () -> Unit,
) {
    composable<ArtistRoute> {
        ScreenBackground {
            ArtistDetailRoute(
                onBackClick = onBackClick,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onTopSongsClick = onTopSongsClick,
                onAlbumsClick = onAlbumsClick,
                onAddToPlaylist = onAddToPlaylist,
                onOfflineModeSettingClick = onOfflineModeSettingClick,
            )
        }
    }
}

/** The full lists the artist page's section headers open. */
fun NavGraphBuilder.artistListScreens(
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onAddToPlaylist: (List<String>) -> Unit,
    onOfflineModeSettingClick: () -> Unit,
) {
    composable<ArtistAlbumsRoute> {
        ScreenBackground {
            ArtistAlbumsScreen(
                onBackClick = onBackClick,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onAddToPlaylist = onAddToPlaylist,
                onOfflineModeSettingClick = onOfflineModeSettingClick,
            )
        }
    }
    composable<ArtistSongsRoute> {
        ScreenBackground {
            ArtistSongsScreen(
                onBackClick = onBackClick,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onAddToPlaylist = onAddToPlaylist,
                onOfflineModeSettingClick = onOfflineModeSettingClick,
            )
        }
    }
}
