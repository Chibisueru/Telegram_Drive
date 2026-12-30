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
    /** Saves the songs' files on this device (the phone's Downloads, the computer's download folder). */
    fun download(ids: List<String>) {}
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
    /** Duplicate groups the notice in the library was closed for; it shows again for new ones. */
    val dupesSeen: Set<String> = emptySet(),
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
    fun dismissDupesNotice() = changePrefs { it.copy(dupesSeen = duplicates.value.map { g -> g.key }.toSet()) }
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

    /** Adds those not in it yet, in their order. */
    fun addToPlaylist(p: Playlist, songs: List<Song>) {
        if (songs.size == 1) return addToPlaylist(p, songs[0])
        val there = data.value.playlists.firstOrNull { it.id == p.id }?.songs.orEmpty().toSet()
        val new = songs.map { it.id }.distinct().filter { it !in there }
        if (new.isEmpty()) { say("All already in “${p.name}”"); return }
        changePlaylist(p.id) { it.copy(songs = it.songs + new) }
        say("Added ${songCountText(new.size)} to “${p.name}”")
    }
    fun removeFromPlaylist(id: String, songs: List<Song>) {
        val ids = songs.map { it.id }.toSet()
        changePlaylist(id) { it.copy(songs = it.songs.filter { s -> s !in ids }) }
    }

    // ---- Songs ----

    fun setLiked(song: Song, liked: Boolean) {
        val before = library.value.all.values.filter { it.liked }.map { it.id }
        platform.change(sync = true) { d ->
            d.copy(
                liked = (d.liked ?: before).let { l -> if (liked) l - song.id + song.id else l - song.fileIds.toSet() },
                likedAt = if (liked) d.likedAt + (song.id to System.currentTimeMillis()) else d.likedAt - song.fileIds.toSet(),
            )
        }
    }
    /** Hearts for all of them (they get the same time, in their order), or takes them all away. */
    fun setLiked(songs: List<Song>, liked: Boolean) {
        if (songs.size == 1) return setLiked(songs[0], liked)
        val before = library.value.all.values.filter { it.liked }.map { it.id }
        val ids = songs.map { it.id }.distinct()
        val every = songs.flatMap { it.fileIds }.toSet()
        val now = System.currentTimeMillis()
        platform.change(sync = true) { d ->
            d.copy(
                liked = (d.liked ?: before).let { l -> if (liked) l - ids.toSet() + ids else l - every },
                likedAt = if (liked) d.likedAt + ids.associateWith { now } else d.likedAt - every,
            )
        }
        say(if (liked) "Liked ${songCountText(ids.size)}" else "Removed ${songCountText(ids.size)} from Liked")
    }
    fun playNext(song: Song) { control.playNext(listOf(song)); say("Playing next: ${song.title}") }
    fun addToQueue(song: Song) { control.addToQueue(listOf(song)); say("Added to the queue") }
    fun playNext(songs: List<Song>) { control.playNext(songs); say(if (songs.size == 1) "Playing next: ${songs[0].title}" else "Playing ${songCountText(songs.size)} next") }
    fun addToQueue(songs: List<Song>) { control.addToQueue(songs); say("Added ${songCountText(songs.size)} to the queue") }
    fun download(songs: List<Song>) { platform.download(songs.map { it.id }.distinct()); say("Saving ${songCountText(songs.size)}. Progress is in Transfers.") }
    fun delete(songs: List<Song>) {
        if (songs.size == 1) return delete(songs[0])
        val ids = songs.flatMap { it.fileIds }.toSet()
        control.now.value.queue.indices.filter { control.now.value.queue[it] in ids }.reversed().forEach { control.removeFromQueue(it) }
        ids.forEach { platform.trash(it) }
        say("Moved ${songCountText(ids.size)} to the trash", "Undo") { ids.forEach { platform.untrash(it) } }
    }
    // ---- Duplicates ----

    /** Songs that look like copies, not decided yet. Worked out from the whole drive, also outside the chosen folders. */
    val duplicates: StateFlow<List<DupeGroup>> = library.map { l -> if (!l.loaded) emptyList() else Duplicates.find(l.all.values.map { raw(l, it) }, data.value.dupes) }
        .flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, emptyList())
    /** A song as its own file, without the copies kept as one with it. */
    private fun raw(l: Library, s: Song) = if (s.copies.isEmpty()) s else s.copy(copies = emptyList())

    /** Keeps [keep]; the others go to the trash (with Undo). */
    fun keepOnly(groups: List<Pair<DupeGroup, Song>>) {
        val gone = groups.flatMap { (g, keep) -> g.songs.filter { it.id != keep.id } }.distinctBy { it.id }
        if (gone.isEmpty()) return
        val ids = gone.map { it.id }.toSet()
        control.now.value.queue.indices.filter { control.now.value.queue[it] in ids }.reversed().forEach { control.removeFromQueue(it) }
        ids.forEach { platform.trash(it) }
        say("Moved ${songCountText(ids.size)} to the trash", "Undo") { ids.forEach { platform.untrash(it) } }
    }
    fun keepAllAsOne(groups: List<DupeGroup>) {
        if (groups.isEmpty()) return
        platform.change(sync = true) { d -> d.copy(dupes = groups.fold(d.dupes) { acc, g -> acc.merge(g.ids) }) }
        say(if (groups.size == 1) "Kept as one song" else "Kept ${groups.size} songs as one each", "Undo") {
            platform.change(sync = true) { d -> d.copy(dupes = groups.fold(d.dupes) { acc, g -> acc.unmerge(g.ids) }) }
        }
    }
    fun notDuplicates(group: DupeGroup) {
        platform.change(sync = true) { d -> d.copy(dupes = d.dupes.dismiss(group.ids)) }
        say("Won't suggest these again", "Undo") { platform.change(sync = true) { d -> d.copy(dupes = d.dupes.undismiss(group.ids)) } }
    }
    /** Songs kept as one: shown separately again. */
    fun separate(song: Song) = platform.change(sync = true) { d -> d.copy(dupes = d.dupes.unmerge(song.fileIds)) }

    private fun songCountText(n: Int) = if (n == 1) "1 song" else "$n songs"
    fun delete(song: Song) {
        control.now.value.queue.indices.filter { control.now.value.queue[it] == song.id }.reversed().forEach { control.removeFromQueue(it) }
        song.fileIds.forEach { platform.trash(it) }
        say("Moved “${song.title}” to the trash", "Undo") { song.fileIds.forEach { platform.untrash(it) } }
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
    fun cachedCover(song: Song): ImageBitmap? = song.coverKey?.let { synchronized(covers) { covers[it] } }

    /** The cover picture of song [id] on this device (a small JPEG), if it's been loaded. */
    fun coverFile(id: String): File? =
        library.value.all[id]?.coverKey?.let { File(coverDir, "$it.jpg") }?.takeIf { it.isFile }

    /**
     * [song]'s cover: its folder's cover picture (cover.jpg…) if there is one, otherwise the one in
     * the song, read from the song again if another device scanned it.
     */
    suspend fun cover(song: Song): ImageBitmap? {
        song.folderCover?.let { f -> folderCover(f)?.let { return it } }
        val name = song.tags?.cover ?: return null
        synchronized(covers) { covers[name] }?.let { return it }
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

    private suspend fun folderCover(f: TrackFile): ImageBitmap? {
        val name = FolderCovers.key(f)
        synchronized(covers) { covers[name] }?.let { return it }
        return withContext(Dispatchers.IO) {
            val file = File(coverDir, "$name.jpg")
            if (!file.exists()) coverReads.withPermit {
                if (file.exists() || synchronized(noCover) { name in noCover } || !canRead()) return@withPermit
                try {
                    val source = platform.open(f.id)
                    val bytes = withTimeout(60_000) { source.read(0, source.size.toInt()) }
                    val small = platform.shrink(bytes)
                    if (small != null) {
                        val tmp = File(coverDir, "$name.${System.nanoTime()}.tmp")
                        tmp.writeBytes(small)
                        if (!tmp.renameTo(file)) tmp.delete()
                    }
                } catch (e: CancellationException) {
                    if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                } catch (_: Exception) {}
                if (!file.exists()) synchronized(noCover) { noCover += name }
            }
            if (!file.exists()) return@withContext null
            val image = runCatching { platform.decode(file.readBytes()) }.getOrNull()
            if (image != null) synchronized(covers) { covers[name] = image }
            image
        }
    }

    private val mayRead = combine(platform.online, platform.networkAllowed) { a, b -> a && b }.stateIn(scope, SharingStarted.Eagerly, false)
    private fun canRead() = mayRead.value
}

class LibraryMessage(val text: String, val action: String?, val run: (() -> Unit)?)
