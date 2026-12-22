package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import kotlin.math.abs

/**
 * Feishin's genre tile (DESIGN.md §4.2): at least 56 tall, radius `md`, `surfaceContainer`, with an 8
 * wide strip at the start in the genre's [genreColor]. [subtitle] is a muted count; [trailing] holds a
 * button, such as Shuffle albums.
 */
@Composable
fun GenreTile(
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val isDark = SegueTheme.isDark
    val strip = remember(name, isDark) { genreColor(name, isDark) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SegueSizes.genreTile)
            .clip(SegueShapes.md)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .drawBehind {
                val width = SegueSizes.genreStrip.toPx()
                val x = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - width
                drawRect(strip, topLeft = Offset(x, 0f), size = Size(width, size.height))
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = SegueSizes.genreStrip + SegueSpacing.md)
            .padding(end = if (trailing == null) SegueSpacing.md else SegueSpacing.none),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = SegueSpacing.sm)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (LocalDensity.current.fontScale >= LARGE_FONT_SCALE) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}

/**
 * Columns for a grid of [GenreTile]s [available] wide: two on a phone (one at large text, where half the
 * width no longer holds a name), and as many as keep a tile about [TILE_MIN_WIDTH] wide on anything wider.
 */
fun Density.genreTileColumns(available: Dp, spacing: Dp = SegueSpacing.gutter): Int {
    val fitting = ((available + spacing) / (TILE_MIN_WIDTH + spacing)).toInt()
    return fitting.coerceAtLeast(if (fontScale >= LARGE_FONT_SCALE) 1 else 2)
}

/** [genreTileColumns] for a lazy grid. */
object GenreTileCells : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val columns = genreTileColumns(availableSize.toDp(), spacing.toDp())
        val room = availableSize - spacing * (columns - 1)
        return List(columns) { room / columns + if (it < room % columns) 1 else 0 }
    }
}

private val TILE_MIN_WIDTH = 220.dp

/** A stable color per genre name, the same however the name is capitalised, readable on either theme. */
fun genreColor(name: String, isDark: Boolean): Color {
    val hash = name.trim().lowercase().hashCode()
    // Spread the hash, so names that differ by a letter don't land on neighbouring hues.
    val hue = abs((hash * HUE_SPREAD) % HUE_RANGE).toFloat()
    return Color.hsl(hue, STRIP_SATURATION, if (isDark) DARK_STRIP_LIGHTNESS else LIGHT_STRIP_LIGHTNESS)
}

private const val HUE_RANGE = 360
private const val HUE_SPREAD = 47
private const val STRIP_SATURATION = 0.60f
private const val DARK_STRIP_LIGHTNESS = 0.55f
private const val LIGHT_STRIP_LIGHTNESS = 0.45f

@PreviewSegueThemes
@Composable
private fun GenreTilePreview() {
    SeguePreview {
        Column(
            verticalArrangement = Arrangement.spacedBy(SegueSpacing.gutter),
            modifier = Modifier.padding(SegueSpacing.lg),
        ) {
            GenreTile(name = "Rock", onClick = {}, subtitle = "12 albums")
            GenreTile(
                name = "Electronic",
                onClick = {},
                subtitle = "9 albums",
                trailing = {
                    SegueIconButton(icon = SegueIcons.ShuffleAlbums, contentDescription = null, onClick = {})
                },
            )
            GenreTile(name = "Jazz", onClick = {})
        }
    }
}
