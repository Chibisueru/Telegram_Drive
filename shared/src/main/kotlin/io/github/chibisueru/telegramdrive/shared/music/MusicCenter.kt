package io.github.chibisueru.telegramdrive.shared.music

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.UUID

enum class RepeatMode { OFF, ALL, ONE }

/** What the player is doing. */
data class NowPlaying(
    /** File IDs in the order they play. */
    val queue: List<String> = emptyList(),
    val index: Int = -1,
    val title: String = "",
    val artist: String? = null,
    val album: String? = null,
    val cover: ImageBitmap? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val error: String? = null,
    /** 0 to 1; null where the system has its own volume control. */
    val volume: Float? = null,
) {
    val currentId get() = queue.getOrNull(index)
}

interface MusicControl {
    val now: StateFlow<NowPlaying>
    /** Plays [songs] from [start]; with [shuffle] in random order ([start] null: from any of them). */
    fun playSongs(songs: List<Song>, start: Song?, shuffle: Boolean)
    fun togglePlay()
    fun next()
    fun previous()
    fun seekTo(ms: Long)
    fun skipTo(index: Int)
    fun toggleShuffle()
    fun cycleRepeat()
    fun playNext(songs: List<Song>)
    fun addToQueue(songs: List<Song>)
    fun removeFromQueue(index: Int)
    fun setVolume(v: Float) {}
    fun stop()
    /** Plays a queue on from where it was stopped. */
    fun resume(songs: List<Song>, index: Int, positionMs: Long, shuffle: Boolean)
}

/** What each app provides. */
interface MusicPlatform {
    val files: Flow<List<TrackFile>>
    val folders: Flow<List<TrackFolder>>
    val data: StateFlow<MusicData>
    /** Changes the data and, with [sync], posts it for the other devices. */
    fun change(sync: Boolean, change: (MusicData) -> MusicData)
    val control: MusicControl
    /** Connected to Telegram. */
    val online: Flow<Boolean>
    /** The network may be used for reading songs (Wi-Fi, or mobile data is allowed). */
    val networkAllowed: Flow<Boolean>
    suspend fun open(id: String): ByteSource
    fun trash(id: String)
    fun untrash(id: String)
    fun decode(image: ByteArray): ImageBitmap?
    /** A small JPEG of a cover picture. */
    fun shrink(image: ByteArray): ByteArray?
    val dataDir: File
    val cacheDir: File
}

@Serializable
data class LibraryPrefs(
    val sorts: Map<String, SortChoice> = emptyMap(),
    /** The player takes its colors from the cover; otherwise it has the app's. */
    val coverColors: Boolean = true,
)

sealed interface ScanState {
    data object Idle : ScanState
    data class Running(val done: Int, val total: Int) : ScanState
    data class Waiting(val reason: String, val left: Int) : ScanState
}

/** The music library: what's in it, reading songs' tags, playlists, and covers. */
class MusicCenter(private val scope: CoroutineScope, private val platform: MusicPlatform) {
    val control get() = platform.control
    val data get() = platform.data

    val library: StateFlow<Library> = combine(platform.files, platform.folders, platform.data) { files, folders, data -> Library.build(files, folders, data) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, Library())

    /** One-time messages ("Added to the queue"). */
    val message = MutableStateFlow<LibraryMessage?>(null)
    fun say(text: String, action: String? = null, run: (() -> Unit)? = null) { message.value = LibraryMessage(text, action, run) }

    // ---- Sort choices, kept on this device ----

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val prefsFile = File(platform.dataDir, "music_prefs.json")
    private val _prefs = MutableStateFlow(runCatching { json.decodeFromString<LibraryPrefs>(prefsFile.readText()) }.getOrDefault(LibraryPrefs()))
    val prefs: StateFlow<LibraryPrefs> = _prefs
    fun setSort(key: String, choice: SortChoice) = changePrefs { it.copy(sorts = it.sorts + (key to choice)) }
    fun setCoverColors(on: Boolean) = changePrefs { it.copy(coverColors = on) }
    private fun changePrefs(change: (LibraryPrefs) -> LibraryPrefs) {
        _prefs.update(change)
        // (Whatever it is by then: two quick changes may be written in either order.)
        scope.launch(Dispatchers.IO) { synchronized(prefsFile) { runCatching { prefsFile.writeText(json.encodeToString(_prefs.value)) } } }
    }

    // ---- Folders and playlists ----

    fun setFolders(ids: Collection<String>) = platform.change(sync = true) { it.copy(folders = ids.distinct()) }

