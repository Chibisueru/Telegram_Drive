package io.github.chibisueru.telegramdrive.desktop.media

import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.shared.music.MusicControl
import io.github.chibisueru.telegramdrive.shared.music.NowPlaying
import io.github.chibisueru.telegramdrive.shared.music.RepeatMode
import io.github.chibisueru.telegramdrive.shared.music.Song
import io.github.chibisueru.telegramdrive.shared.music.shuffled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MusicState(
    /** In the order the songs play (shuffled, while shuffle is on). */
    val queue: List<DriveFile> = emptyList(),
    val index: Int = -1,
    val playback: PlaybackState = PlaybackState(buffering = false),
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val volume: Float = 1f,
) {
    val current: DriveFile? get() = queue.getOrNull(index)
    val active get() = current != null
    /** Tag title, else the file name without its extension. */
    val title: String get() = playback.title ?: current?.name?.substringBeforeLast('.').orEmpty()
}

/**
 * The built-in music player: a queue played one track after another, which keeps going while you
 * browse. The mini player, the player screen and the viewer all show [state].
 */
class Music(
    private val scope: CoroutineScope, private val stream: StreamServer,
    volume: Float = 1f, private val saveVolume: (Float) -> Unit = {},
    private val fileFor: (String) -> DriveFile? = { null },
) : MusicControl {
    private val _state = MutableStateFlow(MusicState(volume = volume.coerceIn(0f, 1f)))
    private var volumeSave: Job? = null
    val state: StateFlow<MusicState> = _state
    override val now: StateFlow<NowPlaying> = _state.map { s ->
        val p = s.playback
        NowPlaying(
            s.queue.map { it.id }, s.index, s.title, p.artist, p.album, p.cover, p.playing, p.buffering, p.positionMs, p.durationMs,
            s.shuffle, s.repeat, p.error, s.volume,
        )
    }.stateIn(scope, SharingStarted.Eagerly, NowPlaying())
    private var engine: MediaEngine? = null
    private var follow: Job? = null
    /** The queue as it was before shuffling. */
    private var unshuffled: List<DriveFile> = emptyList()

    /** Plays [tracks] in order, starting at [startId] (does nothing if that track is already playing). */
    fun play(tracks: List<DriveFile>, startId: String) {
        if (_state.value.current?.id == startId && engine != null) return
        start(tracks, tracks.indexOfFirst { it.id == startId }.coerceAtLeast(0), shuffle = false)
    }

    override fun playSongs(songs: List<Song>, start: Song?, shuffle: Boolean) {
        val files = songs.mapNotNull { fileFor(it.id) }
        if (files.isEmpty()) return
        val first = files.firstOrNull { it.id == start?.id }
        if (shuffle) { unshuffled = files; start(shuffled(files, first), 0, shuffle = true) }
        else start(files, files.indexOf(first).coerceAtLeast(0), shuffle = false)
    }

    private fun start(queue: List<DriveFile>, index: Int, shuffle: Boolean) {
        _state.update { it.copy(queue = queue, shuffle = shuffle) }
        startTrack(index)
    }

    private fun startTrack(index: Int) {
        engine?.close()
        follow?.cancel()
        val file = _state.value.queue.getOrNull(index) ?: return stop()
        val e = MediaEngine(stream.urlFor(file), withVideo = false, onEnded = { scope.launch { onTrackEnded() } })
        e.setVolume(_state.value.volume)
        engine = e
        _state.update { it.copy(index = index, playback = PlaybackState()) }
        e.play()
        follow = scope.launch { e.state.collectLatest { p -> _state.update { it.copy(playback = p) } } }
    }

    private fun onTrackEnded() {
        val s = _state.value
        when {
            s.repeat == RepeatMode.ONE -> { engine?.seek(0); engine?.play() }
            else -> (nextIndex() ?: 0.takeIf { s.repeat == RepeatMode.ALL })?.let(::startTrack)
        }
    }

    private fun nextIndex(): Int? = (_state.value.index + 1).takeIf { it < _state.value.queue.size }
    private fun previousIndex(): Int? = (_state.value.index - 1).takeIf { it >= 0 }

    override fun togglePlay() { engine?.toggle() }
    override fun next() { if (_state.value.active) startTrack(nextIndex() ?: 0) }
    /** Restarts the track if it's past 3 seconds, else goes to the previous one. */
    override fun previous() {
        val e = engine ?: return
        if (_state.value.playback.positionMs > 3_000) { e.seek(0); return }
        previousIndex()?.let(::startTrack) ?: e.seek(0)
    }
    override fun seekTo(ms: Long) { engine?.seek(ms) }
    override fun skipTo(index: Int) = startTrack(index)

    /** Shuffles what's in the queue behind the song playing, or puts everything back in order. */
    override fun toggleShuffle() {
        val s = _state.value
        val current = s.current
        if (!s.shuffle) {
            unshuffled = s.queue
            val rest = s.queue.filterIndexed { i, _ -> i != s.index }.shuffled()
            _state.update { it.copy(shuffle = true, queue = listOfNotNull(current) + rest, index = if (current == null) -1 else 0) }
        } else {
            // Songs added or removed meanwhile stay so.
            val known = unshuffled.map { it.id }.toSet()
            val left = s.queue.map { it.id }.toSet()
            val queue = unshuffled.filter { it.id in left } + s.queue.filter { it.id !in known }
            _state.update { it.copy(shuffle = false, queue = queue, index = queue.indexOfFirst { f -> f.id == current?.id }) }
        }
    }

    override fun cycleRepeat() = _state.update { it.copy(repeat = RepeatMode.entries[(it.repeat.ordinal + 1) % RepeatMode.entries.size]) }

    override fun playNext(songs: List<Song>) = insert(songs) { it.index + 1 }
    override fun addToQueue(songs: List<Song>) = insert(songs) { it.queue.size }

    private fun insert(songs: List<Song>, at: (MusicState) -> Int) {
        val files = songs.mapNotNull { fileFor(it.id) }
        if (files.isEmpty()) return
        if (!_state.value.active) return start(files, 0, shuffle = false)
        _state.update { s -> s.copy(queue = s.queue.toMutableList().apply { addAll(at(s).coerceIn(0, size), files) }) }
    }

    override fun removeFromQueue(index: Int) {
        val s = _state.value
        if (index !in s.queue.indices) return
        val queue = s.queue.filterIndexed { i, _ -> i != index }
        when {
            index != s.index -> _state.update { it.copy(queue = queue, index = if (index < s.index) s.index - 1 else s.index) }
            queue.isEmpty() -> stop()
            else -> { _state.update { it.copy(queue = queue) }; startTrack(if (index < queue.size) index else 0) }
        }
    }

    override fun setVolume(v: Float) {
        _state.update { it.copy(volume = v) }
        engine?.setVolume(v)
        // Saved once the slider rests, not for every step of a drag.
        volumeSave?.cancel()
        volumeSave = scope.launch { delay(300); saveVolume(v) }
    }

    /** Pauses the music (e.g. while a video plays). */
    fun pause() { engine?.pause() }

    override fun resume(songs: List<Song>, index: Int, positionMs: Long, shuffle: Boolean) {
        val files = songs.mapNotNull { fileFor(it.id) }
        val at = files.indexOfFirst { it.id == songs.getOrNull(index)?.id }
        if (at < 0) return
        start(files, at, shuffle)
        seekTo(positionMs)
    }

    override fun stop() {
        engine?.close(); engine = null
        follow?.cancel()
        _state.update { MusicState(volume = it.volume, repeat = it.repeat) }
    }
}
