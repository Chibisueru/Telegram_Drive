package io.github.chibisueru.telegramdrive.shared.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.max
import kotlin.math.sqrt

/*
 * The app's own look (when the colors don't come from the system): HexCloud's, in Telegram's
 * blue: #2AABEE on a near-black blue, with the blues of the Telegram Drive cube around it.
 */

val HexLightColors = lightColorScheme(
    // Telegram's blue, a step darker so white text on it reads well.
    primary = Color(0xFF0B7BC0), onPrimary = Color.White,
    primaryContainer = Color(0xFFDEF1FF), onPrimaryContainer = Color(0xFF00305D),
    inversePrimary = Color(0xFFBDE7FF),
    secondary = Color(0xFF5B6771), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDEEBF8), onSecondaryContainer = Color(0xFF19242B),
    tertiary = Color(0xFF5D4A8A), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE9D7FF), onTertiaryContainer = Color(0xFF100739),
    background = Color(0xFFF8F9FF), onBackground = Color(0xFF1A1E22),
    surface = Color(0xFFF8F9FF), onSurface = Color(0xFF1A1E22),
    surfaceVariant = Color(0xFFE0E3EB), onSurfaceVariant = Color(0xFF45494E),
    surfaceTint = Color(0xFF4F9BC4),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF2F4FB),
    surfaceContainer = Color(0xFFECEEF5), surfaceContainerHigh = Color(0xFFE6E9F0),
    surfaceContainerHighest = Color(0xFFE0E3EA),
    outline = Color(0xFF75797F), outlineVariant = Color(0xFFC4C7CF),
)

val HexDarkColors = darkColorScheme(
    // Telegram's blue, #2AABEE, with dark text on it (white on it is hard to read).
    primary = Color(0xFF2AABEE), onPrimary = Color(0xFF00263B),
    primaryContainer = Color(0xFF20526E), onPrimaryContainer = Color(0xFFDDEFFF),
    inversePrimary = Color(0xFF3D8DB8),
    secondary = Color(0xFFBEDDF0), onSecondary = Color(0xFF234050),
    secondaryContainer = Color(0xFF244150), onSecondaryContainer = Color(0xFFDEF3FF),
    tertiary = Color(0xFFC3B6E7), onTertiary = Color(0xFF291F4A),
    tertiaryContainer = Color(0xFF1D385C), onTertiaryContainer = Color(0xFFE9D8FF),
    background = Color(0xFF0F1317), onBackground = Color(0xFFE1E7F0),
    surface = Color(0xFF0F1317), onSurface = Color(0xFFE1E7F0),
    surfaceVariant = Color(0xFF242E36), onSurfaceVariant = Color(0xFFC2CDD8),
    surfaceTint = Color(0xFF66B1DC),
    surfaceContainerLowest = Color(0xFF0B0E11), surfaceContainerLow = Color(0xFF161D22),
    surfaceContainer = Color(0xFF1A232A), surfaceContainerHigh = Color(0xFF232E36),
    surfaceContainerHighest = Color(0xFF2D3942),
    outline = Color(0xFF8B98A3), outlineVariant = Color(0xFF38444D),
)

/** True where the pages go over [HexBackdrop]: their own backgrounds are then see-through. */
val LocalHexBackdrop = staticCompositionLocalOf { false }

/** A page's background: see-through over the backdrop, the surface color otherwise. */
@Composable
fun pageColor(): Color = if (LocalHexBackdrop.current) Color.Transparent else MaterialTheme.colorScheme.surface

/** The whole app's background: with the app's own dark look, the glows and hex grid. */
@Composable
fun AppSurface(content: @Composable () -> Unit) {
    val backdrop = LocalHexBackdrop.current
    Box(Modifier.fillMaxSize()) {
        if (backdrop) HexBackdrop(Modifier.fillMaxSize())
        // See-through gives no text color of its own: the surface's is said outright.
        Surface(Modifier.fillMaxSize(), color = if (backdrop) Color.Transparent else MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface, content = content)
    }
}

/**
 * Near-black blue with three soft blue glows (top left, right, bottom) and a faint hex grid
 * that fades out downward: HexCloud's background in Telegram's blues, drawn to fit any size.
 */
@Composable
fun HexBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawRect(Color(0xFF0F1317))
        val unit = max(size.width, size.height) / 2560f
        fun glow(x: Float, y: Float, r: Float, c: Color, a: Float) {
            val center = Offset(x * size.width, y * size.height)
            val radius = r * unit
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = a), c.copy(alpha = 0f)), center, radius), radius, center)
        }
        glow(0.12f, 0.10f, 760f, Color(0xFF2A6F9E), 0.75f)
        glow(0.90f, 0.36f, 720f, Color(0xFF1F566E), 0.8f)
        glow(0.49f, 0.87f, 640f, Color(0xFF1D385C), 0.6f)
        // The hex grid: pointy-top cells, strongest at the top middle.
        val side = 34f * unit.coerceAtLeast(0.6f)
        val w = side * sqrt(3f)
        val rowH = side * 1.5f
        val hex = Path()
        var row = 0
        var y = 0f
        while (y < size.height * 0.8f + side) {
            val shift = if (row % 2 == 1) w / 2 else 0f
            var x = -w + shift
            while (x < size.width + w) {
                hex.moveTo(x, y - side)
                hex.lineTo(x + w / 2, y - side / 2); hex.lineTo(x + w / 2, y + side / 2)
                hex.lineTo(x, y + side); hex.lineTo(x - w / 2, y + side / 2); hex.lineTo(x - w / 2, y - side / 2); hex.close()
                x += w
            }
            y += rowH; row++
        }
        drawPath(hex, Brush.radialGradient(
            0.2f to Color(0xFFA0D6FF).copy(alpha = 0.07f), 0.8f to Color(0xFFA0D6FF).copy(alpha = 0f),
            center = Offset(size.width / 2, 0f), radius = max(size.width, size.height) * 0.9f,
        ), style = Stroke(1.5f * unit.coerceAtLeast(0.6f)))
    }
}
