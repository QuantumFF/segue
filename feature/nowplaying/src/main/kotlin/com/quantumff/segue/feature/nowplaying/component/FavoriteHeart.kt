package com.quantumff.segue.feature.nowplaying.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.LocalReduceMotion
import com.quantumff.segue.core.designsystem.theme.SegueMotion
import com.quantumff.segue.core.designsystem.theme.SegueShadows
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.feature.nowplaying.NowPlayingMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The white heart a double-tap pops over the art (DESIGN.md §4.7). It shows each time [pops] goes
 * up, from the start even if one is still showing, then fades out; nothing is composed in between.
 * Back at 0 (the next track) it goes at once.
 */
@Composable
internal fun FavoriteHeart(pops: Int, modifier: Modifier = Modifier) {
    val startScale = NowPlayingMotion.favoriteHeartStartScale(LocalReduceMotion.current)
    val scale = remember { Animatable(1f) }
    val alpha = remember { Animatable(0f) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(pops) {
        if (pops == 0) {
            visible = false
            return@LaunchedEffect
        }
        scale.snapTo(startScale)
        alpha.snapTo(0f)
        visible = true
        launch { scale.animateTo(1f, SegueMotion.medium()) }
        alpha.animateTo(1f, SegueMotion.medium())
        delay(HOLD_MILLIS)
        alpha.animateTo(0f, SegueMotion.medium())
        visible = false
    }
    if (!visible) return
    val shadow = SegueTheme.colors.shadow.copy(alpha = SegueShadows.FAVORITE_HEART_ALPHA)
    val glow = remember(shadow) { Brush.radialGradient(listOf(shadow, Color.Transparent)) }
    Box(
        modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                this.alpha = alpha.value
            }
            .testTag(FAVORITE_HEART_TAG)
            .size(SegueSizes.favoriteHeart * SHADOW_SPREAD)
            .background(glow),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = SegueIcons.HeartFilled,
            contentDescription = null,
            tint = SegueTheme.colors.onArt,
            modifier = Modifier.size(SegueSizes.favoriteHeart),
        )
    }
}

/** Tags the heart, for tests. */
internal const val FAVORITE_HEART_TAG = "favoriteHeart"

/** How long the heart stays fully in, also when the system turned animations off. */
private const val HOLD_MILLIS = 400L

/** How far the soft shadow reaches, as a multiple of the heart's size. */
private const val SHADOW_SPREAD = 1.6f
