package io.github.chibisueru.telegramdrive.shared.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.score.Score
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A full Material 3 color scheme generated from one seed color (the "tonal spot" style Android uses). */
fun schemeFrom(seed: Int, dark: Boolean): ColorScheme {
    val s = SchemeTonalSpot(Hct.fromInt(seed), dark, 0.0)
    fun c(argb: Int) = Color(argb)
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = c(s.primary), onPrimary = c(s.onPrimary),
        primaryContainer = c(s.primaryContainer), onPrimaryContainer = c(s.onPrimaryContainer),
        inversePrimary = c(s.inversePrimary),
        secondary = c(s.secondary), onSecondary = c(s.onSecondary),
        secondaryContainer = c(s.secondaryContainer), onSecondaryContainer = c(s.onSecondaryContainer),
        tertiary = c(s.tertiary), onTertiary = c(s.onTertiary),
        tertiaryContainer = c(s.tertiaryContainer), onTertiaryContainer = c(s.onTertiaryContainer),
        background = c(s.background), onBackground = c(s.onBackground),
        surface = c(s.surface), onSurface = c(s.onSurface),
        surfaceVariant = c(s.surfaceVariant), onSurfaceVariant = c(s.onSurfaceVariant),
        surfaceTint = c(s.surfaceTint),
        inverseSurface = c(s.inverseSurface), inverseOnSurface = c(s.inverseOnSurface),
        error = c(s.error), onError = c(s.onError),
        errorContainer = c(s.errorContainer), onErrorContainer = c(s.onErrorContainer),
        outline = c(s.outline), outlineVariant = c(s.outlineVariant), scrim = c(s.scrim),
        surfaceBright = c(s.surfaceBright), surfaceDim = c(s.surfaceDim),
        surfaceContainer = c(s.surfaceContainer), surfaceContainerHigh = c(s.surfaceContainerHigh),
        surfaceContainerHighest = c(s.surfaceContainerHighest), surfaceContainerLow = c(s.surfaceContainerLow),
        surfaceContainerLowest = c(s.surfaceContainerLowest),
    )
}

/** The color a cover is about: what Android takes from a wallpaper. Null for one without pixels. */
fun seedOf(cover: ImageBitmap): Int? {
    if (cover.width < 1 || cover.height < 1) return null
    val map = cover.toPixelMap()
    // A grid of pixels is plenty.
    val n = 64
    val pixels = IntArray(n * n) { i -> map[(i % n) * cover.width / n, (i / n) * cover.height / n].copy(alpha = 1f).toArgb() }
    return Score.score(QuantizerCelebi.quantize(pixels, 64)).firstOrNull()
}

/** The app's colors, or ones from [cover] once they're worked out. */
@Composable
fun albumScheme(cover: ImageBitmap?): ColorScheme {
    val app = MaterialTheme.colorScheme
    val dark = app.surface.luminance() < 0.5f
    var seed by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(cover) { seed = cover?.let { withContext(Dispatchers.Default) { runCatching { seedOf(it) }.getOrNull() } } }
    val s = seed
    return remember(s, dark, app) { s?.let { schemeFrom(it, dark) } ?: app }
}

/** [this] for things on a primaryContainer background. */
fun ColorScheme.onPlayerCard(): ColorScheme {
    val soft = onPrimaryContainer.copy(alpha = 0.14f).compositeOver(primaryContainer)
    return copy(
        onSurface = onPrimaryContainer, onSurfaceVariant = onPrimaryContainer.copy(alpha = 0.78f),
        secondaryContainer = soft, onSecondaryContainer = onPrimaryContainer, surfaceContainerLow = primaryContainer,
    )
}