    fun createPlaylist(name: String, songs: List<String> = emptyList()): String {
        val id = UUID.randomUUID().toString()
        platform.change(sync = true) { it.copy(playlists = it.playlists + Playlist(id, name.trim(), System.currentTimeMillis(), songs)) }
        return id
    }
    private fun changePlaylist(id: String, change: (Playlist) -> Playlist) =
        platform.change(sync = true) { d -> d.copy(playlists = d.playlists.map { if (it.id == id) change(it) else it }) }
    fun renamePlaylist(id: String, name: String) = changePlaylist(id) { it.copy(name = name.trim()) }
    fun deletePlaylist(p: Playlist) {
        platform.change(sync = true) { d -> d.copy(playlists = d.playlists.filter { it.id != p.id }) }
        say("Deleted “${p.name}”", "Undo") { platform.change(sync = true) { d -> if (d.playlists.any { it.id == p.id }) d else d.copy(playlists = d.playlists + p) } }
    }
    fun addToPlaylist(p: Playlist, song: Song) {
        if (song.id in (data.value.playlists.firstOrNull { it.id == p.id }?.songs.orEmpty())) { say("Already in “${p.name}”"); return }
        changePlaylist(p.id) { it.copy(songs = it.songs + song.id) }
        say("Added to “${p.name}”")
    }
    fun removeFromPlaylist(id: String, song: Song) = changePlaylist(id) { it.copy(songs = it.songs - song.id) }

    // ---- Songs ----

    fun setLiked(song: Song, liked: Boolean) {
        val before = library.value.all.values.filter { it.liked }.map { it.id }
        platform.change(sync = true) { d -> d.copy(liked = (d.liked ?: before).let { l -> if (liked) l - song.id + song.id else l - song.id }) }
    }
    fun playNext(song: Song) { control.playNext(listOf(song)); say("Playing next: ${song.title}") }
    fun addToQueue(song: Song) { control.addToQueue(listOf(song)); say("Added to the queue") }
    fun delete(song: Song) {
        control.now.value.queue.indices.filter { control.now.value.queue[it] == song.id }.reversed().forEach { control.removeFromQueue(it) }
        platform.trash(song.id)
        say("Moved “${song.title}” to the trash", "Undo") { platform.untrash(song.id) }
    }

    // ---- Reading tags ----

    private val _scan = MutableStateFlow<ScanState>(ScanState.Idle)
    val scan: StateFlow<ScanState> = _scan
    private var scanJob: Job? = null
    /** Couldn't be read; tried again when the user presses Scan or the app starts again. */
    private val failed = HashSet<String>()
    private val retry = MutableStateFlow(0)

    /** Scans by itself, whenever there are songs not read yet and the network allows it. */
    fun start() {
        // Hearts used to be the drive's favorites. Once, songs that are favorites get a heart of their own
        // (and stay favorites), unless another device's hearts arrive first.
        scope.launch {
            combine(platform.files, platform.data, platform.online) { files, data, online -> if (online && data.liked == null) files else emptyList() }
                .distinctUntilChanged().collectLatest { files ->
                    if (files.isEmpty()) return@collectLatest
                    delay(5_000)
                    platform.change(sync = true) { d -> if (d.liked != null) d else d.copy(liked = files.filter { it.starred }.map { it.id }) }
                }
        }
        scope.launch {
            combine(
                library.map { l -> l.songs.filter { it.tags == null }.map { it.id }.toSet() }.distinctUntilChanged(),
                platform.online.distinctUntilChanged(), platform.networkAllowed.distinctUntilChanged(), retry,
            ) { todo, online, allowed, _ -> Triple(todo.size, online, allowed) }.collect { (todo, online, allowed) ->
                when {
                    online && allowed -> if (scanJob?.isActive != true && pending().isNotEmpty()) scanJob = scope.launch(Dispatchers.IO) { scanAll() }
                    else -> {
                        scanJob?.cancel()
                        _scan.value = if (todo == 0) ScanState.Idle
                        else ScanState.Waiting(if (!online) "Waiting for Telegram" else "Waiting for Wi-Fi (mobile data can be allowed in Settings)", todo)
                    }
                }
            }
        }
    }

    /** The Scan button. */
    fun scanNow() {
        synchronized(failed) { failed.clear() }
        val l = library.value
        when {
            l.roots.isEmpty() -> say("Choose your music folders first")
            _scan.value is ScanState.Waiting -> say((_scan.value as ScanState.Waiting).reason)
            pending().isEmpty() -> say("All ${l.songs.size} songs are scanned")
            else -> retry.update { it + 1 }
        }
    }

