package io.github.chibisueru.telegramdrive.desktop.ui

import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.shared.ui.schemeFrom
import io.github.chibisueru.telegramdrive.shared.ui.ExpressiveTheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

/**
 * [themeMode]: 0 follows the desktop's dark/light setting, 1 light, 2 dark.
 * [systemAccent]: build the colors from the desktop's accent color (like Material You on
 * Android); falls back to the app's own Telegram blue when the desktop doesn't have one.
 */
@Composable
fun TgDriveTheme(themeMode: Int, systemAccent: Boolean = true, content: @Composable () -> Unit) {
    val look by SystemLookWatcher.look.collectAsState()
    val dark = when (themeMode) {
        1 -> false
        2 -> true
        else -> look.dark ?: isSystemInDarkTheme()
    }
    val accent = look.accent.takeIf { systemAccent }
    // The desktop shell's own scheme, color for color, when it was made for the same mode.
    val palette = look.palette.takeIf { systemAccent && look.paletteDark == dark }
    val scheme = remember(accent, palette, dark) {
        palette?.let { schemeFromPalette(it, dark) } ?: accent?.let { schemeFrom(it, dark) } ?: if (dark) io.github.chibisueru.telegramdrive.shared.ui.HexDarkColors else io.github.chibisueru.telegramdrive.shared.ui.HexLightColors
    }
    val own = scheme === io.github.chibisueru.telegramdrive.shared.ui.HexDarkColors
    ExpressiveTheme(scheme) {
      androidx.compose.runtime.CompositionLocalProvider(io.github.chibisueru.telegramdrive.shared.ui.LocalHexBackdrop provides own) {
        // Right-click menus in the theme too.
        // Scrollbars wide enough to grab, and in the theme's colors, darker under the mouse.
        val scrollbar = androidx.compose.foundation.ScrollbarStyle(
            minimalHeight = 48.dp, thickness = 10.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(5.dp), hoverDurationMillis = 150,
            unhoverColor = scheme.onSurface.copy(alpha = 0.28f), hoverColor = scheme.primary.copy(alpha = 0.75f),
        )
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.LocalContextMenuRepresentation provides ThemedContextMenu,
            androidx.compose.foundation.LocalScrollbarStyle provides scrollbar, content = content,
        )
      }
    }
}

/**
 * A color scheme from a palette in matugen's naming ("primary", "on_primary_container", …), as
 * iNiR writes it; colors it leaves out come from a scheme seeded with its primary color.
 */
fun schemeFromPalette(p: Map<String, Int>, dark: Boolean): ColorScheme {
    val base = schemeFrom(p.getValue("primary"), dark)
    fun c(key: String, fallback: Color) = p[key]?.let(::Color) ?: fallback
    return base.copy(
        primary = c("primary", base.primary), onPrimary = c("on_primary", base.onPrimary),
        primaryContainer = c("primary_container", base.primaryContainer), onPrimaryContainer = c("on_primary_container", base.onPrimaryContainer),
        inversePrimary = c("inverse_primary", base.inversePrimary),
        secondary = c("secondary", base.secondary), onSecondary = c("on_secondary", base.onSecondary),
        secondaryContainer = c("secondary_container", base.secondaryContainer), onSecondaryContainer = c("on_secondary_container", base.onSecondaryContainer),
        tertiary = c("tertiary", base.tertiary), onTertiary = c("on_tertiary", base.onTertiary),
        tertiaryContainer = c("tertiary_container", base.tertiaryContainer), onTertiaryContainer = c("on_tertiary_container", base.onTertiaryContainer),
        background = c("background", base.background), onBackground = c("on_background", base.onBackground),
        surface = c("surface", base.surface), onSurface = c("on_surface", base.onSurface),
        surfaceVariant = c("surface_variant", base.surfaceVariant), onSurfaceVariant = c("on_surface_variant", base.onSurfaceVariant),
        surfaceTint = c("surface_tint", base.surfaceTint),
        inverseSurface = c("inverse_surface", base.inverseSurface), inverseOnSurface = c("inverse_on_surface", base.inverseOnSurface),
        error = c("error", base.error), onError = c("on_error", base.onError),
        errorContainer = c("error_container", base.errorContainer), onErrorContainer = c("on_error_container", base.onErrorContainer),
        outline = c("outline", base.outline), outlineVariant = c("outline_variant", base.outlineVariant), scrim = c("scrim", base.scrim),
        surfaceBright = c("surface_bright", base.surfaceBright), surfaceDim = c("surface_dim", base.surfaceDim),
        surfaceContainer = c("surface_container", base.surfaceContainer), surfaceContainerHigh = c("surface_container_high", base.surfaceContainerHigh),
        surfaceContainerHighest = c("surface_container_highest", base.surfaceContainerHighest), surfaceContainerLow = c("surface_container_low", base.surfaceContainerLow),
        surfaceContainerLowest = c("surface_container_lowest", base.surfaceContainerLowest),
    )
}
