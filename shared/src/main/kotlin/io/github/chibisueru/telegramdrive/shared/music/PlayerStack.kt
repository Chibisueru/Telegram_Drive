@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.shared.music

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.shared.ui.ExpressiveTheme
import io.github.chibisueru.telegramdrive.shared.ui.albumScheme
import io.github.chibisueru.telegramdrive.shared.ui.onPlayerCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * How far the small player has grown into the whole one ([expand]), and the queue is up over it
 * ([queue]): 0 is not at all, 1 all the way. They follow the finger, and whatever it does they go
 * all the way one way or the other when it lets go: a short pull is enough.
 */
class PlayerSheet(initial: Float = 0f) {
    val expand = Animatable(initial)
    val queue = Animatable(0f)
    /** Each touch moves one thing one step: pulling on doesn't close the player after the queue. */
    internal var acted = false

    suspend fun open() { if (expand.value == 0f) queue.snapTo(0f); expand.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 350f)) }
    suspend fun close() { expand.animateTo(0f, spring(dampingRatio = 1f, stiffness = 400f)); queue.snapTo(0f) }
    suspend fun openQueue() { queue.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 350f)) }
    suspend fun closeQueue() { queue.animateTo(0f, spring(dampingRatio = 1f, stiffness = 400f)) }

    // ---- A finger moving up and down ----

    private enum class Moving { NOTHING, CARD, QUEUE }
    private var moving = Moving.NOTHING
    private var wasOpen = false
    private var start = 0f
    private var total = 0f
    /** Pixels between closed and open. */
    internal var travel = 1000f
    internal var pull = 40f

    internal fun begin() { moving = Moving.NOTHING; total = 0f; start = expand.value; wasOpen = expand.targetValue > 0.5f }

    internal suspend fun drag(dy: Float) {
        if (acted) return
        total += dy
        if (moving == Moving.NOTHING && total != 0f) moving = if (wasOpen && (queue.targetValue > 0f || total < 0f)) Moving.QUEUE else Moving.CARD
        when (moving) {
            Moving.CARD -> expand.snapTo((start - total / travel).coerceIn(0f, 1f))
            Moving.QUEUE -> if (abs(total) >= pull) { acted = true; if (total < 0) openQueue() else closeQueue() }
            Moving.NOTHING -> {}
        }
    }

    internal suspend fun release(velocity: Float) {
        val m = moving
        moving = Moving.NOTHING
        when (m) {
            Moving.CARD -> {
                val goOpen = if (wasOpen) !(total > pull || velocity > FLING) else (total < -pull || velocity < -FLING)
                // A flick back the other way has the last word.
                if (if (abs(velocity) > 3 * FLING) velocity < 0 else goOpen) open() else close()
            }
            Moving.QUEUE -> if (!acted && abs(velocity) > FLING) { acted = true; if (velocity < 0) openQueue() else closeQueue() }
            Moving.NOTHING -> {}
        }
    }

    private companion object { const val FLING = 300f }
}

/** How far counts as a pull. */
internal val PULL = 14.dp

internal fun Modifier.newTouch(sheet: PlayerSheet) = pointerInput(sheet) {
    awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); sheet.acted = false }
}

/** (At once, so letting go, which comes right behind the last movement, isn't overtaken by it.) */
private fun CoroutineScope.now(block: suspend CoroutineScope.() -> Unit) = launch(start = CoroutineStart.UNDISPATCHED, block = block)

@Composable
private fun Modifier.movesSheet(sheet: PlayerSheet, scope: CoroutineScope, enabled: Boolean = true) = newTouch(sheet).draggable(
    rememberDraggableState { dy -> scope.now { sheet.drag(dy) } }, Orientation.Vertical, enabled = enabled,
    onDragStarted = { sheet.begin() }, onDragStopped = { v -> scope.now { sheet.release(v) } },
)

private val SIDE = 12.dp
private val MINI = 64.dp
private val DOCK = 80.dp
private val GAP = 6.dp
private val ROUND = 28.dp
private val TIGHT = 10.dp