    private fun pending(): List<Song> {
        val skip = synchronized(failed) { failed.toSet() }
        return library.value.songs.filter { it.tags == null && it.id !in skip && it.id !in data.value.tags }
    }

    private suspend fun scanAll() {
        var done = 0
        var unsaved = HashMap<String, SongTags>()
        var unsynced = 0
        val read = HashSet<String>()
        fun save(sync: Boolean) {
            val add = unsaved
            unsaved = HashMap()
            if (add.isNotEmpty() || sync) platform.change(sync) { it.copy(tags = it.tags + add) }
        }
        try {
            while (true) {
                val todo = pending().filter { it.id !in read }
                // Not the song playing (both would pull at the same download), unless it's all that's left.
                val song = todo.firstOrNull { it.id != control.now.value.currentId } ?: todo.firstOrNull() ?: break
                _scan.value = ScanState.Running(done, done + todo.size)
                if (song.id == control.now.value.currentId && control.now.value.playing) { save(sync = false); delay(5_000); continue }
                try {
                    unsaved[song.id] = withTimeout(60_000) { readTags(song.id) }
                    read += song.id
                    unsynced++
                } catch (e: CancellationException) {
                    // A timeout only fails this song.
                    if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                    synchronized(failed) { failed += song.id }
                } catch (_: Exception) {
                    synchronized(failed) { failed += song.id }
                }
                done++
                if (unsaved.size >= 10) save(sync = unsynced >= 100).also { if (unsynced >= 100) unsynced = 0 }
            }
        } finally {
            if (unsynced > 0) save(sync = true)
            _scan.value = ScanState.Idle
        }
        val bad = synchronized(failed) { failed.size }
        if (done > 0) say(if (bad > 0) "Scanned ${done - bad} songs; $bad couldn't be read" else "Scanned $done song${if (done == 1) "" else "s"}")
    }

    private suspend fun readTags(id: String): SongTags {
        val raw = TagReader.read(platform.open(id))
        val cover = raw.cover?.let { runCatching { saveCover(it) }.getOrNull() }
        return SongTags(raw.title, raw.artist, raw.album, raw.albumArtist, raw.track, raw.disc, raw.year, raw.genre, raw.durationMs, cover)
    }

    // ---- Covers ----

    private val coverDir get() = File(platform.cacheDir, "covers").apply { mkdirs() }
    private val covers = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 150
    }
    private val coverReads = Semaphore(2)
    private val noCover = HashSet<String>()

    private fun saveCover(image: ByteArray): String? {
        val name = MessageDigest.getInstance("SHA-1").digest(image).take(10).joinToString("") { "%02x".format(it) }
        val file = File(coverDir, "$name.jpg")
        if (!file.exists()) {
            val tmp = File(coverDir, "$name.${System.nanoTime()}.tmp")
            tmp.writeBytes(platform.shrink(image) ?: return null)
            if (!tmp.renameTo(file)) tmp.delete()
        }
        return name
    }

    /** [song]'s cover if it's in memory already. */
    fun cachedCover(song: Song): ImageBitmap? = song.tags?.cover?.let { synchronized(covers) { covers[it] } }

    /** [song]'s cover; read from the song again if another device scanned it. */
    suspend fun cover(song: Song): ImageBitmap? {
        val name = song.tags?.cover ?: return null
        cachedCover(song)?.let { return it }
        return withContext(Dispatchers.IO) {
            val file = File(coverDir, "$name.jpg")
            if (!file.exists()) coverReads.withPermit {
                if (file.exists() || synchronized(noCover) { name in noCover } || _scan.value is ScanState.Running || !canRead()) return@withPermit
                try { withTimeout(60_000) { readTags(song.id) } } catch (e: CancellationException) { throw e } catch (_: Exception) {}
                if (!file.exists()) synchronized(noCover) { noCover += name }
            }
            val image = runCatching { platform.decode(file.readBytes()) }.getOrNull()
            if (image != null) synchronized(covers) { covers[name] = image }
            image
        }
    }

    private val mayRead = combine(platform.online, platform.networkAllowed) { a, b -> a && b }.stateIn(scope, SharingStarted.Eagerly, false)
    private fun canRead() = mayRead.value
}

class LibraryMessage(val text: String, val action: String?, val run: (() -> Unit)?)
