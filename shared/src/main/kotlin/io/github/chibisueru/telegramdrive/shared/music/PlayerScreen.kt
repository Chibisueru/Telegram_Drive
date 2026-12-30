@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.shared.music

import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.shared.ui.PlayingBars
import io.github.chibisueru.telegramdrive.shared.ui.bouncy
import kotlinx.coroutines.launch

private fun fraction(s: NowPlaying) = (s.positionMs.toFloat() / s.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)

@Composable
internal fun SongName(s: NowPlaying, song: Song?, modifier: Modifier) {
    Column(modifier.padding(horizontal = 4.dp)) {
        Text(song?.title ?: s.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.basicMarquee())
        (song?.artist ?: s.artist)?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
internal fun PlayIcon(s: NowPlaying, modifier: Modifier) {
    if (s.buffering && !s.playing) LoadingIndicator(modifier, color = LocalContentColor.current)
    else Icon(if (s.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (s.playing) "Pause" else "Play", modifier)
}

@Composable
internal fun Heart(center: MusicCenter, song: Song?) {
    val liked = song?.liked == true
    val pop by animateFloatAsState(if (liked) 1.15f else 1f, spring(0.3f, 400f))
    IconButton({ song?.let { center.setLiked(it, !it.liked) } }, IconButtonDefaults.shapes(), Modifier.scale(pop), enabled = song != null) {
        Icon(if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (liked) "Remove from Liked" else "Like", tint = if (liked) MaterialTheme.colorScheme.primary else LocalContentColor.current)
    }
}

/** Shuffle, previous, play, next and repeat in one row: for the desktop. */
@Composable
internal fun Transport(center: MusicCenter, s: NowPlaying, small: Boolean) {
    val control = center.control
    val side = if (small) 40.dp else 52.dp
    val skip = if (small) 44.dp else 60.dp
    Row(horizontalArrangement = Arrangement.spacedBy(if (small) 4.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
        SmallToggle(s.shuffle, Icons.Filled.Shuffle, if (s.shuffle) "Shuffle on" else "Shuffle off", side) { control.toggleShuffle() }
        FilledTonalIconButton({ control.previous() }, IconButtonDefaults.shapes(), Modifier.size(skip)) { Icon(Icons.Filled.SkipPrevious, "Previous", Modifier.size(skip / 2)) }
        FilledIconButton({ control.togglePlay() }, IconButtonDefaults.shapes(), if (small) Modifier.size(56.dp, 48.dp) else Modifier.size(96.dp, 76.dp)) { PlayIcon(s, Modifier.size(if (small) 28.dp else 42.dp)) }
        FilledTonalIconButton({ control.next() }, IconButtonDefaults.shapes(), Modifier.size(skip)) { Icon(Icons.Filled.SkipNext, "Next", Modifier.size(skip / 2)) }
        SmallToggle(s.repeat != RepeatMode.OFF, if (s.repeat == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repeat ${s.repeat.name.lowercase()}", side) { control.cycleRepeat() }
    }
}

/** Plain until it's on. */
@Composable
private fun SmallToggle(on: Boolean, icon: ImageVector, label: String, size: Dp, onClick: () -> Unit) {
    IconToggleButton(
        on, { onClick() }, IconButtonDefaults.toggleableShapes(), Modifier.size(size),
        colors = IconButtonDefaults.iconToggleButtonColors(checkedContainerColor = MaterialTheme.colorScheme.primary, checkedContentColor = MaterialTheme.colorScheme.onPrimary),
    ) { Icon(icon, label, Modifier.size(size * 0.48f)) }
}

@Composable
internal fun Volume(center: MusicCenter, s: NowPlaying, modifier: Modifier) {
    val v = s.volume ?: return
    var before by remember { mutableFloatStateOf(1f) }
    IconButton({ if (v > 0f) { before = v; center.control.setVolume(0f) } else center.control.setVolume(before.coerceAtLeast(0.1f)) }, IconButtonDefaults.shapes()) {
        Icon(if (v > 0f) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, if (v > 0f) "Mute" else "Unmute")
    }
    Slider(v, { center.control.setVolume(it) }, modifier.padding(horizontal = 8.dp))
}

/** The cover, in the shape the Albums page has. */
@Composable
private fun Artwork(center: MusicCenter, s: NowPlaying, song: Song?, size: Dp, container: Color? = null) {
    // The folder's cover picture wins over the one in the file.
    val cover = s.cover.takeIf { song?.folderCover == null }
    if (cover != null) Image(cover, null, Modifier.size(size).clip(AlbumShape).background(container ?: MaterialTheme.colorScheme.secondaryContainer), contentScale = ContentScale.Crop)
    else Cover(center, song, size, AlbumShape, container = container)
}

@Composable
internal fun Player(center: MusicCenter, s: NowPlaying, sheet: PlayerSheet, modifier: Modifier) {
    val library by center.library.collectAsState()
    val song = s.currentId?.let { library.all[it] }
    val scope = rememberCoroutineScope()
    var showSheet by remember { mutableStateOf(false) }
    val topBar: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ scope.launch { sheet.close() } }, IconButtonDefaults.shapes()) { Icon(Icons.Filled.KeyboardArrowDown, "Close the player") }
            Spacer(Modifier.weight(1f))
            IconButton({ showSheet = true }, IconButtonDefaults.shapes(), enabled = song != null) { Icon(Icons.Filled.MoreVert, "More") }
        }
    }
    BoxWithConstraints(modifier.safeDrawingPadding()) {
    // A phone held sideways has no height to spare: the close and menu buttons sit in the corners
    // over the page instead of taking a row of their own.
    val sideways = maxWidth > maxHeight && maxHeight < 600.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (!sideways) topBar()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val artwork: @Composable (Modifier) -> Unit = { m ->
                // As big as the room left over allows; a bit smaller while paused.
                val size by animateFloatAsState(if (s.playing || s.buffering) 1f else 0.9f, spring(0.5f, 200f))
                BoxWithConstraints(m.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    val side = minOf(maxWidth, maxHeight)
                    Box(Modifier.scale(size)) { Artwork(center, s, song, side) }
                }
            }
            // A wide window, or a phone held sideways, has the cover beside the rest.
            val short = maxHeight < 480.dp
            if (maxWidth > maxHeight && (maxWidth > 920.dp || short)) Row(
                Modifier.fillMaxSize().padding(horizontal = if (short) 24.dp else 40.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (short) 32.dp else 48.dp, Alignment.CenterHorizontally),
            ) {
                artwork(Modifier.weight(1f, fill = false).widthIn(max = 560.dp).fillMaxHeight())
                // On a short screen the controls pack tighter so they all fit without scrolling.
                Column(Modifier.weight(1f, fill = false).widthIn(max = 560.dp)) { PlayerControls(center, s, song, compact = short) }
            } else Column(
                Modifier.fillMaxHeight().widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                artwork(Modifier.weight(1f, fill = false).widthIn(max = 440.dp))
                PlayerControls(center, s, song)
            }
        }
        // Up next: pull up (or click) for the queue.
        val next = s.queue.getOrNull(s.index + 1)?.let { library.all[it]?.title }
        val source = remember { MutableInteractionSource() }
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp).bouncy(source, 0.97f).clip(RoundedCornerShape(24.dp))
                .clickable(source, ripple(), onClickLabel = "Open the queue") { scope.launch { sheet.openQueue() } }.padding(vertical = 6.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Filled.KeyboardArrowUp, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (next != null) "Up next: $next" else "Up next", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (sideways) topBar()
    }
    if (showSheet && song != null) SongSheet(center, song, null) { showSheet = false }
}

@Composable
private fun PlayerControls(center: MusicCenter, s: NowPlaying, song: Song?, compact: Boolean = false) {
    val control = center.control
    Row(Modifier.fillMaxWidth().padding(top = if (compact) 0.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            // A long title scrolls along one line instead of wrapping.
            Text(song?.title ?: s.title.ifBlank { "—" }, style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
                maxLines = 1, modifier = Modifier.basicMarquee())
            val sub = listOfNotNull(song?.artist ?: s.artist, song?.album ?: s.album).joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // Compact, the like button moves up beside the title.
        if (s.volume != null || compact) Heart(center, song)
    }
    s.error?.let { Text("Can't play this file: $it", color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)) }
    WavySeek(s, Modifier.padding(top = if (compact) 4.dp else 16.dp)) { control.seekTo(it) }
    if (s.volume != null) {
        Box(Modifier.fillMaxWidth().padding(top = 20.dp), contentAlignment = Alignment.Center) { Transport(center, s, small = false) }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) { Volume(center, s, Modifier.width(220.dp)) }
        return
    }
    // Compact: one row, shuffle and repeat either side of the big buttons.
    if (compact) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp).height(64.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Toggle(s.shuffle, true, Icons.Filled.Shuffle, if (s.shuffle) "Shuffle on" else "Shuffle off") { control.toggleShuffle() }
            BigButton(1f, round = false, Icons.Filled.SkipPrevious, "Previous", strong = false) { control.previous() }
            BigButton(1.5f, round = !s.playing, if (s.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (s.playing) "Pause" else "Play", strong = true, loading = s.buffering && !s.playing) { control.togglePlay() }
            BigButton(1f, round = false, Icons.Filled.SkipNext, "Next", strong = false) { control.next() }
            Toggle(s.repeat != RepeatMode.OFF, true, if (s.repeat == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repeat ${s.repeat.name.lowercase()}") { control.cycleRepeat() }
        }
        return
    }
    // Each button makes room for the one being pressed.
    Row(Modifier.fillMaxWidth().padding(top = 16.dp).height(84.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton(1f, round = false, Icons.Filled.SkipPrevious, "Previous", strong = false) { control.previous() }
        BigButton(1.5f, round = !s.playing, if (s.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (s.playing) "Pause" else "Play", strong = true, loading = s.buffering && !s.playing) { control.togglePlay() }
        BigButton(1f, round = false, Icons.Filled.SkipNext, "Next", strong = false) { control.next() }
    }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        Toggle(s.shuffle, true, Icons.Filled.Shuffle, if (s.shuffle) "Shuffle on" else "Shuffle off") { control.toggleShuffle() }
        Toggle(s.repeat != RepeatMode.OFF, true, if (s.repeat == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repeat ${s.repeat.name.lowercase()}") { control.cycleRepeat() }
        val liked = song?.liked == true
        val pop by animateFloatAsState(if (liked) 1.12f else 1f, spring(0.3f, 400f))
        Toggle(liked, song != null, if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (liked) "Remove from Liked" else "Like", Modifier.scale(pop)) {
            song?.let { center.setLiked(it, !it.liked) }
        }
    }
}

@Composable
private fun Toggle(on: Boolean, enabled: Boolean, icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalIconToggleButton(on, { onClick() }, IconButtonDefaults.toggleableShapes(), modifier.size(56.dp), enabled = enabled) { Icon(icon, label) }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BigButton(
    weight: Float, round: Boolean, icon: ImageVector, label: String, strong: Boolean, loading: Boolean = false, onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val w by animateFloatAsState(if (pressed) weight * 1.35f else weight, spring(0.4f, 600f))
    val corner by animateDpAsState(if (pressed) 18.dp else if (round) 42.dp else 28.dp, spring(0.5f, 400f))
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, interactionSource = source, shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
        color = if (strong) c.primary else c.secondaryContainer, contentColor = if (strong) c.onPrimary else c.onSecondaryContainer,
        modifier = Modifier.weight(w.coerceAtLeast(0.1f)).fillMaxHeight(),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (loading) LoadingIndicator(Modifier.size(52.dp), color = LocalContentColor.current) else Icon(icon, label, Modifier.size(if (strong) 44.dp else 36.dp))
        }
    }
}

/** A low wave while the song plays, a straight line while it doesn't, with a gap where it's up to; tap or drag to seek. */
@Composable
private fun WavySeek(s: NowPlaying, modifier: Modifier, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    var dragged by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableStateOf(1) }
    val now by rememberUpdatedState(s)
    val seek by rememberUpdatedState(onSeek)
    val value = if (dragging) dragged else fraction(s)
    fun go(f: Float) { if (now.durationMs > 0) seek((f * now.durationMs).toLong()) }
    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().height(44.dp).onSizeChanged { width = it.width.coerceAtLeast(1) }
                .semantics {
                    contentDescription = "Position"
                    progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                    setProgress { go(it); true }
                }
                .pointerInput(Unit) { detectTapGestures { go((it.x / width).coerceIn(0f, 1f)) } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { if (now.durationMs > 0) { dragged = (it.x / width).coerceIn(0f, 1f); dragging = true } },
                        onDragEnd = { if (dragging) go(dragged); dragging = false }, onDragCancel = { dragging = false },
                    ) { change, d -> if (dragging) { change.consume(); dragged = (dragged + d / width).coerceIn(0f, 1f) } }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // A low wave, and a clear gap between the played part and the rest instead of a thumb.
            // The played part only shows once it has some length, so it starts with a little: a round
            // dot at 0:00 instead of nothing for the first seconds.
            val lead = with(LocalDensity.current) { 3.dp.toPx() } / width
            LinearWavyProgressIndicator(
                progress = { if (lead < 1f) lead + value * (1f - lead) else value }, modifier = Modifier.fillMaxWidth().height(16.dp), amplitude = { if (now.playing && !dragging) 0.5f else 0f },
                stroke = wave(6.dp), trackStroke = wave(6.dp), gapSize = 10.dp, wavelength = 36.dp,
            )
        }
        Row(Modifier.fillMaxWidth()) {
            Text(clock(if (dragging) (dragged * s.durationMs).toLong() else s.positionMs), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(if (s.durationMs > 0) clock(s.durationMs) else "--:--", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun wave(width: Dp) = with(androidx.compose.ui.platform.LocalDensity.current) {
    remember(this) { androidx.compose.ui.graphics.drawscope.Stroke(width.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round) }
}

/** What plays next, pulled up over the player. */
@Composable
internal fun Queue(center: MusicCenter, s: NowPlaying, sheet: PlayerSheet, height: Float) {
    val library by center.library.collectAsState()
    val scope = rememberCoroutineScope()
    // Pulling the list down while it's at its top puts the queue away.
    val limit = with(LocalDensity.current) { (PULL * 3).toPx() }
    val pull = remember { object { var by = 0f; var scrolled = 0f } }
    val scroll = remember(sheet, limit) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                pull.scrolled += kotlin.math.abs(consumed.y)
                // (A list a few pixels from its top is at its top.)
                if (pull.scrolled > limit / 3 || available.y <= 0f) return Offset.Zero
                pull.by += available.y
                if (pull.by > limit && !sheet.acted) { sheet.acted = true; scope.launch { sheet.closeQueue() } }
                return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                val flicked = !sheet.acted && pull.scrolled <= limit / 3 && pull.by > 0f && available.y > 300f
                if (flicked) sheet.acted = true
                if (flicked) scope.launch { sheet.closeQueue() }
                return if (flicked) available else Velocity.Zero
            }
        }
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(top = 56.dp).graphicsLayer { translationY = (1f - sheet.queue.value) * height }.pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 12.dp).size(40.dp, 5.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), CircleShape))
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Up next", style = MaterialTheme.typography.headlineSmall)
                    Text("${songCount((s.queue.size - s.index - 1).coerceAtLeast(0))} to go", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ scope.launch { sheet.closeQueue() } }, IconButtonDefaults.shapes()) { Icon(Icons.Filled.KeyboardArrowDown, "Close the queue") }
            }
            val listState = rememberLazyListState(s.index.coerceAtLeast(0))
            Box(Modifier.fillMaxWidth().weight(1f)) {
                LazyColumn(Modifier.fillMaxSize().pointerInput(pull) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); pull.by = 0f; pull.scrolled = 0f } }.nestedScroll(scroll).navigationBarsPadding(), state = listState, verticalArrangement = Arrangement.spacedBy(3.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
                    itemsIndexed(s.queue) { i, id ->
                        val song = library.all[id]
                        val current = i == s.index
                        val c = MaterialTheme.colorScheme
                        val fg = if (current) c.onPrimaryContainer else c.onSurface
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(if (current) 28.dp else 12.dp)).background(if (current) c.primaryContainer else c.surfaceContainerLowest)
                                .clickable { center.control.skipTo(i) }.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Cover(center, song, 44.dp, RoundedCornerShape(12.dp))
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(song?.title ?: "Song", maxLines = 1, overflow = TextOverflow.Ellipsis, color = fg, fontWeight = if (current) FontWeight.Bold else FontWeight.Normal)
                                song?.artist?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                            if (current) PlayingBars(s.playing, fg, Modifier.padding(end = 14.dp).height(18.dp))
                            else IconButton({ center.control.removeFromQueue(i) }, IconButtonDefaults.shapes()) { Icon(Icons.Filled.Close, "Remove from queue") }
                        }
                    }
                }
                LocalMusicUi.current.listScrollbar(this, listState)
            }
        }
    }
}
