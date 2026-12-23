package com.quantumff.segue.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * The neutral palette from docs/DESIGN.md §2.1. Neutrals are pure gray and never tinted by
 * dynamic color, so every [ColorScheme] is built from one of these plus an [AccentColors].
 */
@Immutable
internal data class NeutralPalette(
    val isDark: Boolean,
    val background: Color,
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val error: Color,
    val success: Color,
    val scrim: Color,
    /** How strongly `primaryContainer` mixes the accent into the surface. */
    val containerAccentAlpha: Float,
)

internal object SeguePalettes {
    val Dark = NeutralPalette(
        isDark = true,
        background = Color(0xFF0C0C0C),
        surfaceContainerLowest = Color(0xFF080808),
        surfaceContainerLow = Color(0xFF101010),
        surfaceContainer = Color(0xFF141414),
        surfaceContainerHigh = Color(0xFF1C1C1C),
        surfaceContainerHighest = Color(0xFF242424),
        onSurface = Color(0xFFE1E1E1),
        onSurfaceVariant = Color(0xFF969696),
        outline = Color(0xFF6E6E6E),
        outlineVariant = Color.White.copy(alpha = 0.10f),
        error = Color(0xFFE5484D),
        success = Color(0xFF3DCC5C),
        scrim = Color.Black.copy(alpha = 0.60f),
        containerAccentAlpha = 0.16f,
    )

    val Black = NeutralPalette(
        isDark = true,
        background = Color(0xFF000000),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF050505),
        surfaceContainer = Color(0xFF0A0A0A),
        surfaceContainerHigh = Color(0xFF121212),
        surfaceContainerHighest = Color(0xFF1A1A1A),
        onSurface = Color(0xFFE1E1E1),
        onSurfaceVariant = Color(0xFF8C8C8C),
        outline = Color(0xFF6B6B6B),
        outlineVariant = Color.White.copy(alpha = 0.08f),
        error = Color(0xFFE5484D),
        success = Color(0xFF3DCC5C),
        scrim = Color.Black.copy(alpha = 0.70f),
        containerAccentAlpha = 0.16f,
    )

    val Light = NeutralPalette(
        isDark = false,
        background = Color(0xFFF5F5F5),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFEFEFEF),
        surfaceContainer = Color(0xFFE9E9E9),
        surfaceContainerHigh = Color(0xFFE1E1E1),
        surfaceContainerHighest = Color(0xFFD8D8D8),
        onSurface = Color(0xFF191919),
        onSurfaceVariant = Color(0xFF505050),
        outline = Color(0xFF858585),
        outlineVariant = Color.Black.copy(alpha = 0.14f),
        error = Color(0xFFD93025),
        success = Color(0xFF1E8E3E),
        scrim = Color.Black.copy(alpha = 0.40f),
        containerAccentAlpha = 0.12f,
    )
}

/** Alpha tokens (DESIGN.md §2.1, §2.4, §4.7, §5.4, §5.6, §5.8). */
object SegueAlpha {
    /** Unavailable rows (offline, not downloaded). */
    const val DISABLED = 0.38f

    /** Navigation indicator pill: `primary` @ 16% (DESIGN.md §3). */
    const val NAV_INDICATOR = 0.16f

    /** A multi-selected row's fill: `primary` @ 16%, like the indicator pill (DESIGN.md §5.10). */
    const val SELECTED = 0.16f

    /** The dark disc behind a small mark on art, such as a favorite's heart: the same in every theme. */
    const val ART_MARK = 0.60f

    /** The unplayed part of the player bar's seek line, and the rest of its volume bar. */
    const val SEEK_TRACK = 0.20f

    /** Secondary text over art. */
    const val ON_ART_MUTED = 0.70f

    /** Hero "Blurred art" bitmap opacity, and the `background` gradient over it (top 5%). */
    const val HERO_BLURRED_ART = 0.70f
    const val HERO_BLUR_GRADIENT_TOP = 0.05f

    /** Now Playing "Blurred art" shade: black 30% at the top to 85% at the bottom. */
    const val NOW_PLAYING_SHADE_TOP = 0.30f
    const val NOW_PLAYING_SHADE_BOTTOM = 0.85f

    /** Now Playing top bar shade: black behind the top bar, over the backdrop, fading out down the window. */
    const val NOW_PLAYING_TOP_BAR_SHADE = 0.55f

    /** Anti-banding noise over art backdrops. */
    const val ART_NOISE = 0.04f

    /** Pill fill: `background` @ 50%. */
    const val PILL_FILL = 0.5f

    /** Skeleton pulse lower bound (pulses to 1.0). */
    const val SKELETON_MIN = 0.5f
}

/** The accent roles that may vary (fixed preset, Material You, or album art). */
@Immutable
data class AccentColors(
    val primary: Color,
    val onPrimary: Color = Color.White,
    val secondary: Color = primary,
    val onSecondary: Color = onPrimary,
    val tertiary: Color = primary,
    val onTertiary: Color = onPrimary,
    /** Null means "primary @ 16% (12% light) over the surface", per DESIGN.md. */
    val primaryContainer: Color? = null,
    val onPrimaryContainer: Color? = null,
    val secondaryContainer: Color? = null,
    val onSecondaryContainer: Color? = null,
    val tertiaryContainer: Color? = null,
    val onTertiaryContainer: Color? = null,
)