/** The side rail: slim, so a phone held sideways keeps most of its width for the page. */
private val RAIL = 64.dp
private val RAIL_GAP = 6.dp
/** Most the small player grows to beside the side rail. */
private val MINI_MAX = 600.dp

/**
 * What the dock (if there is one) and the small player (if music plays) cover at the bottom.
 * [side]: the dock is a rail at the side ([sideSpace]), so only the small player covers the bottom.
 */
@Composable
fun bottomSpace(center: MusicCenter, dock: Boolean, side: Boolean = false): Dp {
    val s by center.control.now.collectAsState()
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val playing = s.currentId != null
    val space by animateDpAsState(
        if (side && dock) (if (playing) 8.dp + MINI + GAP else 0.dp)
        else (if (dock) 8.dp + DOCK else 0.dp) + (if (playing) GAP + MINI + (if (dock) 0.dp else 6.dp) else 0.dp),
    )
    return inset + space.coerceAtLeast(0.dp)
}

/** What the side rail covers at the start of the screen (camera cutout included). */
@Composable
fun sideSpace(): Dp = WindowInsets.safeDrawing.asPaddingValues().calculateStartPadding(LayoutDirection.Ltr) + RAIL_GAP + RAIL + RAIL_GAP

/** Whether a phone is held sideways: then the dock goes down the side (see [PlayerStack]'s side). */
fun dockOnSide(width: Dp, height: Dp) = width > height && height < 600.dp

/**
 * The small player, joined to the [dock] under it, over the app: it grows into the whole player
 * when it's clicked or pulled up, while the dock slides away. A short swipe sideways changes the
 * song, a long one stops the music. [small] false: only the whole player, as a page of its own.
 */
