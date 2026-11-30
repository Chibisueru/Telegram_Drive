package io.github.chibisueru.telegramdrive.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.chibisueru.telegramdrive.desktop.media.NO_SUBTITLES
import io.github.chibisueru.telegramdrive.desktop.media.SubtitlePart
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.desktop.AppContainer
import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.desktop.media.MediaEngine
import io.github.chibisueru.telegramdrive.desktop.media.Music
import io.github.chibisueru.telegramdrive.desktop.media.PlaybackState
import io.github.chibisueru.telegramdrive.desktop.media.Repeat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Lets the video player put the window in and out of fullscreen. */
class FullscreenControl(val isFullscreen: () -> Boolean, val set: (Boolean) -> Unit)
/** Quits the app (closing the window may only hide it). */
val LocalQuit = compositionLocalOf { {} }
val LocalFullscreen = compositionLocalOf { FullscreenControl({ false }, {}) }

fun clock(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Subtitle files that can go with a video. */
fun isSubtitleFile(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("srt", "ass", "ssa", "vtt", "sub", "sup")

/**
 * Built-in video player: streams the file from Telegram through FFmpeg. Controls show on mouse
 * movement; Space plays/pauses (via [onToggleReady]); double-click toggles fullscreen.
 * [subtitleFiles]: subtitle files in the same folder, offered in the tracks menu (one named like
 * the video loads by itself when the video has no subtitles of its own).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun VideoPlayerView(
    c: AppContainer, file: DriveFile, subtitleFiles: List<DriveFile>,
    /** Fonts in the same folder, for styled subtitles whose video doesn't bring them. */
    fontFiles: List<DriveFile> = emptyList(),
    /** Where to read the video; the screenshot tool passes a local file. */
    source: () -> String = { c.stream.urlFor(file) },
    onToggleReady: (() -> Unit) -> Unit,
) {
    val engine = remember(file.id) { MediaEngine(source(), withVideo = true) }
    DisposableEffect(engine) {
        c.music.pause() // don't play over the music
        engine.setVolume(c.music.state.value.volume)
        engine.play()
        c.video = engine
        onToggleReady { engine.toggle() }
        onDispose {
            if (c.video === engine) c.video = null
            engine.close()
        }
    }
    val s by engine.state.collectAsState()
    val fullscreen = LocalFullscreen.current
    val scope = rememberCoroutineScope()
    var lastMove by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var controls by remember { mutableStateOf(true) }
    var menuOpen by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(engine) {
        while (true) {
            controls = menuOpen || !s.playing || System.currentTimeMillis() - lastMove < 2_500
            delay(200)
        }
    }

    fun loadSubtitles(f: DriveFile) = scope.launch {
        note = "Loading ${f.name}…"
        val local = runCatching { c.files.download(f.remoteId, priority = 32, messageId = f.messageId) }.getOrNull()
        if (local == null) { note = "Couldn't download ${f.name}"; return@launch }
        engine.addSubtitleFile(local.absolutePath, f.name) { ok -> note = if (ok) null else "Couldn't read ${f.name}" }
    }
    if (s.styledSubtitles) LaunchedEffect(engine) {
        for (f in fontFiles.filter { it.size < 30_000_000 }.take(30)) {
            val local = runCatching { c.files.download(f.remoteId, priority = 24, messageId = f.messageId) }.getOrNull() ?: continue
            withContext(Dispatchers.IO) { runCatching { engine.addFont(f.name, local.readBytes()) } }
        }
    }
    // A subtitle file named like the video ("Movie.srt", "Movie.en.srt") comes along by itself.
    val opened = s.durationMs > 0 || s.frame != null
    LaunchedEffect(engine, opened) {
        if (!opened || s.subtitleTracks.isNotEmpty()) return@LaunchedEffect
        val base = file.name.substringBeforeLast('.').lowercase()
        subtitleFiles.firstOrNull { it.name.lowercase().startsWith(base) }?.let { loadSubtitles(it) }
    }
    LaunchedEffect(note) { if (note != null && !note!!.startsWith("Loading")) { delay(4_000); note = null } }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black)
            .onPointerEvent(PointerEventType.Move) { lastMove = System.currentTimeMillis() }
            .pointerInput(engine) {
                detectTapGestures(
                    onTap = { engine.toggle(); lastMove = System.currentTimeMillis() },
                    onDoubleTap = { fullscreen.set(!fullscreen.isFullscreen()) },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        // Where the picture sits, turned the way the file says (phone videos are often stored sideways).
        val frame = s.frame
        val sideways = s.rotation == 90 || s.rotation == 270
        val fw = (if (sideways) frame?.height else frame?.width)?.toFloat() ?: 16f
        val fh = (if (sideways) frame?.width else frame?.height)?.toFloat() ?: 9f
        val boxW = constraints.maxWidth.toFloat(); val boxH = constraints.maxHeight.toFloat()
        val fit = minOf(boxW / fw, boxH / fh)
        val shownW = fw * fit; val shownH = fh * fit
        if (frame != null) LaunchedEffect(engine, shownW, shownH) { engine.setDisplaySize(shownW.roundToInt(), shownH.roundToInt()) }
        if (frame != null) Canvas(Modifier.fillMaxSize()) {
            val dw = frame.width * fit; val dh = frame.height * fit
            rotate(s.rotation.toFloat()) {
                drawImage(
                    frame,
                    dstOffset = IntOffset(((size.width - dw) / 2).roundToInt(), ((size.height - dh) / 2).roundToInt()),
                    dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
                    filterQuality = FilterQuality.Low,
                )
            }
        }
        SubtitleOverlay(s.subtitle, shownW, shownH, raised = controls)
        when {
            s.error != null -> Text("Can't play this video: ${s.error}", color = Color.White, textAlign = TextAlign.Center)
            s.buffering || (s.frame == null && s.playing) -> CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        note?.let {
            Surface(shape = RoundedCornerShape(12.dp), color = Color.Black.copy(alpha = 0.7f), modifier = Modifier.align(Alignment.TopCenter).padding(16.dp)) {
                Text(it, color = Color.White, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
        AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { engine.toggle() }) {
                    Icon(if (s.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (s.playing) "Pause" else "Play", tint = Color.White)
                }
                SeekRow(s, onSeek = engine::seek, light = true, modifier = Modifier.weight(1f))
                VolumeControl(c.music.state.collectAsState().value.volume, light = true) { v -> c.music.setVolume(v); engine.setVolume(v) }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.Subtitles, "Audio and subtitles", tint = Color.White) }
                    TracksMenu(menuOpen, s, subtitleFiles, onDismiss = { menuOpen = false; lastMove = System.currentTimeMillis() },
                        onAudio = engine::selectAudioTrack, onSubtitle = engine::selectSubtitleTrack, onSubtitleFile = { loadSubtitles(it) },
                        onComputerFile = {
                            Pickers.pickFiles("Open subtitles").firstOrNull()?.let { f ->
                                engine.addSubtitleFile(f.absolutePath, f.name) { ok -> if (!ok) note = "Couldn't read ${f.name}" }
                            }
                        })
                }
                IconButton(onClick = { fullscreen.set(!fullscreen.isFullscreen()) }) {
                    Icon(if (fullscreen.isFullscreen()) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, "Fullscreen", tint = Color.White)
                }
            }
        }
    }
}

