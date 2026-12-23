package com.quantumff.segue.core.designsystem.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Spacing scale, DESIGN.md §2.3. */
object SegueSpacing {
    val none = 0.dp
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp

    /** Screen side margin on compact width. */
    val screenMarginCompact = lg

    /** Screen side margin on medium and expanded width. */
    val screenMarginWide = xl

    /** Grid gutter and carousel item spacing. */
    val gutter = md

    /** Gap between Home sections. */
    val sectionGap = xl
}

/** Radius tokens, DESIGN.md §2.3. */
object SegueRadius {
    val xs = 2.dp
    val sm = 4.dp
    val md = 6.dp
    val lg = 12.dp
    val xl = 16.dp
}

/** Shapes keyed by radius token. `full` is [CircleShape]. */
object SegueShapes {
    val xs = RoundedCornerShape(SegueRadius.xs)
    val sm = RoundedCornerShape(SegueRadius.sm)
    val md = RoundedCornerShape(SegueRadius.md)
    val lg = RoundedCornerShape(SegueRadius.lg)
    val xl = RoundedCornerShape(SegueRadius.xl)
    val full = CircleShape
    val sheetTop = RoundedCornerShape(topStart = SegueRadius.xl, topEnd = SegueRadius.xl)
}

internal val SegueMaterialShapes = Shapes(
    extraSmall = SegueShapes.xs,
    small = SegueShapes.sm,
    medium = SegueShapes.md,
    large = SegueShapes.lg,
    extraLarge = SegueShapes.xl,
)

/** Component sizes from DESIGN.md §3 to §5. */
object SegueSizes {
    val touchTarget = 48.dp
    val icon = 24.dp
    val iconSmall = 20.dp
    val iconTransport = 28.dp
    val badge = 16.dp
    val explicitBadge = 14.dp

    val trackRow = 56.dp
    val trackRowDense = 48.dp
    val trackRowArt = 40.dp
    val trackNumberWidth = 32.dp
    val mediaRow = 64.dp
    val mediaRowArt = 48.dp
    val overflowButton = 40.dp

    val sectionHeader = 48.dp
    val topBar = 56.dp
    val detailTopBarPlay = 36.dp
    val sheetRow = 48.dp
    val sheetHeaderArt = 48.dp

    val navigationBar = 64.dp
    val navigationRail = 80.dp
    val sidebar = 240.dp
    val miniPlayer = 64.dp
    val miniPlayerArt = 48.dp
    val miniPlayerProgress = 2.dp
    val playerBar = 80.dp
    val playerBarArt = 56.dp
    val playerBarPlay = 40.dp

    /** Around the player bar's 40 play circle, 2 clear of it. */
    val playerBarBufferingRing = 48.dp

    val miniPlayerPlay = 40.dp

    /** Around the mini player's 40 play circle, as wide as its 48 target. */
    val miniPlayerBufferingRing = 48.dp
    val bufferingRingStroke = 2.dp
    val volumeSlider = 96.dp

    val heroArtCompact = 200.dp
    val heroPillWidth = 64.dp
    val heroPillHeight = 40.dp
    val heroArtWide = 250.dp
    val heroArtArtist = 160.dp

    /** The short hero's art, as tall as the text beside it (DESIGN.md §5.4). */
    val heroArtShort = 88.dp
    val heroWideMinHeight = 340.dp
    val heroWideBreakpoint = SegueBreakpoints.medium

    /** Under this window height the hero drops its min height and caps its art (DESIGN.md §5.4). */
    val heroShortBreakpoint = 480.dp
    val heroTintOverhang = 64.dp
    val nowPlayingArtMax = 400.dp

    /** The heart a double-tap pops over the Now Playing art. */
    val favoriteHeart = 96.dp
    val loginMaxWidth = 400.dp
    val primaryPlayButton = 56.dp

    val albumCard = 144.dp
    val albumCardSmall = 112.dp
    val albumCardLarge = 176.dp
    val albumGridCell = 112.dp
    val artistCircle = 96.dp

    val genreTile = 56.dp
    val genreStrip = 8.dp
    val favoriteBadgeIcon = 14.dp
    val selectionToolbar = 56.dp
    val selectionRing = 2.dp
    val quickAction = 56.dp

    /** One star of a rating, side by side with the others. */
    val ratingStar = 28.dp
    val chip = 32.dp
    val pill = 28.dp
    val spinner = 20.dp
    val spinnerStroke = 2.dp
    val progressLine = 2.dp
    val equalizerBar = 3.dp
    val hairline = 1.dp
    val fastScrollBubble = 56.dp

    /** Flat tonal surfaces only: M3 tonal elevation is always 0 (DESIGN.md §2.4). */
    val noElevation = 0.dp
}

/** The only three shadows allowed, all outside scrolling lists (DESIGN.md §2.4). */
object SegueShadows {
    val heroArt = 8.dp
    const val HERO_ART_ALPHA = 0.5f
    val nowPlayingArt = 24.dp
    const val NOW_PLAYING_ART_ALPHA = 0.3f
    val nowPlayingArtOffsetY = 8.dp
    val featureCarouselArt = 20.dp
    const val FEATURE_CAROUSEL_ART_ALPHA = 0.5f
    const val FAVORITE_HEART_ALPHA = 0.4f
}

/** Window width classes (DESIGN.md §3): compact < 600, medium 600 to 839, expanded ≥ 840. */
object SegueBreakpoints {
    val medium = 600.dp
    val expanded = 840.dp
}
