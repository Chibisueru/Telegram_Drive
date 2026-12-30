package io.github.chibisueru.telegramdrive.ui.viewer

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.rememberUpdatedState
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.ui.DefaultTrackNameProvider
import androidx.media3.ui.SubtitleView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import io.github.chibisueru.telegramdrive.container
import io.github.peerless2012.ass.media.kt.withAssSupport
import io.github.chibisueru.telegramdrive.data.db.FileEntity
import kotlinx.coroutines.delay
import java.io.File

/**
 * A video inside the photo/video pager. Only the page on screen plays; the others show their
 * thumbnail. The controls are drawn in Compose and the video view takes no touches itself, so
 * swiping left/right still moves to the next photo or video.
 *
 * [controls] is shared with the viewer: the title bar, these controls and the system bars show
 * and hide together (a tap toggles them; they hide after a few seconds of playback).
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class) // ModalBottomSheet, insets (androidx's OptIn above only covers Media3)
@Composable
fun VideoPage(
    vm: ViewerViewModel, file: FileEntity, current: Boolean, fullscreen: Boolean, onFullscreen: (Boolean) -> Unit,
    controls: Boolean, onControls: (Boolean) -> Unit,
) {
    if (!current) {
        VideoPoster(file)
        return
    }
    val player = remember(file.id) { vm.showVideo(file) }
    val ass = remember(player) { vm.assHandler }
    LifecycleResumeEffect(player) { onPauseOrDispose { player.pause() } }
    DisposableEffect(file.id) { onDispose { vm.pauseVideo(file.id) } }

    var playing by remember { mutableStateOf(player.isPlaying) }
    var buffering by remember { mutableStateOf(player.playbackState == Player.STATE_BUFFERING) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var tracks by remember { mutableStateOf(player.currentTracks) }
    var trackSheet by remember { mutableStateOf(false) }
    val shown by rememberUpdatedState(controls)
    val setShown by rememberUpdatedState(onControls)

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                playing = p.isPlaying
                buffering = p.playbackState == Player.STATE_BUFFERING
                duration = p.duration.coerceAtLeast(0)
                tracks = p.currentTracks
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    // Keep the screen on while the video plays (or is buffering to keep playing); paused, it may sleep.
    // Set on this page's own video view, not the window's shared one: swiping between videos used
    // to let the page going away switch it off after the new one had switched it on. Android keeps
    // the screen on while any view on screen asks.
    val keepOn = playing || (buffering && player.playWhenReady)
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0)
            duration = player.duration.coerceAtLeast(0)
            // Hide the controls (and the title and system bars) after a few seconds of playback.
            if (shown && playing && !dragging && !trackSheet && System.currentTimeMillis() - lastTouch > 3_000) setShown(false)
            delay(250)
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(player) {
            detectTapGestures(
                onTap = { setShown(!shown); lastTouch = System.currentTimeMillis() },
                onDoubleTap = { offset ->
                    // Double-tap the left/right side to jump back/forward 10 seconds.
                    val forward = offset.x > size.width / 2
                    player.seekTo((player.currentPosition + if (forward) 10_000 else -10_000).coerceIn(0, player.duration.coerceAtLeast(0)))
                    setShown(true); lastTouch = System.currentTimeMillis()
                },
            )
        },
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    isClickable = false
                    isFocusable = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    this.player = player
                    // Styled subtitles are drawn on top of the plain ones' place, at the picture's size.
                    if (ass != null) subtitleView?.withAssSupport(ass)
                }
            },
            update = {
                it.player = player
                it.keepScreenOn = keepOn
                // Keep subtitles above the controls while they show.
                it.subtitleView?.setBottomPaddingFraction(if (controls) 0.2f else SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION)
            },
            onRelease = { it.keepScreenOn = false; it.player = null },
            modifier = Modifier.fillMaxSize(),
        )
        if (buffering) CircularProgressIndicator(Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.primary)
        AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))) {
                if (!buffering) FilledIconButton(
                    onClick = {
                        if (player.isPlaying) player.pause() else {
                            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                            player.play()
                        }
                        lastTouch = System.currentTimeMillis()
                    },
                    modifier = Modifier.align(Alignment.Center).size(72.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(alpha = 0.55f), contentColor = Color.White),
                ) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(40.dp)) }

                Row(
                    // Room for the navigation bar even while it hides, so the controls fade out in place.
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val shownPos = if (dragging) (dragValue * duration).toLong() else position
                    Text(clock(shownPos), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = if (dragging) dragValue else if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                        onValueChange = { dragging = true; dragValue = it; lastTouch = System.currentTimeMillis() },
                        onValueChangeFinished = { player.seekTo((dragValue * duration).toLong()); dragging = false },
                        enabled = duration > 0,
                        // The theme's (Material You) primary color; the unplayed part a faint white.
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    Text(if (duration > 0) clock(duration) else "--:--", color = Color.White, style = MaterialTheme.typography.labelMedium)
                    if (tracks.groups.any { it.type == C.TRACK_TYPE_TEXT } || tracks.groups.count { it.type == C.TRACK_TYPE_AUDIO } > 1) {
                        IconButton(onClick = { trackSheet = true; lastTouch = System.currentTimeMillis() }) {
                            Icon(Icons.Default.Subtitles, "Audio and subtitles", tint = Color.White)
                        }
                    }
                    IconButton(onClick = { onFullscreen(!fullscreen); lastTouch = System.currentTimeMillis() }) {
                        Icon(if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, "Fullscreen", tint = Color.White)
                    }
                }
            }
        }
    }

    if (trackSheet) {
        ModalBottomSheet(onDismissRequest = { trackSheet = false; lastTouch = System.currentTimeMillis() }) {
            TrackChoices(player, tracks) { trackSheet = false; lastTouch = System.currentTimeMillis() }
        }
    }
}

/** Audio tracks (when there's more than one) and subtitles (the video's own and files from its folder). */
@OptIn(UnstableApi::class)
@Composable
private fun TrackChoices(player: Player, tracks: Tracks, onDone: () -> Unit) {
    val names = DefaultTrackNameProvider(LocalContext.current.resources)
    fun choices(type: Int) = tracks.groups.filter { it.type == type }.flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { g to it } }
    val audio = choices(C.TRACK_TYPE_AUDIO)
    val text = choices(C.TRACK_TYPE_TEXT)
    val textOff = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) || text.none { (g, i) -> g.isTrackSelected(i) }
    fun select(g: Tracks.Group, i: Int) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(g.type, false)
            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
            .build()
        onDone()
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
        @Composable fun header(t: String) = Text(t, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
        @Composable fun row(label: String, selected: Boolean, onClick: () -> Unit) = Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
        }
        if (audio.size > 1) {
            header("Audio")
            audio.forEach { (g, i) -> row(names.getTrackName(g.getTrackFormat(i)), g.isTrackSelected(i)) { select(g, i) } }
        }
        header("Subtitles")
        row("Off", textOff) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            onDone()
        }
        text.forEach { (g, i) ->
            val f = g.getTrackFormat(i)
            row(f.label?.takeIf { it.isNotBlank() } ?: names.getTrackName(f), !textOff && g.isTrackSelected(i)) { select(g, i) }
        }
    }
}

/** A video page that isn't on screen: its thumbnail with a play symbol. */
@Composable
private fun VideoPoster(file: FileEntity) {
    val files = LocalContext.current.container.files
    val thumb by produceState<File?>(null, file.thumbRemoteId) { value = file.thumbRemoteId?.let { files.downloadSmall(it) } }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        thumb?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
        Icon(Icons.Default.PlayArrow, null, Modifier.size(72.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(12.dp), tint = Color.White)
    }
}

private fun clock(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
