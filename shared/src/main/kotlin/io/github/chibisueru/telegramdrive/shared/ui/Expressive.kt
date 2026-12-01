@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.shared.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.toPath
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon

/** The look of both apps: Material 3 Expressive, with springy motion, rounder shapes and bolder titles. */
@Composable
fun ExpressiveTheme(colors: ColorScheme, content: @Composable () -> Unit) {
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), shapes = expressiveShapes, typography = expressiveType, content = content)
}

private val expressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(36.dp),
)

private val expressiveType = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.Black),
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.Bold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.Bold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

// ---- Shapes ----

/** A shape part of the way between two others. */
class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress.coerceIn(0f, 1f))
        path.transform(Matrix().apply { scale(size.width, size.height) })
        return Outline.Generic(path)
    }
    override fun equals(other: Any?) = other is MorphShape && other.morph === morph && other.progress == progress
    override fun hashCode() = morph.hashCode() * 31 + progress.hashCode()
}

/** Springs from [off] to [on] and back. */
@Composable
fun morphShape(on: Boolean, off: RoundedPolygon, onShape: RoundedPolygon): Shape {
    val morph = remember(off, onShape) { Morph(off, onShape) }
    val p by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 260f))
    return MorphShape(morph, p)
}

private val funShapes = listOf(
    MaterialShapes.Cookie9Sided, MaterialShapes.Clover8Leaf, MaterialShapes.Cookie12Sided, MaterialShapes.Cookie7Sided, MaterialShapes.Cookie4Sided, MaterialShapes.Cookie6Sided,
)

/** One of the playful shapes, always the same for the same [key]. */
@Composable
fun funShape(key: String): Shape = funShapes[Math.floorMod(key.hashCode(), funShapes.size)].toShape()

/** An icon on a colored shape. */
@Composable
fun ShapedIcon(icon: ImageVector, polygon: RoundedPolygon, size: Dp, container: Color, content: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(polygon.toShape()).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.fillMaxSize(0.55f), tint = content)
    }
}

// ---- Motion ----

/** Shrinks a little while pressed, and springs back. */
@Composable
fun Modifier.bouncy(source: MutableInteractionSource, pressed: Float = 0.94f): Modifier {
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) pressed else 1f, spring(dampingRatio = 0.4f, stiffness = 500f))
    return scale(s)
}

/** A bubble to choose a page with: round when it isn't chosen, squarer and filled when it is. */
@Composable
fun Bubble(label: String, selected: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val c = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (selected) 14.dp else 24.dp, spring(dampingRatio = 0.5f, stiffness = 400f))
    val side by animateDpAsState(if (selected) 24.dp else 18.dp, spring(dampingRatio = 0.5f, stiffness = 400f))
    val bg by animateColorAsState(if (selected) c.primary else c.surfaceContainerHigh)
    val fg by animateColorAsState(if (selected) c.onPrimary else c.onSurfaceVariant)
    Text(
        label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1,
        modifier = Modifier.bouncy(source).clip(RoundedCornerShape(corner)).background(bg)
            .clickable(source, androidx.compose.material3.ripple(), role = Role.Tab, onClick = onClick).semantics { this.selected = selected }
            .padding(horizontal = side.coerceAtLeast(0.dp), vertical = 12.dp),
    )
}

/** Little bars dancing while a song plays. */
@Composable
fun PlayingBars(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        listOf(420, 560, 360).forEachIndexed { i, ms ->
            val moving = if (playing) t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(ms, i * 60, LinearEasing), RepeatMode.Reverse)).value else 0.3f
            Box(
                Modifier.width(3.dp).fillMaxHeight()
                    .graphicsLayer { scaleY = moving; transformOrigin = TransformOrigin(0.5f, 1f) }
                    .background(color, CircleShape),
            )
        }
    }
}

/** Rows in a group: rounder at its ends, and round all over where a song plays. */
@Composable
fun groupShape(first: Boolean, last: Boolean, current: Boolean): Shape {
    val spec = spring<Dp>(dampingRatio = 0.6f, stiffness = 300f)
    val top by animateDpAsState(if (current) 32.dp else if (first) 24.dp else 6.dp, spec)
    val bottom by animateDpAsState(if (current) 32.dp else if (last) 24.dp else 6.dp, spec)
    val t = top.coerceAtLeast(0.dp); val b = bottom.coerceAtLeast(0.dp)
    return RoundedCornerShape(t, t, b, b)
}
