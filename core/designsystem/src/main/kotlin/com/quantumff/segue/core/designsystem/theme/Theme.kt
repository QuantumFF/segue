package com.quantumff.segue.core.designsystem.theme

import android.content.Context
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.quantumff.segue.core.designsystem.art.ArtColors

/**
 * Segue's theme (DESIGN.md §2). Neutrals come from [SegueThemeConfig.themeMode]; the accent comes
 * from [SegueThemeConfig.accentSource].
 *
 * @param artColors colors of the current track's art. Used when the accent source is
 *   [AccentSource.AlbumArt]; the accent animates to the new color over `long` (300ms).
 * @param systemDark whether the system is in dark mode. Previews and tests override it.
 */
@Composable
fun SegueTheme(
    config: SegueThemeConfig = SegueThemeConfig(),
    artColors: ArtColors? = null,
    systemDark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = config.themeMode.palette(systemDark)
    val context = LocalContext.current
    val accent = when (config.accentSource) {
        AccentSource.Fixed -> config.accentPreset.accentColors(palette.isDark)

        AccentSource.MaterialYou ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val dynamic = remember(context, palette.isDark) {
                    if (palette.isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                }
                dynamic.accentColors()
            } else {
                config.accentPreset.accentColors(palette.isDark)
            }

        AccentSource.AlbumArt -> {
            val target = artColors?.accent(palette.isDark)
                ?: config.accentPreset.accentColors(palette.isDark).primary
            val animated by animateColorAsState(
                targetValue = target,
                animationSpec = SegueMotion.longEnter(),
                label = "artAccent",
            )
            // Art accents can be light (L up to 0.70 on dark), so pick readable content.
            AccentColors(primary = animated, onPrimary = animated.readableContent())
        }
    }
    val colorScheme = remember(palette, accent) { palette.colorScheme(accent) }
    val extended = remember(palette) { palette.extendedColors() }
    val reduceMotion = config.reduceMotion || remember(context) { context.systemAnimationsDisabled() }

    CompositionLocalProvider(
        LocalSegueColors provides extended,
        LocalDarkTheme provides palette.isDark,
        LocalReduceMotion provides reduceMotion,
        LocalBaseColorScheme provides colorScheme,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SegueTypography,
            shapes = SegueMaterialShapes,
            content = content,
        )
    }
}

/** Accessors for Segue-specific theme values. Colors, type and shapes use [MaterialTheme]. */
object SegueTheme {
    val colors: SegueExtendedColors
        @Composable @ReadOnlyComposable
        get() = LocalSegueColors.current

    /**
     * The accent for text: `primary`, moved in lightness until it is 4.5:1 on cards, sheets and dialogs,
     * and so on the background too (DESIGN.md §2.1). Fills and icons stay `primary`.
     */
    val accentText: Color
        @Composable
        get() {
            val scheme = MaterialTheme.colorScheme
            return remember(scheme.primary, scheme.surfaceContainerHigh) {
                scheme.primary.readableAsTextOn(scheme.surfaceContainerHigh)
            }
        }

    /** True for the Dark and Black palettes. */
    val isDark: Boolean
        @Composable @ReadOnlyComposable
        get() = LocalDarkTheme.current
}

private val LocalDarkTheme = staticCompositionLocalOf { true }

// Not static: with the album-art accent the scheme animates, and only popups read it.
private val LocalBaseColorScheme = compositionLocalOf<ColorScheme?> { null }

/**
 * Draws [content] in the app's own colors, undoing a local re-theme such as Now Playing's on-art
 * panels. For menus and dialogs opened from such content, which sit on ordinary surfaces.
 */
@Composable
fun SegueBaseColors(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LocalBaseColorScheme.current ?: MaterialTheme.colorScheme,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        content = content,
    )
}

/**
 * Segue's color scheme for surfaces drawn outside the app's Compose tree, such as home-screen
 * widgets: the neutral palette with Material You accents on API 31+, else [AccentPreset.Blue].
 */
fun segueColorScheme(context: Context, dark: Boolean): ColorScheme {
    val palette = if (dark) SeguePalettes.Dark else SeguePalettes.Light
    val accent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).accentColors()
    } else {
        AccentPreset.Blue.accentColors(dark)
    }
    return palette.colorScheme(accent)
}

private fun AccentPreset.accentColors(isDark: Boolean) = AccentColors(primary = if (isDark) dark else light)

/** Material You: only the accent roles, never the neutrals (DESIGN.md §2.1). */
private fun ColorScheme.accentColors() = AccentColors(
    primary = primary,
    onPrimary = onPrimary,
    secondary = secondary,
    onSecondary = onSecondary,
    tertiary = tertiary,
    onTertiary = onTertiary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = onSecondaryContainer,
    tertiaryContainer = tertiaryContainer,
    onTertiaryContainer = onTertiaryContainer,
)
