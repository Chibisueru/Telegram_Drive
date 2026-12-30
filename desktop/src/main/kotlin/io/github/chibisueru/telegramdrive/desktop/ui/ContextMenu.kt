package io.github.chibisueru.telegramdrive.desktop.ui

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ContextMenuRepresentation
import androidx.compose.foundation.ContextMenuState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/**
 * Right-click menus in the app's colors (the default one is a plain light box): a rounded
 * surface that follows the light or dark theme and the accent color. Used for every
 * [androidx.compose.foundation.ContextMenuArea] and the text fields' Cut/Copy/Paste menus.
 */
object ThemedContextMenu : ContextMenuRepresentation {
    @Composable
    override fun Representation(state: ContextMenuState, items: () -> List<ContextMenuItem>) {
        val status = state.status as? ContextMenuState.Status.Open ?: return
        val close = { state.status = ContextMenuState.Status.Closed }
        Popup(
            popupPositionProvider = remember(status) { AtPointer(status.rect.left.toInt(), status.rect.top.toInt()) },
            onDismissRequest = close,
            properties = PopupProperties(focusable = true),
            onPreviewKeyEvent = { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.Escape) { close(); true } else false },
        ) {
            val shown = remember { MutableTransitionState(false).apply { targetState = true } }
            AnimatedVisibility(
                shown,
                enter = fadeIn(tween(90)) + scaleIn(spring(0.8f, 1400f), initialScale = 0.92f, transformOrigin = TransformOrigin(0f, 0f)),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 3.dp, shadowElevation = 6.dp,
                    modifier = Modifier.padding(4.dp),
                ) {
                    Column(Modifier.width(IntrinsicSize.Max).widthIn(min = 180.dp, max = 320.dp).padding(vertical = 6.dp)) {
                        val list = items()
                        list.forEachIndexed { i, item ->
                            // A line before the ones that delete, to keep them apart.
                            if (i > 0 && item.destructive && !list[i - 1].destructive)
                                HorizontalDivider(Modifier.padding(vertical = 4.dp, horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            MenuRow(item.label, item.destructive) { close(); item.onClick() }
                        }
                    }
                }
            }
        }
    }

    private val ContextMenuItem.destructive get() = label.startsWith("Delete") || label.startsWith("Move to trash")

    @Composable
    private fun MenuRow(label: String, destructive: Boolean, onClick: () -> Unit) {
        val hover = remember { MutableInteractionSource() }
        val hovered by hover.collectIsHoveredAsState()
        Row(
            Modifier.fillMaxWidth().height(38.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(10.dp))
                .background(if (hovered) (if (destructive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer) else Color.Transparent)
                .hoverable(hover).clickable(onClick = onClick).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                color = when {
                    destructive && hovered -> MaterialTheme.colorScheme.onErrorContainer
                    destructive -> MaterialTheme.colorScheme.error
                    hovered -> MaterialTheme.colorScheme.onSecondaryContainer
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }

    /** At the pointer, inside the window: flipped left or up where it would run off the edge. */
    private class AtPointer(private val x: Int, private val y: Int) : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
            var px = anchorBounds.left + x
            var py = anchorBounds.top + y
            if (px + popupContentSize.width > windowSize.width) px -= popupContentSize.width
            if (py + popupContentSize.height > windowSize.height) py -= popupContentSize.height
            return IntOffset(px.coerceAtLeast(0), py.coerceAtLeast(0))
        }
    }
}