/** Audio tracks (when there's a choice) and subtitles: the video's own, files in the folder, or one from the computer. */
@Composable
private fun TracksMenu(
    open: Boolean, s: PlaybackState, subtitleFiles: List<DriveFile>, onDismiss: () -> Unit,
    onAudio: (Int) -> Unit, onSubtitle: (Int) -> Unit, onSubtitleFile: (DriveFile) -> Unit, onComputerFile: () -> Unit,
) {
    DropdownMenu(open, onDismiss) {
        @Composable fun header(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        @Composable fun choice(label: String, selected: Boolean, onClick: () -> Unit) = DropdownMenuItem(
            text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 360.dp)) },
            leadingIcon = { if (selected) Icon(Icons.Filled.Check, null) else Spacer(Modifier.size(24.dp)) },
            onClick = { onClick(); onDismiss() },
        )
        if (s.audioTracks.size > 1) {
            header("Audio")
            s.audioTracks.forEach { t -> choice(t.label, t.id == s.audioTrack) { onAudio(t.id) } }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
        }
        header("Subtitles")
        choice("Off", s.subtitleTrack == NO_SUBTITLES) { onSubtitle(NO_SUBTITLES) }
        s.subtitleTracks.forEach { t -> choice(t.label, t.id == s.subtitleTrack) { onSubtitle(t.id) } }
        val loaded = s.subtitleTracks.map { it.label }.toSet()
        subtitleFiles.filter { it.name !in loaded }.forEach { f -> choice(f.name, false) { onSubtitleFile(f) } }
        DropdownMenuItem(
            text = { Text("Open a file on this computer…") },
            leadingIcon = { Icon(Icons.Filled.FolderOpen, null) },
            onClick = { onDismiss(); onComputerFile() },
        )
    }
}

