package io.github.chibisueru.telegramdrive.shared.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The mouse's selection box: dragging from a spot that isn't on an item draws a box, and what it
 * touches is picked (with Ctrl, added to what was picked). Near the list's top or bottom edge
 * the list scrolls along. Items report where they are with [item]; [grab] marks the part of an
 * item that is its own (a press there clicks or drags the item, as before): in a list the icon
 * and name, so the box can start from the empty end of a row.
 *
 * Places are kept in "content" coordinates, the window's plus how far the box has scrolled the
 * list, so items scrolled out of sight stay picked.
 */
class SelectionBox {
    internal val bounds = LinkedHashMap<String, Rect>()
    internal val grabs = HashMap<String, Rect>()
    internal var scrolled by mutableFloatStateOf(0f)
    internal var origin = Offset.Zero
    internal var size = Size.Zero
    /** While dragging: where the box started (content coordinates) and the pointer is now (window). */
    internal var start by mutableStateOf<Offset?>(null)
    internal var pointer by mutableStateOf(Offset.Zero)
    val active get() = start != null

    /** Marks an item, by [id], for the box to find. */
    fun Modifier.item(id: String): Modifier = this.then(Modifier.onGloballyPositioned { bounds[id] = it.boundsInRoot().translate(0f, scrolled) })

    /** The part of an item that is the item's own; the box doesn't start there. */
    fun Modifier.grab(id: String): Modifier = this.then(Modifier.onGloballyPositioned { grabs[id] = it.boundsInRoot().translate(0f, scrolled) })

    /** Forgets an item that left the screen; kept while a box is out, so it stays picked. */
    internal fun forget(id: String) { if (!active) { bounds.remove(id); grabs.remove(id) } }

    internal fun rect(): Rect? {
        val s = start ?: return null
        val p = pointer.copy(y = pointer.y + scrolled)
        return Rect(minOf(s.x, p.x), minOf(s.y, p.y), maxOf(s.x, p.x), maxOf(s.y, p.y))
    }
}

@Composable
fun rememberSelectionBox() = remember { SelectionBox() }

/** How wide the strip at a list's right edge is that's left to its scrollbar. */
val SCROLLBAR_STRIP = 18.dp

/** Call from each item: lets the box forget it once it leaves the screen. */
@Composable
fun SelectionBox.Tracked(id: String) {
    DisposableEffect(this, id) { onDispose { forget(id) } }
}

/**
 * The area the box is drawn in (the list's frame). [scroll]: the list, to scroll along at the
 * edges. [onEmptyClick]: a click (no drag) where no item is, which usually clears the selection.
 */
fun Modifier.selectionBox(
    box: SelectionBox,
    enabled: Boolean,
    selection: () -> Selection,
    onSelection: (Selection) -> Unit,
    ctrl: () -> Boolean,
    scroll: ScrollableState?,
    onEmptyClick: () -> Unit,
): Modifier = this
    .onGloballyPositioned { box.origin = it.positionInRoot(); box.size = it.size.let { s -> Size(s.width.toFloat(), s.height.toFloat()) } }
    .pointerInput(box, enabled, scroll) {
        if (!enabled) return@pointerInput
        var base = Selection.NONE
        var add = false
        fun update() {
            val r = box.rect() ?: return
            val under = box.bounds.filterValues { it.overlaps(r) }.keys
            onSelection(Selection.boxed(base, under, add))
        }
        coroutineScope {
            // Scrolls along while the pointer is near the top or bottom edge.
            launch {
                if (scroll == null) return@launch
                val edge = 48.dp.toPx()
                while (true) {
                    withFrameNanos { }
                    if (!box.active) continue
                    val y = box.pointer.y - box.origin.y
                    val speed = when {
                        y < edge -> -(edge - y).coerceAtMost(edge) / 3f
                        y > box.size.height - edge -> (y - (box.size.height - edge)).coerceAtMost(edge) / 3f
                        else -> 0f
                    }
                    if (speed != 0f) { box.scrolled += scroll.scrollBy(speed); update() }
                }
            }
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                // The scrollbar's strip at the right edge: it drags the list, not a box.
                if (down.position.x > size.width - SCROLLBAR_STRIP.toPx()) return@awaitEachGesture
                val at = down.position + box.origin
                val content = at.copy(y = at.y + box.scrolled)
                if (box.grabs.values.any { it.contains(content) }) return@awaitEachGesture // the item's own: it clicks or drags
                val onItem = box.bounds.values.any { it.contains(content) }
                base = selection(); add = ctrl()
                var dragging = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        if (dragging) change.consume() else if (!onItem) onEmptyClick()
                        break
                    }
                    if (!dragging && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        dragging = true
                        box.start = content
                    }
                    if (dragging) {
                        // Taken here, before the items see it: no item click or drag starts.
                        change.consume()
                        box.pointer = change.position + box.origin
                        update()
                    }
                }
                box.start = null
            }
        }
    }

/** Draws the box; put it over the list, filling the same frame. */
@Composable
fun SelectionBoxOverlay(box: SelectionBox, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val latest by rememberUpdatedState(box)
    if (!box.active) return
    Canvas(modifier.fillMaxSize()) {
        val r = latest.rect() ?: return@Canvas
        val local = r.translate(-latest.origin.x, -latest.origin.y - latest.scrolled)
        drawRect(color.copy(alpha = 0.12f), local.topLeft, local.size)
        drawRect(color.copy(alpha = 0.7f), local.topLeft, local.size, style = Stroke(1.dp.toPx()))
    }
}
