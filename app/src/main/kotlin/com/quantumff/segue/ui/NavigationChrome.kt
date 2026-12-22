package com.quantumff.segue.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quantumff.segue.R
import com.quantumff.segue.core.designsystem.art.CoverArt
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.navigationIndicator
import com.quantumff.segue.navigation.TopLevelDestination
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** The phone navigation bar's height without the system navigation: 64, more with large text. */
@Composable
internal fun navigationBarHeight(): Dp {
    val label = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
    return SegueSizes.navigationBar + (label - LABEL_HEIGHT).coerceAtLeast(SegueSpacing.none)
}

/** A `labelMedium` line at the default font size, which the 64 is made for. */
private val LABEL_HEIGHT = 16.dp

/** A destination's label: one line, shrunk to fit its item when large text makes it too wide. */
@Composable
private fun DestinationLabel(tab: TopLevelDestination) {
    val style = MaterialTheme.typography.labelMedium
    Text(
        text = stringResource(tab.label),
        style = style,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = MIN_LABEL_SIZE, maxFontSize = style.fontSize),
    )
}

private val MIN_LABEL_SIZE = 8.sp

/**
 * Phone navigation bar (DESIGN.md §3): 64 tall plus the system navigation inset,
 * `surfaceContainer`, no tonal elevation, labels always shown, indicator pill `primary` @ 16%.
 */
@Composable
fun SegueNavigationBar(
    currentTab: TopLevelDestination,
    onTabClick: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = SegueSizes.noElevation,
        // The parent pads for the system navigation; M3's 80dp minimum is capped here.
        windowInsets = WindowInsets(0),
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .navigationBarsPadding()
            .height(navigationBarHeight()),
    ) {
        TopLevelDestination.entries.forEach { tab ->
            val selected = tab == currentTab
            NavigationBarItem(
                selected = selected,
                onClick = { onTabClick(tab) },
                icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                label = { DestinationLabel(tab) },
                alwaysShowLabel = true,
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSurface,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.navigationIndicator,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

/** Medium-width navigation rail, 80 wide beside a display cutout. */
@Composable
fun SegueNavigationRail(
    currentTab: TopLevelDestination,
    onTabClick: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
        modifier = modifier.width(SegueSizes.navigationRail + startInset()),
    ) {
        TopLevelDestination.entries.forEach { tab ->
            val selected = tab == currentTab
            NavigationRailItem(
                selected = selected,
                onClick = { onTabClick(tab) },
                icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                label = { DestinationLabel(tab) },
                alwaysShowLabel = true,
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSurface,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.navigationIndicator,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

/**
 * Expanded-width permanent sidebar, 240 wide, Feishin style: the destinations, then a "Playlists"
 * list, each with its art, that opens each playlist.
 */
@Composable
fun SegueSidebar(
    currentTab: TopLevelDestination,
    onTabClick: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
    playlists: ImmutableList<SidebarPlaylist> = persistentListOf(),
    onPlaylistClick: (String) -> Unit = {},
) {
    // One list, so a short window can scroll to the playlists.
    LazyColumn(
        modifier = modifier
            .width(SegueSizes.sidebar + startInset())
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)),
        contentPadding = PaddingValues(horizontal = SegueSpacing.md, vertical = SegueSpacing.sm),
    ) {
        items(TopLevelDestination.entries, key = { it.name }, contentType = { "destination" }) { tab ->
            val selected = tab == currentTab
            NavigationDrawerItem(
                selected = selected,
                onClick = { onTabClick(tab) },
                icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                label = { Text(stringResource(tab.label), style = MaterialTheme.typography.labelLarge) },
                shape = SegueShapes.full,
                colors = NavigationDrawerItemDefaults.colors(
                    selectedContainerColor = MaterialTheme.colorScheme.navigationIndicator,
                    unselectedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    selectedIconColor = MaterialTheme.colorScheme.onSurface,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                // M3's 56 is a drawer's; Feishin's sidebar is dense.
                modifier = Modifier.height(SegueSizes.touchTarget),
            )
        }
        item(key = "playlistsHeader", contentType = "header") {
            Text(
                text = stringResource(R.string.sidebar_playlists).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = SegueSpacing.lg)
                    .padding(top = SegueSpacing.xl, bottom = SegueSpacing.xs),
            )
        }
        if (playlists.isEmpty()) {
            item(key = "noPlaylists", contentType = "empty") {
                Text(
                    text = stringResource(R.string.sidebar_no_playlists),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = SegueSpacing.lg, vertical = SegueSpacing.xs),
                )
            }
        }
        items(playlists, key = { "playlist-${it.id}" }, contentType = { "playlist" }) { playlist ->
            SidebarPlaylistRow(playlist, onClick = { onPlaylistClick(playlist.id) })
        }
    }
}

/** A playlist's art, name and track count (Feishin). The art lines up with the destinations' icons. */
@Composable
private fun SidebarPlaylistRow(playlist: SidebarPlaylist, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SegueSpacing.md),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SegueSizes.trackRow)
            .clip(SegueShapes.md)
            .clickable(onClick = onClick)
            .padding(start = SegueSpacing.lg, end = SegueSpacing.sm, top = SegueSpacing.xs, bottom = SegueSpacing.xs),
    ) {
        CoverArt(
            coverArtId = playlist.coverArtId,
            displaySize = SegueSizes.trackRowArt,
            shape = SegueShapes.sm,
            placeholderIcon = SegueIcons.Playlists,
            modifier = Modifier.size(SegueSizes.trackRowArt),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(R.plurals.sidebar_track_count, playlist.songCount, playlist.songCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** What the start of the window loses to a display cutout or the system navigation. */
@Composable
private fun startInset(): Dp =
    WindowInsets.safeDrawing.asPaddingValues().calculateStartPadding(LocalLayoutDirection.current)

@PreviewSegueThemes
@Composable
private fun SegueNavigationBarPreview() {
    SeguePreview { SegueNavigationBar(currentTab = TopLevelDestination.Library, onTabClick = {}) }
}

@PreviewSegueThemes
@Composable
private fun SegueNavigationRailPreview() {
    SeguePreview { SegueNavigationRail(currentTab = TopLevelDestination.Home, onTabClick = {}) }
}

@PreviewSegueThemes
@Composable
private fun SegueSidebarPreview() {
    SeguePreview {
        SegueSidebar(
            currentTab = TopLevelDestination.Playlists,
            onTabClick = {},
            playlists = persistentListOf(SidebarPlaylist("1", "Road trip", coverArtId = null, songCount = 24)),
        )
    }
}