/**
 * The subtitle on screen. Text sits near the bottom of the picture (higher while the controls
 * show), white with a dark outline, sized to the picture; picture subtitles (DVD, Blu-ray) go
 * where the file places them.
 */
@Composable
private fun SubtitleOverlay(parts: List<SubtitlePart>, videoW: Float, videoH: Float, raised: Boolean) {
    if (parts.isEmpty() || videoW <= 0f) return
    val density = LocalDensity.current
    Box(Modifier.size(with(density) { videoW.toDp() }, with(density) { videoH.toDp() })) {
        parts.filter { it.image != null }.forEach { p ->
            Image(p.image!!, null, contentScale = ContentScale.FillBounds, modifier = Modifier
                .offset { IntOffset((p.left * videoW).roundToInt(), (p.top * videoH).roundToInt()) }
                .size(with(density) { (p.width * videoW).toDp() }, with(density) { (p.height * videoH).toDp() }))
        }
        val text = parts.mapNotNull { it.text }.joinToString("\n")
        if (text.isNotEmpty()) {
            val size = with(density) { (videoH * 0.05f).coerceIn(14f * density.density, 48f * density.density).toSp() }
            val lift by animateDpAsState(if (raised) 72.dp else 28.dp)
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = lift, start = 24.dp, end = 24.dp)) {
                val style = MaterialTheme.typography.bodyLarge.copy(fontSize = size, lineHeight = size * 1.2f, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                // Outline underneath, fill on top: readable on any picture.
                Text(text, style = style.copy(color = Color.Black, drawStyle = Stroke(width = with(density) { 3.dp.toPx() }, join = StrokeJoin.Round)))
                Text(text, style = style.copy(color = Color.White))
            }
        }
    }
}

/** The player's bars in the theme's (Material You) primary color; on the dark player the unplayed part is a faint white. */
@Composable
private fun playerSliderColors(onDark: Boolean) = if (onDark) {
    val primary = MaterialTheme.colorScheme.primary
    SliderDefaults.colors(thumbColor = primary, activeTrackColor = primary, inactiveTrackColor = Color.White.copy(alpha = 0.25f))
} else SliderDefaults.colors()