@Composable
fun PlayerStack(
    center: MusicCenter, sheet: PlayerSheet, small: Boolean = true, onClosed: () -> Unit = {},
    /** The dock is a rail down the start side and the small player floats beside it at the bottom. */
    side: Boolean = false,
    dock: (@Composable (topCorner: Dp, modifier: Modifier) -> Unit)? = null,
) {
    val live by center.control.now.collectAsState()
    // What it last showed, while it goes away.
    var kept by remember { mutableStateOf(live) }
    if (live.currentId != null) kept = live
    val s = if (live.currentId != null) live else kept
    val library by center.library.collectAsState()
    val song = s.currentId?.let { library.all[it] }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var undo by remember { mutableStateOf<Stopped?>(null) }

    val there by remember(sheet) { derivedStateOf { sheet.expand.value > 0f } }
    val closed by rememberUpdatedState(onClosed)
    LaunchedEffect(sheet) { snapshotFlow { sheet.expand.value == 0f }.drop(1).collect { if (it) closed() } }
    // Nothing plays any more (after it did).
    var played by remember { mutableStateOf(false) }
    LaunchedEffect(live.currentId == null) { if (live.currentId != null) { played = true; undo = null } else if (played) sheet.close() }
    LaunchedEffect(undo) { if (undo != null) { delay(5_000); undo = null } }

    // The cover's colors.
    var cover by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(song?.coverKey, s.cover, s.currentId) { cover = song?.let { center.cover(it) } ?: s.cover }
    val prefs by center.prefs.collectAsState()
    val scheme = albumScheme(cover.takeIf { prefs.coverColors })
    val card = remember(scheme) { scheme.onPlayerCard() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val fullW = constraints.maxWidth
        val fullH = constraints.maxHeight
        val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // Sideways: the dock is a rail at the start, the small player floats on its own beside it.
        val rail = side && dock != null
        val safe = WindowInsets.safeDrawing.asPaddingValues()
        val railSpace = if (rail) sideSpace() else 0.dp
        val dockSpace = if (dock != null && !rail) DOCK + 8.dp else 0.dp
        val miniPx = with(density) { MINI.roundToPx() }
        val sidePx = with(density) { SIDE.roundToPx() }
        // Where the small player sits across the screen.
        val miniX: Int
        val miniW: Int
        if (rail) {
            val left = with(density) { railSpace.roundToPx() }
            val right = fullW - with(density) { (SIDE + safe.calculateEndPadding(LayoutDirection.Ltr)).roundToPx() }
            val room = (right - left).coerceAtLeast(miniPx)
            miniW = minOf(room, with(density) { MINI_MAX.roundToPx() })
            miniX = left + (room - miniW) / 2
        } else {
            miniX = sidePx
            miniW = fullW - 2 * sidePx
        }
        val shown by animateFloatAsState(if (live.currentId != null && small) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 350f))
        val restTop = if (small) fullH - with(density) { (inset + dockSpace + (if (rail) 8.dp else if (dock != null) GAP else 6.dp)).roundToPx() } - miniPx else fullH
        val hidden = with(density) { (inset + dockSpace + MINI + 24.dp).toPx() }
        sheet.travel = restTop.toFloat().coerceAtLeast(1f)
        sheet.pull = with(density) { PULL.toPx() }
        val offsetX = remember { Animatable(0f) }

        if (dock != null) {
            val surface = MaterialTheme.colorScheme.surface
            // Fades the page out under the dock and the small player (sideways only under the player).
            if (!rail || live.currentId != null || undo != null) Box(
                Modifier.align(Alignment.BottomCenter).padding(start = railSpace).fillMaxWidth().height(inset + dockSpace + MINI + 24.dp)
                    .background(Brush.verticalGradient(0f to surface.copy(alpha = 0f), 0.55f to surface.copy(alpha = 0.75f), 1f to surface)),
            )
            val corner by animateDpAsState(if (!rail && (live.currentId != null || undo != null)) TIGHT else ROUND, spring(dampingRatio = 0.7f, stiffness = 350f))
            if (rail) dock(
                ROUND,
                Modifier.align(Alignment.CenterStart)
                    // Top to bottom, the same small gap from each edge as from the side.
                    .padding(start = safe.calculateStartPadding(LayoutDirection.Ltr) + RAIL_GAP, top = safe.calculateTopPadding() + RAIL_GAP, bottom = safe.calculateBottomPadding() + RAIL_GAP)
                    .width(RAIL).fillMaxHeight()
                    // Slides off to the side while the player opens.
                    .graphicsLayer { translationX = -sheet.expand.value.coerceIn(0f, 1f) * with(density) { (railSpace + 8.dp).toPx() } },
            ) else dock(
                corner.coerceAtLeast(0.dp),
                Modifier.align(Alignment.BottomCenter).padding(start = SIDE, end = SIDE, bottom = inset + 8.dp).fillMaxWidth().height(DOCK)
                    .graphicsLayer { translationY = sheet.expand.value.coerceIn(0f, 1f) * with(density) { (DOCK + inset + 24.dp).toPx() } }
                    .movesSheet(sheet, scope, enabled = live.currentId != null),
            )
        }

        val bottomCorner = if (dock != null && !rail) TIGHT else ROUND
        undo?.let { u ->
            Surface(
                color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface, shape = RoundedCornerShape(ROUND, ROUND, bottomCorner, bottomCorner),
                modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(miniX, restTop) }.width(with(density) { miniW.toDp() }).height(MINI),
            ) {
                Row(Modifier.padding(start = 20.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Music stopped", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    FilledTonalButton({ undo = null; u.resume(center) }, ButtonDefaults.shapes()) { Text("Undo") }
                }
            }
        }

        val visible by remember { derivedStateOf { shown > 0.01f } }
        if (s.currentId != null && (visible || there)) {
            if (there) LocalMusicUi.current.backHandler(true) { scope.launch { if (sheet.queue.value > 0f) sheet.closeQueue() else sheet.close() } }
            val color by animateColorAsState(card.primaryContainer, tween(400))
            val source = remember { MutableInteractionSource() }
            // (A phone held sideways keeps the phone's small player: the desktop's wants a mouse.)
            val wide = !rail && maxWidth > 620.dp
            fun e() = sheet.expand.value.coerceIn(0f, 1f)
            ExpressiveTheme(card) {
                CompositionLocalProvider(LocalContentColor provides card.onPrimaryContainer) {
                    Box(
                        Modifier
                            // Grows from the small player's place to the whole screen.
                            .layout { m, c ->
                                val e = e()
                                val w = (miniW + (fullW - miniW) * e).roundToInt()
                                val h = (miniPx + (fullH - miniPx) * e).roundToInt().coerceAtLeast(1)
                                val p = m.measure(Constraints.fixed(w, h))
                                layout(c.maxWidth, c.maxHeight) { p.place((miniX * (1 - e)).roundToInt(), (restTop * (1 - e)).roundToInt()) }
                            }
                            .graphicsLayer {
                                val e = e()
                                translationX = offsetX.value * (1 - e)
                                translationY = (1 - shown) * hidden * (1 - e)
                                val top = ROUND.toPx() * (1 - e * e)
                                val bottom = bottomCorner.toPx() * (1 - e * e)
                                shape = RoundedCornerShape(top, top, bottom, bottom)
                                clip = true
                                shadowElevation = 6.dp.toPx() * (1 - e)
                            }
                            .background(color)
                            // (Touches don't go through to what's behind.)
                            .pointerInput(Unit) { detectTapGestures { } }
                            .movesSheet(sheet, scope)
                            .skips(center, scope, offsetX, fullW.toFloat(), enabled = !there && !wide, haptic = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }) { undo = Stopped(live); center.control.stop() },
                    ) {
                        if (there) Box(
                            // Laid out for the whole screen all along; the card only shows more of it.
                            Modifier.layout { m, c ->
                                val p = m.measure(Constraints.fixed(fullW, fullH))
                                layout(c.maxWidth, c.maxHeight) { p.place((c.maxWidth - fullW) / 2, 0) }
                            }.graphicsLayer { alpha = ((e() - 0.2f) / 0.6f).coerceIn(0f, 1f) },
                        ) {
                            Player(center, s, sheet, Modifier.fillMaxSize().graphicsLayer {
                                val q = sheet.queue.value
                                alpha = 1f - q * 0.7f; scaleX = 1f - q * 0.08f; scaleY = 1f - q * 0.08f
                            })
                            val queueShown by remember(sheet) { derivedStateOf { sheet.queue.value > 0f } }
                            if (queueShown) Queue(center, s, sheet, fullH.toFloat())
                        }
                        val all by remember(sheet) { derivedStateOf { sheet.expand.value >= 0.5f } }
                        if (!all) Box(
                            Modifier.fillMaxWidth().height(MINI).graphicsLayer { alpha = (1f - e() * 3f).coerceIn(0f, 1f) }
                                .clickable(source, ripple(), onClickLabel = "Open the player") { scope.launch { sheet.open() } },
                        ) { if (wide) MiniWide(center, s, song) else MiniPhone(center, s, song) }
                    }
                }
            }
        }
    }
}

