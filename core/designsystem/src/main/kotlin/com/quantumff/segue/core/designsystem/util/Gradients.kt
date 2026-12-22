package com.quantumff.segue.core.designsystem.util

import androidx.compose.ui.graphics.Color

/**
 * Gradient stops that hold [color] from 0 to [from], then fade it out by [to], easing in and out of the
 * fade. A straight fade changes slope at both ends, which reads as an edge over a smooth backdrop.
 */
fun fadeOutStops(color: Color, from: Float, to: Float = 1f): Array<Pair<Float, Color>> = Array(FADE_STEPS + 1) { step ->
    val t = step.toFloat() / FADE_STEPS
    val eased = t * t * (3f - 2f * t)
    (from + (to - from) * t) to color.copy(alpha = color.alpha * (1f - eased))
}

private const val FADE_STEPS = 10