@Composable
private fun SeekRow(s: PlaybackState, onSeek: (Long) -> Unit, light: Boolean, modifier: Modifier = Modifier) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var lastSeekAt by remember { mutableLongStateOf(0L) }
    val duration = s.durationMs.coerceAtLeast(1)
    val color = if (light) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(clock(if (dragging) (dragValue * duration).toLong() else s.positionMs), color = color, style = MaterialTheme.typography.labelMedium)
        Slider(
            value = if (dragging) dragValue else (s.positionMs.toFloat() / duration).coerceIn(0f, 1f),
            onValueChange = {
                dragging = true; dragValue = it
                // Follow the slider while dragging (a few seeks a second), not only on release.
                val now = System.currentTimeMillis()
                if (now - lastSeekAt > 150) { lastSeekAt = now; onSeek((it * duration).toLong()) }
            },
            onValueChangeFinished = { onSeek((dragValue * duration).toLong()); dragging = false },
            enabled = s.durationMs > 0,
            colors = playerSliderColors(light),
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
        Text(if (s.durationMs > 0) clock(s.durationMs) else "--:--", color = color, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun VolumeControl(volume: Float, light: Boolean, onChange: (Float) -> Unit) {
    val tint = if (light) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    var before by remember { mutableFloatStateOf(1f) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { if (volume > 0f) { before = volume; onChange(0f) } else onChange(before.coerceAtLeast(0.1f)) }) {
            Icon(if (volume <= 0f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, "Volume", tint = tint)
        }
        Slider(
            value = volume, onValueChange = onChange, modifier = Modifier.width(110.dp),
            colors = playerSliderColors(light),
        )
    }
}

/** Full music player, shown in the viewer for music files. Playback keeps going after you close it. */
@Composable
fun MusicPlayerView(c: AppContainer, file: DriveFile, queue: List<DriveFile>, onToggleReady: (() -> Unit) -> Unit) {
    val music = c.music
    LaunchedEffect(file.id) {
        music.play(queue.ifEmpty { listOf(file) }, file.id)
        onToggleReady { music.togglePlay() }
    }
    val s by music.state.collectAsState()
    val p = s.playback
    Row(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 24.dp), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.secondaryContainer, shadowElevation = 8.dp,
                modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth().aspectRatio(1f)) {
                val cover = p.cover
                if (cover != null) Image(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.MusicNote, null, Modifier.fillMaxSize(0.4f), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            Spacer(Modifier.height(28.dp))
            Text(s.title.ifBlank { "—" }, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            val sub = listOfNotNull(p.artist, p.album).joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            p.error?.let { Text("Can't play this file: $it", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(20.dp))
            SeekRow(p, onSeek = music::seekTo, light = true, modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconButton(onClick = music::toggleShuffle) {
                    Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (s.shuffle) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.7f))
                }
                IconButton(onClick = music::previous, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.SkipPrevious, "Previous", Modifier.size(34.dp), tint = Color.White) }
                FilledIconButton(onClick = music::togglePlay, modifier = Modifier.size(72.dp), shape = RoundedCornerShape(24.dp)) {
                    if (p.buffering && !p.playing) CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 3.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Icon(if (p.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (p.playing) "Pause" else "Play", Modifier.size(38.dp))
                }
                IconButton(onClick = music::next, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.SkipNext, "Next", Modifier.size(34.dp), tint = Color.White) }
                IconButton(onClick = music::cycleRepeat) {
                    Icon(if (s.repeat == Repeat.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repeat: ${s.repeat.name.lowercase()}",
                        tint = if (s.repeat != Repeat.OFF) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.7f))
                }
            }
        }
        // Up next
        if (s.queue.size > 1) {
            Surface(color = Color.White.copy(alpha = 0.06f), shape = RoundedCornerShape(20.dp), modifier = Modifier.width(340.dp).fillMaxHeight()) {
                Column {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = Color.White)
                        Text("  Up next · ${s.queue.size} tracks", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    }
                    val listState = rememberLazyListState()
                    LaunchedEffect(s.index) { if (s.index > 2) listState.animateScrollToItem(s.index - 2) }
                    LazyColumn(state = listState) {
                        itemsIndexed(s.queue, key = { _, f -> f.id }) { i, f ->
                            val current = i == s.index
                            Row(
                                Modifier.fillMaxWidth().clickable { music.skipTo(i) }.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(if (current) Icons.Filled.GraphicEq else Icons.Filled.MusicNote, null, Modifier.size(18.dp),
                                    tint = if (current) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.6f))
                                Text("  " + f.name, color = if (current) MaterialTheme.colorScheme.primary else Color.White,
                                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Bar at the bottom of the window while music plays; click it to open the full player. */
@Composable
fun MiniPlayer(music: Music, onOpen: () -> Unit) {
    val s by music.state.collectAsState()
    AnimatedVisibility(s.active, enter = expandVertically(), exit = shrinkVertically()) {
        val p = s.playback
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column {
                val duration = p.durationMs.coerceAtLeast(1)
                LinearProgressIndicator(progress = { (p.positionMs.toFloat() / duration).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(2.dp), drawStopIndicator = {})
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpen).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                            val cover = p.cover
                            if (cover != null) Image(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else Icon(Icons.Filled.MusicNote, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                        Column(Modifier.padding(horizontal = 12.dp)) {
                            Text(s.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(p.artist, p.album).joinToString(" · ").ifBlank { "${clock(p.positionMs)} / ${clock(p.durationMs)}" },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    IconButton(onClick = music::previous) { Icon(Icons.Filled.SkipPrevious, "Previous") }
                    FilledIconButton(onClick = music::togglePlay, colors = IconButtonDefaults.filledIconButtonColors()) {
                        Icon(if (p.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (p.playing) "Pause" else "Play")
                    }
                    IconButton(onClick = music::next) { Icon(Icons.Filled.SkipNext, "Next") }
                    VolumeControl(s.volume, light = false, onChange = music::setVolume)
                    IconButton(onClick = music::stop) { Icon(Icons.Filled.Close, "Stop") }
                }
            }
        }
    }
}