/** What was playing, to have it back. */
private class Stopped(private val s: NowPlaying) {
    fun resume(center: MusicCenter) {
        val all = center.library.value.all
        val songs = s.queue.mapNotNull { all[it] }
        val index = songs.indexOfFirst { it.id == s.currentId }
        if (index >= 0) center.control.resume(songs, index, s.positionMs, s.shuffle)
    }
}

/** Sideways on the small player: sticks at first; a short swipe changes the song, a long one pulls it off. */
@Composable
private fun Modifier.skips(
    center: MusicCenter, scope: CoroutineScope, offset: Animatable<Float, *>, width: Float, enabled: Boolean, haptic: () -> Unit, onDismiss: () -> Unit,
): Modifier {
    val density = LocalDensity.current
    val drag = remember { floatArrayOf(0f) }
    val stick = with(density) { 100.dp.toPx() }
    val give = with(density) { 30.dp.toPx() }
    val dismiss by rememberUpdatedState(onDismiss)
    return draggable(
        rememberDraggableState { dx ->
            val before = abs(drag[0])
            drag[0] += dx
            val d = drag[0]
            if (before < stick && abs(d) >= stick) haptic()
            scope.now { if (abs(d) < stick) offset.snapTo(give * d / stick) else offset.animateTo(d, spring(dampingRatio = 0.8f, stiffness = 900f)) }
        },
        Orientation.Horizontal, enabled = enabled,
        onDragStarted = { drag[0] = 0f },
        onDragStopped = { v ->
            val d = drag[0]
            val fling = abs(v) > with(density) { 900.dp.toPx() } && abs(d) > with(density) { 24.dp.toPx() } && v.sign == d.sign
            scope.now {
                when {
                    abs(d) > width * 0.4f -> {
                        haptic()
                        offset.animateTo(width * d.sign * 1.1f, tween(200))
                        dismiss()
                        delay(350) // (gone by then)
                        offset.snapTo(0f)
                    }
                    abs(d) < with(density) { 120.dp.toPx() } && (fling || abs(d) > with(density) { 56.dp.toPx() }) -> {
                        haptic()
                        if (d < 0) center.control.next() else center.control.previous()
                        offset.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 500f))
                    }
                    else -> offset.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 500f))
                }
            }
        },
    )
}

