package io.github.chibisueru.telegramdrive.shared.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

class DockItem(val label: String, val icon: ImageVector, val selected: Boolean, val onClick: () -> Unit)

/**
 * The phone's tabs, floating over the page. Its top is as round as [topCorner]. [vertical]: a
 * rail down the side of the screen, for phones held sideways.
 */
@Composable
fun FloatingDock(items: List<DockItem>, topCorner: Dp, modifier: Modifier = Modifier, vertical: Boolean = false) {
    Surface(
        shape = if (vertical) RoundedCornerShape(28.dp) else RoundedCornerShape(topCorner, topCorner, 28.dp, 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp,
        modifier = modifier,
    ) {
        if (vertical) Column(Modifier.fillMaxSize().padding(vertical = 6.dp), verticalArrangement = Arrangement.SpaceEvenly) { items.forEach { Tab(it, Modifier.fillMaxWidth().height(DOCK_RAIL_ITEM), slim = true) } }
        else Row(Modifier.fillMaxSize().padding(horizontal = 10.dp)) { items.forEach { Tab(it, Modifier.weight(1f).fillMaxHeight()) } }
    }
}

/** The height of one tab in the side rail. */
val DOCK_RAIL_ITEM = 60.dp

/** The chosen tab's pill pops up behind its icon, which grows a little. */
@Composable
private fun Tab(item: DockItem, modifier: Modifier, slim: Boolean = false) {
    val c = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val color by animateColorAsState(if (item.selected) c.primary else c.onSurfaceVariant)
    val pill by animateFloatAsState(if (item.selected) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 450f))
    val grow by animateFloatAsState(if (item.selected) 1.12f else 1f, spring(dampingRatio = 0.45f, stiffness = 500f))
    Column(
        modifier.selectable(item.selected, source, indication = null, role = Role.Tab, onClick = item.onClick).bouncy(source, 0.92f),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(if (slim) 48.dp else 60.dp, if (slim) 28.dp else 32.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { scaleX = 0.4f + 0.6f * pill; scaleY = scaleX; alpha = pill.coerceIn(0f, 1f) }
                    .background(c.secondaryContainer, CircleShape),
            )
            Icon(item.icon, null, Modifier.scale(grow), tint = color)
        }
        Text(item.label, Modifier.padding(top = if (slim) 2.dp else 4.dp), color = color, style = if (slim) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium, maxLines = 1, fontWeight = if (item.selected) FontWeight.Bold else FontWeight.Medium)
    }
}
