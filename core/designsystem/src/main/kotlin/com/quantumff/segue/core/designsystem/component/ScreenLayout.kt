package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.theme.SegueBreakpoints
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing

/** The side margin of a screen [width] wide beside the navigation (DESIGN.md §2.3): 16 on compact width, 24 wider. */
fun screenMargin(width: Dp): Dp =
    if (width >= SegueBreakpoints.medium) SegueSpacing.screenMarginWide else SegueSpacing.screenMarginCompact

/**
 * What [margin] adds to the 16 that rows and top bars already keep at their sides: pad one by this to
 * line it up with the rest of a wide screen.
 */
fun extraScreenMargin(margin: Dp): Dp = margin - SegueSpacing.screenMarginCompact

/**
 * The narrowest an album or artist card gets by default in a grid [available] wide inside its margins
 * (DESIGN.md §4.2). Phones, down to 360 wide, fit three columns, or two from a [fontScale] of 1.5.
 */
fun albumGridCell(available: Dp, fontScale: Float): Dp = when {
    fontScale >= LARGE_FONT_SCALE -> LARGE_FONT_CELL
    available >= SegueBreakpoints.medium - SegueSpacing.screenMarginWide * 2 -> SegueSizes.albumGridCell
    else -> PHONE_CELL
}

private val PHONE_CELL = 100.dp
private val LARGE_FONT_CELL = 144.dp

/** As many [albumGridCell]-wide columns as fit, sharing the width. */
object AlbumGridCells : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> =
        with(GridCells.Adaptive(albumGridCell(availableSize.toDp(), fontScale))) {
            calculateCrossAxisCellSizes(availableSize, spacing)
        }
}

/**
 * Fades the content out toward its trailing edge while [scroll] can go further, so chips cut off by the
 * edge read as more to scroll to. The fade shortens as the end comes into view and is gone once there.
 */
fun Modifier.fadeTrailingEdge(scroll: ScrollState): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = minOf(TRAILING_FADE.toPx(), (scroll.maxValue - scroll.value).toFloat())
        if (fade <= 0f) return@drawWithContent
        val (start, end) = if (layoutDirection == LayoutDirection.Ltr) {
            size.width - fade to size.width
        } else {
            fade to 0f
        }
        drawRect(
            brush = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = start, endX = end),
            blendMode = BlendMode.DstIn,
        )
    }

private val TRAILING_FADE = SegueSpacing.xxxl