@Composable
private fun RoundCover(center: MusicCenter, s: NowPlaying, song: Song?, size: Dp) {
    // The folder's cover picture wins over the one in the file.
    val cover = s.cover.takeIf { song?.folderCover == null }
    val bg = MaterialTheme.colorScheme.secondaryContainer
    if (cover != null) Image(cover, null, Modifier.size(size).clip(CircleShape).background(bg), contentScale = ContentScale.Crop)
    else Cover(center, song, size, CircleShape, container = bg)
}

@Composable
private fun MiniPhone(center: MusicCenter, s: NowPlaying, song: Song?) {
    val haptics = LocalHapticFeedback.current
    fun tap(block: () -> Unit) = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); block() }
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxSize().padding(start = 10.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RoundCover(center, s, song, 44.dp)
        SongName(s, song, Modifier.weight(1f))
        MiniButton(Icons.Filled.SkipPrevious, "Previous", tap { center.control.previous() })
        val corner by animateDpAsState(if (s.playing) 12.dp else 20.dp, spring(dampingRatio = 0.5f, stiffness = 400f))
        val play = remember { MutableInteractionSource() }
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(corner.coerceAtLeast(0.dp))).background(c.primary)
                .clickable(play, ripple(), onClickLabel = if (s.playing) "Pause" else "Play", onClick = tap { center.control.togglePlay() }),
            contentAlignment = Alignment.Center,
        ) { CompositionLocalProvider(LocalContentColor provides c.onPrimary) { PlayIcon(s, Modifier.size(24.dp)) } }
        MiniButton(Icons.Filled.SkipNext, "Next", tap { center.control.next() })
    }
}

@Composable
private fun MiniButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.size(40.dp).clip(CircleShape).background(c.secondaryContainer).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(24.dp), tint = c.onSecondaryContainer)
    }
}

/** For the desktop: the song, what's done with it in the middle, and the rest. */
@Composable
private fun MiniWide(center: MusicCenter, s: NowPlaying, song: Song?) {
    Row(Modifier.fillMaxSize().padding(start = 10.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            RoundCover(center, s, song, 46.dp)
            SongName(s, song, Modifier.weight(1f, fill = false).padding(start = 4.dp))
            Heart(center, song)
        }
        Transport(center, s, small = true)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Volume(center, s, Modifier.width(130.dp))
            IconButton({ center.control.stop() }, IconButtonDefaults.shapes()) { Icon(Icons.Filled.Close, "Stop") }
        }
    }
}