/** Colors outside the M3 [ColorScheme]. Read with `SegueTheme.colors`. */
@Immutable
data class SegueExtendedColors(
    /** Download done, success states. */
    val success: Color,
    /** Filled rating stars: amber, as in Feishin, so they don't read as an accent or a favorite. */
    val rating: Color,
    /** Primary text and icons drawn over album art (Now Playing, feature carousel). */
    val onArt: Color,
    /** Secondary text over album art. */
    val onArtMuted: Color,
    /** Fill of the main play buttons: white, or black in the light theme (Feishin, DESIGN.md §2.1). */
    val play: Color,
    /** Icons on [play]. */
    val onPlay: Color,
    /** Gradient end for art backdrops. */
    val artShade: Color,
    /** The disc behind a small mark on art (the empty selection circle, a favorite's heart). */
    val artMark: Color,
    /** Base color of the four allowed shadows (DESIGN.md §2.4); apply the per-shadow alpha. */
    val shadow: Color,
    /** Containers for chips, banners and rows drawn over art, under [onArt] content. */
    val artContainers: ArtContainerColors,
)

/**
 * Containers over art, such as the chips, banners and dragged rows in Now Playing's panels (DESIGN.md
 * §4.7). They hold light [SegueExtendedColors.onArt] content, so they're dark in every theme, and
 * opaque, since some float over other content: Dark and Black use their own containers, and Light
 * uses Dark's.
 */
@Immutable
data class ArtContainerColors(
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
)

private fun NeutralPalette.artContainers(): ArtContainerColors {
    val dark = if (isDark) this else SeguePalettes.Dark
    return ArtContainerColors(
        surfaceContainerLowest = dark.surfaceContainerLowest,
        surfaceContainerLow = dark.surfaceContainerLow,
        surfaceContainer = dark.surfaceContainer,
        surfaceContainerHigh = dark.surfaceContainerHigh,
        surfaceContainerHighest = dark.surfaceContainerHighest,
    )
}

internal val LocalSegueColors = staticCompositionLocalOf {
    SegueExtendedColors(
        success = SeguePalettes.Dark.success,
        rating = RATING_ON_DARK,
        onArt = Color.White,
        onArtMuted = Color.White.copy(alpha = SegueAlpha.ON_ART_MUTED),
        play = Color.White,
        onPlay = Color.Black,
        artShade = Color.Black,
        artMark = Color.Black.copy(alpha = SegueAlpha.ART_MARK),
        shadow = Color.Black,
        artContainers = SeguePalettes.Dark.artContainers(),
    )
}

private val RATING_ON_DARK = Color(0xFFFCC419)

/** Darker, for 3:1 against the light theme's hero tints. */
private val RATING_ON_LIGHT = Color(0xFFA85D00)

internal fun NeutralPalette.extendedColors() = SegueExtendedColors(
    success = success,
    rating = if (isDark) RATING_ON_DARK else RATING_ON_LIGHT,
    onArt = Color.White,
    onArtMuted = Color.White.copy(alpha = SegueAlpha.ON_ART_MUTED),
    play = if (isDark) Color.White else Color.Black,
    onPlay = if (isDark) Color.Black else Color.White,
    artShade = Color.Black,
    artMark = Color.Black.copy(alpha = SegueAlpha.ART_MARK),
    shadow = Color.Black,
    artContainers = artContainers(),
)

/**
 * Navigation indicator pill: `primary` @ 16% in every accent mode, including Material You
 * (whose dynamic `secondaryContainer` would otherwise be used by M3).
 */
val ColorScheme.navigationIndicator: Color
    get() = primary.copy(alpha = SegueAlpha.NAV_INDICATOR)

/** Builds the M3 scheme: neutrals from [this], accent roles from [accent]. Tonal elevation is unused. */
internal fun NeutralPalette.colorScheme(accent: AccentColors): ColorScheme {
    val tintedContainer = accent.primary.copy(alpha = containerAccentAlpha).compositeOver(background)
    val errorContainer = error.copy(alpha = containerAccentAlpha).compositeOver(background)
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    // Snackbars: a light chip on dark themes, a dark chip on the light theme.
    val inverseSurface = if (isDark) onSurface else SeguePalettes.Dark.surfaceContainerHigh
    return base.copy(
        primary = accent.primary,
        onPrimary = accent.onPrimary,
        primaryContainer = accent.primaryContainer ?: tintedContainer,
        onPrimaryContainer = accent.onPrimaryContainer ?: onSurface,
        inversePrimary = accent.primary.readableAsTextOn(inverseSurface),
        secondary = accent.secondary,
        onSecondary = accent.onSecondary,
        // M3 uses secondaryContainer for the navigation indicator pill: primary @ 16%.
        secondaryContainer = accent.secondaryContainer ?: tintedContainer,
        onSecondaryContainer = accent.onSecondaryContainer ?: onSurface,
        tertiary = accent.tertiary,
        onTertiary = accent.onTertiary,
        tertiaryContainer = accent.tertiaryContainer ?: tintedContainer,
        onTertiaryContainer = accent.onTertiaryContainer ?: onSurface,
        background = background,
        onBackground = onSurface,
        surface = background,
        onSurface = onSurface,
        surfaceVariant = surfaceContainerHighest,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = accent.primary,
        inverseSurface = inverseSurface,
        inverseOnSurface = if (isDark) SeguePalettes.Light.onSurface else SeguePalettes.Dark.onSurface,
        error = error,
        onError = Color.White,
        errorContainer = errorContainer,
        onErrorContainer = onSurface,
        outline = outline,
        outlineVariant = outlineVariant,
        scrim = scrim,
        surfaceBright = surfaceContainerHighest,
        surfaceDim = background,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
    )
}
